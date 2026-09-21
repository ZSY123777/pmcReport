package com.poi.feishu;

import com.poi.entity.FeishuBot;
import com.poi.entity.FeishuPushOutbox;
import com.poi.entity.FileVaultUser;
import com.poi.mapper.FeishuPushOutboxMapper;
import com.poi.mapper.FileVaultUserMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

/**
 * 飞书推送 Outbox（与业务完全解耦）：
 * <ul>
 *   <li>业务 / 生产者：只调用 {@link #enqueue} 往表里插消息，不关心发送成败</li>
 *   <li>入队成功后由本服务异步踢一次消费；失败不影响入队返回值</li>
 *   <li>定时任务扫描 pending；sending 仅在心跳停止超过租约后回收（活着的消费者会续约 claimed_at）</li>
 *   <li>抢占 UPDATE + dedupe_key + claim_token 回写，保证消费幂等</li>
 * </ul>
 * <p>说明：真正的「发送失败」只能在消费者跑完飞书 API 后得知；
 * 「卡住 sending」只表示心跳停了（进程挂/线程卡死），不是 API 失败证明。
 */
@Slf4j
@Service
public class FeishuPushOutboxService {

    public static final String BIZ_OUTTH_FORM = "outth_form";

    public static final String CHANNEL_GROUP_TEXT = "group_text";
    public static final String CHANNEL_DM = "dm";
    public static final String CHANNEL_IMAGE = "image";
    public static final String CHANNEL_DM_IMAGE = "dm_image";

    public static final String MSG_TEXT = "text";
    public static final String MSG_IMAGE = "image";

    public static final String STATUS_PENDING = "pending";
    public static final String STATUS_SENDING = "sending";
    public static final String STATUS_SENT = "sent";
    public static final String STATUS_FAILED = "failed";

    public static final int MAX_RETRY = 3;
    public static final long RETRY_INTERVAL_MINUTES = 1L;
    /**
     * 无心跳续约超过此时长才回收 sending。
     * 正常消费者每 {@link #HEARTBEAT_SECONDS} 秒刷新 claimed_at，不会被误杀。
     */
    public static final long CLAIM_LEASE_MINUTES = 5L;
    /** 持有租约期间的心跳间隔（秒） */
    public static final long HEARTBEAT_SECONDS = 30L;

    private static final List<String> DEFAULT_ALERT_NAMES = List.of("赖金荣");

    @Autowired
    private FeishuPushOutboxMapper outboxMapper;

    @Autowired
    private FeishuPmcNotifyConfigService configService;

    @Autowired
    private FeishuOpenApiClient feishuOpenApiClient;

    @Autowired
    private FeishuProperties feishuProperties;

    @Autowired
    private FileVaultUserMapper fileVaultUserMapper;

    @Autowired
    @Qualifier("feishuNotifyExecutor")
    private Executor feishuNotifyExecutor;

    @Autowired
    @Qualifier("feishuOutboxHeartbeatScheduler")
    private ScheduledExecutorService heartbeatScheduler;

    /**
     * 业务唯一入口：只负责落库。
     * 发送成功/失败与调用方无关；入队后异步触发一次消费，异常全部吞掉。
     *
     * @return outbox id；入队失败返回 null（仍不抛给业务）
     */
    public Long enqueue(String eventKey, String formNo, String channel, String msgType,
                        String payloadText, String creatorUsername) {
        Long id = null;
        try {
            id = doEnqueue(eventKey, formNo, channel, msgType, payloadText, creatorUsername);
        } catch (Exception e) {
            log.error("飞书 outbox 入队异常（不影响业务） event={} formNo={} channel={}: {}",
                    eventKey, formNo, channel, e.getMessage(), e);
            return null;
        }
        if (id != null) {
            try {
                FeishuPushOutbox row = outboxMapper.selectById(id);
                if (row != null && !STATUS_SENT.equals(row.getStatus())) {
                    kickConsumeAsync(id);
                }
            } catch (Exception e) {
                kickConsumeAsync(id);
            }
        }
        return id;
    }

