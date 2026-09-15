package com.poi.feishu;

import com.poi.entity.FeishuBot;
import com.poi.entity.FeishuPushFailLog;
import com.poi.entity.FileVaultUser;
import com.poi.mapper.FeishuPushFailLogMapper;
import com.poi.mapper.FileVaultUserMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 飞书推送失败：落库堆积，并尝试私信通知值班人（默认赖金荣）。
 */
@Slf4j
@Service
public class FeishuPushFailService {

    public static final String BIZ_OUTTH_FORM = "outth_form";

    private static final List<String> DEFAULT_ALERT_NAMES = List.of("赖金荣");

    @Autowired
    private FeishuPushFailLogMapper failLogMapper;

    @Autowired
    private FileVaultUserMapper fileVaultUserMapper;

    @Autowired
    private FeishuPmcNotifyConfigService configService;

    @Autowired
    private FeishuOpenApiClient feishuOpenApiClient;

    @Autowired
    private FeishuProperties feishuProperties;

    public void recordAndAlert(String eventKey, String formNo, String payloadText, String errorMessage) {
        FeishuPushFailLog row = new FeishuPushFailLog();
        row.setBizType(BIZ_OUTTH_FORM);
        row.setEventKey(trimTo(eventKey, 64));
        row.setFormNo(trimTo(formNo, 128));
        row.setPayloadText(payloadText);
        row.setErrorMessage(trimTo(errorMessage, 2000));
        row.setAlertStatus("pending");
        row.setCreatedAt(LocalDateTime.now());
        try {
            failLogMapper.insert(row);
            log.warn("飞书推送失败已落库 id={} event={} formNo={} err={}",
                    row.getId(), eventKey, formNo, errorMessage);
        } catch (Exception e) {
            log.error("飞书推送失败落库异常 event={} formNo={}: {}", eventKey, formNo, e.getMessage(), e);
        }
        tryAlert(row);
    }

    private void tryAlert(FeishuPushFailLog row) {
        List<String> names = resolveAlertNames();
        if (names.isEmpty()) {
            updateAlert(row, "skipped", "未配置告警人");
            return;
        }
        FeishuPmcNotifyConfigService.BotRuntime bot =
                configService.resolveFeatureBot(FeishuPmcNotifyConfigService.FEATURE_OUTTH_FORM);
        FeishuBot fallback = null;
        if (bot != null) {
            fallback = new FeishuBot();
            fallback.setAppId(bot.getAppId());
            fallback.setAppSecret(bot.getAppSecret());
            fallback.setName(bot.getName());
        }
        String[] cred = configService.resolveDmCredentials(fallback);
        if (cred == null) {
            updateAlert(row, "skipped", "无可用私信凭证（feishu.dm），无法私信告警人");
            return;
        }
        String appId = cred[0];
        String appSecret = cred[1];

        String alertText = buildAlertText(row);
        List<String> details = new ArrayList<>();
        int ok = 0;
        for (String name : names) {
            try {
                FileVaultUser user = fileVaultUserMapper.selectByUsername(name);
                if (user == null || !StringUtils.hasText(user.getUserid())) {
                    details.add(name + ":无open_id");
                    continue;
                }
                boolean sent = feishuOpenApiClient.sendTextToOpenId(
                        appId, appSecret, user.getUserid().trim(), alertText);
                if (sent) {
                    ok++;
                    details.add(name + ":ok");
                } else {
                    details.add(name + ":发送失败");
                }
            } catch (Exception e) {
                details.add(name + ":" + e.getMessage());
                log.warn("飞书推送失败告警私信异常 name={}: {}", name, e.getMessage());
            }
        }
        String detail = String.join("; ", details);
        if (ok >= names.size()) {
            updateAlert(row, "sent", detail);
        } else if (ok > 0) {
            updateAlert(row, "partial", detail);
        } else {
            updateAlert(row, "skipped", detail);
        }
    }

    private String buildAlertText(FeishuPushFailLog row) {
        StringBuilder sb = new StringBuilder();
        sb.append("【飞书推送失败】外发泰国单据提醒\n");
        sb.append("事件：").append(nz(row.getEventKey())).append('\n');
        sb.append("单号：").append(nz(row.getFormNo())).append('\n');
        sb.append("错误：").append(nz(row.getErrorMessage())).append('\n');
        if (row.getId() != null) {
            sb.append("日志ID：").append(row.getId()).append('\n');
        }
        String payload = row.getPayloadText();
        if (StringUtils.hasText(payload)) {
            String clip = payload.length() > 800 ? payload.substring(0, 800) + "…" : payload;
            sb.append("原文摘要：\n").append(clip);
        }
        return sb.toString();
    }

    private List<String> resolveAlertNames() {
        try {
            FeishuProperties.OutthForm cfg = feishuProperties.getNotify() == null
                    ? null : feishuProperties.getNotify().getOutthForm();
            if (cfg != null && StringUtils.hasText(cfg.getFailAlertNames())) {
                List<String> parsed = Arrays.stream(cfg.getFailAlertNames().split("[,，;；\\s]+"))
                        .map(String::trim)
                        .filter(StringUtils::hasText)
                        .collect(Collectors.toList());
                if (!parsed.isEmpty()) return parsed;
            }
        } catch (Exception ignore) {
            /* use default */
        }
        return DEFAULT_ALERT_NAMES;
    }

    private void updateAlert(FeishuPushFailLog row, String status, String detail) {
        if (row == null || row.getId() == null) return;
        try {
            row.setAlertStatus(status);
            row.setAlertDetail(trimTo(detail, 1000));
            failLogMapper.updateById(row);
        } catch (Exception e) {
            log.warn("更新飞书推送失败告警状态异常 id={}: {}", row.getId(), e.getMessage());
        }
    }

    private static String nz(String v) {
        return StringUtils.hasText(v) ? v : "—";
    }

    private static String trimTo(String v, int max) {
        if (v == null) return null;
        String t = v.trim();
        if (t.length() <= max) return t;
        return t.substring(0, max);
    }
}
