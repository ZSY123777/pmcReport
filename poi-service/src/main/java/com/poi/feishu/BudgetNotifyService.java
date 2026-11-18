package com.poi.feishu;

import com.poi.entity.BudgetDetail;
import com.poi.service.BudgetService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 预算表数据飞书通知
 */
@Slf4j
@Service
public class BudgetNotifyService {

    private static final DateTimeFormatter TIME_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final ZoneId ZONE_BEIJING = ZoneId.of("Asia/Shanghai");

    @Autowired
    private FeishuProperties feishuProperties;

    @Autowired
    private FeishuWebhookClient feishuWebhookClient;

    @Autowired
    private BudgetService budgetService;

    /**
     * 查询预算表并推送飞书群摘要
     */
    public boolean sendDigest() {
        FeishuProperties.Budget config = feishuProperties.getNotify().getBudget();
        int year = config.getYear() != null ? config.getYear() : LocalDate.now().getYear();
        String version = StringUtils.hasText(config.getVersion()) ? config.getVersion().trim() : null;

        List<BudgetDetail> details = budgetService.getBudgetDetails(year, version);
        String versionLabel = resolveVersionLabel(details, version);
        String message = buildMessage(year, versionLabel, details.size());

        log.info("准备发送预算飞书通知，year={}, version={}, count={}", year, versionLabel, details.size());
        return feishuWebhookClient.sendText(message);
    }

    private String resolveVersionLabel(List<BudgetDetail> details, String requestedVersion) {
        if (StringUtils.hasText(requestedVersion)) {
            return requestedVersion;
        }
        if (details == null || details.isEmpty()) {
            return "最新";
        }
        String latestVersion = details.get(0).getVersion();
        return StringUtils.hasText(latestVersion) ? latestVersion : "最新";
    }

    private String buildMessage(int year, String versionLabel, int count) {
        StringBuilder sb = new StringBuilder();
        sb.append("【预算数据通知】\n");
        sb.append("年份：").append(year).append('\n');
        sb.append("版本：").append(versionLabel).append('\n');
        sb.append("记录数：").append(count).append('\n');
        sb.append("推送时间：").append(LocalDateTime.now(ZONE_BEIJING).format(TIME_FORMATTER));
        return sb.toString();
    }
}
