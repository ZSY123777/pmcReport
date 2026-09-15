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
 * 推送成败与原业务解耦；失败落库并尝试私信告警赖金荣。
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
        Map<String, String> vars = base(username);
        vars.put("单号", nz(formNo));
        vars.put("状态前", nz(fromStatus));
        vars.put("状态后", nz(toStatus));
        vars.put("原因", reason == null ? "" : reason.trim());
        vars.put("链接", buildFormLink(null, formNo));
        send(FeishuPmcNotifyConfigService.EVENT_STATUS, vars);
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
        send(FeishuPmcNotifyConfigService.EVENT_CREATED, vars);
        sendCreatedMaterialImage(formNo, username, formCopy, rowsCopy);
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
        String targets = join(targetFormNos);
        Map<String, String> vars = base(username);
        vars.put("单号", nz(sourceFormNo));
        vars.put("原单号", nz(sourceFormNo));
        vars.put("新单号", targets);
        vars.put("原因", reason == null ? "" : reason.trim());
        vars.put("链接", buildFormLink(null, sourceFormNo));
        send(FeishuPmcNotifyConfigService.EVENT_SPLIT, vars);
    }

    @Async("feishuNotifyExecutor")
    public void notifyMerge(List<String> sourceFormNos, String targetFormNo, String reason, String username) {
        Map<String, String> vars = base(username);
        vars.put("单号", nz(targetFormNo));
        vars.put("来源单号", join(sourceFormNos));
        vars.put("目标单号", nz(targetFormNo));
        vars.put("原因", reason == null ? "" : reason.trim());
        vars.put("链接", buildFormLink(null, targetFormNo));
        send(FeishuPmcNotifyConfigService.EVENT_MERGE, vars);
    }

    @Async("feishuNotifyExecutor")
    public void notifyDeleted(List<String> formNos, String username) {
        Map<String, String> vars = base(username);
        String list = join(formNos);
        vars.put("单号", list);
        vars.put("单据列表", list);
        vars.put("链接", "");
        send(FeishuPmcNotifyConfigService.EVENT_DELETED, vars);
    }

    private void sendCreatedMaterialImage(String formNo, String username,
                                          Map<String, Object> formRow,
                                          List<Map<String, Object>> rows) {
        if ((rows == null || rows.isEmpty()) && (formRow == null || formRow.isEmpty())) return;
        if (!configService.shouldPushImage()) return;
        String payloadHint = "建单物料表图片 formNo=" + nz(formNo);
        try {
            byte[] png = OutThFormMaterialTableImage.renderPng(formNo, username, formRow, rows);
            if (png == null || png.length == 0) {
                pushFailService.recordAndAlert(
                        FeishuPmcNotifyConfigService.EVENT_CREATED, formNo, payloadHint, "物料表 PNG 渲染为空");
                return;
            }
            String fileName = "out-th-" + nz(formNo).replaceAll("[^A-Za-z0-9_-]", "_") + ".png";
            int expected = configService.selectedChatIds().size();
            int sent = configService.sendPngToOutthChats(png, fileName);
            if (expected > 0 && sent < expected) {
                pushFailService.recordAndAlert(
                        FeishuPmcNotifyConfigService.EVENT_CREATED, formNo, payloadHint,
                        "图片推送未全部成功 sent=" + sent + "/" + expected);
                return;
            }
            if (sent > 0) {
                log.info("外发建单表格图片已推送 formNo={} chats={}", formNo, sent);
            }
        } catch (Exception e) {
            log.warn("外发建单表格图片推送失败 formNo={}: {}", formNo, e.getMessage());
            pushFailService.recordAndAlert(
                    FeishuPmcNotifyConfigService.EVENT_CREATED, formNo, payloadHint,
                    "图片推送异常: " + e.getMessage());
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

    private void send(String eventKey, Map<String, String> vars) {
        String formNo = vars == null ? null : vars.get("单号");
        String payload = null;
        try {
            boolean group = configService.shouldPushText();
            boolean dm = configService.shouldDmEvent(eventKey);
            if (!group && !dm) return;
            payload = configService.render(eventKey, vars);
            if (!StringUtils.hasText(payload)) {
                pushFailService.recordAndAlert(eventKey, formNo, String.valueOf(vars), "模板渲染结果为空");
                return;
            }
            if (group) {
                int expected = configService.selectedChatIds().size();
                int sent = configService.sendRendered(eventKey, vars);
                if (expected > 0 && sent < expected) {
                    pushFailService.recordAndAlert(eventKey, formNo, payload,
                            "群文本推送未全部成功 sent=" + sent + "/" + expected);
                }
            }
            if (dm) {
                int expected = configService.dmRecipientCount();
                int sent = configService.sendRenderedToPersons(eventKey, vars);
                if (expected > 0 && sent < expected) {
                    pushFailService.recordAndAlert(eventKey, formNo, payload,
                            "私信未全部成功 sent=" + sent + "/" + expected);
                }
            }
        } catch (Exception e) {
            log.warn("PMC机器人单据提醒发送失败 event={}: {}", eventKey, e.getMessage());
            pushFailService.recordAndAlert(eventKey, formNo,
                    StringUtils.hasText(payload) ? payload : String.valueOf(vars),
                    "文本推送异常: " + e.getMessage());
        }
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