    /** @deprecated 请用 {@link #enqueue}；发送与业务解耦后不再同步触发 */
    @Deprecated
    public Long enqueueAndTrigger(String eventKey, String formNo, String channel, String msgType,
                                  String payloadText, String creatorUsername) {
        return enqueue(eventKey, formNo, channel, msgType, payloadText, creatorUsername);
    }

    private void kickConsumeAsync(Long id) {
        if (id == null || feishuNotifyExecutor == null) return;
        try {
            feishuNotifyExecutor.execute(() -> {
                try {
                    consumeById(id);
                } catch (Exception e) {
                    log.warn("outbox 异步消费异常 id={}（不影响业务，待定时重试）: {}", id, e.getMessage());
                }
            });
        } catch (Exception e) {
            log.warn("outbox 提交异步消费失败 id={}（不影响业务，待定时扫描）: {}", id, e.getMessage());
        }
    }

    private Long doEnqueue(String eventKey, String formNo, String channel, String msgType,
                           String payloadText, String creatorUsername) {
        String dedupe = buildDedupeKey(BIZ_OUTTH_FORM, eventKey, formNo, channel);
        FeishuPushOutbox existing = null;
        try {
            existing = outboxMapper.selectByDedupeKey(dedupe);
        } catch (Exception e) {
            log.warn("查询 outbox dedupe 失败 key={}: {}", dedupe, e.getMessage());
        }
        if (existing != null) {
            return handleExisting(existing);
        }

        FeishuPushOutbox row = new FeishuPushOutbox();
        row.setBizType(BIZ_OUTTH_FORM);
        row.setEventKey(trimTo(eventKey, 64));
        row.setFormNo(trimTo(formNo, 128));
        row.setChannel(normalizeChannel(channel));
        row.setMsgType(MSG_IMAGE.equals(msgType) ? MSG_IMAGE : MSG_TEXT);
        row.setPayloadText(payloadText);
        row.setCreatorUsername(trimTo(creatorUsername, 128));
        row.setDedupeKey(dedupe);
        row.setStatus(STATUS_PENDING);
        row.setRetryCount(0);
        row.setMaxRetry(MAX_RETRY);
        row.setNextRetryAt(LocalDateTime.now());
        row.setCreatedAt(LocalDateTime.now());
        row.setUpdatedAt(LocalDateTime.now());
        try {
            outboxMapper.insert(row);
            log.info("飞书 outbox 已入队 id={} channel={} event={} formNo={} dedupe={}",
                    row.getId(), row.getChannel(), eventKey, formNo, dedupe);
            return row.getId();
        } catch (DataIntegrityViolationException dup) {
            FeishuPushOutbox raced = outboxMapper.selectByDedupeKey(dedupe);
            if (raced != null) {
                log.info("飞书 outbox 入队冲突，复用已有 id={} dedupe={}", raced.getId(), dedupe);
                return handleExisting(raced);
            }
            log.error("飞书 outbox 入队唯一键冲突且查不到已有行 dedupe={}: {}", dedupe, dup.getMessage());
            return null;
        }
    }

    private Long handleExisting(FeishuPushOutbox existing) {
        if (existing == null || existing.getId() == null) return null;
        String st = existing.getStatus();
        if (STATUS_SENT.equals(st)) {
            log.info("飞书 outbox 已发送，跳过重复入队 id={} dedupe={}", existing.getId(), existing.getDedupeKey());
            return existing.getId();
        }
        if (STATUS_FAILED.equals(st)) {
            // 同业务键再次入队：重新打开失败单，允许再推（仍受抢占幂等保护）
            existing.setStatus(STATUS_PENDING);
            existing.setRetryCount(0);
            existing.setNextRetryAt(LocalDateTime.now());
            existing.setClaimToken(null);
            existing.setClaimedAt(null);
            existing.setAlertStatus(null);
            existing.setAlertDetail(null);
            existing.setLastError(null);
            existing.setUpdatedAt(LocalDateTime.now());
            outboxMapper.updateById(existing);
            log.info("飞书 outbox 失败单已重开 id={}", existing.getId());
        }
        return existing.getId();
    }

