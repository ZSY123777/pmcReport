package com.poi.feishu;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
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
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 飞书推送失败：落库后按 1 分钟间隔最多重试 3 次；三次都失败才私信告警（默认赖金荣）。
 */
@Slf4j
@Service
public class FeishuPushFailService {

    public static final String BIZ_OUTTH_FORM = "outth_form";

    public static final String CHANNEL_GROUP_TEXT = "group_text";
    public static final String CHANNEL_DM = "dm";
    public static final String CHANNEL_IMAGE = "image";
    public static final String CHANNEL_OTHER = "other";

    public static final String ALERT_PENDING = "pending";
    public static final String ALERT_RECOVERED = "recovered";

    public static final int MAX_RETRY = 3;
    public static final long RETRY_INTERVAL_MINUTES = 1L;

    private static final List<String> DEFAULT_ALERT_NAMES = List.of("赖金荣");

    /** 失败重试队列时间统一用北京时间，避免服务器默认时区（UTC）偏 8 小时 */
    private static final ZoneId ZONE_BEIJING = ZoneId.of("Asia/Shanghai");

    private static LocalDateTime beijingNow() {
        return LocalDateTime.now(ZONE_BEIJING);
    }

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

    /** 兼容旧调用：通道记为 other，入队后走重试，不立刻告警。 */
    public void recordAndAlert(String eventKey, String formNo, String payloadText, String errorMessage) {
        recordAndAlert(eventKey, formNo, payloadText, errorMessage, CHANNEL_OTHER);
    }

    /**
     * 首次失败：落库并预约 1 分钟后首次重试；此时不私信告警。
     */
    public void recordAndAlert(String eventKey, String formNo, String payloadText,
                               String errorMessage, String channel) {
        FeishuPushFailLog row = new FeishuPushFailLog();
        row.setBizType(BIZ_OUTTH_FORM);
        row.setEventKey(trimTo(eventKey, 64));
        row.setFormNo(trimTo(formNo, 128));
        row.setChannel(normalizeChannel(channel));
        row.setPayloadText(payloadText);
        row.setErrorMessage(trimTo(errorMessage, 2000));
        row.setAlertStatus(ALERT_PENDING);
        row.setRetryCount(0);
        row.setNextRetryAt(beijingNow().plusMinutes(RETRY_INTERVAL_MINUTES));
        row.setAlertDetail(trimTo("首次失败: " + errorMessage, 1000));
        row.setCreatedAt(beijingNow());
        try {
            failLogMapper.insert(row);
            log.warn("飞书推送失败已入队重试 id={} channel={} event={} formNo={} nextRetryAt={} err={}",
                    row.getId(), row.getChannel(), eventKey, formNo, row.getNextRetryAt(), errorMessage);
        } catch (Exception e) {
            log.error("飞书推送失败落库异常 event={} formNo={}: {}", eventKey, formNo, e.getMessage(), e);
        }
    }

    /**
     * 扫描到期失败单并重复消费；成功标 recovered，满 3 次仍失败才私信告警。
     * @return 本次处理条数
     */
    public int consumeDueRetries() {
        LocalDateTime now = beijingNow();
        List<FeishuPushFailLog> due;
        try {
            due = failLogMapper.selectList(new LambdaQueryWrapper<FeishuPushFailLog>()
                    .eq(FeishuPushFailLog::getAlertStatus, ALERT_PENDING)
                    .le(FeishuPushFailLog::getNextRetryAt, now)
                    .lt(FeishuPushFailLog::getRetryCount, MAX_RETRY)
                    .orderByAsc(FeishuPushFailLog::getNextRetryAt)
                    .orderByAsc(FeishuPushFailLog::getId)
                    .last("OFFSET 0 ROWS FETCH NEXT 20 ROWS ONLY"));
        } catch (Exception e) {
            log.warn("扫描飞书推送失败重试队列异常: {}", e.getMessage());
            return 0;
        }
        if (due == null || due.isEmpty()) return 0;

        int handled = 0;
        for (FeishuPushFailLog row : due) {
            try {
                consumeOne(row);
                handled++;
            } catch (Exception e) {
                log.warn("飞书失败重试消费异常 id={}: {}", row.getId(), e.getMessage());
                bumpRetryOrAlert(row, "重试消费异常: " + e.getMessage());
            }
        }
        return handled;
    }

