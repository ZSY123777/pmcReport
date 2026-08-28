package com.poi.feishu;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 外发泰国单据变更 → 新增「PMC机器人」按管理页模板/勾选群推送。
 * 失败只打日志，不阻断主业务。
 */
@Slf4j
@Service
public class OutThFormChangeNotifyService {

    @Autowired
    private FeishuPmcNotifyConfigService configService;

    public void notifyStatusChange(String formNo, String fromStatus, String toStatus,
                                   String reason, String username) {
        Map<String, String> vars = base(username);
        vars.put("单号", nz(formNo));
        vars.put("状态前", nz(fromStatus));
        vars.put("状态后", nz(toStatus));
        vars.put("原因", reason == null ? "" : reason.trim());
        send(FeishuPmcNotifyConfigService.EVENT_STATUS, vars);
    }

    public void notifyCreated(String formNo, int lineCount, String username) {
        Map<String, String> vars = base(username);
        vars.put("单号", nz(formNo));
        vars.put("行数", String.valueOf(Math.max(lineCount, 0)));
        send(FeishuPmcNotifyConfigService.EVENT_CREATED, vars);
    }

    public void notifySplit(String sourceFormNo, List<String> targetFormNos, String reason, String username) {
        String targets = join(targetFormNos);
        Map<String, String> vars = base(username);
        vars.put("单号", nz(sourceFormNo));
        vars.put("原单号", nz(sourceFormNo));
        vars.put("新单号", targets);
        vars.put("原因", reason == null ? "" : reason.trim());
        send(FeishuPmcNotifyConfigService.EVENT_SPLIT, vars);
    }

    public void notifyMerge(List<String> sourceFormNos, String targetFormNo, String reason, String username) {
        Map<String, String> vars = base(username);
        vars.put("单号", nz(targetFormNo));
        vars.put("来源单号", join(sourceFormNos));
        vars.put("目标单号", nz(targetFormNo));
        vars.put("原因", reason == null ? "" : reason.trim());
        send(FeishuPmcNotifyConfigService.EVENT_MERGE, vars);
    }

    public void notifyDeleted(List<String> formNos, String username) {
        Map<String, String> vars = base(username);
        String list = join(formNos);
        vars.put("单号", list);
        vars.put("单据列表", list);
        send(FeishuPmcNotifyConfigService.EVENT_DELETED, vars);
    }

    private void send(String eventKey, Map<String, String> vars) {
        try {
            int sent = configService.sendRendered(eventKey, vars);
            if (sent < 1 && configService.shouldNotify(eventKey)) {
                log.warn("PMC机器人单据提醒未发出 event={}", eventKey);
            }
        } catch (Exception e) {
            log.warn("PMC机器人单据提醒发送失败（已忽略）: {}", e.getMessage());
        }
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
