package com.poi.agent;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.poi.entity.AgentCommand;
import com.poi.entity.AgentCommandEvent;
import com.poi.feishu.AgentFeishuFileService;
import com.poi.mapper.AgentCommandEventMapper;
import com.poi.mapper.AgentCommandMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

@Service
public class AgentCommandService {

    private static final Logger log = LoggerFactory.getLogger(AgentCommandService.class);

    private static final int DISPATCH_DB_RETRY = 5;
    private static final long DISPATCH_DB_RETRY_MS = 200L;

    /** 视为「在跑」的状态（用于停止/僵尸回收；终态 SUCCESS/FAILED/CANCELLED 除外）。 */
    private static final List<String> ACTIVE_STATUSES = Collections.unmodifiableList(Arrays.asList(
            "CREATED", "PLANNING", "EXECUTING", "WAITING", "VERIFYING", "RETRY", "HUMAN_REQUIRED"
    ));

    /** 活跃状态超过该分钟数无推进，视为僵尸任务（列表/停止时自动释放）。 */
    private static final long STALE_ACTIVE_MINUTES = 5L;

    @Autowired
    private AgentCommandMapper commandMapper;

    @Autowired
    private AgentCommandEventMapper eventMapper;

    @Autowired
    private DesktopAgentClient desktopAgentClient;

    @Autowired
    private AgentFeishuFileService agentFeishuFileService;

    @Autowired
    private FluxMaterialStockAgentImportService fluxMaterialStockAgentImportService;

    @Autowired
    private AgentCommandFileService agentCommandFileService;

    @Autowired
    private ObjectMapper objectMapper;

    /**
     * 业务指令下发：转发 desktop-agent → 从同库读取落库结果。
     * 允许多实例并行（多人可同时下发同一 businessType）；查询接口不拦截。
     * 每次建议使用唯一 commandId，避免互相覆盖。
     */
    public AgentCommandView dispatch(AgentCommandDispatchRequest request) {
        if (request == null || isBlank(request.getBusinessType())) {
            throw new IllegalArgumentException("businessType 不能为空");
        }
        // 顺带回收超时僵尸；失败不阻断下发（避免大字段 UPDATE 超时拖垮新任务）
        try {
            releaseStaleActives(request.getBusinessType().trim());
        } catch (Exception e) {
            log.warn("回收僵尸任务失败，继续下发: {}", e.getMessage());
        }

        Map<String, Object> dispatched = desktopAgentClient.dispatch(request);
        String commandId = stringVal(dispatched.get("commandId"));
        if (isBlank(commandId)) {
            commandId = request.getCommandId();
        }
        if (isBlank(commandId)) {
            throw new IllegalStateException("desktop-agent 未返回 commandId");
        }
        AgentCommand saved = waitForCommandRecord(commandId.trim());
        if (saved != null) {
            return toView(saved, true);
        }
        return buildFallbackView(commandId.trim(), request, dispatched);
    }

    /** 回收指定业务下超时未推进的活跃任务。 */
    private void releaseStaleActives(String businessType) {
        if (isBlank(businessType)) {
            return;
        }
        // 只查判断僵尸所需列，避免拉回 snapshot_json / progress_steps_json 等大字段
        List<AgentCommand> rows = commandMapper.selectList(
                new LambdaQueryWrapper<AgentCommand>()
                        .select(AgentCommand::getId, AgentCommand::getCommandId,
                                AgentCommand::getStatus, AgentCommand::getError,
                                AgentCommand::getCreatedAt, AgentCommand::getUpdatedAt)
                        .eq(AgentCommand::getBusinessType, businessType.trim())
                        .in(AgentCommand::getStatus, ACTIVE_STATUSES)
                        .orderByDesc(AgentCommand::getUpdatedAt)
                        .last("OFFSET 0 ROWS FETCH NEXT 20 ROWS ONLY"));
        if (rows == null || rows.isEmpty()) {
            return;
        }
        for (AgentCommand row : rows) {
            if (isStaleActive(row)) {
                markStaleFailed(row);
            }
        }
    }

    private boolean isStaleActive(AgentCommand row) {
        if (row == null) {
            return true;
        }
        LocalDateTime anchor = row.getUpdatedAt() != null ? row.getUpdatedAt() : row.getCreatedAt();
        if (anchor == null) {
            return true;
        }
        return anchor.isBefore(LocalDateTime.now().minusMinutes(STALE_ACTIVE_MINUTES));
    }