    private void consumeOne(FeishuPushFailLog row) {
        int attempt = (row.getRetryCount() == null ? 0 : row.getRetryCount()) + 1;
        RetryResult result = tryResend(row);
        if (result.ok) {
            row.setRetryCount(attempt);
            row.setErrorMessage(trimTo(result.message, 2000));
            row.setNextRetryAt(null);
            updateAlert(row, ALERT_RECOVERED, "第" + attempt + "次重试成功: " + result.message);
            log.info("飞书推送重试成功 id={} attempt={} channel={} formNo={}",
                    row.getId(), attempt, row.getChannel(), row.getFormNo());
            return;
        }
        bumpRetryOrAlert(row, result.message);
    }

    private void bumpRetryOrAlert(FeishuPushFailLog row, String err) {
        int attempt = (row.getRetryCount() == null ? 0 : row.getRetryCount()) + 1;
        String previousErr = row.getErrorMessage();
        row.setRetryCount(attempt);
        row.setErrorMessage(trimTo(err, 2000));
        if (attempt >= MAX_RETRY) {
            row.setNextRetryAt(null);
            failLogMapper.updateById(row);
            log.warn("飞书推送重试耗尽 id={} attempts={} formNo={} err={}",
                    row.getId(), attempt, row.getFormNo(), err);
            tryAlert(row);
            return;
        }
        row.setNextRetryAt(beijingNow().plusMinutes(RETRY_INTERVAL_MINUTES));
        row.setAlertStatus(ALERT_PENDING);
        if (!StringUtils.hasText(row.getAlertDetail()) || !row.getAlertDetail().startsWith("首次失败:")) {
            String first = StringUtils.hasText(previousErr) ? previousErr : err;
            row.setAlertDetail(trimTo("首次失败: " + first, 1000));
        }
        failLogMapper.updateById(row);
        log.warn("飞书推送重试失败已预约下次 id={} attempt={}/{} next={} err={}",
                row.getId(), attempt, MAX_RETRY, row.getNextRetryAt(), err);
    }

    private RetryResult tryResend(FeishuPushFailLog row) {
        String channel = normalizeChannel(row.getChannel());
        String payload = row.getPayloadText();
        if (!StringUtils.hasText(payload)) {
            return RetryResult.fail("无 payload，无法重发");
        }
        // 建单物料表图片：按单号从库重渲染后再发（群/私信），不依赖落库二进制
        if (isCreatedMaterialImageHint(payload)) {
            boolean toGroup = CHANNEL_IMAGE.equals(channel);
            boolean toDm = CHANNEL_DM.equals(channel);
            if (!toGroup && !toDm && CHANNEL_OTHER.equals(channel)) {
                toGroup = true;
                toDm = true;
            }
            if (!toGroup && !toDm) {
                return RetryResult.fail("图片通道无法识别: " + channel);
            }
            FeishuPmcNotifyConfigService.ImageSendOutcome out =
                    configService.resendCreatedMaterialImage(row.getFormNo(), toGroup, toDm);
            if (out.isOk()) {
                return RetryResult.ok(out.getMessage());
            }
            return RetryResult.fail(StringUtils.hasText(out.getMessage())
                    ? out.getMessage() : "图片重发失败");
        }
        if (CHANNEL_IMAGE.equals(channel)) {
            return RetryResult.fail("图片推送无落库载荷，无法自动重发");
        }
        if (CHANNEL_OTHER.equals(channel) && !looksLikeRenderedText(payload)) {
            return RetryResult.fail("非文本通道/无有效文案，无法自动重发");
        }
        if ("dm_creator".equals(channel)) {
            String creator = configService.findFormCreator(row.getFormNo());
            int sent = configService.sendTextToCreatorOnly(payload, creator);
            if (sent > 0) {
                return RetryResult.ok("创建人私信重发成功");
            }
            return RetryResult.fail("创建人私信重发失败（缺 open_id 或发送未成功）");
        }
        if (CHANNEL_DM.equals(channel)) {
            String creator = configService.findFormCreator(row.getFormNo());
            java.util.List<FeishuPmcNotifyConfigService.AtMention> people =
                    configService.resolveBizDmRecipients(creator);
            if (people.isEmpty()) {
                return RetryResult.fail("无私信接收人（创建人/物料管理员没有 open_id）");
            }
            FeishuPmcNotifyConfigService.DmFanout fan = configService.deliverTexts(payload, people);
            if (fan.getFailed() == 0 && fan.getSent() > 0) {
                return RetryResult.ok("私信重发成功 sent=" + fan.getSent()
                        + (org.springframework.util.StringUtils.hasText(fan.getDroppedDetail())
                        ? "；剔除：" + fan.getDroppedDetail() : ""));
            }
            if (fan.getFailed() == 0) {
                return RetryResult.fail("无可投递 open_id"
                        + (org.springframework.util.StringUtils.hasText(fan.getDroppedDetail())
                        ? "：" + fan.getDroppedDetail() : ""));
            }
            return RetryResult.fail("私信重发失败 sent=" + fan.getSent() + " 失败=" + fan.getFailedDetail());
        }
        // group_text / other 有文案 → 按群文本重发
        int expected = configService.selectedChatIds().size();
        if (expected <= 0) {
            return RetryResult.fail("无勾选推送群");
        }
        if (!configService.shouldPushText()) {
            return RetryResult.fail("群文字通道未启用");
        }
        int sent = configService.sendOutthGroupText(payload);
        if (sent >= expected) {
            return RetryResult.ok("群文本重发成功 sent=" + sent + "/" + expected);
        }
        return RetryResult.fail("群文本重发未全部成功 sent=" + sent + "/" + expected);
    }

