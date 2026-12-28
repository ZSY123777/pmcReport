package com.pva.arrivalplanbitable;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pva.config.ArrivalPlanBitableProperties;
import com.pva.feishu.FeishuBitableReadPacer;
import com.pva.feishu.FeishuOpenApiRetry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 飞书多维表格只读：全量拉取记录（自动翻页）。
 */
@Service
public class ArrivalPlanBitableFeishuClient {

    private static final Logger log = LoggerFactory.getLogger(ArrivalPlanBitableFeishuClient.class);
    private static final String BASE = "https://open.feishu.cn/open-apis";
    /** 翻页间隔，降低连续 list_records 触发 1254290 的概率 */
    private static final long PAGE_PAUSE_MS = 520L;

    private final ArrivalPlanBitableProperties properties;
    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(20))
            .build();

    private volatile String cachedToken = "";
    private volatile long tokenExpireAt;
    private final AtomicReference<String> resolvedTableId = new AtomicReference<>("");
    private final Object listRecordsLock = new Object();

    public ArrivalPlanBitableFeishuClient(ArrivalPlanBitableProperties properties) {
        this.properties = properties;
    }

    public List<Map<String, Object>> listAllRecords() throws Exception {
        if (!properties.isFeishuConfigured()) {
            throw new IllegalStateException("飞书多维表格未配置（app-id / secret / app-token）");
        }
        synchronized (listRecordsLock) {
            String token = tenantToken();
            String tableId = resolveTableId(token);
            String appToken = properties.getAppToken();
            List<Map<String, Object>> all = new ArrayList<>();
            String pageToken = "";
            for (int page = 0; page < 80; page++) {
                String url = BASE + "/bitable/v1/apps/" + appToken + "/tables/" + tableId
                        + "/records?page_size=500";
                if (StringUtils.hasText(pageToken)) {
                    url += "&page_token=" + pageToken;
                }
                JsonNode json = getJson(url, token);
                JsonNode data = json.path("data");
                JsonNode items = data.path("items");
                if (items.isArray()) {
                    for (JsonNode item : items) {
                        Map<String, Object> row = new LinkedHashMap<>();
                        row.put("record_id", item.path("record_id").asText(""));
                        JsonNode fields = item.path("fields");
                        Map<String, Object> f = new LinkedHashMap<>();
                        if (fields.isObject()) {
                            fields.fields().forEachRemaining(e ->
                                    f.put(e.getKey(), jsonNodeToJava(e.getValue())));
                        }
                        row.put("fields", f);
                        all.add(row);
                    }
                }
                if (!data.path("has_more").asBoolean(false)) {
                    break;
                }
                pageToken = data.path("page_token").asText("");
                if (!StringUtils.hasText(pageToken)) {
                    break;
                }
                Thread.sleep(PAGE_PAUSE_MS);
            }
            log.info("飞书到料计划多维表格拉取完成 rows={} appToken={}", all.size(), mask(appToken));
            return all;
        }
    }

    private String resolveTableId(String token) throws Exception {
        if (StringUtils.hasText(properties.getTableId())) {
            return properties.getTableId();
        }
        String cached = resolvedTableId.get();
        if (StringUtils.hasText(cached)) {
            return cached;
        }
        String appToken = properties.getAppToken();
        JsonNode json = getJson(BASE + "/bitable/v1/apps/" + appToken + "/tables?page_size=100", token);
        if (json.path("code").asInt(-1) != 0) {
            throw new IllegalStateException("读取飞书数据表列表失败：" + json.path("msg").asText());
        }
        JsonNode items = json.path("data").path("items");
        if (!items.isArray() || items.isEmpty()) {
            throw new IllegalStateException("飞书 base 内没有可访问的数据表");
        }
        String want = properties.getTableName();
        String hit = null;
        if (StringUtils.hasText(want)) {
            for (JsonNode it : items) {
                if (want.equals(it.path("name").asText())) {
                    hit = it.path("table_id").asText();
                    break;
                }
            }
        }
        if (!StringUtils.hasText(hit) && items.size() == 1) {
            hit = items.get(0).path("table_id").asText();
        }
        if (!StringUtils.hasText(hit)) {
            hit = items.get(0).path("table_id").asText();
            log.warn("飞书到料计划：未命中表名「{}」，使用第一张表 tableId={}", want, hit);
        }
        resolvedTableId.set(hit);
        log.info("飞书到料计划：解析数据表 tableId={} name={}（可在 ARRIVAL_PLAN_BITABLE_TABLE_ID 固定以减少 list_tables 调用）",
                hit, want);
        return hit;
    }

    private String tenantToken() throws Exception {
        long now = System.currentTimeMillis();
        if (StringUtils.hasText(cachedToken) && now < tokenExpireAt) {
            return cachedToken;
        }
        synchronized (this) {
            if (StringUtils.hasText(cachedToken) && now < tokenExpireAt) {
                return cachedToken;
            }
            Map<String, String> body = Map.of(
                    "app_id", properties.getAppId(),
                    "app_secret", properties.getAppSecret());
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(BASE + "/auth/v3/tenant_access_token/internal"))
                    .header("Content-Type", "application/json; charset=utf-8")
                    .timeout(Duration.ofSeconds(25))
                    .POST(HttpRequest.BodyPublishers.ofString(
                            mapper.writeValueAsString(body), StandardCharsets.UTF_8))
                    .build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            JsonNode n = mapper.readTree(resp.body());
            if (n.path("code").asInt(-1) != 0) {
                throw new IllegalStateException("飞书 tenant_access_token 失败：" + n.path("msg").asText());
            }
            cachedToken = n.path("tenant_access_token").asText("");
            int expire = n.path("expire").asInt(7200);
            tokenExpireAt = System.currentTimeMillis() + Math.max(expire - 120, 60) * 1000L;
            return cachedToken;
        }
    }

    private JsonNode getJson(String url, String token) throws Exception {
        IllegalStateException last = null;
        int max = FeishuOpenApiRetry.GET_RETRY_MAX;
        for (int attempt = 1; attempt <= max; attempt++) {
            FeishuBitableReadPacer.beforeRead();
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("Authorization", "Bearer " + token)
                    .timeout(Duration.ofSeconds(60))
                    .GET()
                    .build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            JsonNode n = mapper.readTree(resp.body());
            int code = n.path("code").asInt(-1);
            if (code == 0) {
                return n;
            }
            String msg = n.path("msg").asText("");
            if (FeishuOpenApiRetry.shouldRetryHttpGet(code) && attempt < max) {
                long waitMs = FeishuOpenApiRetry.backoffMs(attempt, code);
                log.info("飞书到料计划 GET 暂不可用，{}ms 后重试 ({}/{}): code={} msg={}",
                        waitMs, attempt, max, code, msg);
                Thread.sleep(waitMs);
                continue;
            }
            last = new IllegalStateException("飞书 list_records 失败：code=" + code + " msg=" + msg);
            break;
        }
        if (last != null) {
            throw last;
        }
        throw new IllegalStateException("飞书 GET 失败：" + url);
    }

    private static Object jsonNodeToJava(JsonNode n) {
        if (n == null || n.isNull()) {
            return null;
        }
        if (n.isTextual()) {
            return n.asText();
        }
        if (n.isNumber()) {
            return n.numberValue();
        }
        if (n.isBoolean()) {
            return n.asBoolean();
        }
        if (n.isArray()) {
            List<Object> list = new ArrayList<>();
            for (JsonNode c : n) {
                list.add(jsonNodeToJava(c));
            }
            return list;
        }
        if (n.isObject()) {
            Map<String, Object> m = new LinkedHashMap<>();
            n.fields().forEachRemaining(e -> m.put(e.getKey(), jsonNodeToJava(e.getValue())));
            return m;
        }
        return n.asText();
    }

    private static String mask(String s) {
        if (s == null || s.length() < 8) {
            return "***";
        }
        return s.substring(0, 4) + "…" + s.substring(s.length() - 4);
    }
}