    /**
     * 仅更新状态相关小字段，禁止 updateById 整行回写（会带上数 MB 的 snapshot/截图导致 Read timed out）。
     */
    private void markStaleFailed(AgentCommand row) {
        if (row == null || row.getId() == null) {
            return;
        }
        String oldStatus = row.getStatus();
        String reason = "超时未推进，自动释放占用（原 status=" + oldStatus
                + ", commandId=" + row.getCommandId() + "）";
        String error = isBlank(row.getError()) ? reason : row.getError();
        commandMapper.update(null, new LambdaUpdateWrapper<AgentCommand>()
                .eq(AgentCommand::getId, row.getId())
                .set(AgentCommand::getStatus, "FAILED")
                .set(AgentCommand::getError, error)
                .set(AgentCommand::getReason, reason)
                .set(AgentCommand::getUpdatedAt, LocalDateTime.now()));
    }

    /**
     * 指令执行反馈：读取 agent_command 及最近事件。
     */
    public AgentCommandView getByCommandId(String commandId) {
        AgentCommand command = requireCommand(commandId);
        // 查询反馈时顺带触发推送与文件入库，不必等定时任务（仍约秒级，无需重启后端）
        if (command != null && "SUCCESS".equalsIgnoreCase(command.getStatus())) {
            agentFeishuFileService.pushIfNeeded(command, false);
            agentCommandFileService.persistIfNeeded(command.getCommandId());
            // WMS材料库存导出（新）→ 自动解析入库「材料库存」
            fluxMaterialStockAgentImportService.importIfNeeded(command);
        }
        return toView(command, true);
    }

    public AgentCommandView pushFeishu(String commandId) {
        AgentCommand command = requireCommand(commandId);
        agentFeishuFileService.pushIfNeeded(command, true);
        return toView(command, true);
    }

    public List<AgentCommandView> list(String businessType, String status, String externalRef, Integer limit) {
        int size = limit == null || limit < 1 ? 50 : Math.min(limit, 200);
        LambdaQueryWrapper<AgentCommand> wrapper = new LambdaQueryWrapper<AgentCommand>()
                .orderByDesc(AgentCommand::getCreatedAt)
                .last("OFFSET 0 ROWS FETCH NEXT " + size + " ROWS ONLY");
        if (!isBlank(businessType)) {
            wrapper.eq(AgentCommand::getBusinessType, businessType.trim());
        }
        if (!isBlank(status)) {
            wrapper.eq(AgentCommand::getStatus, status.trim());
        }
        if (!isBlank(externalRef)) {
            wrapper.eq(AgentCommand::getExternalRef, externalRef.trim());
        }
        List<AgentCommand> rows = commandMapper.selectList(wrapper);
        List<AgentCommandView> views = new ArrayList<AgentCommandView>();
        for (AgentCommand row : rows) {
            views.add(toView(row, false));
        }
        return views;
    }

    public AgentCommandView update(String commandId, AgentCommandUpdateRequest request) {
        AgentCommand command = requireCommand(commandId);
        if (request == null) {
            return toView(command, true);
        }
        LambdaUpdateWrapper<AgentCommand> uw = new LambdaUpdateWrapper<AgentCommand>()
                .eq(AgentCommand::getCommandId, commandId.trim())
                .set(AgentCommand::getUpdatedAt, LocalDateTime.now());
        if (!isBlank(request.getInstruction())) {
            uw.set(AgentCommand::getInstruction, request.getInstruction().trim());
        }
        if (!isBlank(request.getStatus())) {
            uw.set(AgentCommand::getStatus, request.getStatus().trim());
        }
        if (request.getError() != null) {
            uw.set(AgentCommand::getError, request.getError());
        }
        if (request.getReason() != null) {
            uw.set(AgentCommand::getReason, request.getReason());
        }
        if (request.getExternalRef() != null) {
            uw.set(AgentCommand::getExternalRef, request.getExternalRef());
        }
        commandMapper.update(null, uw);
        return toView(requireCommand(commandId), true);
    }

