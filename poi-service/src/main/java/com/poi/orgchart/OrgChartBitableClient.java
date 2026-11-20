package com.poi.orgchart;

import cn.hutool.http.HttpRequest;
import cn.hutool.http.HttpResponse;
import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 组织架构图 · 飞书多维表格读写。
 *
 * 只做最小能力：列表 / 新增 / 更新 / 删除行。飞书是唯一真源，本类不做本地缓存落库。
 * 接口文档：https://open.feishu.cn/document/server-docs/docs/bitable-v1/app-table-record/list
 */
@Slf4j
@Service
public class OrgChartBitableClient {

    private static final String TOKEN_URL =
            "https://open.feishu.cn/open-apis/auth/v3/tenant_access_token/internal";
    private static final String BASE_URL = "https://open.feishu.cn/open-apis/bitable/v1/apps/%s/tables/%s";
    private static final String RECORDS_URL = BASE_URL + "/records";
    private static final String RECORDS_BATCH_CREATE = BASE_URL + "/records/batch_create";
    private static final String RECORDS_BATCH_UPDATE = BASE_URL + "/records/batch_update";
    private static final String RECORDS_BATCH_DELETE = BASE_URL + "/records/batch_delete";
    private static final String TABLES_URL = "https://open.feishu.cn/open-apis/bitable/v1/apps/%s/tables";

    @Autowired
    private OrgChartProperties properties;

    private String cachedToken = "";
    private long tokenExpireAt = 0;

    private final AtomicReference<String> resolvedTableId = new AtomicReference<>("");

    /** 配置齐全即视为可用 */
    public boolean isReady() {
        return properties.isReady();
    }

    /** 表格不可用时的原因（直接给页面展示） */
    public String unavailableReason() {
        return properties.missingConfigHint();
    }

    /**
     * 拉取全部数据行（自动翻页）。
     *
     * @return 飞书记录列表，元素含 record_id 与 fields
     */
    public JSONArray listRecords() {
        String token = tenantToken();
        String tableId = resolveTableId(token);
        JSONArray all = new JSONArray();
        String pageToken = "";
        for (int page = 0; page < 50; page++) {
            String url = String.format(RECORDS_URL, properties.getAppToken().trim(), tableId)
                    + "?page_size=500";
            if (StringUtils.hasText(pageToken)) {
                url += "&page_token=" + pageToken;
            }
            JSONObject json = get(url, token, "list_records");
            if (json == null) {
                return all;
            }
            JSONObject data = json.getJSONObject("data");
            if (data == null) {
                return all;
            }
            JSONArray items = data.getJSONArray("items");
            if (items != null) {
                all.addAll(items);
            }
            if (!data.getBooleanValue("has_more")) {
                break;
            }
            pageToken = data.getString("page_token");
            if (!StringUtils.hasText(pageToken)) {
                break;
            }
        }
        return all;
    }

    /** 新增一行，返回 record_id；失败返回 null */
    public String createRecord(JSONObject fields) {
        String token = tenantToken();
        String tableId = resolveTableId(token);
        JSONObject record = new JSONObject();
        record.put("fields", fields);
        JSONArray records = new JSONArray();
        records.add(record);
        JSONObject body = new JSONObject();
        body.put("records", records);
        JSONObject json = post(String.format(RECORDS_BATCH_CREATE, properties.getAppToken().trim(), tableId),
                body, token, "batch_create");
        if (json == null) {
            return null;
        }
        JSONObject data = json.getJSONObject("data");
        JSONArray created = data == null ? null : data.getJSONArray("records");
        if (created == null || created.isEmpty()) {
            return null;
        }
        return created.getJSONObject(0).getString("record_id");
    }

    /** 更新一行（按 record_id 局部覆盖） */
    public boolean updateRecord(String recordId, JSONObject fields) {
        if (!StringUtils.hasText(recordId)) {
            return false;
        }
        String token = tenantToken();
        String tableId = resolveTableId(token);
        JSONObject record = new JSONObject();
        record.put("record_id", recordId.trim());
        record.put("fields", fields);
        JSONArray records = new JSONArray();
        records.add(record);
        JSONObject body = new JSONObject();
        body.put("records", records);
        return post(String.format(RECORDS_BATCH_UPDATE, properties.getAppToken().trim(), tableId),
                body, token, "batch_update") != null;
    }

