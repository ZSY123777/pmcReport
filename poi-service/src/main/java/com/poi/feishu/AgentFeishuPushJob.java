package com.poi.feishu;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;

/**
 * Agent 导出成功后由 poi-service 自动推飞书，不依赖前端轮询。
 */
@Slf4j
@Component
public class AgentFeishuPushJob {

    @Autowired
    private AgentFeishuFileService agentFeishuFileService;

    @Autowired
    private FeishuOpenApiClient feishuOpenApiClient;

    @Autowired
    private FeishuProperties feishuProperties;

    @PostConstruct
    public void logStatus() {
        boolean pushOn = feishuProperties != null
                && feishuProperties.getAgentPush() != null
                && feishuProperties.getAgentPush().isEnabled();
        if (!pushOn) {
            log.warn("飞书 Agent 推送已暂时关闭（feishu.agent-push.enabled=false）");
            return;
        }
        if (feishuOpenApiClient.isConfigured()) {
            log.info("飞书文件推送已启用：Agent 导出 SUCCESS 后将自动发到群");
        } else {
            log.warn("飞书应用未配置 FEISHU_APP_ID / FEISHU_APP_SECRET，Agent 导出文件不会推群");
        }
    }

    /** 兜底扫描：Agent 写库 SUCCESS 后约 8 秒内推飞书。 */
    @Scheduled(fixedDelay = 8000L, initialDelay = 4000L)
    public void pushExportedFiles() {
        if (feishuProperties == null
                || feishuProperties.getAgentPush() == null
                || !feishuProperties.getAgentPush().isEnabled()) {
            return;
        }
        agentFeishuFileService.pushPendingSuccessCommands();
    }
}
