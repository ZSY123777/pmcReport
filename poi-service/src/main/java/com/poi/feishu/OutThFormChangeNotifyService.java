package com.poi.feishu;

import com.alibaba.fastjson.JSONObject;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 外发泰国单据变更 → 只负责组装消息并写入飞书 Outbox。
 * 发送成功/失败与本服务及业务事务无关；投递由 Outbox 异步消费 + 定时扫描完成。
 */
@Slf4j
@Service
public class OutThFormChangeNotifyService {

    private static final ZoneId ZONE_BEIJING = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Autowired
    private FeishuPmcNotifyConfigService configService;

    @Autowired
    private FeishuProperties feishuProperties;

    @Autowired
    private FeishuPushOutboxService outboxService;

    @Async("feishuNotifyExecutor")
    public void notifyStatusChange(String formNo, String fromStatus, String toStatus,
                                   String reason, String username) {
        notifyStatusChange(formNo, fromStatus, toStatus, reason, username, username);
    }

    @Async("feishuNotifyExecutor")
    public void notifyStatusChange(String formNo, String fromStatus, String toStatus,
                                   String reason, String username, String createdBy) {
        String link = buildFormLink(null, formNo);
        Map<String, String> vars = base(username);
        vars.put("单号", nz(formNo));
        vars.put("状态前", nz(fromStatus));
        vars.put("状态后", nz(toStatus));
        vars.put("原因", reason == null ? "" : reason.trim());
        vars.put("链接", link);
        enqueueText(FeishuPmcNotifyConfigService.EVENT_STATUS, vars, createdBy, false);

        List<String[]> fields = new ArrayList<>();
        fields.add(new String[]{"单据", nz(formNo), "blue"});
        fields.add(new String[]{"状态", nz(fromStatus) + " → " + nz(toStatus), "orange"});
        fields.add(new String[]{"操作人", nz(username), null});
        if (StringUtils.hasText(reason)) {
            fields.add(new String[]{"原因", reason.trim(), "red"});
        }
        String card = buildCreatorCard("外发泰国 · 状态变更", fields, null, null, null, listModels(formNo), link);
        enqueueCreatorCard(FeishuPmcNotifyConfigService.EVENT_STATUS, formNo, card, createdBy);
    }

    /**
     * 扩展录入内容单独私信单据创建人。
     */
    @Async("feishuNotifyExecutor")
    public void notifyExtendedEntry(String formNo, List<String> lines, String statusNote,
                                    String username, String createdBy) {
        String link = buildFormLink(null, formNo);
        String body = joinLines(lines);
        List<String[]> fields = new ArrayList<>();
        fields.add(new String[]{"单据", nz(formNo), "blue"});
        fields.add(new String[]{"操作人", nz(username), null});
        if (StringUtils.hasText(statusNote)) {
            fields.add(new String[]{"状态", statusNote.trim(), "orange"});
        }
        String card = buildCreatorCard("外发泰国 · 扩展录入", fields,
                "内容", "—".equals(body) ? "（空）" : body, "red", listModels(formNo), link);
        enqueueCreatorCard("extended", formNo, card, createdBy);
    }

    /**
     * 物料管理员备注单独私信单据创建人。
     */
    @Async("feishuNotifyExecutor")
    public void notifyAdminRemark(String formNo, String formRemark, List<String> lineBits,
                                  String username, String createdBy) {
        String link = buildFormLink(null, formNo);
        List<String[]> fields = new ArrayList<>();
        fields.add(new String[]{"单据", nz(formNo), "blue"});
        fields.add(new String[]{"操作人", nz(username), null});
        String remark = StringUtils.hasText(formRemark) ? formRemark.trim() : "（空）";
        String card = buildCreatorCard("外发泰国 · 物料管理员备注", fields,
                "备注", remark, "red", listModels(formNo), link);
        enqueueCreatorCard("admin_remark", formNo, card, createdBy);
    }

