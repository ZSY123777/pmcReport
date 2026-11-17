package com.poi.feishu;

import com.poi.entity.FeishuBot;
import com.poi.entity.FeishuPushOutbox;
import com.poi.entity.FileVaultUser;
import com.poi.mapper.FeishuPushOutboxMapper;
import com.poi.mapper.FileVaultUserMapper;
import com.poi.schema.LogQuerySupport;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import javax.sql.DataSource;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
    /** 只私信单据创建人，与「创建人+物料管理员」的 dm 通道分开 */
    public static final String CHANNEL_DM_CREATOR = "dm_creator";
    /** 只私信物料管理员，与「创建人」「创建人+物料管理员」通道分开 */
    public static final String CHANNEL_DM_ADMIN = "dm_admin";
    public static final String CHANNEL_IMAGE = "image";
    public static final String CHANNEL_DM_IMAGE = "dm_image";

    public static final String MSG_TEXT = "text";
    public static final String MSG_IMAGE = "image";
    public static final String MSG_CARD = "card";

    public static final String STATUS_PENDING = "pending";
    public static final String STATUS_SENDING = "sending";
    public static final String STATUS_SENT = "sent";
    public static final String STATUS_FAILED = "failed";
    /** 主动跳过（私信开关未开 / 收件人缺 open_id 等）：终态、不重试、不告警 */
    public static final String STATUS_SKIPPED = "skipped";

    public static final int MAX_RETRY = 3;
    public static final long RETRY_INTERVAL_MINUTES = 1L;
    /**
     * 无心跳续约超过此时长才回收 sending。
     * 正常消费者每 {@link #HEARTBEAT_SECONDS} 秒刷新 claimed_at，不会被误杀。
     */
    public static final long CLAIM_LEASE_MINUTES = 3L;
    /** 持有租约期间的心跳间隔（秒） */
    public static final long HEARTBEAT_SECONDS = 10L;

    private static final List<String> DEFAULT_ALERT_NAMES = List.of("赖金荣");

    /** 推送记录统一用北京时间入库，避免服务器默认时区（UTC）导致「入队时间」偏 8 小时 */
    private static final ZoneId ZONE_BEIJING = ZoneId.of("Asia/Shanghai");

    private static LocalDateTime beijingNow() {
        return LocalDateTime.now(ZONE_BEIJING);
    }

    @Autowired
    private FeishuPushOutboxMapper outboxMapper;

    @Autowired
    private DataSource dataSource;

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
        return enqueueInternal(eventKey, formNo, channel, msgType, payloadText, creatorUsername, null);
    }

    /** 同一单据可多次推送（状态/扩展录入/备注），幂等键带时间戳 */
    public Long enqueueFresh(String eventKey, String formNo, String channel, String msgType,
                             String payloadText, String creatorUsername) {
        return enqueueInternal(eventKey, formNo, channel, msgType, payloadText, creatorUsername,
                Long.toString(System.nanoTime()));
    }

    private Long enqueueInternal(String eventKey, String formNo, String channel, String msgType,
                                 String payloadText, String creatorUsername, String nonce) {
        Long id = null;
        try {
            id = doEnqueue(eventKey, formNo, channel, msgType, payloadText, creatorUsername, nonce);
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
                           String payloadText, String creatorUsername, String nonce) {
        String dedupe = buildDedupeKey(BIZ_OUTTH_FORM, eventKey, formNo, channel);
        if (StringUtils.hasText(nonce)) {
            dedupe = dedupe + "|" + nonce.trim();
            if (dedupe.length() > 200) {
                dedupe = dedupe.substring(0, 200);
            }
        }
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
        row.setMsgType(MSG_IMAGE.equals(msgType) ? MSG_IMAGE
                : MSG_CARD.equals(msgType) ? MSG_CARD : MSG_TEXT);
        row.setPayloadText(payloadText);
        row.setCreatorUsername(trimTo(creatorUsername, 128));
        row.setDedupeKey(dedupe);
        row.setStatus(STATUS_PENDING);
        row.setRetryCount(0);
        row.setMaxRetry(MAX_RETRY);
        LocalDateTime enqNow = beijingNow();
        row.setNextRetryAt(enqNow);
        row.setCreatedAt(enqNow);
        row.setUpdatedAt(enqNow);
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
            existing.setNextRetryAt(beijingNow());
            existing.setClaimToken(null);
            existing.setClaimedAt(null);
            existing.setAlertStatus(null);
            existing.setAlertDetail(null);
            existing.setLastError(null);
            existing.setUpdatedAt(beijingNow());
            outboxMapper.updateById(existing);
            log.info("飞书 outbox 失败单已重开 id={}", existing.getId());
        }
        return existing.getId();
    }

    /** 定时扫描：先回收卡住的 sending，再消费到期 pending */
    public int consumeDue() {
        LocalDateTime now = beijingNow();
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
        LocalDateTime now = beijingNow();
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

        String recipients = trimTo(result.recipients, 2000);
        String detail = trimTo(result.message, 2000);

        if (result.skip) {
            int updated = outboxMapper.markSkipped(id, token, beijingNow(), detail, recipients);
            if (updated > 0) {
                log.info("飞书 outbox 跳过投递 id={} channel={} formNo={} detail={}",
                        id, row.getChannel(), row.getFormNo(), detail);
            } else {
                log.warn("飞书 outbox markSkipped 未生效 id={}（token 已失效）", id);
            }
            return true;
        }

        if (result.ok) {
            int updated = outboxMapper.markSent(id, token, beijingNow(), detail, recipients);
            if (updated > 0) {
                log.info("飞书 outbox 发送成功 id={} channel={} formNo={} detail={}",
                        id, row.getChannel(), row.getFormNo(), detail);
            } else {
                log.warn("飞书 outbox markSent 未生效 id={}（token 已失效）", id);
            }
            return true;
        }

        int retried = outboxMapper.markRetry(
                id, token,
                beijingNow().plusMinutes(RETRY_INTERVAL_MINUTES),
                detail,
                recipients,
                beijingNow());
        if (retried > 0) {
            log.warn("飞书 outbox 将重试 id={} err={}", id, result.message);
            return true;
        }
        int failed = outboxMapper.markFailed(id, token, detail, recipients, beijingNow());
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
                    int n = outboxMapper.renewClaim(id, token, beijingNow());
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
            return outboxMapper.renewClaim(id, token, beijingNow()) > 0;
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
            boolean toDmCreator = false;
            boolean toDmAdmin = false;
            if (CHANNEL_DM_IMAGE.equals(channel)) {
                String eventKey = StringUtils.hasText(row.getEventKey())
                        ? row.getEventKey() : "created_image";
                toDmCreator = configService.isDmEventOn(eventKey);
                toDmAdmin = configService.isDmAdminEventOn(eventKey);
                if (!toDmCreator && !toDmAdmin) {
                    return SendResult.skipped("跳过：新建单据图片私信已关闭",
                            configService.describeDmRecipients(creator));
                }
                if (configService.dmRecipientCountFor(creator, toDmCreator, toDmAdmin) <= 0) {
                    return SendResult.skipped("跳过：新建单据图片无私信接收人（缺 open_id）",
                            configService.describeDmRecipientsFor(creator, toDmCreator, toDmAdmin));
                }
            }
            String recipients = toDmCreator || toDmAdmin
                    ? configService.describeDmRecipientsFor(creator, toDmCreator, toDmAdmin)
                    : configService.describeGroupRecipients();
            FeishuPmcNotifyConfigService.ImageSendOutcome out =
                    configService.resendCreatedMaterialImage(row.getFormNo(), toGroup, toDmCreator, toDmAdmin);
            if (out.isOk()) {
                return SendResult.ok(out.getMessage(), recipients);
            }
            if (out.isUnusableOnly()) {
                return SendResult.skipped(out.getMessage(), recipients);
            }
            return SendResult.fail(
                    StringUtils.hasText(out.getMessage()) ? out.getMessage() : "图片发送失败",
                    recipients);
        }

        // 兼容旧 hint：dm 通道但 payload 是图片提示。收件人仍看两组私信开关。
        if (CHANNEL_DM.equals(channel) && isCreatedMaterialImageHint(payload)) {
            String imageEvent = StringUtils.hasText(row.getEventKey()) ? row.getEventKey() : "created_image";
            boolean toDmCreator = configService.isDmEventOn(imageEvent);
            boolean toDmAdmin = configService.isDmAdminEventOn(imageEvent);
            String recipients = configService.describeDmRecipientsFor(creator, toDmCreator, toDmAdmin);
            if (!toDmCreator && !toDmAdmin) {
                return SendResult.skipped("跳过：新建单据图片私信已关闭", recipients);
            }
            FeishuPmcNotifyConfigService.ImageSendOutcome out =
                    configService.resendCreatedMaterialImage(row.getFormNo(), false, toDmCreator, toDmAdmin);
            if (out.isOk()) {
                return SendResult.ok(out.getMessage(), recipients);
            }
            if (out.isUnusableOnly()) {
                return SendResult.skipped(out.getMessage(), recipients);
            }
            return SendResult.fail(
                    StringUtils.hasText(out.getMessage()) ? out.getMessage() : "图片私信失败",
                    recipients);
        }

        if (!StringUtils.hasText(payload)) {
            return SendResult.fail("payload 为空");
        }

        if (CHANNEL_DM_CREATOR.equals(channel)) {
            String recipients = configService.describeCreatorRecipient(creator);
            String block = configService.creatorDmBlockReason(creator, row.getEventKey());
            if (StringUtils.hasText(block)) {
                return SendResult.skipped("跳过：" + block, recipients);
            }
            FeishuPmcNotifyConfigService.AtMention creatorMention = configService.resolveCreatorMention(creator);
            if (creatorMention == null) {
                log.warn("飞书推送剔除：创建人「{}」没有 open_id，已从本次推送列表移除", creator);
                return SendResult.skipped("跳过：创建人「" + creator + "」没有 open_id", recipients);
            }
            FeishuPmcNotifyConfigService.DmFanout fan = MSG_CARD.equals(row.getMsgType())
                    ? configService.deliverCards(payload, List.of(creatorMention))
                    : configService.deliverTexts(payload, List.of(creatorMention));
            return fromFanout("已私信创建人", "创建人私信失败", fan, recipients, "");
        }

        if (CHANNEL_DM_ADMIN.equals(channel)) {
            List<String> skipped = new ArrayList<>();
            List<FeishuPmcNotifyConfigService.AtMention> admins = configService.resolveAdminRecipients(skipped);
            String recipients = configService.describeAdminRecipients();
            String skipNote = skipped.isEmpty() ? "" : String.join("；", skipped);
            if (!configService.isDmAdminEventOn(row.getEventKey())) {
                return SendResult.skipped("跳过：物料管理员私信已关闭"
                        + (StringUtils.hasText(skipNote) ? "；跳过：" + skipNote : ""), recipients);
            }
            if (admins.isEmpty()) {
                return SendResult.skipped("跳过：" + (StringUtils.hasText(skipNote)
                        ? skipNote : "无物料管理员（没有 open_id）"), recipients);
            }
            return fromFanout("物料管理员卡片私信成功", "物料管理员卡片私信失败",
                    configService.deliverCards(payload, admins), recipients, skipNote);
        }

        if (CHANNEL_DM.equals(channel)) {
            List<String> skipped = new ArrayList<>();
            boolean toCreator = configService.isDmEventOn(row.getEventKey());
            boolean toAdmin = configService.isDmAdminEventOn(row.getEventKey());
            String recipients = configService.describeDmRecipientsFor(creator, toCreator, toAdmin);
            if (!toCreator && !toAdmin) {
                return SendResult.skipped("跳过：该类私信已关闭", recipients);
            }
            List<FeishuPmcNotifyConfigService.AtMention> people =
                    configService.resolveDmRecipientsTo(creator, toCreator, toAdmin, skipped);
            String skipNote = skipped.isEmpty() ? "" : String.join("；", skipped);
            if (people.isEmpty()) {
                return SendResult.skipped("跳过：" + (StringUtils.hasText(skipNote)
                        ? skipNote : "无私信接收人（创建人/物料管理员没有 open_id）"), recipients);
            }
            FeishuPmcNotifyConfigService.DmFanout fan = MSG_CARD.equals(row.getMsgType())
                    ? configService.deliverCards(payload, people)
                    : configService.deliverTexts(payload, people);
            return fromFanout(MSG_CARD.equals(row.getMsgType()) ? "卡片私信成功" : "私信成功",
                    MSG_CARD.equals(row.getMsgType()) ? "卡片私信失败" : "私信失败",
                    fan, recipients, skipNote);
        }

        // group_text / 其它文本
        String recipients = configService.describeGroupRecipients();
        int expected = configService.selectedChatIds().size();
        if (expected <= 0) {
            return SendResult.fail("无勾选推送群", recipients);
        }
        if (!configService.shouldPushText()) {
            return SendResult.fail("群文字通道未启用", recipients);
        }
        int sent = configService.sendOutthGroupText(payload);
        if (sent >= expected) {
            return SendResult.ok("群文本成功 sent=" + sent + "/" + expected, recipients);
        }
        return SendResult.fail("群文本未全部成功 sent=" + sent + "/" + expected, recipients);
    }

    /** 没有 open_id、或 open_id 不属于当前应用的人已剔除；只有其余人真正发送失败才算失败。 */
    private SendResult fromFanout(String okPrefix, String failPrefix,
                                  FeishuPmcNotifyConfigService.DmFanout fan,
                                  String recipients, String skipNote) {
        String skipSuffix = StringUtils.hasText(skipNote) ? "；跳过：" + skipNote : "";
        String dropSuffix = fan != null && StringUtils.hasText(fan.getDroppedDetail())
                ? "；剔除：" + fan.getDroppedDetail() : "";
        if (fan != null && fan.getFailed() == 0 && fan.getSent() > 0) {
            return SendResult.ok(okPrefix + " sent=" + fan.getSent() + dropSuffix + skipSuffix, recipients);
        }
        if (fan == null || fan.getFailed() == 0) {
            String why = fan != null && StringUtils.hasText(fan.getDroppedDetail())
                    ? fan.getDroppedDetail()
                    : (StringUtils.hasText(skipNote) ? skipNote : "没有可用 open_id");
            return SendResult.skipped("跳过：" + why, recipients);
        }
        return SendResult.fail(failPrefix + " sent=" + fan.getSent()
                + " 失败=" + fan.getFailedDetail() + dropSuffix + skipSuffix, recipients);
    }

    /**
     * 推送记录分页（&lt;3s）：不返回 payload_text；有界 COUNT；OFFSET/FETCH。
     */
    public Map<String, Object> listHistory(String channel, String status, String formNo,
                                           String eventKey, int page, int size) {
        return listHistory(channel, status, formNo, eventKey, page, size, null);
    }

    public Map<String, Object> listHistory(String channel, String status, String formNo,
                                           String eventKey, int page, int size, String bizType) {
        int pageNo = LogQuerySupport.pageNo(page);
        int pageSize = LogQuerySupport.pageSize(size);
        long offset = LogQuerySupport.offset(pageNo, pageSize);

        StringBuilder where = new StringBuilder(" WHERE 1=1 ");
        List<Object> args = new ArrayList<>();
        if (StringUtils.hasText(bizType)) {
            where.append(" AND biz_type = ? ");
            args.add(bizType.trim());
        }
        if (StringUtils.hasText(channel)) {
            where.append(" AND channel = ? ");
            args.add(channel.trim());
        }
        if (StringUtils.hasText(status)) {
            where.append(" AND status = ? ");
            args.add(status.trim());
        }
        if (StringUtils.hasText(formNo)) {
            where.append(" AND form_no LIKE ? ");
            args.add(formNo.trim() + "%");
        }
        if (StringUtils.hasText(eventKey)) {
            where.append(" AND event_key = ? ");
            args.add(eventKey.trim());
        }

        boolean noFilter = args.isEmpty();
        long total;
        boolean truncated;
        if (noFilter) {
            total = LogQuerySupport.approxRows(dataSource, "feishu_push_outbox");
            truncated = true;
        } else {
            long[] capped = LogQuerySupport.countCapped(
                    dataSource, "dbo.feishu_push_outbox t" + where, args.toArray());
            total = capped[0];
            truncated = capped[1] == 1L;
        }

        String cols = "id, biz_type, event_key, form_no, channel, msg_type, creator_username, "
                + "recipients, status, retry_count, last_error, result_detail, sent_at, created_at";
        List<Map<String, Object>> rows = LogQuerySupport.pageByIdDesc(
                dataSource, "feishu_push_outbox", cols, where.toString(),
                offset, pageSize, args.toArray());

        List<Map<String, Object>> list = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", row.get("id"));
            m.put("bizType", row.get("biz_type"));
            m.put("eventKey", row.get("event_key"));
            m.put("formNo", row.get("form_no"));
            String ch = row.get("channel") == null ? null : String.valueOf(row.get("channel"));
            m.put("channel", ch);
            m.put("channelLabel", channelLabel(ch));
            m.put("msgType", row.get("msg_type"));
            m.put("creatorUsername", row.get("creator_username"));
            m.put("recipients", row.get("recipients"));
            m.put("status", row.get("status"));
            m.put("retryCount", row.get("retry_count"));
            m.put("lastError", row.get("last_error"));
            m.put("resultDetail", row.get("result_detail"));
            m.put("sentAt", row.get("sent_at"));
            m.put("createdAt", row.get("created_at"));
            list.add(m);
        }
        return LogQuerySupport.pageResult(pageNo, pageSize, total, truncated, list);
    }

    /** 推送正文按需加载（图片通道仅存 hint，预览走重渲染接口） */
    public Map<String, Object> getHistoryDetail(long id) {
        List<Map<String, Object>> rows = LogQuerySupport.queryMaps(dataSource,
                "SELECT TOP 1 id, biz_type, channel, event_key, form_no, status, recipients, result_detail, "
                        + "last_error, payload_text, created_at, sent_at "
                        + "FROM dbo.feishu_push_outbox WHERE id = ?",
                id);
        if (rows.isEmpty()) return null;
        Map<String, Object> row = rows.get(0);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", row.get("id"));
        m.put("bizType", row.get("biz_type"));
        String ch = row.get("channel") == null ? null : String.valueOf(row.get("channel"));
        m.put("channel", ch);
        m.put("channelLabel", channelLabel(ch));
        m.put("eventKey", row.get("event_key"));
        m.put("formNo", row.get("form_no"));
        m.put("status", row.get("status"));
        m.put("recipients", row.get("recipients"));
        m.put("resultDetail", row.get("result_detail"));
        m.put("lastError", row.get("last_error"));
        String payload = row.get("payload_text") == null ? null : String.valueOf(row.get("payload_text"));
        m.put("payloadText", payload);
        m.put("createdAt", row.get("created_at"));
        m.put("sentAt", row.get("sent_at"));
        boolean imageChannel = CHANNEL_IMAGE.equalsIgnoreCase(ch) || CHANNEL_DM_IMAGE.equalsIgnoreCase(ch);
        boolean imageHint = isCreatedMaterialImageHint(payload);
        boolean canPreview = (imageChannel || imageHint)
                && row.get("form_no") != null
                && StringUtils.hasText(String.valueOf(row.get("form_no")));
        m.put("payloadKind", canPreview ? "image" : "text");
        m.put("canPreviewImage", canPreview);
        return m;
    }

    /**
     * 按 outbox 记录重渲染物料表 PNG；非图片类记录返回 null。
     */
    public byte[] renderHistoryPreviewPng(long id) {
        Map<String, Object> detail = getHistoryDetail(id);
        if (detail == null) {
            throw new IllegalArgumentException("记录不存在");
        }
        if (!Boolean.TRUE.equals(detail.get("canPreviewImage"))) {
            return null;
        }
        Object formNo = detail.get("formNo");
        return configService.renderCreatedMaterialImagePng(
                formNo == null ? null : String.valueOf(formNo));
    }

    /**
     * 直写一条「已跳过」记录（私信开关关闭 / 收件人缺 open_id 等）。
     * 跳过是终态：status=skipped、不重试、不告警，结果写 result_detail 而非 last_error。
     */
    public Long recordSkipped(String eventKey, String formNo, String channel, String msgType,
                              String payloadText, String creatorUsername, String reason) {
        try {
            FeishuPushOutbox row = new FeishuPushOutbox();
            row.setBizType(BIZ_OUTTH_FORM);
            row.setEventKey(eventKey);
            row.setFormNo(formNo);
            row.setChannel(normalizeChannel(channel));
            row.setMsgType(StringUtils.hasText(msgType) ? msgType.trim() : MSG_TEXT);
            row.setPayloadText(payloadText);
            row.setCreatorUsername(trimTo(creatorUsername, 128));
            row.setRecipients("");
            row.setResultDetail(trimTo("跳过：" + (StringUtils.hasText(reason) ? reason.trim() : "未知原因"), 2000));
            row.setLastError(null);
            row.setStatus(STATUS_SKIPPED);
            row.setRetryCount(0);
            row.setMaxRetry(MAX_RETRY);
            row.setDedupeKey("skip|" + UUID.randomUUID().toString().replace("-", ""));
            LocalDateTime now = beijingNow();
            row.setCreatedAt(now);
            row.setUpdatedAt(now);
            outboxMapper.insert(row);
            return row.getId();
        } catch (Exception e) {
            log.warn("飞书推送跳过记录失败 channel={} event={}: {}", channel, eventKey, e.getMessage());
            return null;
        }
    }

    /**
     * 直写一条已完成记录（测试发送等不经消费者的场景）。
     */
    public Long recordDirect(String bizType, String eventKey, String formNo, String channel,
                             String msgType, String payloadText, String creatorUsername,
                             String recipients, boolean ok, String detail) {
        try {
            FeishuPushOutbox row = new FeishuPushOutbox();
            row.setBizType(StringUtils.hasText(bizType) ? bizType.trim() : BIZ_OUTTH_FORM);
            row.setEventKey(eventKey);
            row.setFormNo(formNo);
            row.setChannel(normalizeChannel(channel));
            row.setMsgType(StringUtils.hasText(msgType) ? msgType.trim() : MSG_TEXT);
            row.setPayloadText(payloadText);
            row.setCreatorUsername(creatorUsername);
            row.setRecipients(trimTo(recipients, 2000));
            row.setResultDetail(trimTo(detail, 2000));
            if (!ok) {
                row.setLastError(trimTo(detail, 2000));
            }
            row.setStatus(ok ? STATUS_SENT : STATUS_FAILED);
            row.setRetryCount(0);
            row.setMaxRetry(MAX_RETRY);
            row.setDedupeKey("direct|" + UUID.randomUUID().toString().replace("-", ""));
            LocalDateTime now = beijingNow();
            row.setCreatedAt(now);
            row.setUpdatedAt(now);
            if (ok) {
                row.setSentAt(now);
            }
            outboxMapper.insert(row);
            return row.getId();
        } catch (Exception e) {
            log.warn("飞书推送直写记录失败 channel={} event={}: {}", channel, eventKey, e.getMessage());
            return null;
        }
    }

    private static String channelLabel(String channel) {
        if (!StringUtils.hasText(channel)) return "—";
        switch (channel.trim().toLowerCase()) {
            case CHANNEL_DM:
                return "私信文本";
            case CHANNEL_DM_CREATOR:
                return "创建人私信";
            case CHANNEL_DM_ADMIN:
                return "物料管理员私信";
            case CHANNEL_DM_IMAGE:
                return "私信图片";
            case CHANNEL_GROUP_TEXT:
                return "群文本";
            case CHANNEL_IMAGE:
                return "群图片";
            default:
                return channel;
        }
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
            row.setUpdatedAt(beijingNow());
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
        if (CHANNEL_GROUP_TEXT.equals(c) || CHANNEL_DM.equals(c) || CHANNEL_DM_CREATOR.equals(c)
                || CHANNEL_DM_ADMIN.equals(c) || CHANNEL_IMAGE.equals(c) || CHANNEL_DM_IMAGE.equals(c)) {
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
        final boolean skip;
        final String message;
        final String recipients;

        private SendResult(boolean ok, boolean skip, String message, String recipients) {
            this.ok = ok;
            this.skip = skip;
            this.message = message;
            this.recipients = recipients;
        }

        static SendResult ok(String message) {
            return new SendResult(true, false, message, null);
        }

        static SendResult ok(String message, String recipients) {
            return new SendResult(true, false, message, recipients);
        }

        static SendResult fail(String message) {
            return new SendResult(false, false, message, null);
        }

        static SendResult fail(String message, String recipients) {
            return new SendResult(false, false, message, recipients);
        }

        static SendResult skipped(String message) {
            return new SendResult(false, true, message, null);
        }

        static SendResult skipped(String message, String recipients) {
            return new SendResult(false, true, message, recipients);
        }
    }
}