    private static boolean isCreatedMaterialImageHint(String payload) {
        return StringUtils.hasText(payload) && payload.trim().startsWith("建单物料表图片");
    }

    private static boolean looksLikeRenderedText(String payload) {
        String t = payload.trim();
        return t.contains("【") || t.contains("单据") || t.length() > 20;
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
        sb.append("操作时间：")
                .append(beijingNow().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")))
                .append('\n');
        sb.append("事件：").append(nz(row.getEventKey())).append('\n');
        sb.append("单号：").append(nz(row.getFormNo())).append('\n');
        sb.append("通道：").append(nz(row.getChannel())).append('\n');
        sb.append("重试：").append(row.getRetryCount() == null ? 0 : row.getRetryCount())
                .append('/').append(MAX_RETRY).append(" 均失败\n");
        if (StringUtils.hasText(row.getAlertDetail())
                && row.getAlertDetail().startsWith("首次失败:")) {
            sb.append("首次错误：").append(row.getAlertDetail().substring("首次失败:".length()).trim()).append('\n');
        }
        sb.append("最近错误：").append(nz(row.getErrorMessage())).append('\n');
        if (row.getId() != null) {
            sb.append("日志ID：").append(row.getId()).append('\n');
        }
        String link = resolveOpsLink();
        if (StringUtils.hasText(link)) {
            sb.append("处理入口：").append(link).append('\n');
        }
        String payload = row.getPayloadText();
        if (StringUtils.hasText(payload)) {
            String clip = payload.length() > 800 ? payload.substring(0, 800) + "…" : payload;
            sb.append("原文摘要：\n").append(clip);
        }
        return sb.toString();
    }

    /** 告警私信深链：系统记录中心（需配置 feishu.notify.link-base） */
    private String resolveOpsLink() {
        try {
            FeishuProperties.Notify n = feishuProperties.getNotify();
            if (n == null || !StringUtils.hasText(n.getLinkBase())) {
                return "";
            }
            String base = n.getLinkBase().trim();
            if (!base.endsWith("/")) {
                base = base + "/";
            }
            return base + "sysRecords/";
        } catch (Exception e) {
            return "";
        }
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

    private static String normalizeChannel(String channel) {
        if (!StringUtils.hasText(channel)) return CHANNEL_OTHER;
        String c = channel.trim().toLowerCase();
        if (CHANNEL_GROUP_TEXT.equals(c) || CHANNEL_DM.equals(c) || "dm_creator".equals(c)
                || CHANNEL_IMAGE.equals(c) || CHANNEL_OTHER.equals(c)) {
            return c;
        }
        return CHANNEL_OTHER;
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

    private static final class RetryResult {
        final boolean ok;
        final String message;

        private RetryResult(boolean ok, String message) {
            this.ok = ok;
            this.message = message;
        }

        static RetryResult ok(String message) {
            return new RetryResult(true, message);
        }

        static RetryResult fail(String message) {
            return new RetryResult(false, message);
        }
    }
}
