package com.poi.feishu;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.poi.entity.AgentCommand;
import com.poi.entity.AgentCommandEvent;
import com.poi.mapper.AgentCommandEventMapper;
import com.poi.mapper.AgentCommandMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Agent 导出成功后推飞书：直接调用清单公共层
 * FeishuWebhookClient.sendText + FeishuOpenApiClient.uploadFile / listChatIds / sendFileToChat
 */
@Slf4j
@Service
public class AgentFeishuFileService {

    public static final String EVENT_OK = "feishu_push";
    public static final String EVENT_FAIL = "feishu_push_failed";
    public static final String EVENT_SKIP = "feishu_push_skipped";

    private static final long MAX_BYTES = 28L * 1024 * 1024;

    @Autowired
    private FeishuOpenApiClient feishuOpenApiClient;

    @Autowired
    private FeishuWebhookClient feishuWebhookClient;

    @Autowired
    private AgentCommandEventMapper eventMapper;

    @Autowired
    private AgentCommandMapper commandMapper;

    @Autowired
    private FeishuProperties feishuProperties;

    @Autowired
    private FeishuPmcNotifyConfigService botNotifyConfigService;

    private boolean agentPushEnabled() {
        boolean ymlOn = feishuProperties != null
                && feishuProperties.getAgentPush() != null
                && feishuProperties.getAgentPush().isEnabled();
        if (!ymlOn) {
            return false;
        }
        try {
            return botNotifyConfigService == null || botNotifyConfigService.isAppPushEnabled();
        } catch (Exception e) {
            return true;
        }
    }

    /**
     * 指令 SUCCESS 且有本地文件时推一次；已推过则跳过。
     */
    public synchronized String pushIfNeeded(AgentCommand command) {
        return pushIfNeeded(command, false);
    }

    public synchronized String pushIfNeeded(AgentCommand command, boolean force) {
        if (!agentPushEnabled()) {
            log.info("飞书 Agent 推送已暂停（feishu.agent-push.enabled=false），跳过 commandId={}",
                    command == null ? null : command.getCommandId());
            return "disabled";
        }
        if (command == null || !"SUCCESS".equalsIgnoreCase(command.getStatus())) {
            return null;
        }
        String path = firstPath(command.getStagedPath(), command.getFilePath());
        if (!StringUtils.hasText(path)) {
            // 无文件时不落 skip 事件，避免后续有文件仍被挡住
            return "no_file";
        }
        Path file = Paths.get(path.trim());
        String filename = file.getFileName() == null ? path : file.getFileName().toString();
        if (!Files.isRegularFile(file)) {
            if (!force && alreadySkippedMissing(command.getCommandId(), path)) {
                return "missing_file";
            }
            log.warn("Agent 导出文件不存在，跳过本次飞书推送 commandId={} path={}", command.getCommandId(), path);
            insertEvent(command.getCommandId(), EVENT_SKIP,
                    "{\"message\":\"找不到导出文件\",\"file\":\"" + jsonEscape(filename)
                            + "\",\"path\":\"" + jsonEscape(path.trim()) + "\"}");
            return "missing_file";
        }
        // 同一 commandId 可重复下发：已推过且文件未更新才跳过；文件更新/换名则再推
        if (!force && shouldSkipPush(command.getCommandId(), file, path, filename)) {
            return "already";
        }
        FeishuPmcNotifyConfigService.BotRuntime exportBot = null;
        try {
            exportBot = botNotifyConfigService == null ? null
                    : botNotifyConfigService.resolveAgentExportBot();
        } catch (Exception ignored) {
            // 表未建时回退 yml
        }
        String appId;
        String appSecret;
        if (exportBot != null) {
            appId = exportBot.getAppId();
            appSecret = exportBot.getAppSecret();
        } else {
            // 回退：yml 里的 PMC，再不行用 app
            FeishuProperties.Pmc pmc = feishuProperties.getPmc();
            if (pmc != null && StringUtils.hasText(pmc.getId()) && StringUtils.hasText(pmc.getSecret())) {
                appId = pmc.getId();
                appSecret = pmc.getSecret();
            } else {
                FeishuProperties.App app = feishuProperties.getApp();
                appId = app == null ? null : app.getId();
                appSecret = app == null ? null : app.getSecret();
            }
        }
        if (!StringUtils.hasText(appId) || !StringUtils.hasText(appSecret)) {
            log.warn("飞书导出机器人未配置 App ID/Secret，暂不推送 commandId={}", command.getCommandId());
            return "not_configured";
        }
        try {
            byte[] bytes = Files.readAllBytes(file);
            if (bytes.length == 0) {
                throw new IllegalStateException("导出文件为空: " + path);
            }
            if (bytes.length > MAX_BYTES) {
                throw new IllegalStateException("导出文件超过 28MB，飞书无法发送");
            }
            String caption = buildCaption(command, filename, bytes.length);
            feishuWebhookClient.sendText(caption);
            String fileKey = feishuOpenApiClient.uploadFile(appId, appSecret, bytes, filename);
            if (!StringUtils.hasText(fileKey)) {
                throw new IllegalStateException("飞书 uploadFile 失败，请确认 App ID/Secret 与 im:file 权限");
            }
            List<String> chatIds = resolvePushChatIds(command, exportBot);
            if (chatIds == null || chatIds.isEmpty()) {
                chatIds = feishuOpenApiClient.listChatIds();
            }
            if (chatIds.isEmpty()) {
                throw new IllegalStateException("listChatIds 为空。请把应用拉进目标群，或在机器人配置页「Agent推送」添加推送群");
            }
            int sent = 0;
            for (String chatId : chatIds) {
                if (feishuOpenApiClient.sendFileToChat(appId, appSecret, chatId, fileKey)) {
                    sent++;
                }
            }
            if (sent < 1) {
                throw new IllegalStateException("sendFileToChat 失败");
            }
            insertEvent(command.getCommandId(), EVENT_OK,
                    "{\"message\":\"已推送飞书\",\"file\":\"" + jsonEscape(filename)
                            + "\",\"path\":\"" + jsonEscape(path.trim())
                            + "\",\"chats\":" + sent + "}");
            log.info("Agent 导出已推送飞书 commandId={} file={} chats={}", command.getCommandId(), filename, sent);
            return "sent";
        } catch (Exception e) {
            log.error("Agent 导出推送飞书失败 commandId={}", command.getCommandId(), e);
            insertEvent(command.getCommandId(), EVENT_FAIL,
                    "{\"message\":\"" + jsonEscape(e.getMessage())
                            + "\",\"file\":\"" + jsonEscape(filename)
                            + "\",\"path\":\"" + jsonEscape(path.trim()) + "\"}");
            return "failed";
        }
    }