    /** 删除若干行 */
    public boolean deleteRecords(java.util.List<String> recordIds) {
        if (recordIds == null || recordIds.isEmpty()) {
            return true;
        }
        String token = tenantToken();
        String tableId = resolveTableId(token);
        JSONObject body = new JSONObject();
        body.put("records", recordIds);
        return post(String.format(RECORDS_BATCH_DELETE, properties.getAppToken().trim(), tableId),
                body, token, "batch_delete") != null;
    }

    /** 下载附件（头像）字节流；失败返回 null */
    public byte[] downloadMedia(String fileToken) {
        if (!StringUtils.hasText(fileToken)) {
            return null;
        }
        try {
            String token = tenantToken();
            String url = "https://open.feishu.cn/open-apis/drive/v1/medias/" + fileToken.trim() + "/download";
            try (HttpResponse response = HttpRequest.get(url)
                    .header("Authorization", "Bearer " + token)
                    .timeout(30000)
                    .execute()) {
                if (response.getStatus() == 200) {
                    return response.bodyBytes();
                }
                log.debug("组织架构图下载附件失败 fileToken={} status={}", fileToken, response.getStatus());
                return null;
            }
        } catch (Exception e) {
            log.debug("组织架构图下载附件异常 fileToken={}: {}", fileToken, e.getMessage());
            return null;
        }
    }

    /** 直接取公开/临时图片地址的字节流；失败返回 null */
    public byte[] fetchUrlBytes(String url) {
        if (!StringUtils.hasText(url)) {
            return null;
        }
        try (HttpResponse response = HttpRequest.get(url.trim()).timeout(20000).execute()) {
            if (response.getStatus() == 200) {
                return response.bodyBytes();
            }
            return null;
        } catch (Exception e) {
            log.debug("组织架构图取头像地址失败: {}", e.getMessage());
            return null;
        }
    }

    // ── 内部 ──────────────────────────────────────────────

    private String resolveTableId(String token) {
        if (StringUtils.hasText(properties.getTableId())) {
            return properties.getTableId().trim();
        }
        String cached = resolvedTableId.get();
        if (StringUtils.hasText(cached)) {
            return cached;
        }
        String want = properties.getTableName();
        if (!StringUtils.hasText(want)) {
            throw new IllegalStateException("未配置数据表 id 或名称");
        }
        JSONObject json = get(String.format(TABLES_URL, properties.getAppToken().trim()) + "?page_size=100",
                token, "list_tables");
        if (json == null) {
            throw new IllegalStateException("读取飞书数据表列表失败，请检查应用权限与 base token");
        }
        JSONArray items = json.getJSONObject("data") == null
                ? null
                : json.getJSONObject("data").getJSONArray("items");
        if (items == null || items.isEmpty()) {
            throw new IllegalStateException("飞书 base 内没有可访问的数据表");
        }
        String wanted = want.trim();
        for (int i = 0; i < items.size(); i++) {
            JSONObject item = items.getJSONObject(i);
            if (item == null) {
                continue;
            }
            if (wanted.equals(item.getString("name"))) {
                String id = item.getString("table_id");
                if (StringUtils.hasText(id)) {
                    resolvedTableId.set(id);
                    log.info("组织架构图：已解析飞书数据表 tableId={} name={}", id, wanted);
                    return id;
                }
            }
        }
        if (items.size() == 1) {
            String id = items.getJSONObject(0).getString("table_id");
            if (StringUtils.hasText(id)) {
                resolvedTableId.set(id);
                log.info("组织架构图：数据表名为「{}」未命中，使用 base 内唯一表 tableId={}", wanted, id);
                return id;
            }
        }
        throw new IllegalStateException("飞书 base 内未找到名为「" + wanted + "」的数据表（共 "
                + items.size() + " 张），请配置 ORG_CHART_TABLE_ID");
    }

