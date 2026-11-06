package com.pva.feishu;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import javax.annotation.PostConstruct;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 项目变更通知写入飞书多维表格（Bitable）新增行。
 * 需应用开通 bitable:app 权限，且机器人对表格有编辑权限。
 */
@Service
public class PvaFeishuProjectChangeBitableWriter {

    private static final Logger log = LoggerFactory.getLogger(PvaFeishuProjectChangeBitableWriter.class);
    private static final String RECORDS_URL =
            "https://open.feishu.cn/open-apis/bitable/v1/apps/%s/tables/%s/records/batch_create";
    private static final String TABLES_URL =
            "https://open.feishu.cn/open-apis/bitable/v1/apps/%s/tables";

    private final PvaFeishuNotifyClient feishuClient;
    private final ObjectMapper objectMapper;
    private final RestTemplate restTemplate;

    @Value("${feishu.inventory-notify.bitable.enabled:true}")
    private boolean enabled;

    @Value("${feishu.inventory-notify.bitable.app-id:}")
    private String bitableAppId;

    @Value("${feishu.inventory-notify.bitable.app-secret:}")
    private String bitableAppSecret;

    @Value("${feishu.app-id:}")
    private String defaultAppId;

    @Value("${feishu.app-secret:}")
    private String defaultAppSecret;

    @Value("${feishu.inventory-notify.app-id:}")
    private String notifyAppId;

    @Value("${feishu.inventory-notify.app-secret:}")
    private String notifyAppSecret;

    @Value("${feishu.inventory-notify.bitable.app-token:LmIRbcZFWaSpfAsFBhUcVRiknXe}")
    private String appToken;

    @Value("${feishu.inventory-notify.bitable.table-id:}")
    private String tableId;

    @Value("${feishu.inventory-notify.bitable.table-name:}")
    private String tableName;

    @Value("${feishu.inventory-notify.bitable.startup-probe:false}")
    private boolean startupProbe;

    /** 多维表格列名：谁做了本次项目变更（与库存「提交人」同源） */
    @Value("${feishu.inventory-notify.bitable.field-change-user:变更人}")
    private String fieldChangeUser;

    @Value("${feishu.inventory-notify.bitable.field-submit-user:}")
    private String fieldSubmitUserLegacy;

    @Value("${feishu.inventory-notify.bitable.field-material-no:物料号}")
    private String fieldMaterialNo;

    @Value("${feishu.inventory-notify.bitable.field-project-name:变更后项目}")
    private String fieldProjectName;

    @Value("${feishu.inventory-notify.bitable.field-new-mc:MC}")
    private String fieldNewMc;

    @Value("${feishu.inventory-notify.bitable.field-pc:PC}")
    private String fieldPc;

    @Value("${feishu.inventory-notify.bitable.field-change-time:变更时间}")
    private String fieldChangeTime;

    /** 为空则不在 API 中传该列（与 base 实际列名一致；无此列须留空） */
    @Value("${feishu.inventory-notify.bitable.field-source:}")
    private String fieldSource;

    private final AtomicReference<String> resolvedTableId = new AtomicReference<String>("");

    public PvaFeishuProjectChangeBitableWriter(PvaFeishuNotifyClient feishuClient, ObjectMapper objectMapper) {
        this.feishuClient = feishuClient;
        this.objectMapper = objectMapper;
        this.restTemplate = feishuClient.sharedRestTemplate();
    }

    public boolean isEnabled() {
        return enabled;
    }

    @PostConstruct
    void probeBitableOnStartup() {
        if (!enabled || !startupProbe) {
            return;
        }
        String appId = resolveAppId("");
        String appSecret = resolveAppSecret("");
        if (isBlank(appId) || isBlank(appSecret)) {
            log.warn("飞书多维表格启动自检：未配置 AppId/Secret（local-app-secrets.env 填 FEISHU_DM_* 或 "
                    + "FEISHU_PROJECT_CHANGE_BITABLE_APP_ID/SECRET）");
            return;
        }
        String tid = resolveTableId(appId, appSecret);
        if (isBlank(tid)) {
            log.warn("飞书多维表格启动自检：未能解析 table-id（base={} tableName={}）。"
                            + "请在开放平台为应用 {} 开通 bitable:app 并发布，或配置 FEISHU_PROJECT_CHANGE_BITABLE_TABLE_ID",
                    appToken, tableName, maskAppId(appId));
        } else {
            log.info("飞书多维表格启动自检 OK：base={} tableId={} appId={}", appToken, tid, maskAppId(appId));
        }
    }