    /**
     * 新建单据：文本 + 建单物料表图片入队。
     */
    @Async("feishuNotifyExecutor")
    public void notifyCreated(String formNo, Long formId, int lineCount, String username,
                              List<Map<String, Object>> materialRows, Map<String, Object> formRow) {
        Map<String, Object> formCopy = formRow == null ? null : new LinkedHashMap<>(formRow);
        Map<String, String> vars = base(username);
        vars.put("单号", nz(formNo));
        vars.put("行数", String.valueOf(Math.max(lineCount, 0)));
        String creator = resolveCreatorFromFormRow(formCopy, username);
        String link = buildFormLink(formId, formNo);
        vars.put("链接", link);
        enqueueText(FeishuPmcNotifyConfigService.EVENT_CREATED, vars, creator, false);

        List<String[]> fields = new ArrayList<>();
        fields.add(new String[]{"单据", nz(formNo), "blue"});
        fields.add(new String[]{"操作人", nz(username), null});
        fields.add(new String[]{"行数", String.valueOf(Math.max(lineCount, 0)), null});
        List<String> models = materialRows == null || materialRows.isEmpty()
                ? listModels(formNo) : modelsOf(materialRows);
        enqueueDmCard(FeishuPmcNotifyConfigService.EVENT_CREATED, formNo,
                buildCreatorCard("外发泰国 · 新建单据", fields, null, null, null, models, link), creator);
        enqueueCreatedMaterialImage(formNo, formCopy, materialRows, creator);
    }

    @Async("feishuNotifyExecutor")
    public void notifyCreated(String formNo, Long formId, int lineCount, String username,
                              List<Map<String, Object>> materialRows) {
        notifyCreated(formNo, formId, lineCount, username, materialRows, null);
    }

    @Async("feishuNotifyExecutor")
    public void notifyCreated(String formNo, int lineCount, String username) {
        notifyCreated(formNo, null, lineCount, username, null, null);
    }

    @Async("feishuNotifyExecutor")
    public void notifySplit(String sourceFormNo, List<String> targetFormNos, String reason, String username) {
        notifySplit(sourceFormNo, targetFormNos, reason, username, username, null);
    }

    @Async("feishuNotifyExecutor")
    public void notifySplit(String sourceFormNo, List<String> targetFormNos, String reason,
                            String username, String createdBy) {
        notifySplit(sourceFormNo, targetFormNos, reason, username, createdBy, null);
    }

    @Async("feishuNotifyExecutor")
    public void notifySplit(String sourceFormNo, List<String> targetFormNos, String reason,
                            String username, String createdBy, List<String> models) {
        String targets = join(targetFormNos);
        String link = buildFormLink(null, sourceFormNo);
        Map<String, String> vars = base(username);
        vars.put("单号", nz(sourceFormNo));
        vars.put("原单号", nz(sourceFormNo));
        vars.put("新单号", targets);
        vars.put("原因", reason == null ? "" : reason.trim());
        vars.put("链接", link);
        enqueueText(FeishuPmcNotifyConfigService.EVENT_SPLIT, vars, createdBy, false);

        List<String[]> fields = new ArrayList<>();
        fields.add(new String[]{"单据", nz(sourceFormNo), "blue"});
        fields.add(new String[]{"操作人", nz(username), null});
        fields.add(new String[]{"新单号", targets, null});
        if (StringUtils.hasText(reason)) {
            fields.add(new String[]{"原因", reason.trim(), "red"});
        }
        List<String> resolved = models == null || models.isEmpty() ? listModels(sourceFormNo) : models;
        enqueueDmCard(FeishuPmcNotifyConfigService.EVENT_SPLIT, sourceFormNo,
                buildCreatorCard("外发泰国 · 拆单", fields, null, null, null, resolved, link), createdBy);
    }

    @Async("feishuNotifyExecutor")
    public void notifyMerge(List<String> sourceFormNos, String targetFormNo, String reason, String username) {
        notifyMerge(sourceFormNos, targetFormNo, reason, username, username, null);
    }

    @Async("feishuNotifyExecutor")
    public void notifyMerge(List<String> sourceFormNos, String targetFormNo, String reason,
                            String username, String createdBy) {
        notifyMerge(sourceFormNos, targetFormNo, reason, username, createdBy, null);
    }

