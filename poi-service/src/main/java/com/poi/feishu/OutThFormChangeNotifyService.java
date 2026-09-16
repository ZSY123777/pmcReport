package com.poi.feishu;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 外发泰国单据变更 → 异步推飞书（独立线程池）。
 * 群：按机器人勾选群发；私信：单据创建人 + 物料管理员（文本 + 建单图片）。
 * 推送成败与原业务解耦；失败落库并按间隔重试，耗尽后私信告警。
 */
@Slf4j
@Service
public class OutThFormChangeNotifyService {

    @Autowired
    private FeishuPmcNotifyConfigService configService;

    @Autowired
    private FeishuProperties feishuProperties;

    @Autowired
    private FeishuPushFailService pushFailService;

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
        send(FeishuPmcNotifyConfigService.EVENT_STATUS, vars, createdBy);
    }

    /**
     * 新建单据：先发文本（含打开链接），再推送物料明细 + 表单信息表格图片。
     */
    @Async("feishuNotifyExecutor")
    public void notifyCreated(String formNo, Long formId, int lineCount, String username,
                              List<Map<String, Object>> materialRows, Map<String, Object> formRow) {
        List<Map<String, Object>> rowsCopy = copyRows(materialRows);
        Map<String, Object> formCopy = formRow == null ? null : new LinkedHashMap<>(formRow);
        Map<String, String> vars = base(username);
        vars.put("单号", nz(formNo));
        vars.put("行数", String.valueOf(Math.max(lineCount, 0)));
        vars.put("链接", buildFormLink(formId, formNo));
        String creator = resolveCreatorFromFormRow(formCopy, username);
        send(FeishuPmcNotifyConfigService.EVENT_CREATED, vars, creator);
        sendCreatedMaterialImage(formNo, username, formCopy, rowsCopy, creator);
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
        send(FeishuPmcNotifyConfigService.EVENT_SPLIT, vars, createdBy);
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
        send(FeishuPmcNotifyConfigService.EVENT_MERGE, vars, createdBy);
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
        send(FeishuPmcNotifyConfigService.EVENT_DELETED, vars, createdBy);
    }

    private void sendCreatedMaterialImage(String formNo, String username,
                                          Map<String, Object> formRow,
                                          List<Map<String, Object>> rows,
                                          String creatorUsername) {
        if ((rows == null || rows.isEmpty()) && (formRow == null || formRow.isEmpty())) return;
        boolean groupImage = configService.shouldPushImage();
        boolean dmImage = configService.shouldDmEvent(FeishuPmcNotifyConfigService.EVENT_CREATED);
        if (!groupImage && !dmImage) return;
        String payloadHint = "建单物料表图片 formNo=" + nz(formNo);
        try {
            byte[] png = OutThFormMaterialTableImage.renderPng(formNo, username, formRow, rows);
            if (png == null || png.length == 0) {
                pushFailService.recordAndAlert(
                        FeishuPmcNotifyConfigService.EVENT_CREATED, formNo, payloadHint,
                        "物料表 PNG 渲染为空", FeishuPushFailService.CHANNEL_IMAGE);
                return;
            }
            String fileName = "out-th-" + nz(formNo).replaceAll("[^A-Za-z0-9_-]", "_") + ".png";
            if (groupImage) {
                int expected = configService.selectedChatIds().size();
                int sent = configService.sendPngToOutthChats(png, fileName);
                if (expected > 0 && sent < expected) {
                    pushFailService.recordAndAlert(
                            FeishuPmcNotifyConfigService.EVENT_CREATED, formNo, payloadHint,
                            "图片群推送未全部成功 sent=" + sent + "/" + expected,
                            FeishuPushFailService.CHANNEL_IMAGE);
                } else if (sent > 0) {
                    log.info("外发建单表格图片已推群 formNo={} chats={}", formNo, sent);
                }
            }
            if (dmImage) {
                int expected = configService.dmRecipientCount(creatorUsername);
                int sent = configService.sendPngToOutthDmPersons(png, fileName, creatorUsername);
                if (expected > 0 && sent < expected) {
                    pushFailService.recordAndAlert(
                            FeishuPmcNotifyConfigService.EVENT_CREATED, formNo, payloadHint,
                            "图片私信未全部成功 sent=" + sent + "/" + expected,
                            FeishuPushFailService.CHANNEL_DM);
                } else if (sent > 0) {
                    log.info("外发建单表格图片已私信 formNo={} persons={}", formNo, sent);
                }
            }
        } catch (Exception e) {
            log.warn("外发建单表格图片推送失败 formNo={}: {}", formNo, e.getMessage());
            pushFailService.recordAndAlert(
                    FeishuPmcNotifyConfigService.EVENT_CREATED, formNo, payloadHint,
                    "图片推送异常: " + e.getMessage(), FeishuPushFailService.CHANNEL_IMAGE);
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

    private void send(String eventKey, Map<String, String> vars, String creatorUsername) {
        String formNo = vars == null ? null : vars.get("单号");
        String payload = null;
        String creator = StringUtils.hasText(creatorUsername) ? creatorUsername.trim() : null;
        try {
            boolean group = configService.shouldPushText();
            boolean dm = configService.shouldDmEvent(eventKey);
            if (!group && !dm) return;
            payload = configService.render(eventKey, vars);
            if (!StringUtils.hasText(payload)) {
                pushFailService.recordAndAlert(eventKey, formNo, String.valueOf(vars),
                        "模板渲染结果为空", FeishuPushFailService.CHANNEL_OTHER);
                return;
            }
            if (group) {
                int expected = configService.selectedChatIds().size();
                int sent = configService.sendRendered(eventKey, vars);
                if (expected > 0 && sent < expected) {
                    pushFailService.recordAndAlert(eventKey, formNo, payload,
                            "群文本推送未全部成功 sent=" + sent + "/" + expected,
                            FeishuPushFailService.CHANNEL_GROUP_TEXT);
                }
            }
            if (dm) {
                int expected = configService.dmRecipientCount(creator);
                int sent = configService.sendRenderedToPersons(eventKey, vars, creator);
                if (expected > 0 && sent < expected) {
                    pushFailService.recordAndAlert(eventKey, formNo, payload,
                            "私信未全部成功 sent=" + sent + "/" + expected,
                            FeishuPushFailService.CHANNEL_DM);
                }
            }
        } catch (Exception e) {
            log.warn("PMC机器人单据提醒发送失败 event={}: {}", eventKey, e.getMessage());
            pushFailService.recordAndAlert(eventKey, formNo,
                    StringUtils.hasText(payload) ? payload : String.valueOf(vars),
                    "文本推送异常: " + e.getMessage(), FeishuPushFailService.CHANNEL_GROUP_TEXT);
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

    private static List<Map<String, Object>> copyRows(List<Map<String, Object>> rows) {
        if (rows == null || rows.isEmpty()) return rows;
        List<Map<String, Object>> copy = new ArrayList<>(rows.size());
        for (Map<String, Object> row : rows) {
            copy.add(row == null ? null : new LinkedHashMap<>(row));
        }
        return copy;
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
