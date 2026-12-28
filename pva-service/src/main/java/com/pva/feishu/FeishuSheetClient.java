package com.pva.feishu;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 飞书在线表格（Sheets）读写客户端。
 *
 * <p>走 {@code /open-apis/sheets/v2|v3}：
 * <ul>
 *   <li>读：{@code GET /sheets/v2/spreadsheets/{token}/values/{range}}</li>
 *   <li>写：{@code PUT /sheets/v2/spreadsheets/{token}/values}</li>
 * </ul>
 * 公式以字符串返回（如 {@code SUM(A1:A3)}），不带前导 {@code =}。
 */
@Service
public class FeishuSheetClient {

    private static final Logger log = LoggerFactory.getLogger(FeishuSheetClient.class);
    private static final String BASE = "https://open.feishu.cn/open-apis";

    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .build();

    private final String appId;
    private final String appSecret;

    private volatile String cachedToken = "";
    private volatile long tokenExpireAt = 0L;

    @org.springframework.beans.factory.annotation.Autowired
    public FeishuSheetClient(
            @Value("${pva.arrival-plan-feishu.app-id:}") String appId,
            @Value("${pva.arrival-plan-feishu.app-secret:}") String appSecret) {
        this.appId = appId == null ? "" : appId.trim();
        this.appSecret = appSecret == null ? "" : appSecret.trim();
    }

    /** 用指定应用凭证创建非 Spring 托管实例（如库位归属同步用独立应用）。 */
    public FeishuSheetClient(String appId, String appSecret, boolean explicitCredentials) {
        this.appId = appId == null ? "" : appId.trim();
        this.appSecret = appSecret == null ? "" : appSecret.trim();
    }

    public boolean isConfigured() {
        return !appId.isEmpty() && !appSecret.isEmpty();
    }

    public String tenantToken() throws Exception {
        String t = cachedToken;
        if (t != null && !t.isEmpty() && System.currentTimeMillis() < tokenExpireAt) {
            return t;
        }
        synchronized (this) {
            if (cachedToken != null && !cachedToken.isEmpty()
                    && System.currentTimeMillis() < tokenExpireAt) {
                return cachedToken;
            }
            String body = mapper.writeValueAsString(Map.of("app_id", appId, "app_secret", appSecret));
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(BASE + "/auth/v3/tenant_access_token/internal"))
                    .header("Content-Type", "application/json; charset=utf-8")
                    .timeout(Duration.ofSeconds(25))
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                    .build();
            HttpResponse<String> resp = http.send(req,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            JsonNode n = mapper.readTree(resp.body());
            int code = n.path("code").asInt(-1);
            if (code != 0) {
                throw new IllegalStateException("飞书 tenant_access_token 失败：code=" + code
                        + " msg=" + n.path("msg").asText());
            }
            cachedToken = n.path("tenant_access_token").asText("");
            long expireIn = n.path("expire").asLong(7200L);
            tokenExpireAt = System.currentTimeMillis() + Math.max(60, expireIn - 300) * 1000L;
            return cachedToken;
        }
    }

    void invalidateToken() {
        cachedToken = "";
        tokenExpireAt = 0L;
    }

    /** Sheet 列表（含 sheet_id / title / 行列数）。 */
    public List<JsonNode> sheets(String spreadsheetToken) throws Exception {
        JsonNode root = getJson("/sheets/v3/spreadsheets/" + spreadsheetToken + "/sheets/query");
        List<JsonNode> out = new ArrayList<>();
        JsonNode arr = root.path("data").path("sheets");
        if (arr.isArray()) {
            arr.forEach(out::add);
        }
        return out;
    }

    /** 表格标题。 */
    public String title(String spreadsheetToken) throws Exception {
        JsonNode root = getJson("/sheets/v3/spreadsheets/" + spreadsheetToken);
        return root.path("data").path("spreadsheet").path("title").asText("");
    }