    /** 定时扫描：先回收卡住的 sending，再消费到期 pending */
    public int consumeDue() {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime stuckBefore = now.minusMinutes(CLAIM_LEASE_MINUTES);
        try {
            int recycled = outboxMapper.recycleStuckSending(
                    stuckBefore, now,
                    "sending 心跳停超" + CLAIM_LEASE_MINUTES + "分钟，判定消费者已失联后回收");
            if (recycled > 0) {
                log.warn("飞书 outbox 回收卡住 sending {} 条（租约>{}分钟）", recycled, CLAIM_LEASE_MINUTES);
            }
        } catch (Exception e) {
            log.warn("飞书 outbox 回收卡住 sending 异常: {}", e.getMessage());
        }
        List<FeishuPushOutbox> due;
        try {
            due = outboxMapper.selectDue(now, stuckBefore);
        } catch (Exception e) {
            log.warn("扫描飞书 outbox 异常（表可能未建）: {}", e.getMessage());
            return 0;
        }
        if (due == null || due.isEmpty()) return 0;
        int n = 0;
        for (FeishuPushOutbox row : due) {
            try {
                if (consumeById(row.getId())) n++;
            } catch (Exception e) {
                log.warn("飞书 outbox 消费异常 id={}: {}", row.getId(), e.getMessage());
            }
        }
        return n;
    }

    /**
     * 抢占并消费指定消息。
     * 持有租约期间每 {@link #HEARTBEAT_SECONDS} 秒续约 claimed_at；
     * 只有心跳停了超过租约，定时任务才会回收——避免「还在跑却被当成失败」。
     * 真正的发送失败：仅当本线程跑完飞书调用且仍持有 claim_token 时写入。
     */
    public boolean consumeById(Long id) {
        if (id == null) return false;
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime stuckBefore = now.minusMinutes(CLAIM_LEASE_MINUTES);
        String token = UUID.randomUUID().toString().replace("-", "");
        int claimed;
        try {
            claimed = outboxMapper.tryClaim(id, token, now, stuckBefore);
        } catch (Exception e) {
            log.warn("飞书 outbox 抢占失败 id={}: {}", id, e.getMessage());
            return false;
        }
        if (claimed <= 0) {
            return false;
        }
        FeishuPushOutbox row = outboxMapper.selectById(id);
        if (row == null) return false;

        AtomicBoolean alive = new AtomicBoolean(true);
        ScheduledFuture<?> heartbeat = startHeartbeat(id, token, alive);

        SendResult result;
        try {
            result = dispatch(row);
        } catch (Exception e) {
            result = SendResult.fail("投递异常: " + e.getMessage());
        } finally {
            alive.set(false);
            if (heartbeat != null) {
                heartbeat.cancel(false);
            }
        }

        // 若期间租约已被回收，本线程不再回写（避免覆盖新消费者状态）
        if (!stillOwnsClaim(id, token)) {
            log.warn("飞书 outbox 消费结束但租约已丢失 id={} channel={}（可能已被回收重派，跳过回写）",
                    id, row.getChannel());
            return true;
        }

        if (result.ok) {
            int updated = outboxMapper.markSent(id, token, LocalDateTime.now());
            if (updated > 0) {
                log.info("飞书 outbox 发送成功 id={} channel={} formNo={}", id, row.getChannel(), row.getFormNo());
            } else {
                log.warn("飞书 outbox markSent 未生效 id={}（token 已失效）", id);
            }
            return true;
        }

        int retried = outboxMapper.markRetry(
                id, token,
                LocalDateTime.now().plusMinutes(RETRY_INTERVAL_MINUTES),
                trimTo(result.message, 2000),
                LocalDateTime.now());
        if (retried > 0) {
            log.warn("飞书 outbox 将重试 id={} err={}", id, result.message);
            return true;
        }
        int failed = outboxMapper.markFailed(id, token, trimTo(result.message, 2000), LocalDateTime.now());
        if (failed > 0) {
            log.warn("飞书 outbox 重试耗尽 id={} err={}", id, result.message);
            FeishuPushOutbox latest = outboxMapper.selectById(id);
            alertExhausted(latest != null ? latest : row);
        } else {
            log.warn("飞书 outbox markFailed 未生效 id={}（token 已失效） err={}", id, result.message);
        }
        return true;
    }