    /** 供同包内的通讯录客户端复用同一个 tenant_access_token */
    public String tenantToken() {
        long now = Instant.now().getEpochSecond();
        if (StringUtils.hasText(cachedToken) && now < tokenExpireAt - 60) {
            return cachedToken;
        }
        JSONObject req = new JSONObject();
        req.put("app_id", properties.resolveAppId());
        req.put("app_secret", properties.resolveAppSecret());
        try (HttpResponse response = HttpRequest.post(TOKEN_URL)
                .body(req.toJSONString())
                .timeout(30000)
                .execute()) {
            JSONObject json = JSON.parseObject(response.body());
            if (json == null || json.getIntValue("code") != 0) {
                log.warn("组织架构图：获取 tenant_access_token 失败 appId={} resp={}",
                        properties.maskAppId(), response.body());
                throw new IllegalStateException("获取飞书 tenant_access_token 失败，请检查 AppId/Secret");
            }
            String token = json.getString("tenant_access_token");
            int expire = json.getIntValue("expire");
            cachedToken = token;
            tokenExpireAt = now + Math.max(expire, 300);
            return token;
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            log.warn("组织架构图：获取 tenant_access_token 异常: {}", e.getMessage());
            throw new IllegalStateException("连接飞书失败：" + e.getMessage());
        }
    }

    private JSONObject get(String url, String token, String action) {
        try (HttpResponse response = HttpRequest.get(url)
                .header("Authorization", "Bearer " + token)
                .timeout(30000)
                .execute()) {
            return check(action, response.body());
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            log.warn("组织架构图：{} 异常 {}", action, e.getMessage());
            throw new IllegalStateException("调用飞书 " + action + " 失败：" + e.getMessage());
        }
    }

    private JSONObject post(String url, JSONObject body, String token, String action) {
        try (HttpResponse response = HttpRequest.post(url)
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json; charset=utf-8")
                .body(body.toJSONString())
                .timeout(30000)
                .execute()) {
            return check(action, response.body());
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            log.warn("组织架构图：{} 异常 {}", action, e.getMessage());
            throw new IllegalStateException("调用飞书 " + action + " 失败：" + e.getMessage());
        }
    }

    private JSONObject check(String action, String body) {
        JSONObject json = JSON.parseObject(body);
        if (json == null || json.getIntValue("code") != 0) {
            String snippet = body == null ? "" : body.trim();
            if (snippet.length() > 600) {
                snippet = snippet.substring(0, 600) + "…";
            }
            log.warn("组织架构图：飞书 {} 失败 appId={} resp={}", action, properties.maskAppId(), snippet);
            throw new IllegalStateException(humanError(action, snippet));
        }
        return json;
    }

    /** 把飞书常见报错翻成可操作的中文 */
    private String humanError(String action, String snippet) {
        if (snippet.contains("99991672") || snippet.contains("bitable:app")) {
            return "飞书应用没有多维表格权限：请在开放平台为应用开通 bitable:app 并发布版本，"
                    + "同时确认该应用对该 base 有编辑权限";
        }
        if (snippet.contains("91402") || snippet.contains("NOTEXIST")) {
            return "飞书表格不存在或应用无权限：请核对 ORG_CHART_APP_TOKEN / ORG_CHART_TABLE_ID";
        }
        if (snippet.contains("1254045") || snippet.contains("FieldNameNotFound")) {
            return "飞书表头与配置的列名不一致：请核对「部门 / 小组 / 角色 / 姓名 / DL / 待入职 / 备注」等列名，"
                    + "或改配置 org-chart.field-*";
        }
        if (snippet.contains("1254014") || snippet.contains("TextFieldConvFail")) {
            return "写入飞书的字段类型不匹配：人员单选列请改成「文本」，或把 DL / 待入职 设为复选框";
        }
        return "飞书 " + action + " 失败：" + snippet;
    }
}