    public AgentCommandView cancel(String commandId) {
        AgentCommand command = requireCommand(commandId);
        try {
            desktopAgentClient.cancel(commandId);
        } catch (Exception ignored) {
            // Agent 不可达时仍释放库占用，避免「已有在执行」永久卡住
        }
        AgentCommand latest = findByCommandId(commandId);
        if (latest == null) {
            AgentCommandView view = new AgentCommandView();
            view.setCommandId(commandId);
            view.setStatus("CANCELLED");
            return view;
        }
        String status = latest.getStatus() == null ? "" : latest.getStatus().trim();
        if (!"SUCCESS".equalsIgnoreCase(status)
                && !"FAILED".equalsIgnoreCase(status)
                && !"CANCELLED".equalsIgnoreCase(status)) {
            commandMapper.update(null, new LambdaUpdateWrapper<AgentCommand>()
                    .eq(AgentCommand::getCommandId, commandId.trim())
                    .set(AgentCommand::getStatus, "CANCELLED")
                    .set(AgentCommand::getReason, "手动取消，释放业务占用")
                    .set(AgentCommand::getUpdatedAt, LocalDateTime.now()));
            latest = findByCommandId(commandId);
        }
        return toView(latest != null ? latest : command, true);
    }

    /**
     * 统一停止：可不传 commandId。
     * - 有 commandId：停指定任务
     * - 有 businessType：停该业务下全部在跑任务
     * - 都不传：停当前所有在跑任务
     */
    public List<AgentCommandView> cancelRunning(String commandId, String businessType) {
        if (!isBlank(commandId)) {
            return Collections.singletonList(cancel(commandId.trim()));
        }
        List<AgentCommand> actives = findAllActive(businessType);
        if (actives.isEmpty()) {
            throw new IllegalStateException(isBlank(businessType)
                    ? "当前没有在执行的任务"
                    : "业务 " + businessType.trim() + " 当前没有在执行的任务");
        }
        List<AgentCommandView> views = new ArrayList<AgentCommandView>();
        for (AgentCommand row : actives) {
            if (row == null || isBlank(row.getCommandId())) {
                continue;
            }
            views.add(cancel(row.getCommandId()));
        }
        if (views.isEmpty()) {
            throw new IllegalStateException("当前没有在执行的任务");
        }
        return views;
    }

    private List<AgentCommand> findAllActive(String businessType) {
        LambdaQueryWrapper<AgentCommand> wrapper = new LambdaQueryWrapper<AgentCommand>()
                .select(AgentCommand::getId, AgentCommand::getCommandId,
                        AgentCommand::getBusinessType, AgentCommand::getStatus,
                        AgentCommand::getError, AgentCommand::getCreatedAt, AgentCommand::getUpdatedAt)
                .in(AgentCommand::getStatus, ACTIVE_STATUSES)
                .orderByDesc(AgentCommand::getUpdatedAt)
                .last("OFFSET 0 ROWS FETCH NEXT 50 ROWS ONLY");
        if (!isBlank(businessType)) {
            wrapper.eq(AgentCommand::getBusinessType, businessType.trim());
        }
        List<AgentCommand> rows = commandMapper.selectList(wrapper);
        if (rows == null || rows.isEmpty()) {
            return Collections.emptyList();
        }
        List<AgentCommand> alive = new ArrayList<AgentCommand>();
        for (AgentCommand row : rows) {
            if (isStaleActive(row)) {
                markStaleFailed(row);
                continue;
            }
            alive.add(row);
        }
        return alive;
    }

    @Transactional
    public void delete(String commandId) {
        requireCommand(commandId);
        eventMapper.delete(new LambdaQueryWrapper<AgentCommandEvent>()
                .eq(AgentCommandEvent::getCommandId, commandId));
        commandMapper.delete(new LambdaQueryWrapper<AgentCommand>()
                .eq(AgentCommand::getCommandId, commandId));
    }