    /** poi-service 定时扫描：SUCCESS 且有本地文件、尚未推送的指令。 */
    public void pushPendingSuccessCommands() {
        if (!agentPushEnabled()) {
            return;
        }
        if (!feishuOpenApiClient.isConfigured()) {
            return;
        }
        // 只扫最近 24 小时更新过的 SUCCESS，历史脏路径不会反复进定时任务
        List<AgentCommand> rows = commandMapper.selectList(
                new LambdaQueryWrapper<AgentCommand>()
                        .eq(AgentCommand::getStatus, "SUCCESS")
                        .ge(AgentCommand::getUpdatedAt, LocalDateTime.now().minusDays(1))
                        .and(w -> w.isNotNull(AgentCommand::getStagedPath).or().isNotNull(AgentCommand::getFilePath))
                        .orderByDesc(AgentCommand::getUpdatedAt)
                        .last("OFFSET 0 ROWS FETCH NEXT 20 ROWS ONLY"));
        if (rows == null || rows.isEmpty()) {
            return;
        }
        for (AgentCommand row : rows) {
            pushIfNeeded(row, false);
        }
    }

    public String latestPushMessage(String commandId) {
        if (!StringUtils.hasText(commandId)) {
            return null;
        }
        List<AgentCommandEvent> events = eventMapper.selectList(
                new LambdaQueryWrapper<AgentCommandEvent>()
                        .eq(AgentCommandEvent::getCommandId, commandId)
                        .in(AgentCommandEvent::getEventType, EVENT_OK, EVENT_FAIL, EVENT_SKIP)
                        .orderByDesc(AgentCommandEvent::getId)
                        .last("OFFSET 0 ROWS FETCH NEXT 1 ROWS ONLY"));
        if (events == null || events.isEmpty()) {
            return null;
        }
        return events.get(0).getPayloadJson();
    }

    public boolean alreadyPushed(String commandId) {
        return hasEvent(commandId, EVENT_OK);
    }

