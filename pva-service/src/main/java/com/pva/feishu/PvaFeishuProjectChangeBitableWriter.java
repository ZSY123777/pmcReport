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

    @Value("${feishu.inventory-notify.bitable.app-token:LmIRbcZFWaSpfAsFBhUcVRiknXe}")
    private String appToken;

    @Value("${feishu.inventory-notify.bitable.table-id:}")
    private String tableId;

    @Value("${feishu.inventory-notify.bitable.table-name:}")
    private String tableName;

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

    @Value("${feishu.inventory-notify.bitable.field-source:来源}")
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

    public void appendChanges(String appId, String appSecret, List<PvaInventoryProjectNotifyService.McTransferItem> items) {
        if (!enabled || items == null || items.isEmpty()) {
            return;
        }
        if (isBlank(appToken)) {
            log.warn("飞书多维表格 app-token 未配置，跳过项目变更写入");
            return;
        }
        String tid = resolveTableId(appId, appSecret);
        if (isBlank(tid)) {
            log.warn("飞书多维表格 table-id 未配置且无法按 table-name 解析，跳过写入 appToken={}", appToken);
            return;
        }
        String token = feishuClient.tenantAccessTokenPublic(appId, appSecret);
        if (token.isEmpty()) {
            log.warn("飞书多维表格写入失败：无法获取 tenant_access_token");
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
            putText(fields, fieldSource, item.opo ? "OPO" : "库存");
            long changeMs = item.changeTimeMs > 0 ? item.changeTimeMs : System.currentTimeMillis();
            fields.put(fieldChangeTime, changeMs);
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
            if (postBatch(token, tid, records.subList(i, end))) {
                written += end - i;
            }
        }
        log.info("飞书多维表格已写入项目变更 {} 行 tableId={}", written, tid);
    }

    private boolean postBatch(String token, String tid, List<ObjectNode> chunk) {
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
                log.warn("飞书多维表格 batch_create 失败: {}", resp.getBody());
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
                log.warn("飞书列举多维表格失败: {}", resp.getBody());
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
                            return id;
                        }
                    }
                }
                log.warn("飞书多维表格未找到名为「{}」的数据表", want);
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
}