    @Async("feishuNotifyExecutor")
    public void notifyMerge(List<String> sourceFormNos, String targetFormNo, String reason,
                            String username, String createdBy, List<String> models) {
        String link = buildFormLink(null, targetFormNo);
        Map<String, String> vars = base(username);
        vars.put("单号", nz(targetFormNo));
        vars.put("来源单号", join(sourceFormNos));
        vars.put("目标单号", nz(targetFormNo));
        vars.put("原因", reason == null ? "" : reason.trim());
        vars.put("链接", link);
        enqueueText(FeishuPmcNotifyConfigService.EVENT_MERGE, vars, createdBy, false);

        List<String[]> fields = new ArrayList<>();
        fields.add(new String[]{"单据", nz(targetFormNo), "blue"});
        fields.add(new String[]{"操作人", nz(username), null});
        fields.add(new String[]{"来源单号", join(sourceFormNos), null});
        if (StringUtils.hasText(reason)) {
            fields.add(new String[]{"原因", reason.trim(), "red"});
        }
        List<String> resolved = models == null || models.isEmpty() ? listModels(targetFormNo) : models;
        enqueueDmCard(FeishuPmcNotifyConfigService.EVENT_MERGE, targetFormNo,
                buildCreatorCard("外发泰国 · 合单", fields, null, null, null, resolved, link), createdBy);
    }

    @Async("feishuNotifyExecutor")
    public void notifyDeleted(List<String> formNos, String username) {
        notifyDeleted(formNos, username, username, null);
    }

    @Async("feishuNotifyExecutor")
    public void notifyDeleted(List<String> formNos, String username, String createdBy) {
        notifyDeleted(formNos, username, createdBy, null);
    }

    @Async("feishuNotifyExecutor")
    public void notifyDeleted(List<String> formNos, String username, String createdBy, List<String> models) {
        Map<String, String> vars = base(username);
        String list = join(formNos);
        vars.put("单号", list);
        vars.put("单据列表", list);
        vars.put("链接", "");
        enqueueText(FeishuPmcNotifyConfigService.EVENT_DELETED, vars, createdBy, false);

        List<String[]> fields = new ArrayList<>();
        fields.add(new String[]{"单据列表", list, "blue"});
        fields.add(new String[]{"操作人", nz(username), null});
        String cardNo = formNos != null && formNos.size() == 1 ? formNos.get(0) : list;
        List<String> resolved = models == null ? List.of() : models;
        enqueueDmCard(FeishuPmcNotifyConfigService.EVENT_DELETED, cardNo,
                buildCreatorCard("外发泰国 · 删除单据", fields, null, null, null, resolved, ""), createdBy);
    }

    private void enqueueCreatedMaterialImage(String formNo, Map<String, Object> formRow,
                                             List<Map<String, Object>> rows, String creatorUsername) {
        boolean hasBody = (rows != null && !rows.isEmpty())
                || (formRow != null && !formRow.isEmpty());
        if (!hasBody) return;
        boolean groupImage = configService.shouldPushImage();
        boolean dmImage = configService.isDmEventOn(FeishuPmcNotifyConfigService.EVENT_CREATED_IMAGE)
                || configService.isDmAdminEventOn(FeishuPmcNotifyConfigService.EVENT_CREATED_IMAGE);
        if (!groupImage && !dmImage) return;
        String hint = FeishuPushOutboxService.imagePayloadHint(formNo);
        if (groupImage) {
            outboxService.enqueue(
                    FeishuPmcNotifyConfigService.EVENT_CREATED,
                    formNo,
                    FeishuPushOutboxService.CHANNEL_IMAGE,
                    FeishuPushOutboxService.MSG_IMAGE,
                    hint,
                    creatorUsername);
        }
        if (dmImage) {
            outboxService.enqueue(
                    FeishuPmcNotifyConfigService.EVENT_CREATED_IMAGE,
                    formNo,
                    FeishuPushOutboxService.CHANNEL_DM_IMAGE,
                    FeishuPushOutboxService.MSG_IMAGE,
                    hint,
                    creatorUsername);
        }
    }

    /** 同步判断这类私信能否发给创建人；空串表示可以。 */
    public String creatorDmBlockReason(String creatorUsername, String eventKey) {
        return configService.creatorDmBlockReason(creatorUsername, eventKey);
    }

    private void enqueueCreatorCard(String eventKey, String formNo, String cardJson, String creatorUsername) {
        enqueueDmCardRouted(eventKey, formNo, cardJson, creatorUsername, true);
    }

    /** 私信卡片（互动卡片）按「创建人」「物料管理员」两组独立开关路由。 */
    private void enqueueDmCard(String eventKey, String formNo, String cardJson, String creatorUsername) {
        enqueueDmCardRouted(eventKey, formNo, cardJson, creatorUsername, false);
    }