    /** 区间读数（已渲染为计算结果）。 */
    public List<List<Object>> readValues(String spreadsheetToken, String range) throws Exception {
        String path = "/sheets/v2/spreadsheets/" + spreadsheetToken + "/values/" + range;
        JsonNode root = getJson(path, "valueRenderOption=ToString&dateTimeRenderOption=FormattedString");
        List<List<Object>> out = new ArrayList<>();
        JsonNode vals = root.path("data").path("valueRange").path("values");
        if (!vals.isArray()) {
            return out;
        }
        for (JsonNode row : vals) {
            List<Object> line = new ArrayList<>();
            if (row.isArray()) {
                for (JsonNode c : row) {
                    line.add(nodeToValue(c));
                }
            }
            out.add(line);
        }
        return out;
    }

    /**
     * 读区间值 + 公式原文。
     *
     * <p>两次调用：一次渲染值（{@code ToString}），一次取公式（{@code Formula}）。
     * 前端据此既能显示算好的值，又能保留公式文本（数组公式 Univer 算不了，按只读文本处理）。</p>
     */
    public SheetRange readRangeWithFormula(String spreadsheetToken, String range) throws Exception {
        List<List<Object>> values = readValues(spreadsheetToken, range);
        List<List<Object>> formulas = readValuesRaw(spreadsheetToken, range, "Formula");
        return new SheetRange(values, formulas);
    }

    /** 区间读数 + 公式原文。values 已渲染，formulas 为 {@code =...} 或空。 */
    public static final class SheetRange {
        public final List<List<Object>> values;
        public final List<List<Object>> formulas;

        SheetRange(List<List<Object>> values, List<List<Object>> formulas) {
            this.values = values;
            this.formulas = formulas;
        }
    }

    /** 按指定 renderOption 读原始内容。 */
    public List<List<Object>> readValuesRaw(String spreadsheetToken, String range, String renderOption)
            throws Exception {
        String path = "/sheets/v2/spreadsheets/" + spreadsheetToken + "/values/" + range;
        JsonNode root = getJson(path, "valueRenderOption=" + renderOption);
        List<List<Object>> out = new ArrayList<>();
        JsonNode vals = root.path("data").path("valueRange").path("values");
        if (!vals.isArray()) {
            return out;
        }
        for (JsonNode row : vals) {
            List<Object> line = new ArrayList<>();
            if (row.isArray()) {
                for (JsonNode c : row) {
                    line.add(nodeToValue(c));
                }
            }
            out.add(line);
        }
        return out;
    }

    /**
     * 在指定位置插入若干行（飞书 dimension_range）。
     *
     * @param startIndex 0-based 起始行号（Excel 行号 - 1）
     */
    public void insertRows(String spreadsheetToken, String sheetId, int startIndex, int count) throws Exception {
        insertRows(spreadsheetToken, sheetId, startIndex, count, null);
    }

    /**
     * @param inheritStyle 可选 {@code BEFORE}/{@code AFTER}，null 表示不继承（避免误继承总缺口行样式）
     */
    public void insertRows(String spreadsheetToken, String sheetId, int startIndex, int count,
                           String inheritStyle) throws Exception {
        if (count <= 0) {
            return;
        }
        Map<String, Object> dim = new LinkedHashMap<>();
        dim.put("sheetId", sheetId);
        dim.put("majorDimension", "ROWS");
        dim.put("startIndex", startIndex);
        dim.put("endIndex", startIndex + count);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("dimension", dim);
        if (inheritStyle != null && !inheritStyle.isEmpty()) {
            body.put("inheritStyle", inheritStyle);
        }
        JsonNode root = send("/sheets/v2/spreadsheets/" + spreadsheetToken
                + "/insert_dimension_range", "POST", mapper.writeValueAsBytes(body));
        int code = root.path("code").asInt(-1);
        if (code != 0) {
            throw new IllegalStateException("飞书插入行失败：code=" + code
                    + " msg=" + root.path("msg").asText());
        }
    }

    private Object nodeToValue(JsonNode c) {
        if (c == null || c.isNull()) {
            return null;
        }
        if (c.isNumber()) {
            return c.numberValue();
        }
        if (c.isBoolean()) {
            return c.booleanValue();
        }
        String s = c.asText("");
        return s.isEmpty() ? null : s;
    }