    private ScheduledFuture<?> startHeartbeat(Long id, String token, AtomicBoolean alive) {
        if (heartbeatScheduler == null) return null;
        try {
            return heartbeatScheduler.scheduleAtFixedRate(() -> {
                if (!alive.get()) return;
                try {
                    int n = outboxMapper.renewClaim(id, token, LocalDateTime.now());
                    if (n <= 0) {
                        log.warn("飞书 outbox 心跳续约失败 id={}（租约可能已被回收）", id);
                        alive.set(false);
                    }
                } catch (Exception e) {
                    log.warn("飞书 outbox 心跳异常 id={}: {}", id, e.getMessage());
                }
            }, HEARTBEAT_SECONDS, HEARTBEAT_SECONDS, TimeUnit.SECONDS);
        } catch (Exception e) {
            log.warn("飞书 outbox 启动心跳失败 id={}: {}", id, e.getMessage());
            return null;
        }
    }

    private boolean stillOwnsClaim(Long id, String token) {
        try {
            return outboxMapper.renewClaim(id, token, LocalDateTime.now()) > 0;
        } catch (Exception e) {
            log.warn("飞书 outbox 校验租约异常 id={}: {}", id, e.getMessage());
            return false;
        }
    }

    private SendResult dispatch(FeishuPushOutbox row) {
        String channel = normalizeChannel(row.getChannel());
        String payload = row.getPayloadText();
        String creator = StringUtils.hasText(row.getCreatorUsername())
                ? row.getCreatorUsername().trim()
                : configService.findFormCreator(row.getFormNo());

        if (CHANNEL_DM_IMAGE.equals(channel) || CHANNEL_IMAGE.equals(channel)) {
            boolean toGroup = CHANNEL_IMAGE.equals(channel);
            boolean toDm = CHANNEL_DM_IMAGE.equals(channel);
            FeishuPmcNotifyConfigService.ImageSendOutcome out =
                    configService.resendCreatedMaterialImage(row.getFormNo(), toGroup, toDm);
            if (out.isOk()) return SendResult.ok(out.getMessage());
            return SendResult.fail(StringUtils.hasText(out.getMessage()) ? out.getMessage() : "图片发送失败");
        }

        // 兼容旧 hint：dm 通道但 payload 是图片提示
        if (CHANNEL_DM.equals(channel) && isCreatedMaterialImageHint(payload)) {
            FeishuPmcNotifyConfigService.ImageSendOutcome out =
                    configService.resendCreatedMaterialImage(row.getFormNo(), false, true);
            if (out.isOk()) return SendResult.ok(out.getMessage());
            return SendResult.fail(StringUtils.hasText(out.getMessage()) ? out.getMessage() : "图片私信失败");
        }

        if (!StringUtils.hasText(payload)) {
            return SendResult.fail("payload 为空");
        }

        if (CHANNEL_DM.equals(channel)) {
            int expected = configService.dmRecipientCount(creator);
            if (expected <= 0) {
                return SendResult.fail("无私信接收人（创建人/物料管理员缺 open_id）");
            }
            int sent = configService.sendOutthDmText(payload, creator);
            if (sent >= expected) {
                return SendResult.ok("私信成功 sent=" + sent + "/" + expected);
            }
            return SendResult.fail("私信未全部成功 sent=" + sent + "/" + expected);
        }

        // group_text / 其它文本
        int expected = configService.selectedChatIds().size();
        if (expected <= 0) {
            return SendResult.fail("无勾选推送群");
        }
        if (!configService.shouldPushText()) {
            return SendResult.fail("群文字通道未启用");
        }
        int sent = configService.sendOutthGroupText(payload);
        if (sent >= expected) {
            return SendResult.ok("群文本成功 sent=" + sent + "/" + expected);
        }
        return SendResult.fail("群文本未全部成功 sent=" + sent + "/" + expected);
    }