    /**
     * 统一路由：创建人 / 物料管理员两组开关分别判断。
     * - 两者都开 → 「创建人+物料管理员」dm 通道（按 open_id 去重）；
     * - 只开创建人 → dm_creator；只开物料管理员 → dm_admin；
     * - 都关 → 记一条未推送。
     *
     * @param fresh true 表示每次都入队（状态变更等可重复事件）；
     *              false 按 单号+事项+通道 去重（新建/拆合/删除等一次性事件）。
     */
    private void enqueueDmCardRouted(String eventKey, String formNo, String cardJson,
                                     String creatorUsername, boolean fresh) {
        if (!StringUtils.hasText(cardJson)) return;
        try {
            boolean toCreator = configService.isDmEventOn(eventKey);
            boolean toAdmin = configService.isDmAdminEventOn(eventKey);
            if (!toCreator && !toAdmin) {
                recordSkipped(eventKey, formNo, FeishuPushOutboxService.CHANNEL_DM,
                        FeishuPushOutboxService.MSG_CARD, cardJson, creatorUsername, "该类私信已关闭");
                return;
            }
            if (toCreator && toAdmin) {
                enqueueCard(eventKey, formNo, FeishuPushOutboxService.CHANNEL_DM, cardJson, creatorUsername, fresh);
                return;
            }
            if (toCreator) {
                String block = configService.creatorDmBlockReason(creatorUsername, eventKey);
                if (StringUtils.hasText(block)) {
                    log.warn("飞书创建人卡片私信跳过 event={} formNo={} reason={}", eventKey, formNo, block);
                    recordSkipped(eventKey, formNo, FeishuPushOutboxService.CHANNEL_DM_CREATOR,
                            FeishuPushOutboxService.MSG_CARD, cardJson, creatorUsername, block);
                    return;
                }
                enqueueCard(eventKey, formNo, FeishuPushOutboxService.CHANNEL_DM_CREATOR, cardJson, creatorUsername, fresh);
                return;
            }
            String block = configService.adminDmBlockReason(eventKey);
            if (StringUtils.hasText(block)) {
                log.warn("飞书物料管理员卡片私信跳过 event={} formNo={} reason={}", eventKey, formNo, block);
                recordSkipped(eventKey, formNo, FeishuPushOutboxService.CHANNEL_DM_ADMIN,
                        FeishuPushOutboxService.MSG_CARD, cardJson, creatorUsername, block);
                return;
            }
            enqueueCard(eventKey, formNo, FeishuPushOutboxService.CHANNEL_DM_ADMIN, cardJson, creatorUsername, fresh);
        } catch (Exception e) {
            log.warn("飞书单据卡片私信入队失败 event={} formNo={}: {}", eventKey, formNo, e.getMessage());
        }
    }

    private void enqueueCard(String eventKey, String formNo, String channel, String cardJson,
                             String creatorUsername, boolean fresh) {
        if (fresh) {
            outboxService.enqueueFresh(eventKey, formNo, channel,
                    FeishuPushOutboxService.MSG_CARD, cardJson, creatorUsername);
        } else {
            outboxService.enqueue(eventKey, formNo, channel,
                    FeishuPushOutboxService.MSG_CARD, cardJson, creatorUsername);
        }
    }

    /** 私信被跳过（开关关闭 / 创建人未绑定等）也落一条推送记录：status=failed，原因写入 last_error/result_detail。 */
    private void recordSkipped(String eventKey, String formNo, String channel, String msgType,
                               String payload, String creatorUsername, String reason) {
        try {
            outboxService.recordDirect(
                    FeishuPushOutboxService.BIZ_OUTTH_FORM,
                    eventKey, formNo, channel, msgType, payload, creatorUsername,
                    "", false, "未推送：" + (StringUtils.hasText(reason) ? reason.trim() : "未知原因"));
        } catch (Exception e) {
            log.warn("飞书私信跳过记录失败 event={} formNo={}: {}", eventKey, formNo, e.getMessage());
        }
    }