    public void appendChanges(String fallbackAppId, String fallbackAppSecret,
                              List<PvaInventoryProjectNotifyService.McTransferItem> items) {
        if (!enabled || items == null || items.isEmpty()) {
            return;
        }
        if (isBlank(appToken)) {
            log.warn("飞书多维表格 app-token 未配置，跳过项目变更写入");
            return;
        }
        String appId = resolveAppId(fallbackAppId);
        String appSecret = resolveAppSecret(fallbackAppSecret);
        if (isBlank(appId) || isBlank(appSecret)) {
            log.warn("飞书多维表格写入跳过：App 凭证为空（配置 FEISHU_PROJECT_CHANGE_BITABLE_APP_* 或 FEISHU_DM_*）");
            return;
        }
        String tid = resolveTableId(appId, appSecret);
        if (isBlank(tid)) {
            log.warn("飞书多维表格 table-id 未配置且无法按 table-name 解析，跳过写入 appToken={} appId={}",
                    appToken, maskAppId(appId));
            return;
        }
        String token = feishuClient.tenantAccessTokenPublic(appId, appSecret);
        if (token.isEmpty()) {
            log.warn("飞书多维表格写入失败：无法获取 tenant_access_token appId={}", maskAppId(appId));
            return;
        }
        List<ObjectNode> records = new ArrayList<ObjectNode>();
        for (PvaInventoryProjectNotifyService.McTransferItem item : items) {
            if (item == null) {
                continue;
            }
            ObjectNode fields = objectMapper.createObjectNode();
            putText(fields, resolveChangeUserFieldName(), nz(item.submitUser));
            putText(fields, fieldMaterialNo, nz(item.materialNo));
            putText(fields, fieldProjectName, nz(item.projectName));
            putText(fields, fieldNewMc, nz(item.newMc));
            putText(fields, fieldPc, nz(item.pc));
            if (!isBlank(fieldSource)) {
                putText(fields, fieldSource.trim(), item.opo ? "OPO" : "库存");
            }
            if (!isBlank(fieldChangeTime)) {
                long changeMs = item.changeTimeMs > 0 ? item.changeTimeMs : System.currentTimeMillis();
                fields.put(fieldChangeTime.trim(), changeMs);
            }
            ObjectNode row = objectMapper.createObjectNode();
            row.set("fields", fields);
            records.add(row);
        }
        if (records.isEmpty()) {
            return;
        }
        int written = 0;
        for (int i = 0; i < records.size(); i += 500) {
            int end = Math.min(i + 500, records.size());
            if (postBatch(token, tid, records.subList(i, end), appId)) {
                written += end - i;
            }
        }
        log.info("飞书多维表格已写入项目变更 {} 行 tableId={} appId={}", written, tid, maskAppId(appId));
    }

    private boolean postBatch(String token, String tid, List<ObjectNode> chunk, String appIdForLog) {
        try {
            ObjectNode body = objectMapper.createObjectNode();
            body.set("records", objectMapper.valueToTree(chunk));
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.setBearerAuth(token);
            String url = String.format(RECORDS_URL, appToken.trim(), tid.trim());
            ResponseEntity<String> resp = restTemplate.postForEntity(
                    url, new HttpEntity<String>(objectMapper.writeValueAsString(body), headers), String.class);
            JsonNode root = objectMapper.readTree(resp.getBody());
            if (root == null || root.path("code").asInt(-1) != 0) {
                logFeishuApiFailure("batch_create", appIdForLog, resp.getBody());
                return false;
            }
            return true;
        } catch (Exception ex) {
            log.warn("飞书多维表格 batch_create 异常: {}", ex.getMessage());
            return false;
        }
    }