    private AgentCommand waitForCommandRecord(String commandId) {
        for (int i = 0; i < DISPATCH_DB_RETRY; i++) {
            AgentCommand saved = findByCommandId(commandId);
            if (saved != null) {
                return saved;
            }
            if (i < DISPATCH_DB_RETRY - 1) {
                try {
                    Thread.sleep(DISPATCH_DB_RETRY_MS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
        return null;
    }

    private AgentCommandView buildFallbackView(String commandId,
                                               AgentCommandDispatchRequest request,
                                               Map<String, Object> dispatched) {
        AgentCommandView view = new AgentCommandView();
        view.setCommandId(commandId);
        view.setBusinessType(stringVal(dispatched.get("businessType")));
        if (isBlank(view.getBusinessType())) {
            view.setBusinessType(request.getBusinessType());
        }
        view.setStatus(stringVal(dispatched.get("status")));
        view.setSource(isBlank(request.getSource()) ? "feishu_miaoda" : request.getSource());
        view.setExternalRef(request.getExternalRef());
        view.setInstruction(request.getInstruction());
        if (request.getParams() != null && !request.getParams().isEmpty()) {
            try {
                view.setParamsJson(objectMapper.writeValueAsString(request.getParams()));
            } catch (Exception ignored) {
                // 降级：不影响下发响应
            }
        }
        return view;
    }

    private AgentCommand requireCommand(String commandId) {
        AgentCommand command = findByCommandId(commandId);
        if (command == null) {
            throw new IllegalArgumentException("指令不存在: " + commandId);
        }
        return command;
    }

    private AgentCommand findByCommandId(String commandId) {
        if (isBlank(commandId)) {
            throw new IllegalArgumentException("commandId 不能为空");
        }
        return commandMapper.selectOne(new LambdaQueryWrapper<AgentCommand>()
                .eq(AgentCommand::getCommandId, commandId.trim()));
    }

    private AgentCommandView toView(AgentCommand command, boolean includeEvents) {
        AgentCommandView view = new AgentCommandView();
        view.setId(command.getId());
        view.setCommandId(command.getCommandId());
        view.setBusinessType(command.getBusinessType());
        view.setInstruction(command.getInstruction());
        view.setStatus(command.getStatus());
        view.setSource(command.getSource());
        view.setExternalRef(command.getExternalRef());
        view.setParamsJson(command.getParamsJson());
        view.setPlanSummary(command.getPlanSummary());
        view.setProgressCurrent(command.getProgressCurrent());
        view.setProgressTotal(command.getProgressTotal());
        view.setProgressCurrentDescription(command.getProgressCurrentDescription());
        // 先抽出最新一张截图，再去掉步骤里其余大图，避免轮询响应过大
        fillLatestScreenshot(view, command.getProgressStepsJson(), command.getSnapshotJson());
        view.setProgressStepsJson(stripStepScreenshots(command.getProgressStepsJson()));
        view.setFilePath(command.getFilePath());
        view.setStagedPath(command.getStagedPath());
        view.setError(command.getError());
        view.setReason(command.getReason());
        // 失败时额外填充 errorScreenshot（与 latest 可同源）
        String status = command.getStatus() == null ? "" : command.getStatus().trim();
        if ("FAILED".equalsIgnoreCase(status) || "HUMAN_REQUIRED".equalsIgnoreCase(status)) {
            fillErrorScreenshot(view, command.getSnapshotJson());
            if (isBlank(view.getLatestScreenshot()) && !isBlank(view.getErrorScreenshot())) {
                view.setLatestScreenshot(view.getErrorScreenshot());
                view.setLatestScreenshotFormat(view.getErrorScreenshotFormat());
                view.setLatestScreenshotAt(view.getErrorScreenshotAt());
            }
        }
        view.setCreatedAt(command.getCreatedAt());
        view.setUpdatedAt(command.getUpdatedAt());
        AgentCommandProgressView progress = buildProgress(command);
        view.setProgress(progress);
        if (progress != null && progress.getLog() != null && !progress.getLog().isEmpty()) {
            StringBuilder joined = new StringBuilder();
            for (int i = 0; i < progress.getLog().size(); i++) {
                if (i > 0) {
                    joined.append('\n');
                }
                joined.append(progress.getLog().get(i));
            }
            view.setProgressLog(joined.toString());
        }
        if (includeEvents) {
            List<AgentCommandEvent> events = eventMapper.selectList(
                    new LambdaQueryWrapper<AgentCommandEvent>()
                            .eq(AgentCommandEvent::getCommandId, command.getCommandId())
                            .orderByDesc(AgentCommandEvent::getId)
                            .last("OFFSET 0 ROWS FETCH NEXT 20 ROWS ONLY"));
            List<AgentCommandEventView> eventViews = new ArrayList<AgentCommandEventView>();
            for (int i = events.size() - 1; i >= 0; i--) {
                eventViews.add(toEventView(events.get(i)));
            }
            view.setRecentEvents(eventViews);
            view.setFeishuPushed(agentFeishuFileService.alreadyPushed(command.getCommandId()));
            view.setFeishuPushMessage(agentFeishuFileService.latestPushMessage(command.getCommandId()));
        }
        return view;
    }

    /** 轮询用：去掉 progress 步骤中的 screenshot 字段，显著缩小响应。 */
    @SuppressWarnings("unchecked")
    private String stripStepScreenshots(String stepsJson) {
        if (isBlank(stepsJson)) {
            return stepsJson;
        }
        try {
            List<Map<String, Object>> raw = objectMapper.readValue(
                    stepsJson, new TypeReference<List<Map<String, Object>>>() {});
            for (Map<String, Object> item : raw) {
                if (item == null) {
                    continue;
                }
                item.remove("screenshot");
                item.remove("screenshotFormat");
                item.remove("screenshotAt");
                item.remove("errorScreenshot");
            }
            return objectMapper.writeValueAsString(raw);
        } catch (Exception e) {
            return stepsJson;
        }
    }

    /**
     * 从步骤（倒序优先当前/最近）或 snapshot 中取最新一张截图，供执行页实时预览。
     * 只带一张，避免把全部步骤大图塞进轮询响应。
     */
    @SuppressWarnings("unchecked")
    private void fillLatestScreenshot(AgentCommandView view, String stepsJson, String snapshotJson) {
        if (view == null) {
            return;
        }
        if (!isBlank(stepsJson)) {
            try {
                List<Map<String, Object>> raw = objectMapper.readValue(
                        stepsJson, new TypeReference<List<Map<String, Object>>>() {});
                for (int i = raw.size() - 1; i >= 0; i--) {
                    Map<String, Object> item = raw.get(i);
                    if (item == null) {
                        continue;
                    }
                    String shot = stringVal(item.get("screenshot"));
                    if (isBlank(shot)) {
                        shot = stringVal(item.get("errorScreenshot"));
                    }
                    if (isBlank(shot)) {
                        continue;
                    }
                    view.setLatestScreenshot(shot);
                    String fmt = stringVal(item.get("screenshotFormat"));
                    if (isBlank(fmt)) {
                        fmt = stringVal(item.get("errorScreenshotFormat"));
                    }
                    view.setLatestScreenshotFormat(isBlank(fmt) ? "png" : fmt);
                    Object at = item.get("screenshotAt");
                    if (at == null) {
                        at = item.get("errorScreenshotAt");
                    }
                    Integer atInt = intVal(at);
                    if (atInt != null) {
                        view.setLatestScreenshotAt(atInt.longValue());
                    } else if (at instanceof Number) {
                        view.setLatestScreenshotAt(((Number) at).longValue());
                    }
                    return;
                }
            } catch (Exception ignored) {
                // 步骤截图解析失败时继续尝试 snapshot
            }
        }
        if (isBlank(snapshotJson)) {
            return;
        }
        try {
            JsonNode root = objectMapper.readTree(snapshotJson);
            String shot = null;
            String fmt = "png";
            Long at = null;
            if (root.hasNonNull("latestScreenshot")) {
                shot = root.get("latestScreenshot").asText();
                if (root.hasNonNull("latestScreenshotFormat")) {
                    fmt = root.get("latestScreenshotFormat").asText();
                }
                if (root.has("latestScreenshotAt") && root.get("latestScreenshotAt").canConvertToLong()) {
                    at = root.get("latestScreenshotAt").asLong();
                }
            } else if (root.hasNonNull("errorScreenshot")) {
                shot = root.get("errorScreenshot").asText();
                if (root.hasNonNull("errorScreenshotFormat")) {
                    fmt = root.get("errorScreenshotFormat").asText();
                }
                if (root.has("errorScreenshotAt") && root.get("errorScreenshotAt").canConvertToLong()) {
                    at = root.get("errorScreenshotAt").asLong();
                }
            }
            if (!isBlank(shot)) {
                view.setLatestScreenshot(shot);
                view.setLatestScreenshotFormat(fmt);
                view.setLatestScreenshotAt(at);
            }
        } catch (Exception ignored) {
            // 截图字段解析失败时不影响主流程
        }
    }

    private void fillErrorScreenshot(AgentCommandView view, String snapshotJson) {
        if (view == null || isBlank(snapshotJson)) {
            return;
        }
        try {
            JsonNode root = objectMapper.readTree(snapshotJson);
            if (root.hasNonNull("errorScreenshot")) {
                view.setErrorScreenshot(root.get("errorScreenshot").asText());
            }
            if (root.hasNonNull("errorScreenshotFormat")) {
                view.setErrorScreenshotFormat(root.get("errorScreenshotFormat").asText());
            }
            if (root.has("errorScreenshotAt") && root.get("errorScreenshotAt").canConvertToLong()) {
                view.setErrorScreenshotAt(root.get("errorScreenshotAt").asLong());
            }
        } catch (Exception ignored) {
            // 截图字段解析失败时不影响主流程
        }
    }

    private AgentCommandProgressView buildProgress(AgentCommand command) {
        Integer total = command.getProgressTotal();
        if (total == null || total <= 0) {
            return null;
        }
        AgentCommandProgressView progress = new AgentCommandProgressView();
        progress.setCurrent(command.getProgressCurrent() == null ? 0 : command.getProgressCurrent());
        progress.setTotal(total);
        progress.setCurrentDescription(command.getProgressCurrentDescription());
        progress.setSteps(parseSteps(command.getProgressStepsJson()));
        progress.setLog(buildProgressLog(progress));
        return progress;
    }

    private List<String> buildProgressLog(AgentCommandProgressView progress) {
        int current = progress.getCurrent() == null ? 0 : progress.getCurrent();
        int total = progress.getTotal() == null ? 0 : progress.getTotal();
        List<String> lines = new ArrayList<String>();
        for (AgentCommandStepView step : progress.getSteps()) {
            Integer index = step.getIndex();
            if (index == null || current <= 0 || index > current) {
                continue;
            }
            String status = step.getStatus() == null ? "" : step.getStatus().trim();
            String desc = step.getDescription() == null ? "" : step.getDescription().trim();
            if (desc.isEmpty()) {
                desc = step.getAction() == null ? "" : step.getAction();
            }
            StringBuilder line = new StringBuilder();
            line.append(index).append('/').append(total).append(' ').append(desc);
            if (!status.isEmpty() && !"pending".equalsIgnoreCase(status)) {
                line.append(" [").append(status).append(']');
            }
            lines.add(line.toString());
            if (step.getLogs() != null) {
                for (String log : step.getLogs()) {
                    if (log != null && !log.trim().isEmpty()) {
                        lines.add("  " + log.trim());
                    }
                }
            }
        }
        if (lines.isEmpty() && current > 0) {
            String desc = progress.getCurrentDescription() == null ? "" : progress.getCurrentDescription().trim();
            if (!desc.isEmpty()) {
                lines.add(current + "/" + total + " " + desc);
            }
        }
        return lines;
    }

    private List<AgentCommandStepView> parseSteps(String stepsJson) {
        if (isBlank(stepsJson)) {
            return Collections.emptyList();
        }
        try {
            List<Map<String, Object>> raw = objectMapper.readValue(
                    stepsJson, new TypeReference<List<Map<String, Object>>>() {});
            List<AgentCommandStepView> steps = new ArrayList<AgentCommandStepView>();
            for (Map<String, Object> item : raw) {
                AgentCommandStepView step = new AgentCommandStepView();
                step.setIndex(intVal(item.get("index")));
                step.setAction(stringVal(item.get("action")));
                step.setDescription(stringVal(item.get("description")));
                step.setStatus(stringVal(item.get("status")));
                Object logs = item.get("logs");
                if (logs instanceof List) {
                    @SuppressWarnings("unchecked")
                    List<Object> logItems = (List<Object>) logs;
                    for (Object log : logItems) {
                        if (log != null) {
                            step.getLogs().add(String.valueOf(log));
                        }
                    }
                }
                steps.add(step);
            }
            return steps;
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    private AgentCommandEventView toEventView(AgentCommandEvent event) {
        AgentCommandEventView view = new AgentCommandEventView();
        view.setId(event.getId());
        view.setCommandId(event.getCommandId());
        view.setEventTime(event.getEventTime());
        view.setEventType(event.getEventType());
        view.setPayloadJson(event.getPayloadJson());
        if (!isBlank(event.getPayloadJson())) {
            try {
                JsonNode payload = objectMapper.readTree(event.getPayloadJson());
                if (payload.hasNonNull("message")) {
                    view.setMessage(payload.get("message").asText());
                }
                if (payload.has("step") && !payload.get("step").isNull()) {
                    view.setStep(payload.get("step").asInt());
                }
                if (payload.hasNonNull("result")) {
                    view.setResult(payload.get("result").asText());
                } else if (payload.hasNonNull("action")) {
                    view.setResult(payload.get("action").asText());
                }
            } catch (Exception ignored) {
                // 保留原始 payloadJson
            }
        }
        return view;
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static String stringVal(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static Integer intVal(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