    /**
     * 创建人私信卡片（纯文本没法变色，故走 msg_type=interactive）：
     * 卡片头标题 + 重点字段按行标色（lark_md font color）+ 可选正文 + 「打开单据」按钮。
     *
     * @param fields    字段行，每项 {标签, 值, 颜色}；颜色可为 null 表示不标色
     * @param bodyLabel 正文标题（可为 null）
     * @param bodyText  正文内容（可为 null，null 则不出正文块）
     * @param bodyColor 正文颜色
     * @param link      打开单据链接（空则不放按钮）
     */
    private String buildCreatorCard(String title, List<String[]> fields,
                                    String bodyLabel, String bodyText, String bodyColor,
                                    List<String> models, String link) {
        JSONObject card = new JSONObject(true);
        JSONObject config = new JSONObject(true);
        config.put("wide_screen_mode", true);
        card.put("config", config);

        JSONObject header = new JSONObject(true);
        JSONObject headerTitle = new JSONObject(true);
        headerTitle.put("tag", "plain_text");
        headerTitle.put("content", title);
        header.put("title", headerTitle);
        header.put("template", "blue");
        card.put("header", header);

        List<Object> elements = new ArrayList<>();
        StringBuilder md = new StringBuilder();
        List<String[]> cardFields = withOperationTime(fields);
        if (cardFields != null) {
            for (String[] f : cardFields) {
                if (f == null || f.length < 2) continue;
                String value = StringUtils.hasText(f[1]) ? f[1] : "—";
                String color = f.length > 2 && StringUtils.hasText(f[2]) ? f[2].trim() : null;
                if (md.length() > 0) md.append('\n');
                md.append("**").append(f[0]).append("：**");
                if (color != null) {
                    md.append("<font color='").append(color).append("'>").append(escapeMd(value)).append("</font>");
                } else {
                    md.append(escapeMd(value));
                }
            }
            if (md.length() > 0) {
                elements.add(div(cardMd(md.toString())));
            }
        }
        if (StringUtils.hasText(bodyText)) {
            StringBuilder b = new StringBuilder();
            if (StringUtils.hasText(bodyLabel)) {
                b.append("**").append(bodyLabel).append("**\n");
            }
            String color = StringUtils.hasText(bodyColor) ? bodyColor.trim() : "red";
            b.append("<font color='").append(color).append("'>").append(escapeMd(bodyText)).append("</font>");
            elements.add(div(cardMd(b.toString())));
        }
        if (models != null && !models.isEmpty()) {
            StringBuilder b = new StringBuilder();
            b.append("**料号列表（共 ").append(models.size()).append(" 项）：**\n");
            b.append(modelsBlock(models));
            elements.add(div(cardMd(b.toString())));
        }
        if (StringUtils.hasText(link)) {
            JSONObject action = new JSONObject(true);
            action.put("tag", "action");
            JSONObject btn = new JSONObject(true);
            btn.put("tag", "button");
            JSONObject btnText = new JSONObject(true);
            btnText.put("tag", "plain_text");
            btnText.put("content", "打开单据");
            btn.put("text", btnText);
            btn.put("type", "primary");
            btn.put("url", link);
            List<Object> actions = new ArrayList<>();
            actions.add(btn);
            action.put("actions", actions);
            elements.add(action);
        }
        card.put("elements", elements);
        return card.toJSONString();
    }

    /** 料号列表：逐行 bullet，最多 40 条 / 1500 字，超出用省略号收尾。 */
    private static String modelsBlock(List<String> models) {
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (String model : models) {
            if (!StringUtils.hasText(model)) continue;
            if (n >= 40) {
                sb.append("…");
                break;
            }
            if (sb.length() > 0) sb.append('\n');
            sb.append("- ").append(escapeMd(model.trim()));
            n++;
            if (sb.length() > 1500) {
                sb.append("\n…");
                break;
            }
        }
        return sb.toString();
    }

    private static JSONObject cardMd(String content) {
        JSONObject t = new JSONObject(true);
        t.put("tag", "lark_md");
        t.put("content", content);
        return t;
    }

    private static JSONObject div(JSONObject text) {
        JSONObject d = new JSONObject(true);
        d.put("tag", "div");
        d.put("text", text);
        return d;
    }

