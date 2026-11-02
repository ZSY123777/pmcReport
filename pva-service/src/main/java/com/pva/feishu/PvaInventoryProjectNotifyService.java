package com.pva.feishu;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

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

    @Value("${feishu.inventory-notify.enabled:true}")
    private boolean enabled;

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

    /** 一次提交合并为一张明细 PNG，按收件人各发一条图片私信。 */
    public void notifyMcTransferBatchAsync(String submitter, List<McTransferItem> items) {
        if (!enabled) {
            log.info("库存 MC 变更飞书推送已关闭");
            return;
        }
        final String appId = resolveNotifyAppId();
        final String appSecret = resolveNotifyAppSecret();
        if (isBlank(appId) || isBlank(appSecret)) {
            log.warn("飞书私聊凭证未配置，跳过库存 MC 变更推送");
            return;
        }
        if (items == null || items.isEmpty()) {
            return;
        }
        List<McTransferItem> changed = new ArrayList<McTransferItem>();
        Set<String> notifyRecipientNames = new LinkedHashSet<String>();
        for (McTransferItem item : items) {
            if (item == null) {
                continue;
            }
            changed.add(item);
            notifyRecipientNames.addAll(PvaFeishuNotifyClient.projectChangeRecipientNamesForKind(
                    item.stockKind, item.opo, item.oldMc, item.newMc, item.oldPc, item.pc));
        }
        if (changed.isEmpty() || notifyRecipientNames.isEmpty()) {
            log.info("库存项目变更无收件人，跳过飞书批量推送 count={}", items.size());
            return;
        }
        final String who = resolveSubmitter(submitter, changed);
        final long changeTimeMs = System.currentTimeMillis();
        for (McTransferItem item : changed) {
            if (item != null && item.changeTimeMs <= 0) {
                item.changeTimeMs = changeTimeMs;
            }
        }
        log.info("准备批量推送库存项目变更 lines={} recipients={} appId={}",
                changed.size(), notifyRecipientNames, maskAppId(appId));
        executor.execute(() -> {
            try {
                bitableWriter.appendChanges(appId, appSecret, changed);
            } catch (Exception ex) {
                log.warn("飞书多维表格写入失败: {}", ex.getMessage());
            }
            if (!attachTableImage) {
                log.info("项目变更明细表图片已跳过 attach-table-image=false");
                return;
            }
            byte[] pngBytes = null;
            String imageKey = "";
            try {
                pngBytes = PvaInventoryProjectChangeTableImage.renderPng(who, changed);
                imageKey = feishuClient.uploadImImage(appId, appSecret, pngBytes, "pva-inventory-change.png");
                if (imageKey.isEmpty()) {
                    log.warn("库存项目变更明细表图片上传失败，将按收件人重试上传/发送（若仍失败请查本机能否访问 open.feishu.cn）");
                }
            } catch (Exception ex) {
                log.warn("库存项目变更明细表图片生成/上传失败: {}", ex.getMessage());
            }
            final byte[] pngForRetry = pngBytes;
            if (imageKey.isEmpty() && (pngForRetry == null || pngForRetry.length == 0)) {
                return;
            }
            LinkedHashMap<String, LinkedHashSet<String>> namesByOpenId = new LinkedHashMap<String, LinkedHashSet<String>>();
            for (String recipientName : notifyRecipientNames) {
                PvaFeishuUserIdRepository.OpenIdLookup lookup = userIdRepository.lookupOpenId(recipientName);
                if (!lookup.isOk()) {
                    log.warn("库存项目变更跳过收件人 {}：{}", recipientName, lookup.skipReason);
                    continue;
                }
                namesByOpenId.computeIfAbsent(lookup.openId, k -> new LinkedHashSet<String>()).add(recipientName);
            }
            if (namesByOpenId.isEmpty()) {
                log.warn("库存项目变更无有效 open_id 收件人，请核对 file_vault_user.username 与项目 MC/PC 姓名、userid 须 ou_ 且与 inventory-notify 机器人同应用");
                return;
            }
            for (Map.Entry<String, LinkedHashSet<String>> entry : namesByOpenId.entrySet()) {
                String openId = entry.getKey();
                String label = String.join("/", entry.getValue());
                String keyToSend = imageKey;
                boolean imageOk = !keyToSend.isEmpty()
                        && feishuClient.sendImageToUser(appId, appSecret, openId, keyToSend);
                if (!imageOk && pngForRetry != null && pngForRetry.length > 0) {
                    String retryKey = feishuClient.uploadImImage(appId, appSecret, pngForRetry, "pva-inventory-change.png");
                    if (!retryKey.isEmpty()) {
                        imageOk = feishuClient.sendImageToUser(appId, appSecret, openId, retryKey);
                    }
                }
                if (imageOk) {
                    log.info("库存项目变更明细表图片已发送 recipients={} openId={}", label, openId);
                } else {
                    log.warn("库存项目变更明细表图片发送失败 recipients={} openId={}", label, openId);
                }
            }
        });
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
        sb.append("【库存项目变更】\nMC：").append(who);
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
