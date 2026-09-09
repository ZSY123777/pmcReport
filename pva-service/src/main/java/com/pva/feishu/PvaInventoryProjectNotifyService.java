package com.pva.feishu;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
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

    private final PvaFeishuNotifyClient feishuClient;
    private final PvaFeishuUserIdRepository userIdRepository;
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

    @Value("${feishu.inventory-notify.app-id:}")
    private String notifyAppId;

    @Value("${feishu.inventory-notify.app-secret:}")
    private String notifyAppSecret;

    public PvaInventoryProjectNotifyService(PvaFeishuNotifyClient feishuClient,
                                           PvaFeishuUserIdRepository userIdRepository) {
        this.feishuClient = feishuClient;
        this.userIdRepository = userIdRepository;
    }

    public void notifyMcTransferAsync(String submitter, String materialNo, String newProjectName,
                                      String oldMc, String newMc) {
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
        if (!PvaFeishuNotifyClient.mcHolderChanged(oldMc, newMc)) {
            log.info("库存 MC 未变化，跳过飞书推送 material={} oldMc={} newMc={}",
                    materialNo, oldMc, newMc);
            return;
        }
        final String who = isBlank(submitter) ? "—" : submitter.trim();
        final String material = isBlank(materialNo) ? "—" : materialNo.trim();
        final String project = isBlank(newProjectName) ? "—" : newProjectName.trim();
        final Set<String> notifyMcNames = PvaFeishuNotifyClient.mcNamesToNotify(oldMc, newMc);
        Map<String, String> openIds = new LinkedHashMap<String, String>();
        for (String mcName : notifyMcNames) {
            openIds = userIdRepository.withDbOpenId(openIds, mcName);
        }
        final Map<String, String> atMentions = openIds;
        final String notifyMcLabel = String.join("、", notifyMcNames);
        final String dmText = "【库存项目变更】\nMC：" + who
                + "\n变更 物料号：" + material
                + "\n至项目：" + project
                + "\n变更至MC: " + notifyMcLabel;
        log.info("准备推送库存 MC 变更飞书私信 material={} project={} notifyMc={}",
                material, project, notifyMcLabel);
        executor.execute(() -> {
            for (String mcName : notifyMcNames) {
                String openId = PvaFeishuNotifyClient.resolveOpenId(mcName, atMentions);
                if (openId.isEmpty()) {
                    log.warn("库存 MC 变更跳过私信：file_vault_user 未配置 MC={} 的 userid", mcName);
                    continue;
                }
                boolean dmOk = feishuClient.sendTextToUser(appId, appSecret, openId, dmText);
                if (dmOk) {
                    log.info("库存 MC 变更私信已发送 mc={} openId={}", mcName, openId);
                } else {
                    log.warn("库存 MC 变更飞书私信失败 material={} project={} mc={} openId={} "
                            + "（请确认 userid 为私聊机器人应用下的 open_id）",
                            material, project, mcName, openId);
                }
            }
        });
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