    /**
     * 已成功推过，且本地文件未比上次推送更新（同 commandId 重复执行时，文件更新要再推）。
     */
    private boolean shouldSkipPush(String commandId, Path file, String path, String filename) {
        AgentCommandEvent lastOk = latestOkEvent(commandId);
        if (lastOk == null) {
            return false;
        }
        try {
            if (Files.isRegularFile(file) && lastOk.getEventTime() != null) {
                long fileEpochMs = Files.getLastModifiedTime(file).toMillis();
                long pushEpochMs = lastOk.getEventTime()
                        .atZone(java.time.ZoneId.systemDefault())
                        .toInstant()
                        .toEpochMilli();
                // 文件比上次推送新 → 再推（固定 commandId 重复导出同名文件场景）
                if (fileEpochMs > pushEpochMs + 1000L) {
                    return false;
                }
            }
        } catch (Exception ignored) {
            // 读 mtime 失败时退回按 payload 判断
        }
        return alreadyPushedFile(commandId, path, filename);
    }

    /** 当前 staged/file 是否已成功推过（按 path 或 filename 对齐）。 */
    public boolean alreadyPushedFile(String commandId, String path, String filename) {
        if (!StringUtils.hasText(commandId)) {
            return false;
        }
        List<AgentCommandEvent> events = eventMapper.selectList(
                new LambdaQueryWrapper<AgentCommandEvent>()
                        .eq(AgentCommandEvent::getCommandId, commandId)
                        .eq(AgentCommandEvent::getEventType, EVENT_OK)
                        .orderByDesc(AgentCommandEvent::getId)
                        .last("OFFSET 0 ROWS FETCH NEXT 20 ROWS ONLY"));
        if (events == null || events.isEmpty()) {
            return false;
        }
        String pathNorm = path == null ? "" : path.trim().replace('/', '\\').toLowerCase();
        String fileNorm = filename == null ? "" : filename.trim().toLowerCase();
        for (AgentCommandEvent event : events) {
            String payload = event.getPayloadJson() == null ? "" : event.getPayloadJson();
            String lower = payload.toLowerCase();
            if (StringUtils.hasText(pathNorm) && lower.contains(pathNorm)) {
                return true;
            }
            if (StringUtils.hasText(fileNorm) && lower.contains(fileNorm)) {
                return true;
            }
        }
        return false;
    }

    private AgentCommandEvent latestOkEvent(String commandId) {
        if (!StringUtils.hasText(commandId)) {
            return null;
        }
        List<AgentCommandEvent> events = eventMapper.selectList(
                new LambdaQueryWrapper<AgentCommandEvent>()
                        .eq(AgentCommandEvent::getCommandId, commandId)
                        .eq(AgentCommandEvent::getEventType, EVENT_OK)
                        .orderByDesc(AgentCommandEvent::getId)
                        .last("OFFSET 0 ROWS FETCH NEXT 1 ROWS ONLY"));
        if (events == null || events.isEmpty()) {
            return null;
        }
        return events.get(0);
    }

    /** 该路径已记过 skip/fail（文件不存在），后续定时任务静默跳过。 */
    private boolean alreadySkippedMissing(String commandId, String path) {
        if (!StringUtils.hasText(commandId) || !StringUtils.hasText(path)) {
            return false;
        }
        String pathNorm = normalizePath(path);
        List<AgentCommandEvent> events = eventMapper.selectList(
                new LambdaQueryWrapper<AgentCommandEvent>()
                        .eq(AgentCommandEvent::getCommandId, commandId)
                        .in(AgentCommandEvent::getEventType, EVENT_SKIP, EVENT_FAIL)
                        .orderByDesc(AgentCommandEvent::getId)
                        .last("OFFSET 0 ROWS FETCH NEXT 30 ROWS ONLY"));
        if (events == null || events.isEmpty()) {
            return false;
        }
        for (AgentCommandEvent event : events) {
            String payload = event.getPayloadJson() == null ? "" : event.getPayloadJson();
            String payloadNorm = normalizePath(payload);
            if (payloadNorm.contains(pathNorm) && (payload.contains("找不到导出文件") || EVENT_SKIP.equals(event.getEventType()))) {
                return true;
            }
        }
        return false;
    }

    private static String normalizePath(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw.trim().toLowerCase().replace('/', '\\');
        while (s.contains("\\\\")) {
            s = s.replace("\\\\", "\\");
        }
        return s;
    }

