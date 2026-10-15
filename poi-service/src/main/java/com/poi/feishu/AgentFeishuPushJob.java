package com.poi.feishu;

import com.poi.agent.FluxMaterialStockAgentImportService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;

/**
 * Agent 导出成功后由 poi-service 自动推飞书，不依赖前端轮询；
 * 同调度顺带把 WMS材料库存导出（新）导入材料库存库。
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

    @Autowired(required = false)
    private FluxMaterialStockAgentImportService fluxMaterialStockAgentImportService;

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

    /** 兜底扫描：Agent 写库 SUCCESS 后约 8 秒内推飞书；并联动导入材料库存。 */
    public void pushExportedFiles() {
        if (fluxMaterialStockAgentImportService != null) {
            try {
                fluxMaterialStockAgentImportService.importPendingSuccessCommands();
            } catch (Exception e) {
                log.warn("材料库存联动扫描失败: {}", e.getMessage());
            }
        }
        if (feishuProperties == null
                || feishuProperties.getAgentPush() == null
                || !feishuProperties.getAgentPush().isEnabled()) {
            return;
        }
        agentFeishuFileService.pushPendingSuccessCommands();
    }
}