    private static String escapeMd(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private static String joinLines(List<String> lines) {
        if (lines == null || lines.isEmpty()) return "—";
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (String line : lines) {
            if (!StringUtils.hasText(line)) continue;
            if (n >= 40) {
                sb.append("…");
                break;
            }
            if (sb.length() > 0) sb.append('\n');
            sb.append("- ").append(line.trim());
            n++;
            if (sb.length() > 1500) {
                sb.append("…");
                break;
            }
        }
        return sb.length() == 0 ? "—" : sb.toString();
    }

    private void enqueueText(String eventKey, Map<String, String> vars, String creatorUsername) {
        enqueueText(eventKey, vars, creatorUsername, true);
    }

    /**
     * @param includeDm false 时不走「创建人+物料管理员」私信，只保留群消息。
     *                  状态变更改由 {@link #enqueueCreatorCard} 单独私信创建人。
     */
    private void enqueueText(String eventKey, Map<String, String> vars, String creatorUsername, boolean includeDm) {
        String formNo = vars == null ? null : vars.get("单号");
        String creator = StringUtils.hasText(creatorUsername) ? creatorUsername.trim() : null;
        try {
            boolean group = configService.shouldPushText();
            boolean dm = includeDm && configService.shouldDmEvent(eventKey);
            if (!group && !dm) return;
            String payload = configService.render(eventKey, vars);
            if (!StringUtils.hasText(payload)) {
                log.warn("飞书模板渲染为空，跳过入队 event={} formNo={}", eventKey, formNo);
                return;
            }
            if (group) {
                outboxService.enqueue(
                        eventKey, formNo,
                        FeishuPushOutboxService.CHANNEL_GROUP_TEXT,
                        FeishuPushOutboxService.MSG_TEXT,
                        payload, creator);
            }
            if (dm) {
                outboxService.enqueue(
                        eventKey, formNo,
                        FeishuPushOutboxService.CHANNEL_DM,
                        FeishuPushOutboxService.MSG_TEXT,
                        payload, creator);
            }
        } catch (Exception e) {
            log.warn("飞书 outbox 文本入队失败 event={}: {}", eventKey, e.getMessage());
        }
    }

    private String buildFormLink(Long formId, String formNo) {
        String base = "";
        try {
            FeishuProperties.OutthForm cfg = feishuProperties.getNotify() == null
                    ? null : feishuProperties.getNotify().getOutthForm();
            if (cfg != null && StringUtils.hasText(cfg.getFormLinkBase())) {
                base = cfg.getFormLinkBase().trim();
            }
        } catch (Exception ignore) {
            /* ignore */
        }
        if (!StringUtils.hasText(base)) return "";
        StringBuilder qs = new StringBuilder();
        if (formId != null && formId > 0) {
            qs.append("formId=").append(formId);
        }
        if (StringUtils.hasText(formNo)) {
            if (qs.length() > 0) qs.append('&');
            qs.append("formNo=").append(encodeQuery(formNo.trim()));
        }
        if (qs.length() == 0) return base;
        if (base.contains("?")) {
            char last = base.charAt(base.length() - 1);
            return base + (last == '?' || last == '&' ? "" : "&") + qs;
        }
        return base + (base.endsWith("/") ? "?" : "?") + qs;
    }

    private static String encodeQuery(String v) {
        try {
            return java.net.URLEncoder.encode(v, java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) {
            return v;
        }
    }

    private static String resolveCreatorFromFormRow(Map<String, Object> formRow, String fallback) {
        if (formRow != null) {
            Object v = formRow.get("createdBy");
            if (v == null) v = formRow.get("创建人");
            if (v != null && StringUtils.hasText(String.valueOf(v))) {
                return String.valueOf(v).trim();
            }
        }
        return fallback;
    }

    private static Map<String, String> base(String username) {
        Map<String, String> vars = new LinkedHashMap<>();
        vars.put("操作人", nz(username));
        String now = beijingNow();
        vars.put("时间", now);
        vars.put("操作时间", now);
        return vars;
    }

    /** 北京时间操作时刻（yyyy-MM-dd HH:mm:ss） */
    private static String beijingNow() {
        return LocalDateTime.now(ZONE_BEIJING).format(TIME_FMT);
    }

    /** 私信卡片统一带「操作时间」；已有「操作时间/时间」字段则不重复加。 */
    private static List<String[]> withOperationTime(List<String[]> fields) {
        List<String[]> out = new ArrayList<>();
        if (fields != null) {
            for (String[] f : fields) {
                if (f != null) out.add(f);
            }
        }
        for (String[] f : out) {
            if (f.length > 0 && ("操作时间".equals(f[0]) || "时间".equals(f[0]))) {
                return out;
            }
        }
        int insertAt = out.size();
        for (int i = 0; i < out.size(); i++) {
            if (out.get(i).length > 0 && "操作人".equals(out.get(i)[0])) {
                insertAt = i + 1;
                break;
            }
        }
        out.add(insertAt, new String[]{"操作时间", beijingNow(), null});
        return out;
    }

    /** 按单号取料号列表（异常时返回空，不阻断发信）。 */
    private List<String> listModels(String formNo) {
        try {
            return configService.findMaterialModels(formNo);
        } catch (Exception e) {
            log.warn("取料号列表失败 formNo={}: {}", formNo, e.getMessage());
            return List.of();
        }
    }

    /** 从物料行 map 提取料号列表（去重、非空、保序）。 */
    private static List<String> modelsOf(List<Map<String, Object>> materialRows) {
        if (materialRows == null || materialRows.isEmpty()) return List.of();
        LinkedHashSet<String> set = new LinkedHashSet<>();
        for (Map<String, Object> row : materialRows) {
            if (row == null) continue;
            Object v = row.get("model");
            if (v == null) continue;
            String model = String.valueOf(v).trim();
            if (!model.isEmpty() && !"—".equals(model)) set.add(model);
        }
        return new ArrayList<>(set);
    }

    /** 临时联调：把 7 类私信卡片用示例数据逐一发给指定创建人，仅供肉眼核对样式。 */
    public Map<String, Object> previewDmCards(String username) {
        Map<String, Object> out = new LinkedHashMap<>();
        String no = "OT-TEST-001";
        String link = buildFormLink(null, no);
        List<String> models = List.of("287-0134", "A38-0021（东辉）", "38-0021", "QK-0907-A", "M3-5119");

        out.put("created", configService.sendCardToCreatorOnly(
                buildCreatorCard("外发泰国 · 新建单据",
                        fieldsOf(new String[]{"单据", no, "blue"},
                                new String[]{"操作人", nz(username), null},
                                new String[]{"行数", "5", null}),
                        null, null, null, models, link), username));

        out.put("status", configService.sendCardToCreatorOnly(
                buildCreatorCard("外发泰国 · 状态变更",
                        fieldsOf(new String[]{"单据", no, "blue"},
                                new String[]{"状态", "待办 → 已外发", "orange"},
                                new String[]{"操作人", nz(username), null},
                                new String[]{"原因", "物料到齐，可以外发", "red"}),
                        null, null, null, models, link), username));

        out.put("extended", configService.sendCardToCreatorOnly(
                buildCreatorCard("外发泰国 · 扩展录入",
                        fieldsOf(new String[]{"单据", no, "blue"},
                                new String[]{"操作人", nz(username), null},
                                new String[]{"状态", "已自动转为已外发", "orange"}),
                        "内容", "- 报关资料：有\n- 结案流程同步通知MC：已通知", "red", models, link), username));

        out.put("admin_remark", configService.sendCardToCreatorOnly(
                buildCreatorCard("外发泰国 · 物料管理员备注",
                        fieldsOf(new String[]{"单据", no, "blue"},
                                new String[]{"操作人", nz(username), null}),
                        "备注", "货已备齐，等下周柜子", "red", models, link), username));

        out.put("split", configService.sendCardToCreatorOnly(
                buildCreatorCard("外发泰国 · 拆单",
                        fieldsOf(new String[]{"单据", no, "blue"},
                                new String[]{"操作人", nz(username), null},
                                new String[]{"新单号", "OT-TEST-001-S1、OT-TEST-001-S2", null},
                                new String[]{"原因", "按仓位拆两柜", "red"}),
                        null, null, null, models, link), username));

        out.put("merge", configService.sendCardToCreatorOnly(
                buildCreatorCard("外发泰国 · 合单",
                        fieldsOf(new String[]{"单据", "OT-TEST-010", "blue"},
                                new String[]{"操作人", nz(username), null},
                                new String[]{"来源单号", "OT-TEST-001、OT-TEST-002", null},
                                new String[]{"原因", "同柜合并", "red"}),
                        null, null, null, models, link), username));

        out.put("deleted", configService.sendCardToCreatorOnly(
                buildCreatorCard("外发泰国 · 删除单据",
                        fieldsOf(new String[]{"单据列表", no, "blue"},
                                new String[]{"操作人", nz(username), null}),
                        null, null, null, models, ""), username));

        return out;
    }

    private static List<String[]> fieldsOf(String[]... arrs) {
        List<String[]> list = new ArrayList<>();
        for (String[] a : arrs) list.add(a);
        return list;
    }

    private static String join(List<String> list) {
        if (list == null || list.isEmpty()) return "—";
        String s = list.stream().filter(StringUtils::hasText).collect(Collectors.joining("、"));
        return StringUtils.hasText(s) ? s : "—";
    }

    private static String nz(String v) {
        return StringUtils.hasText(v) ? v.trim() : "—";
    }
}
