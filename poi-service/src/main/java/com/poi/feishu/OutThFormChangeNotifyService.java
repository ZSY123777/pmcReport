package com.poi.feishu;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.LinkedHashMap;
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
        Map<String, String> vars = base(username);
        vars.put("单号", nz(formNo));
        vars.put("状态前", nz(fromStatus));
        vars.put("状态后", nz(toStatus));
        vars.put("原因", reason == null ? "" : reason.trim());
        vars.put("链接", buildFormLink(null, formNo));
        enqueueText(FeishuPmcNotifyConfigService.EVENT_STATUS, vars, createdBy);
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
        vars.put("链接", buildFormLink(formId, formNo));
        String creator = resolveCreatorFromFormRow(formCopy, username);
        enqueueText(FeishuPmcNotifyConfigService.EVENT_CREATED, vars, creator);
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
        notifySplit(sourceFormNo, targetFormNos, reason, username, username);
    }

    @Async("feishuNotifyExecutor")
    public void notifySplit(String sourceFormNo, List<String> targetFormNos, String reason,
                            String username, String createdBy) {
        String targets = join(targetFormNos);
        Map<String, String> vars = base(username);
        vars.put("单号", nz(sourceFormNo));
        vars.put("原单号", nz(sourceFormNo));
        vars.put("新单号", targets);
        vars.put("原因", reason == null ? "" : reason.trim());
        vars.put("链接", buildFormLink(null, sourceFormNo));
        enqueueText(FeishuPmcNotifyConfigService.EVENT_SPLIT, vars, createdBy);
    }

    @Async("feishuNotifyExecutor")
    public void notifyMerge(List<String> sourceFormNos, String targetFormNo, String reason, String username) {
        notifyMerge(sourceFormNos, targetFormNo, reason, username, username);
    }

    @Async("feishuNotifyExecutor")
    public void notifyMerge(List<String> sourceFormNos, String targetFormNo, String reason,
                            String username, String createdBy) {
        Map<String, String> vars = base(username);
        vars.put("单号", nz(targetFormNo));
        vars.put("来源单号", join(sourceFormNos));
        vars.put("目标单号", nz(targetFormNo));
        vars.put("原因", reason == null ? "" : reason.trim());
        vars.put("链接", buildFormLink(null, targetFormNo));
        enqueueText(FeishuPmcNotifyConfigService.EVENT_MERGE, vars, createdBy);
    }

    @Async("feishuNotifyExecutor")
    public void notifyDeleted(List<String> formNos, String username) {
        notifyDeleted(formNos, username, username);
    }

    @Async("feishuNotifyExecutor")
    public void notifyDeleted(List<String> formNos, String username, String createdBy) {
        Map<String, String> vars = base(username);
        String list = join(formNos);
        vars.put("单号", list);
        vars.put("单据列表", list);
        vars.put("链接", "");
        enqueueText(FeishuPmcNotifyConfigService.EVENT_DELETED, vars, createdBy);
    }

    private void enqueueCreatedMaterialImage(String formNo, Map<String, Object> formRow,
                                             List<Map<String, Object>> rows, String creatorUsername) {
        boolean hasBody = (rows != null && !rows.isEmpty())
                || (formRow != null && !formRow.isEmpty());
        if (!hasBody) return;
        boolean groupImage = configService.shouldPushImage();
        boolean dmImage = configService.shouldDmEvent(FeishuPmcNotifyConfigService.EVENT_CREATED);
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
                    FeishuPmcNotifyConfigService.EVENT_CREATED,
                    formNo,
                    FeishuPushOutboxService.CHANNEL_DM_IMAGE,
                    FeishuPushOutboxService.MSG_IMAGE,
                    hint,
                    creatorUsername);
        }
    }

    private void enqueueText(String eventKey, Map<String, String> vars, String creatorUsername) {
        String formNo = vars == null ? null : vars.get("单号");
        String creator = StringUtils.hasText(creatorUsername) ? creatorUsername.trim() : null;
        try {
            boolean group = configService.shouldPushText();
            boolean dm = configService.shouldDmEvent(eventKey);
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
        return vars;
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
