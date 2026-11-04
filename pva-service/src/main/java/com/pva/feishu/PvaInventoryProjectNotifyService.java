package com.pva.feishu;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.annotation.PostConstruct;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 库存 MC 变更飞书私信推送。
 * 收件人 open_id 来自 file_vault_user.userid（按 MC 姓名 = username 查人）。
 */
@Service
public class PvaInventoryProjectNotifyService {

    private static final Logger log = LoggerFactory.getLogger(PvaInventoryProjectNotifyService.class);
    private static final int MAX_DETAIL_LINES = 30;

    private final PvaFeishuNotifyClient feishuClient;
    private final PvaFeishuUserIdRepository userIdRepository;
    private final PvaFeishuProjectChangeBitableWriter bitableWriter;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "pva-feishu-notify");
        t.setDaemon(true);
        return t;
    });

    @Value("${feishu.app-id:}")
    private String defaultAppId;

    @Value("${feishu.app-secret:}")
    private String defaultAppSecret;

    /** 是否发 MC/PC 私聊（false 时仍可在配置飞书凭证后写多维表格） */
    @Value("${feishu.inventory-notify.enabled:true}")
    private boolean dmEnabled;

    @Value("${feishu.inventory-notify.attach-table-image:true}")
    private boolean attachTableImage;

    @Value("${feishu.inventory-notify.app-id:}")
    private String notifyAppId;

    @Value("${feishu.inventory-notify.app-secret:}")
    private String notifyAppSecret;

    public PvaInventoryProjectNotifyService(PvaFeishuNotifyClient feishuClient,
                                           PvaFeishuUserIdRepository userIdRepository,
                                           PvaFeishuProjectChangeBitableWriter bitableWriter) {
        this.feishuClient = feishuClient;
        this.userIdRepository = userIdRepository;
        this.bitableWriter = bitableWriter;
    }

    @PostConstruct
    void logFeishuNotifyStartup() {
        String appId = resolveNotifyAppId();
        boolean credOk = !isBlank(appId) && !isBlank(resolveNotifyAppSecret());
        log.info("库存项目变更通知：多维表格={} 私聊={} 飞书凭证={} appId={}",
                bitableWriter.isEnabled() ? "开" : "关",
                dmEnabled ? "开" : "关",
                credOk ? "已配置" : "未配置(本地请填 部署脚本/scripts/local-app-secrets.env 中 FEISHU_DM_* 或 FEISHU_APP_*)",
                maskAppId(appId));
    }

    public static final class McTransferItem {
        public String submitUser;
        public String materialNo;
        public String projectNo;
        public String projectName;
        public String oldMc;
        public String newMc;
        public String oldPc;
        public String pc;
        /** 原材料 / 半成品 / 成品 / PIC 等，用于区分 MC/PC 收件人 */
        public String stockKind;
        public boolean opo;
        /** 提交/变更时间（毫秒），写入多维表格「变更时间」 */
        public long changeTimeMs;
    }

    public void notifyMcTransferAsync(String submitter, String materialNo, String newProjectName,
                                      String oldMc, String newMc) {
        McTransferItem item = new McTransferItem();
        item.submitUser = submitter;
        item.materialNo = materialNo;
        item.projectName = newProjectName;
        item.oldMc = oldMc;
        item.newMc = newMc;
        List<McTransferItem> one = new ArrayList<McTransferItem>();
        one.add(item);
        notifyMcTransferBatchAsync(submitter, one);
    }

    /** 项目变更：写多维表格 + 按 MC/PC 发私聊。 */
    public void notifyMcTransferBatchAsync(String submitter, List<McTransferItem> items) {
        if (items == null || items.isEmpty()) {
            return;
        }
        if (!bitableWriter.isEnabled() && !dmEnabled) {
            log.info("多维表格与私聊均已关闭，跳过项目变更通知");
            return;
        }
        final String appId = resolveNotifyAppId();
        final String appSecret = resolveNotifyAppSecret();
        if (isBlank(appId) || isBlank(appSecret)) {
            log.warn("飞书 App 未配置，无法写多维表格/私聊。本地：复制 部署脚本/scripts/local-app-secrets.env.example "
                    + "为 local-app-secrets.env，填写 FEISHU_DM_APP_ID、FEISHU_DM_APP_SECRET（或与线上一致的 FEISHU_APP_*）后重启 pva");
            return;
        }
        List<McTransferItem> changed = new ArrayList<McTransferItem>();
        for (McTransferItem item : items) {
            if (item != null) {
                changed.add(item);
            }
        }
        if (changed.isEmpty()) {
            return;
        }
        LinkedHashMap<String, List<McTransferItem>> byRecipient = groupItemsByRecipient(changed);
        final String who = resolveSubmitter(submitter, changed);
        final long changeTimeMs = System.currentTimeMillis();
        for (McTransferItem item : changed) {
            if (item != null && item.changeTimeMs <= 0) {
                item.changeTimeMs = changeTimeMs;
            }
        }
        final boolean sendDm = dmEnabled;
        log.info("准备推送库存项目变更 lines={} bitable={} dm={} dmRecipients={} appId={}",
                changed.size(), bitableWriter.isEnabled(), sendDm, byRecipient.keySet(), maskAppId(appId));
        executor.execute(() -> {
            if (bitableWriter.isEnabled()) {
                try {
                    bitableWriter.appendChanges(appId, appSecret, changed);
                } catch (Exception ex) {
                    log.warn("飞书多维表格写入失败: {}", ex.getMessage());
                }
            }
            if (!sendDm) {
                return;
            }
            if (byRecipient.isEmpty()) {
                log.info("无私信收件人（MC/PC 未匹配），已跳过私聊");
                return;
            }
            LinkedHashMap<String, RecipientDelivery> byOpenId = new LinkedHashMap<String, RecipientDelivery>();
            for (Map.Entry<String, List<McTransferItem>> entry : byRecipient.entrySet()) {
                String recipientName = entry.getKey();
                PvaFeishuUserIdRepository.OpenIdLookup lookup = userIdRepository.lookupOpenId(recipientName);
                if (!lookup.isOk()) {
                    log.warn("库存项目变更跳过收件人 {}：{}", recipientName, lookup.skipReason);
                    continue;
                }
                RecipientDelivery delivery = byOpenId.get(lookup.openId);
                if (delivery == null) {
                    delivery = new RecipientDelivery();
                    delivery.openId = lookup.openId;
                    byOpenId.put(lookup.openId, delivery);
                }
                delivery.labels.add(recipientName);
                mergeRecipientItems(delivery.items, entry.getValue());
            }
            if (byOpenId.isEmpty()) {
                log.warn("库存项目变更无有效 open_id 收件人，请核对 file_vault_user.username 与项目 MC/PC 姓名、userid 须 ou_ 且与 inventory-notify 机器人同应用");
                return;
            }
            for (RecipientDelivery delivery : byOpenId.values()) {
                String label = String.join("/", delivery.labels);
                List<McTransferItem> slice = dedupeItems(delivery.items);
                String text = buildBatchMessage(who, slice);
                if (feishuClient.sendTextToUser(appId, appSecret, delivery.openId, text)) {
                    log.info("库存项目变更文字通知已发送 recipients={} lines={} openId={}",
                            label, slice.size(), delivery.openId);
                } else {
                    log.warn("库存项目变更文字通知发送失败 recipients={} openId={}", label, delivery.openId);
                }
                if (!attachTableImage) {
                    continue;
                }
                sendRecipientTableImage(appId, appSecret, who, slice, delivery.openId, label);
            }
            if (!attachTableImage) {
                log.info("项目变更明细表图片已跳过 attach-table-image=false");
            }
        });
    }

    /** 每条变更只进入其对应 MC/PC 收件人的列表，管理员批量提交也不会合并推给所有人。 */
    static LinkedHashMap<String, List<McTransferItem>> groupItemsByRecipient(List<McTransferItem> changed) {
        LinkedHashMap<String, List<McTransferItem>> map = new LinkedHashMap<String, List<McTransferItem>>();
        if (changed == null) {
            return map;
        }
        for (McTransferItem item : changed) {
            if (item == null) {
                continue;
            }
            Set<String> names = PvaFeishuNotifyClient.projectChangeRecipientNamesForKind(
                    item.stockKind, item.opo, item.oldMc, item.newMc, item.oldPc, item.pc);
            for (String name : names) {
                if (isBlank(name)) {
                    continue;
                }
                String key = name.trim();
                List<McTransferItem> bucket = map.get(key);
                if (bucket == null) {
                    bucket = new ArrayList<McTransferItem>();
                    map.put(key, bucket);
                }
                bucket.add(item);
            }
        }
        return map;
    }

    private static void mergeRecipientItems(List<McTransferItem> into, List<McTransferItem> add) {
        if (into == null || add == null || add.isEmpty()) {
            return;
        }
        into.addAll(add);
    }

    private static List<McTransferItem> dedupeItems(List<McTransferItem> list) {
        LinkedHashMap<String, McTransferItem> uniq = new LinkedHashMap<String, McTransferItem>();
        if (list != null) {
            for (McTransferItem item : list) {
                if (item == null) {
                    continue;
                }
                uniq.put(itemDedupeKey(item), item);
            }
        }
        return new ArrayList<McTransferItem>(uniq.values());
    }

    private static String itemDedupeKey(McTransferItem item) {
        String mat = item.materialNo == null ? "" : item.materialNo.trim();
        String proj = item.projectName == null ? "" : item.projectName.trim();
        return mat + "\u0001" + proj;
    }

    private void sendRecipientTableImage(String appId, String appSecret, String submitter,
                                         List<McTransferItem> slice, String openId, String label) {
        byte[] pngBytes;
        try {
            pngBytes = PvaInventoryProjectChangeTableImage.renderPng(submitter, slice);
        } catch (Exception ex) {
            log.warn("库存项目变更明细表图片生成失败 recipients={}: {}", label, ex.getMessage());
            return;
        }
        String imageKey = feishuClient.uploadImImage(appId, appSecret, pngBytes, "pva-inventory-change.png");
        boolean imageOk = !imageKey.isEmpty()
                && feishuClient.sendImageToUser(appId, appSecret, openId, imageKey);
        if (!imageOk) {
            String retryKey = feishuClient.uploadImImage(appId, appSecret, pngBytes, "pva-inventory-change.png");
            if (!retryKey.isEmpty()) {
                imageOk = feishuClient.sendImageToUser(appId, appSecret, openId, retryKey);
            }
        }
        if (imageOk) {
            log.info("库存项目变更明细表图片已发送 recipients={} lines={} openId={}", label, slice.size(), openId);
        } else {
            log.warn("库存项目变更明细表图片发送失败 recipients={} openId={}", label, openId);
        }
    }

    private static final class RecipientDelivery {
        private String openId;
        private final LinkedHashSet<String> labels = new LinkedHashSet<String>();
        private final List<McTransferItem> items = new ArrayList<McTransferItem>();
    }

    private static String maskAppId(String appId) {
        if (appId == null || appId.length() < 8) {
            return "—";
        }
        return appId.substring(0, 6) + "…";
    }

    static String buildBatchMessage(String submitter, List<McTransferItem> items) {
        Set<String> materials = new LinkedHashSet<String>();
        Set<String> projects = new LinkedHashSet<String>();
        Set<String> notifyMc = new LinkedHashSet<String>();
        Set<String> notifyPc = new LinkedHashSet<String>();
        for (McTransferItem item : items) {
            String mat = isBlank(item.materialNo) ? "—" : item.materialNo.trim();
            materials.add(mat);
            String proj = isBlank(item.projectName) ? "—" : item.projectName.trim();
            projects.add(proj);
            notifyMc.addAll(PvaFeishuNotifyClient.mcNamesToNotify(item.oldMc, item.newMc));
            notifyPc.addAll(PvaFeishuNotifyClient.pcNamesToNotify(item.oldPc, item.pc));
        }
        String who = isBlank(submitter) ? "—" : submitter.trim();
        String notifyMcLabel = String.join("、", notifyMc);
        String notifyPcLabel = String.join("、", notifyPc);
        StringBuilder sb = new StringBuilder();
        boolean anyOpo = false;
        for (McTransferItem item : items) {
            if (item != null && item.opo) {
                anyOpo = true;
                break;
            }
        }
        sb.append(anyOpo ? "【OPO项目变更】\n提交人：" : "【库存项目变更】\n提交人：").append(who);
        if (items.size() == 1 && projects.size() == 1) {
            McTransferItem only = items.get(0);
            sb.append("\n变更 物料号：").append(materials.iterator().next());
            sb.append("\n至项目：").append(projects.iterator().next());
            sb.append("\n变更至MC: ").append(notifyMcLabel);
            if (!notifyPc.isEmpty()) {
                sb.append("\n变更至PC: ").append(notifyPcLabel);
            }
            return sb.toString();
        }
        sb.append("\n变更至MC: ").append(notifyMcLabel);
        if (!notifyPc.isEmpty()) {
            sb.append("\n变更至PC: ").append(notifyPcLabel);
        }
        sb.append("\n共 ").append(items.size()).append(" 条物料");
        if (projects.size() == 1) {
            sb.append("\n至项目：").append(projects.iterator().next());
        }
        sb.append("\n变更 物料号：").append(String.join("、", materials));
        if (projects.size() > 1) {
            sb.append("\n明细：");
            int shown = 0;
            for (McTransferItem item : items) {
                if (shown >= MAX_DETAIL_LINES) {
                    sb.append("\n…等共 ").append(items.size()).append(" 条");
                    break;
                }
                String mat = isBlank(item.materialNo) ? "—" : item.materialNo.trim();
                String proj = isBlank(item.projectName) ? "—" : item.projectName.trim();
                sb.append("\n· ").append(mat).append(" → ").append(proj);
                shown++;
            }
        }
        return sb.toString();
    }

    private static String resolveSubmitter(String submitter, List<McTransferItem> items) {
        if (!isBlank(submitter)) {
            return submitter.trim();
        }
        for (McTransferItem item : items) {
            if (!isBlank(item.submitUser)) {
                return item.submitUser.trim();
            }
        }
        return "";
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private String resolveNotifyAppId() {
        return isBlank(notifyAppId) ? defaultAppId : notifyAppId.trim();
    }

    private String resolveNotifyAppSecret() {
        return isBlank(notifyAppSecret) ? defaultAppSecret : notifyAppSecret.trim();
    }
}