    private void alertExhausted(FeishuPushOutbox row) {
        if (row == null) return;
        if (StringUtils.hasText(row.getAlertStatus())
                && !"pending".equalsIgnoreCase(row.getAlertStatus())) {
            return;
        }
        List<String> names = resolveAlertNames();
        if (names.isEmpty()) {
            updateOutboxAlert(row, "skipped", "未配置告警人");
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
            updateOutboxAlert(row, "skipped", "无可用私信凭证（feishu.dm）");
            return;
        }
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
                if (feishuOpenApiClient.sendTextToOpenId(
                        cred[0], cred[1], user.getUserid().trim(), alertText)) {
                    ok++;
                    details.add(name + ":ok");
                } else {
                    details.add(name + ":发送失败");
                }
            } catch (Exception e) {
                details.add(name + ":" + e.getMessage());
            }
        }
        String detail = String.join("; ", details);
        if (ok >= names.size()) {
            updateOutboxAlert(row, "sent", detail);
        } else if (ok > 0) {
            updateOutboxAlert(row, "partial", detail);
        } else {
            updateOutboxAlert(row, "skipped", detail);
        }
    }

    private void updateOutboxAlert(FeishuPushOutbox row, String status, String detail) {
        try {
            row.setAlertStatus(status);
            row.setAlertDetail(trimTo(detail, 1000));
            row.setUpdatedAt(LocalDateTime.now());
            outboxMapper.updateById(row);
        } catch (Exception e) {
            log.warn("更新 outbox 告警状态失败 id={}: {}", row.getId(), e.getMessage());
        }
    }

    private String buildAlertText(FeishuPushOutbox row) {
        StringBuilder sb = new StringBuilder();
        sb.append("【飞书推送失败】外发泰国单据提醒\n");
        sb.append("事件：").append(nz(row.getEventKey())).append('\n');
        sb.append("单号：").append(nz(row.getFormNo())).append('\n');
        sb.append("通道：").append(nz(row.getChannel())).append('\n');
        int max = row.getMaxRetry() == null ? MAX_RETRY : row.getMaxRetry();
        sb.append("重试：").append(row.getRetryCount() == null ? 0 : row.getRetryCount())
                .append('/').append(max).append(" 均失败\n");
        sb.append("错误：").append(nz(row.getLastError())).append('\n');
        if (row.getId() != null) {
            sb.append("OutboxID：").append(row.getId()).append('\n');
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
            /* default */
        }
        return DEFAULT_ALERT_NAMES;
    }

    public static String buildDedupeKey(String biz, String eventKey, String formNo, String channel) {
        return String.join("|",
                nzKey(biz),
                nzKey(eventKey),
                nzKey(formNo),
                nzKey(channel));
    }

    public static String imagePayloadHint(String formNo) {
        return "建单物料表图片 formNo=" + (StringUtils.hasText(formNo) ? formNo.trim() : "");
    }

    private static boolean isCreatedMaterialImageHint(String payload) {
        return StringUtils.hasText(payload) && payload.trim().startsWith("建单物料表图片");
    }

    private static String normalizeChannel(String channel) {
        if (!StringUtils.hasText(channel)) return CHANNEL_GROUP_TEXT;
        String c = channel.trim().toLowerCase();
        if (CHANNEL_GROUP_TEXT.equals(c) || CHANNEL_DM.equals(c)
                || CHANNEL_IMAGE.equals(c) || CHANNEL_DM_IMAGE.equals(c)) {
            return c;
        }
        return CHANNEL_GROUP_TEXT;
    }

    private static String nz(String v) {
        return StringUtils.hasText(v) ? v : "—";
    }

    private static String nzKey(String v) {
        return StringUtils.hasText(v) ? v.trim() : "-";
    }

    private static String trimTo(String v, int max) {
        if (v == null) return null;
        String t = v.trim();
        if (t.length() <= max) return t;
        return t.substring(0, max);
    }

    private static final class SendResult {
        final boolean ok;
        final String message;

        private SendResult(boolean ok, String message) {
            this.ok = ok;
            this.message = message;
        }

        static SendResult ok(String message) {
            return new SendResult(true, message);
        }

        static SendResult fail(String message) {
            return new SendResult(false, message);
        }
    }
}