    private boolean hasEvent(String commandId, String type) {
        Long count = eventMapper.selectCount(
                new LambdaQueryWrapper<AgentCommandEvent>()
                        .eq(AgentCommandEvent::getCommandId, commandId)
                        .eq(AgentCommandEvent::getEventType, type));
        return count != null && count > 0;
    }

    private void insertEvent(String commandId, String type, String payload) {
        AgentCommandEvent event = new AgentCommandEvent();
        event.setCommandId(commandId);
        event.setEventTime(LocalDateTime.now());
        event.setEventType(type);
        event.setPayloadJson(payload == null ? "{}" : payload);
        eventMapper.insert(event);
    }

    private static String buildCaption(AgentCommand command, String filename, int bytesLen) {
        String biz = command.getBusinessType() == null ? "" : command.getBusinessType().trim();
        String title;
        if ("out_th_export".equalsIgnoreCase(biz)) {
            title = "【Agent 外发泰国导出】";
        } else if ("portal_icord".equalsIgnoreCase(biz)) {
            title = "【Agent 工单导出】";
        } else if ("wms_material_stock".equalsIgnoreCase(biz)) {
            title = "【Agent WMS材料库存导出(旧)】";
        } else if ("wms_flux_material_stock".equalsIgnoreCase(biz)) {
            title = "【Agent WMS材料库存导出(新)】";
        } else {
            title = "【Agent 导出】" + (biz.isEmpty() ? "" : biz + " ");
        }
        return title + command.getCommandId()
                + "\n文件：" + filename
                + "\n大小：" + (bytesLen / 1024) + " KB";
    }

    /**
     * 推送群优先级：指令 params.chatIds/chatId → 业务默认群 → Agent推送勾选群 → 应用可见群。
     */
    @SuppressWarnings("unchecked")
    private List<String> resolvePushChatIds(AgentCommand command,
                                            FeishuPmcNotifyConfigService.BotRuntime exportBot) {
        List<String> fromParams = new java.util.ArrayList<String>();
        String paramsJson = command == null ? null : command.getParamsJson();
        if (StringUtils.hasText(paramsJson)) {
            try {
                com.fasterxml.jackson.databind.ObjectMapper mapper =
                        new com.fasterxml.jackson.databind.ObjectMapper();
                java.util.Map<String, Object> map = mapper.readValue(paramsJson, java.util.Map.class);
                Object chatIds = map.get("chatIds");
                if (chatIds instanceof List) {
                    for (Object item : (List<?>) chatIds) {
                        if (item != null && StringUtils.hasText(String.valueOf(item))) {
                            fromParams.add(String.valueOf(item).trim());
                        }
                    }
                }
                Object chatId = map.get("chatId");
                if (chatId != null && StringUtils.hasText(String.valueOf(chatId))) {
                    String one = String.valueOf(chatId).trim();
                    if (!fromParams.contains(one)) {
                        fromParams.add(one);
                    }
                }
            } catch (Exception e) {
                log.warn("解析 Agent paramsJson 推送群失败 commandId={}", command.getCommandId(), e);
            }
        }
        if (!fromParams.isEmpty()) {
            return fromParams;
        }
        String biz = command == null || command.getBusinessType() == null
                ? "" : command.getBusinessType().trim();
        if ("wms_material_stock".equalsIgnoreCase(biz)
                || "wms_flux_material_stock".equalsIgnoreCase(biz)) {
            // 业务约定：PMC 导出机器人默认推此群
            return java.util.Collections.singletonList("oc_359ce8d4f71deb6b4c41f7368c3cc3f3");
        }
        if (exportBot != null && exportBot.getSelectedChatIds() != null
                && !exportBot.getSelectedChatIds().isEmpty()) {
            return exportBot.getSelectedChatIds();
        }
        if (botNotifyConfigService != null) {
            List<String> selected = botNotifyConfigService.selectedAppChatIds();
            if (selected != null && !selected.isEmpty()) {
                return selected;
            }
        }
        return java.util.Collections.emptyList();
    }

    private static String firstPath(String staged, String file) {
        if (StringUtils.hasText(staged)) {
            return staged.trim();
        }
        if (StringUtils.hasText(file)) {
            return file.trim();
        }
        return null;
    }

    private static String jsonEscape(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