    private String resolveTableId(String appId, String appSecret) {
        if (!isBlank(tableId)) {
            return tableId.trim();
        }
        String cached = resolvedTableId.get();
        if (!isBlank(cached)) {
            return cached;
        }
        if (isBlank(tableName)) {
            return "";
        }
        String token = feishuClient.tenantAccessTokenPublic(appId, appSecret);
        if (token.isEmpty()) {
            return "";
        }
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setBearerAuth(token);
            String url = String.format(TABLES_URL, appToken.trim()) + "?page_size=100";
            ResponseEntity<String> resp = restTemplate.exchange(
                    url, HttpMethod.GET, new HttpEntity<Void>(headers), String.class);
            JsonNode root = objectMapper.readTree(resp.getBody());
            if (root == null || root.path("code").asInt(-1) != 0) {
                logFeishuApiFailure("list_tables", appId, resp.getBody());
                return "";
            }
            JsonNode items = root.path("data").path("items");
            String want = isBlank(tableName) ? "" : tableName.trim();
            if (!want.isEmpty()) {
                for (JsonNode item : items) {
                    String name = item.path("name").asText("");
                    if (want.equals(name)) {
                        String id = item.path("table_id").asText("");
                        if (!id.isEmpty()) {
                            resolvedTableId.set(id);
                            log.info("飞书多维表格已解析 table-id={} name={}", id, want);
                            return id;
                        }
                    }
                }
                log.warn("飞书多维表格未找到名为「{}」的数据表（base 内共 {} 张表）", want, items.size());
                return "";
            }
            if (items.size() == 1) {
                String id = items.get(0).path("table_id").asText("");
                if (!id.isEmpty()) {
                    log.info("飞书多维表格未配置 table-id/table-name，使用 base 内唯一数据表 {}", id);
                    resolvedTableId.set(id);
                    return id;
                }
            }
            log.warn("飞书多维表格请配置 FEISHU_PROJECT_CHANGE_BITABLE_TABLE_ID 或 TABLE_NAME（base 内有 {} 张表）",
                    items.size());
        } catch (Exception ex) {
            log.warn("飞书解析 table-id 异常: {}", ex.getMessage());
        }
        return "";
    }

    private void logFeishuApiFailure(String action, String appId, String body) {
        String snippet = body == null ? "" : body.trim();
        if (snippet.length() > 800) {
            snippet = snippet.substring(0, 800) + "…";
        }
        log.warn("飞书多维表格 {} 失败 appId={} resp={}", action, maskAppId(appId), snippet);
        if (snippet.contains("99991672") || snippet.contains("bitable:app")) {
            log.warn("飞书多维表格：应用 {} 未开通 bitable:app（或 bitable:app:readonly）权限或未发布版本。"
                            + "开放平台 → 权限管理 → 开通多维表格 → 创建版本并发布；"
                            + "并确认该应用对 base {} 有编辑权限",
                    maskAppId(appId), appToken);
        }
        if (snippet.contains("FieldNameNotFound") || snippet.contains("1254045")) {
            log.warn("飞书多维表格：列名与 base 不一致（FieldNameNotFound）。请对照表头配置 "
                    + "feishu.inventory-notify.bitable.field-*；若无「来源」列请将 field-source 留空");
        }
    }

    private String resolveAppId(String fallbackAppId) {
        if (!isBlank(bitableAppId)) {
            return bitableAppId.trim();
        }
        if (!isBlank(fallbackAppId)) {
            return fallbackAppId.trim();
        }
        if (!isBlank(notifyAppId)) {
            return notifyAppId.trim();
        }
        if (!isBlank(defaultAppId)) {
            return defaultAppId.trim();
        }
        return "";
    }

    private String resolveAppSecret(String fallbackAppSecret) {
        if (!isBlank(bitableAppSecret)) {
            return bitableAppSecret.trim();
        }
        if (!isBlank(fallbackAppSecret)) {
            return fallbackAppSecret.trim();
        }
        if (!isBlank(notifyAppSecret)) {
            return notifyAppSecret.trim();
        }
        if (!isBlank(defaultAppSecret)) {
            return defaultAppSecret.trim();
        }
        return "";
    }

    private String resolveChangeUserFieldName() {
        if (!isBlank(fieldChangeUser)) {
            return fieldChangeUser.trim();
        }
        if (!isBlank(fieldSubmitUserLegacy)) {
            return fieldSubmitUserLegacy.trim();
        }
        return "变更人";
    }

    private static void putText(ObjectNode fields, String key, String value) {
        if (key == null || key.isEmpty()) {
            return;
        }
        fields.put(key, value == null ? "" : value);
    }

    private static String nz(String v) {
        return v == null || v.trim().isEmpty() ? "—" : v.trim();
    }

    private static boolean isBlank(String v) {
        return v == null || v.trim().isEmpty();
    }

    private static String maskAppId(String appId) {
        if (appId == null || appId.length() < 8) {
            return "—";
        }
        return appId.substring(0, 6) + "…";
    }
}
