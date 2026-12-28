package com.pva.bottleneck;

import com.fasterxml.jackson.databind.JsonNode;
import com.pva.feishu.FeishuSheetClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 瓶颈明细「库位归属」全库统一：从飞书在线表格读取，全表替换到
 * {@link BnAltGroupScope#GLOBAL_UPLOAD_USER} 下的 BN_LocationOwner。
 * 列按表头名匹配（工厂/库位/仓储地点描述/辅助列/部门/仓别归属），顺序无关、多余列忽略。
 */
@Service
public class BnLocationOwnerFeishuSync {

    private static final Logger log = LoggerFactory.getLogger(BnLocationOwnerFeishuSync.class);
    private static final int NV = java.sql.Types.NVARCHAR;
    /** 单次同步最大读取行数，防误配把整本大表拉下来。 */
    private static final int MAX_ROWS = 50000;

    private final JdbcTemplate jdbcTemplate;

    @Value("${pva.location-owner-feishu.app-id:}")
    private String appId;

    @Value("${pva.location-owner-feishu.app-secret:}")
    private String appSecret;

    @Value("${pva.location-owner-feishu.spreadsheet-token:}")
    private String spreadsheetToken;

    public BnLocationOwnerFeishuSync(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public boolean isConfigured() {
        return notBlank(appId) && notBlank(appSecret) && notBlank(spreadsheetToken);
    }

    /** 全表替换；返回摘要（sheet 名、行数、缺失列提示）。 */
    public synchronized Map<String, Object> syncOnce() throws Exception {
        if (!isConfigured()) {
            throw new IllegalStateException("未配置 pva.location-owner-feishu.app-id/secret/spreadsheet-token");
        }
        FeishuSheetClient client = new FeishuSheetClient(appId, appSecret, true);
        List<JsonNode> sheets = client.sheets(spreadsheetToken);
        if (sheets.isEmpty()) {
            throw new IllegalStateException("飞书表格里没有工作表");
        }
        JsonNode target = pickSheet(sheets);
        String sheetId = target.path("sheet_id").asText("");
        String sheetTitle = target.path("title").asText("");
        int rowCount = target.path("grid_properties").path("row_count").asInt(0);
        int readRows = Math.max(1, Math.min(rowCount, MAX_ROWS));

        List<List<Object>> values = client.readValues(spreadsheetToken, sheetId + "!A1:H" + readRows);
        HeaderMap header = findHeader(values);
        if (header == null) {
            throw new IllegalStateException("前几行没找到表头（需要至少包含「库位」列）");
        }

        List<String[]> rows = new ArrayList<String[]>();
        for (int r = header.row + 1; r < values.size(); r++) {
            List<Object> line = values.get(r);
            String location = cell(line, header.col("库位"));
            String plant = cell(line, header.col("工厂"));
            if (location.isEmpty() && plant.isEmpty()) {
                continue;
            }
            rows.add(new String[]{plant, location, cell(line, header.col("仓储地点描述")),
                    cell(line, header.col("辅助列")), cell(line, header.col("部门")),
                    cell(line, header.col("仓别归属"))});
        }

        replaceGlobal(rows);
        log.info("库位归属同步：sheet={} rows={} sourceToken={}", sheetTitle, rows.size(), spreadsheetToken);

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("sheet", sheetTitle);
        out.put("rows", rows.size());
        out.put("missingColumns", header.missingNote());
        return out;
    }

    /** 标题含「库位」的 sheet 优先；否则取标题为日期（如 26.11.10）的最新页签；再否则第一个。 */
    private static JsonNode pickSheet(List<JsonNode> sheets) {
        JsonNode latestDate = null;
        String latestKey = "";
        for (JsonNode s : sheets) {
            String title = s.path("title").asText("");
            if (title.contains("库位")) {
                return s;
            }
            String key = dateKey(title);
            if (key != null && key.compareTo(latestKey) > 0) {
                latestKey = key;
                latestDate = s;
            }
        }
        return latestDate != null ? latestDate : sheets.get(0);
    }

    /** 「26.11.10」这类日期页签名 → 可比较的键；非日期返回 null。 */
    private static String dateKey(String title) {
        String t = title.trim();
        if (!t.matches("\\d{2}\\.\\d{1,2}\\.\\d{1,2}")) {
            return null;
        }
        String[] parts = t.split("\\.");
        // YY.MM.DD → 比较安全的年月日数字串（26 年 ≈ 2026）
        String year = Integer.parseInt(parts[0]) < 70 ? ("20" + parts[0]) : ("19" + parts[0]);
        return String.format("%s%02d%02d", year, Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
    }

    /** 在前 5 行里找包含「库位」的表头行，并按名映射列下标。 */
    private static HeaderMap findHeader(List<List<Object>> values) {
        int scan = Math.min(values.size(), 5);
        for (int r = 0; r < scan; r++) {
            HeaderMap map = new HeaderMap(values.get(r), r);
            if (map.has("库位")) {
                return map;
            }
        }
        return null;
    }

    private void replaceGlobal(List<String[]> rows) {
        String user = BnLocationOwnerScope.LOCATION_OWNER_UPLOAD_USER;
        Timestamp now = Timestamp.valueOf(LocalDateTime.now());
        long batchId = BnImportBatch.newBatchId();
        boolean batchImport = BnImportBatch.isEnabled(jdbcTemplate);
        if (!batchImport) {
            BnUploadUserCleaner.deleteByUploadUser(jdbcTemplate, "BN_LocationOwner", user);
        }
        BnBulkInserter bulk = BnImportBatch.bulk(jdbcTemplate, "BN_LocationOwner",
                new String[]{"Plant", "StorageLocation", "StorageDesc", "AuxKey", "Department",
                        "CampusOwnership", "UploadUser"},
                BnBulkInserter.mix(NV, NV, NV, NV, NV, NV, NV), batchId);
        for (String[] row : rows) {
            bulk.add(nv(row[0]), nv(row[1]), nv(row[2]), nv(row[3]), nv(row[4]), nv(row[5]), user);
        }
        bulk.finish();
        if (batchImport) {
            BnImportBatch.activate(jdbcTemplate, user, batchId);
            BnImportBatch.purgeStaleAsync(jdbcTemplate, user, batchId);
        }
        jdbcTemplate.update(
                "INSERT INTO dbo.BN_UploadLog(UploadUser, SheetName, ImportedRows, UploadTime) VALUES (?,?,?,?)",
                user, BnSheetNames.LOCATION_OWNER + "(飞书)", rows.size(), now);
    }

    private static String cell(List<Object> line, int idx) {
        if (idx < 0 || line == null || idx >= line.size() || line.get(idx) == null) {
            return "";
        }
        return String.valueOf(line.get(idx)).trim();
    }

    private static String nv(String s) {
        return s == null || s.trim().isEmpty() ? null : s.trim();
    }

    private static boolean notBlank(String s) {
        return s != null && !s.trim().isEmpty();
    }

    /** 表头行：列名（去换行/空白）→ 下标。 */
    private static final class HeaderMap {
        private final int row;
        private final Map<String, Integer> cols = new LinkedHashMap<String, Integer>();

        HeaderMap(List<Object> line, int row) {
            this.row = row;
            if (line == null) {
                return;
            }
            for (int c = 0; c < line.size(); c++) {
                String name = normalize(line.get(c));
                if (!name.isEmpty() && !cols.containsKey(name)) {
                    cols.put(name, c);
                }
            }
        }

        boolean has(String name) {
            return col(name) >= 0;
        }

        int col(String name) {
            String key = normalize(name);
            Integer idx = cols.get(key);
            if (idx != null) {
                return idx.intValue();
            }
            // 「仓别归属」匹配「仓别归属厂区」这类带后缀的表头
            for (Map.Entry<String, Integer> e : cols.entrySet()) {
                if (e.getKey().startsWith(key)) {
                    return e.getValue().intValue();
                }
            }
            return -1;
        }

        String missingNote() {
            List<String> missing = new ArrayList<String>();
            for (String want : new String[]{"工厂", "库位", "仓储地点描述", "辅助列", "部门", "仓别归属"}) {
                if (col(want) < 0) {
                    missing.add(want);
                }
            }
            return missing.isEmpty() ? "" : "未找到列: " + String.join("、", missing);
        }

        private static String normalize(Object cell) {
            String s = cell == null ? "" : String.valueOf(cell);
            return s.replace("\r", "").replace("\n", "").replace(" ", "").trim();
        }
    }
}