    /**
     * 批量写单元格。
     *
     * @param range  目标区间，如 {@code 3OtmCm!A9:T40}
     * @param values 二维数组；null 元素表示清空该格
     */
    public void writeValues(String spreadsheetToken, String range, List<List<Object>> values) throws Exception {
        Map<String, Object> body = Map.of("valueRange", Map.of("range", range, "values", values));
        JsonNode root = send("/sheets/v2/spreadsheets/" + spreadsheetToken + "/values",
                "PUT", mapper.writeValueAsBytes(body));
        int code = root.path("code").asInt(-1);
        if (code != 0) {
            throw new IllegalStateException("飞书写单元格失败：code=" + code
                    + " msg=" + root.path("msg").asText());
        }
    }

    /**
     * 批量写多个区间（一次 HTTP，保存多格时显著快于逐格 PUT）。
     */
    public void writeValuesBatch(String spreadsheetToken, List<Map<String, Object>> valueRanges) throws Exception {
        if (valueRanges == null || valueRanges.isEmpty()) {
            return;
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("valueRanges", valueRanges);
        JsonNode root = send("/sheets/v2/spreadsheets/" + spreadsheetToken + "/values_batch_update",
                "POST", mapper.writeValueAsBytes(body));
        int code = root.path("code").asInt(-1);
        if (code != 0) {
            throw new IllegalStateException("飞书批量写单元格失败：code=" + code
                    + " msg=" + root.path("msg").asText());
        }
    }

    /**
     * 批量设置单元格样式（边框/字体等），见飞书 styles_batch_update。
     */
    public void stylesBatchUpdate(String spreadsheetToken, List<Map<String, Object>> data) throws Exception {
        if (data == null || data.isEmpty()) {
            return;
        }
        Map<String, Object> body = Map.of("data", data);
        JsonNode root = send("/sheets/v2/spreadsheets/" + spreadsheetToken + "/styles_batch_update",
                "PUT", mapper.writeValueAsBytes(body));
        int code = root.path("code").asInt(-1);
        if (code != 0) {
            String msg = root.path("msg").asText();
            int nRanges = data.stream()
                    .mapToInt(e -> ((List<?>) e.getOrDefault("ranges", List.of())).size())
                    .sum();
            throw new IllegalStateException("飞书批量设置样式失败：code=" + code
                    + " msg=" + msg + " entries=" + data.size() + " ranges=" + nRanges);
        }
    }

    /** Sheet 元信息：合并单元格、冻结行列、行列数。 */
    public JsonNode sheetMeta(String spreadsheetToken, String sheetId) throws Exception {
        JsonNode root = getJson("/sheets/v3/spreadsheets/" + spreadsheetToken + "/sheets/" + sheetId);
        return root.path("data").path("sheet");
    }

    /** 行列数摘要，供建视图时算 range。 */
    public Map<String, Object> sheetMetaMap(String spreadsheetToken, String sheetId) throws Exception {
        JsonNode sheet = sheetMeta(spreadsheetToken, sheetId);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("rowCount", sheet.path("grid_properties").path("row_count").asInt(1000));
        m.put("colCount", sheet.path("grid_properties").path("column_count").asInt(100));
        return m;
    }

    /** 筛选视图列表：[{filter_view_id, filter_view_name, range}]。 */
    public List<JsonNode> filterViews(String spreadsheetToken, String sheetId) throws Exception {
        JsonNode root = getJson("/sheets/v3/spreadsheets/" + spreadsheetToken
                + "/sheets/" + sheetId + "/filter_views/query");
        List<JsonNode> out = new ArrayList<>();
        JsonNode arr = root.path("data").path("items");
        if (arr.isArray()) {
            arr.forEach(out::add);
        }
        return out;
    }

    /** 筛选视图条件列表（condition_id / filter_type / expected）。 */
    public List<JsonNode> filterViewConditions(String spreadsheetToken, String sheetId, String filterViewId)
            throws Exception {
        if (norm(filterViewId).isEmpty()) {
            return List.of();
        }
        JsonNode root = getJson("/sheets/v3/spreadsheets/" + spreadsheetToken
                + "/sheets/" + sheetId + "/filter_views/" + filterViewId + "/conditions/query");
        List<JsonNode> out = new ArrayList<>();
        JsonNode arr = root.path("data").path("items");
        if (arr.isArray()) {
            arr.forEach(out::add);
        }
        return out;
    }

    /** 更新筛选视图范围（插行后需把 range 末行扩到表尾，视图条件仍会按 C 列采购过滤）。 */
    public void patchFilterView(String spreadsheetToken, String sheetId, String filterViewId, String range)
            throws Exception {
        if (norm(filterViewId).isEmpty() || norm(range).isEmpty()) {
            return;
        }
        Map<String, Object> body = Map.of("range", range);
        JsonNode root = send("/sheets/v3/spreadsheets/" + spreadsheetToken
                        + "/sheets/" + sheetId + "/filter_views/" + filterViewId,
                "PATCH", mapper.writeValueAsBytes(body));
        int code = root.path("code").asInt(-1);
        if (code != 0) {
            throw new IllegalStateException("飞书更新筛选视图失败：code=" + code
                    + " msg=" + root.path("msg").asText());
        }
    }

    /** 新建筛选视图（10 位随机 id）。返回 viewId。 */
    public String createFilterView(String spreadsheetToken, String sheetId, String name, String range)
            throws Exception {
        String viewId = randomViewId();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("filter_view_id", viewId);
        body.put("filter_view_name", name);
        body.put("range", range);
        JsonNode root = send("/sheets/v3/spreadsheets/" + spreadsheetToken
                        + "/sheets/" + sheetId + "/filter_views",
                "POST", mapper.writeValueAsBytes(body));
        int code = root.path("code").asInt(-1);
        if (code != 0) {
            throw new IllegalStateException("飞书新建筛选视图失败：code=" + code
                    + " msg=" + root.path("msg").asText());
        }
        return viewId;
    }

    /** 给筛选视图加一列多值条件（采购列 = 本人）。 */
    public void addFilterViewCondition(String spreadsheetToken, String sheetId, String filterViewId,
                                       String colLetter, List<String> values) throws Exception {
        if (norm(filterViewId).isEmpty() || norm(colLetter).isEmpty() || values == null || values.isEmpty()) {
            return;
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("condition_id", colLetter.toUpperCase(Locale.ROOT));
        body.put("filter_type", "multiValue");
        body.put("expected", values);
        JsonNode root = send("/sheets/v3/spreadsheets/" + spreadsheetToken
                        + "/sheets/" + sheetId + "/filter_views/" + filterViewId + "/conditions",
                "POST", mapper.writeValueAsBytes(body));
        int code = root.path("code").asInt(-1);
        if (code != 0) {
            throw new IllegalStateException("飞书设置筛选条件失败：code=" + code
                    + " msg=" + root.path("msg").asText());
        }
    }

    private static String randomViewId() {
        String chars = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
        StringBuilder sb = new StringBuilder();
        java.security.SecureRandom rnd = new java.security.SecureRandom();
        for (int i = 0; i < 10; i++) {
            sb.append(chars.charAt(rnd.nextInt(chars.length())));
        }
        return sb.toString();
    }

    private static String norm(String s) {
        return s == null ? "" : s.trim();
    }

    /**
     * 导出当前工作表为 xlsx（飞书 UI 里的样式会打进文件，供 POI 读取）。
     * 需要应用权限：{@code drive:export:readonly} 或 {@code docs:document:export}。
     */
    public byte[] exportSheetAsXlsx(String spreadsheetToken, String sheetId) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("file_extension", "xlsx");
        body.put("token", spreadsheetToken);
        body.put("type", "sheet");
        if (!norm(sheetId).isEmpty()) {
            body.put("sub_id", sheetId);
        }
        JsonNode created = send("/drive/v1/export_tasks", "POST", mapper.writeValueAsBytes(body));
        int c0 = created.path("code").asInt(-1);
        if (c0 != 0) {
            throw new IllegalStateException("飞书创建导出任务失败：code=" + c0
                    + " msg=" + created.path("msg").asText());
        }
        String ticket = created.path("data").path("ticket").asText("");
        if (ticket.isEmpty()) {
            throw new IllegalStateException("飞书导出未返回 ticket");
        }
        for (int i = 0; i < 45; i++) {
            Thread.sleep(2000L);
            JsonNode q = getJson("/drive/v1/export_tasks/" + ticket + "?token=" + spreadsheetToken);
            JsonNode result = q.path("data").path("result");
            int status = result.path("job_status").asInt(-1);
            if (status == 0) {
                String fileToken = result.path("file_token").asText("");
                return getBytes("/drive/v1/export_tasks/file/" + fileToken + "/download");
            }
            if (status != 1 && status != 2) {
                throw new IllegalStateException("飞书导出失败 status=" + status
                        + " msg=" + result.path("job_error_msg").asText("")
                        + " api=" + q.path("msg").asText());
            }
        }
        throw new IllegalStateException("飞书导出超时");
    }

    private byte[] getBytes(String path) throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(BASE + path))
                .header("Authorization", "Bearer " + tenantToken())
                .timeout(Duration.ofSeconds(180))
                .GET()
                .build();
        HttpResponse<byte[]> resp = http.send(req, HttpResponse.BodyHandlers.ofByteArray());
        if (resp.statusCode() != 200) {
            String hint = resp.body() == null ? "" : new String(resp.body(), StandardCharsets.UTF_8);
            if (hint.length() > 240) {
                hint = hint.substring(0, 240);
            }
            throw new IllegalStateException("飞书下载导出文件失败 HTTP " + resp.statusCode() + " " + hint);
        }
        return resp.body();
    }

    private JsonNode getJson(String path) throws Exception {
        return getJson(path, null);
    }

    private JsonNode getJson(String path, String query) throws Exception {
        String url = BASE + path + (query == null || query.isEmpty() ? "" : "?" + query);
        IllegalStateException last = null;
        int max = FeishuOpenApiRetry.GET_RETRY_MAX;
        for (int attempt = 1; attempt <= max; attempt++) {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("Authorization", "Bearer " + tenantToken())
                    .timeout(Duration.ofSeconds(90))
                    .GET()
                    .build();
            HttpResponse<String> resp = http.send(req,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            JsonNode n = mapper.readTree(resp.body());
            int code = n.path("code").asInt(-1);
            if (code == 0) {
                return n;
            }
            String msg = n.path("msg").asText("");
            if (FeishuOpenApiRetry.shouldRetryHttpGet(code) && attempt < max) {
                long waitMs = FeishuOpenApiRetry.backoffMs(attempt, code);
                log.info("飞书 GET 暂不可用，{}ms 后重试 ({}/{}): code={} msg={} path={}",
                        waitMs, attempt, max, code, msg, path);
                Thread.sleep(waitMs);
                continue;
            }
            last = new IllegalStateException(formatGetError(path, code, msg));
            break;
        }
        if (last != null) {
            throw last;
        }
        throw new IllegalStateException("飞书 GET " + path + " 失败");
    }

    private static String formatGetError(String path, int code, String msg) {
        if (code == FeishuOpenApiRetry.DATA_NOT_READY) {
            return "飞书表格数据尚未就绪（90235），常见于大表公式重算或同步中，请稍等几秒后刷新。"
                    + " GET " + path + " msg=" + msg;
        }
        return "飞书 GET " + path + " 失败：code=" + code + " msg=" + msg;
    }

    private JsonNode send(String path, String method, byte[] payload) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder()
                .uri(URI.create(BASE + path))
                .header("Authorization", "Bearer " + tenantToken())
                .header("Content-Type", "application/json; charset=utf-8")
                .timeout(Duration.ofSeconds(180));
        if ("PUT".equals(method)) {
            b.PUT(HttpRequest.BodyPublishers.ofByteArray(payload));
        } else if ("PATCH".equals(method)) {
            b.method("PATCH", HttpRequest.BodyPublishers.ofByteArray(payload));
        } else {
            b.POST(HttpRequest.BodyPublishers.ofByteArray(payload));
        }
        HttpResponse<String> resp = http.send(b.build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        return mapper.readTree(resp.body());
    }
}