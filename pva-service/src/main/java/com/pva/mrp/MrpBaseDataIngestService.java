package com.pva.mrp;

import com.pva.excel.PvaExcelBytes;
import com.pva.mrp.mps.MpsWorkbookOpen;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.File;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * MRP 基础数据导入：库存与在途（mrp_stock_opo）、制程参数（mrp_routing）。
 * 按中文表头匹配列，不要求列顺序。
 */
@Service
public class MrpBaseDataIngestService {

    private static final Logger log = LoggerFactory.getLogger(MrpBaseDataIngestService.class);

    public static final String TABLE_STOCK = "mrp_stock_opo";
    public static final String TABLE_ROUTING = "mrp_routing";

    private final JdbcTemplate jdbc;

    public MrpBaseDataIngestService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** 库存与在途：表头中文名 → 列。物料号为空的合计行丢弃。 */
    private static final Map<String, String> STOCK_HEADERS = new LinkedHashMap<>();
    /** 制程参数：表头中文名 → 列。 */
    private static final Map<String, String> ROUTING_HEADERS = new LinkedHashMap<>();

    static {
        STOCK_HEADERS.put("工厂", "plant");
        STOCK_HEADERS.put("Plant", "plant");
        STOCK_HEADERS.put("物料号", "material_no");
        STOCK_HEADERS.put("物料编号", "material_no");
        STOCK_HEADERS.put("MaterialNo", "material_no");
        STOCK_HEADERS.put("版次", "version");
        STOCK_HEADERS.put("物料描述", "material_desc");
        STOCK_HEADERS.put("机种", "machine_model");
        STOCK_HEADERS.put("库位", "storage_location");
        STOCK_HEADERS.put("库位描述", "location_desc");
        STOCK_HEADERS.put("MES质检库存", "mes_qc_qty");
        STOCK_HEADERS.put("库存数量", "stock_qty");
        STOCK_HEADERS.put("预留数量", "reserved_qty");
        STOCK_HEADERS.put("库存汇总", "stock_summary");
        STOCK_HEADERS.put("在外订单-公司间", "intercompany_open_qty");
        STOCK_HEADERS.put("审核中的PRPO", "prpo_pending_qty");
        STOCK_HEADERS.put("RD OPR", "rd_opr_qty");
        STOCK_HEADERS.put("执行中的PO", "po_executing_qty");
        STOCK_HEADERS.put("单价", "unit_price");
        STOCK_HEADERS.put("已发数量", "shipped_qty");
        STOCK_HEADERS.put("在途数量", "in_transit_qty");
        STOCK_HEADERS.put("未结销售订单", "so_open_qty");
        STOCK_HEADERS.put("预计到货日", "eta_date");

        ROUTING_HEADERS.put("机种", "machine_model");
        ROUTING_HEADERS.put("项目名称", "project_name");
        ROUTING_HEADERS.put("项目号", "project_code");
        ROUTING_HEADERS.put("项目代码", "project_code");
        ROUTING_HEADERS.put("负责PC", "pc");
        ROUTING_HEADERS.put("PC", "pc");
        ROUTING_HEADERS.put("上阶制程", "prev_process");
        ROUTING_HEADERS.put("下阶制程", "prev_process");
        ROUTING_HEADERS.put("大制程", "main_process");
        ROUTING_HEADERS.put("制程端料号", "process_end_part");
        ROUTING_HEADERS.put("制程端", "process_end_part");
        ROUTING_HEADERS.put("制程端/PCBA料号", "process_end_part");
        ROUTING_HEADERS.put("PCBA料号", "process_end_part");
        ROUTING_HEADERS.put("厂别", "process_plant");
        ROUTING_HEADERS.put("投产厂别", "process_plant");
        ROUTING_HEADERS.put("周期(周)", "cycle_weeks");
        ROUTING_HEADERS.put("制程周期", "cycle_weeks");
        ROUTING_HEADERS.put("周期", "cycle_weeks");
    }

    private static final List<String> STOCK_NUMERIC = Arrays.asList(
            "mes_qc_qty", "stock_qty", "reserved_qty", "stock_summary",
            "intercompany_open_qty", "prpo_pending_qty", "rd_opr_qty",
            "po_executing_qty", "unit_price", "shipped_qty", "in_transit_qty", "so_open_qty");
    public int ingest(String view, byte[] bytes, String sourceFile, String operator) throws Exception {
        ensureRoutingWidths();
        long t0 = System.currentTimeMillis();
        String table = tableOf(view);
        Map<String, String> headerMap = headersOf(view);
        String batchNo = "MRP" + (view.equals("stock_opo") ? "STK" : "RT") + System.currentTimeMillis() % 1000000L;
        LocalDateTime now = LocalDateTime.now().withNano(0);

        int rows = 0;
        long tDecrypt = System.currentTimeMillis();
        byte[] plain = com.pva.excel.PvaExcelBytes.decryptViaPythonIfNeeded(bytes, sourceFile);
        long decryptMs = System.currentTimeMillis() - tDecrypt;
        long tParse = System.currentTimeMillis();
        File tmp = null;
        try {
            tmp = File.createTempFile("mrp-base-", ".xlsx");
            Files.write(tmp.toPath(), plain);
            Map<Integer, Map<Integer, String>> sheet = MrpSheetStreamReader.read(tmp, 300_000);
            if (sheet.isEmpty()) {
                throw new IllegalArgumentException("工作簿里没有可读取的数据 Sheet");
            }
            int headerRow0 = findHeaderRowStream(sheet);
            Map<Integer, String> colByIndex = mapColumnsStream(sheet.get(Integer.valueOf(headerRow0)), headerMap);
            if (colByIndex.isEmpty()) {
                // 没有表头行（SAP 导出常见：第 1 行空、直接给数据）→ 按固定列序落库
                headerRow0 = firstDataRowStream(sheet);
                colByIndex = positionalColumns(view);
                if (colByIndex.isEmpty()) {
                    throw new IllegalArgumentException("没识别到表头列，请确认第一行是中文列名（如 物料号 / 项目号）");
                }
            }
            List<Object[]> batch = new ArrayList<>();
            java.util.Set<String> seen = new java.util.HashSet<>();
            if ("routing".equals(view)) {
                batch.addAll(buildRoutingRows(sheet, headerRow0, colByIndex, batchNo, sourceFile,
                        operator, now));
            }
            for (Map.Entry<Integer, Map<Integer, String>> e : sheet.entrySet()) {
                if ("routing".equals(view)) {
                    break; // 制程已单独处理
                }
                if (e.getKey().intValue() <= headerRow0) {
                    continue;
                }
                Map<String, Object> values = readRowStream(e.getValue(), colByIndex, view);
                if (values.isEmpty()) {
                    continue;
                }
                if ("stock_opo".equals(view)) {
                    String material = str(values.get("material_no"));
                    if (!StringUtils.hasText(material)) {
                        continue; // 工厂小计 / 全局合计行
                    }
                    // 同一份导出里可能有完全相同的行，按业务键去重
                    String key = material + "|" + str(values.get("plant")) + "|"
                            + str(values.get("storage_location")) + "|" + str(values.get("version"));
                    if (!seen.add(key)) {
                        continue;
                    }
                    values.putIfAbsent("import_date", Date.valueOf(LocalDate.now()));
                } else {
                    if (!StringUtils.hasText(str(values.get("project_code")))) {
                        continue;
                    }
                }
                batch.add(toArgs(view, values, batchNo, sourceFile, operator, now));
            }
            if (!batch.isEmpty()) {
                long tInsert = System.currentTimeMillis();
                insertRows(view, table, batch);
                long insertMs = System.currentTimeMillis() - tInsert;
                rows = batch.size();
                long tPrune = System.currentTimeMillis();
                // 五轮循环：只保留最近 5 个批次，更早的整批删除
                pruneOldBatches(table, 5);
                long pruneMs = System.currentTimeMillis() - tPrune;
                log.info("mrp base data insert view={} rows={} insertMs={} pruneMs={}",
                        view, rows, insertMs, pruneMs);
            }
        } finally {
            if (tmp != null) {
                try {
                    Files.deleteIfExists(tmp.toPath());
                } catch (Exception ignored) {
                    // ignore
                }
            }
        }
        log.info("mrp base data ingest view={} table={} rows={} batch={} timingMs=decrypt:{} total:{}",
                view, table, rows, batchNo, decryptMs, System.currentTimeMillis() - t0);
        return rows;
    }

    /** 流式：前 20 行里找命中表头列最多的一行。 */
    private static int findHeaderRowStream(Map<Integer, Map<Integer, String>> sheet) {
        int best = 0;
        int bestHits = -1;
        for (Map.Entry<Integer, Map<Integer, String>> e : sheet.entrySet()) {
            if (e.getKey().intValue() > 20) {
                break;
            }
            int hits = 0;
            for (String text : e.getValue().values()) {
                if (text != null
                        && (STOCK_HEADERS.containsKey(text.trim()) || ROUTING_HEADERS.containsKey(text.trim()))) {
                    hits++;
                }
            }
            if (hits > bestHits) {
                bestHits = hits;
                best = e.getKey().intValue();
            }
        }
        return best;
    }

    /** 流式：表头行 → 列下标到列名。 */
    private static Map<Integer, String> mapColumnsStream(Map<Integer, String> header,
            Map<String, String> headerMap) {
        Map<Integer, String> out = new LinkedHashMap<>();
        if (header == null) {
            return out;
        }
        for (Map.Entry<Integer, String> e : header.entrySet()) {
            String text = e.getValue() == null ? null : e.getValue().trim();
            if (text == null) {
                continue;
            }
            String column = headerMap.get(text);
            if (column != null) {
                out.putIfAbsent(e.getKey(), column);
            }
        }
        return out;
    }

    /** 流式：第一行有数据的行（无表头时从这里开始）。 */
    private static int firstDataRowStream(Map<Integer, Map<Integer, String>> sheet) {
        for (Map.Entry<Integer, Map<Integer, String>> e : sheet.entrySet()) {
            if (e.getKey().intValue() > 30) {
                break;
            }
            int filled = 0;
            for (Map.Entry<Integer, String> c : e.getValue().entrySet()) {
                if (c.getKey().intValue() < 6 && StringUtils.hasText(c.getValue())) {
                    filled++;
                }
            }
            if (filled >= 3) {
                return e.getKey().intValue() - 1;
            }
        }
        return 0;
    }

    /** 流式：一行 → 列名到值。 */
    private static Map<String, Object> readRowStream(Map<Integer, String> row,
            Map<Integer, String> colByIndex, String view) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (row == null) {
            return out;
        }
        for (Map.Entry<Integer, String> e : colByIndex.entrySet()) {
            String text = row.get(e.getKey());
            if (text == null || text.trim().isEmpty()) {
                continue;
            }
            String column = e.getValue();
            if ("stock_opo".equals(view) && STOCK_NUMERIC.contains(column)) {
                BigDecimal n = decimal(text);
                if (n != null) {
                    out.put(column, n);
                }
            } else if ("routing".equals(view) && "cycle_weeks".equals(column)) {
                BigDecimal n = MrpRoutingCycleWeeks.normalize(decimal(text));
                if (n != null) {
                    out.put(column, n);
                }
            } else if ("eta_date".equals(column)) {
                LocalDate d = parseDate(text);
                if (d != null) {
                    out.put(column, Date.valueOf(d));
                }
            } else {
                out.put(column, text.trim());
            }
        }
        return out;
    }

    private static BigDecimal decimal(String text) {
        if (!StringUtils.hasText(text)) {
            return null;
        }
        try {
            return new BigDecimal(text.trim().replace(",", ""));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static LocalDate parseDate(String text) {
        if (!StringUtils.hasText(text)) {
            return null;
        }
        String s = text.trim().replace('/', '-');
        try {
            return LocalDate.parse(s);
        } catch (Exception e) {
            return null;
        }
    }

    /** 制程表列宽不足会截断（机种名可到 60+ 字符）；启动导入时自动放宽。 */
    private void ensureRoutingWidths() {
        if (ROUTING_WIDTHS_OK) {
            return;
        }
        synchronized (MrpBaseDataIngestService.class) {
            if (ROUTING_WIDTHS_OK) {
                return;
            }
            MrpRoutingSchema.ensureProcessPlant(jdbc);
            String[] sqls = {
                    "ALTER TABLE dbo.mrp_routing ALTER COLUMN machine_model NVARCHAR(200) NULL",
                    "ALTER TABLE dbo.mrp_routing ALTER COLUMN project_name NVARCHAR(300) NULL",
                    "ALTER TABLE dbo.mrp_routing ALTER COLUMN prev_process NVARCHAR(50) NULL",
                    "ALTER TABLE dbo.mrp_routing ALTER COLUMN main_process NVARCHAR(50) NULL",
                    "ALTER TABLE dbo.mrp_routing ALTER COLUMN process_end_part NVARCHAR(200) NULL"
            };
            for (String sql : sqls) {
                try {
                    jdbc.execute(sql);
                } catch (Exception e) {
                    log.debug("routing 列宽调整跳过：{}", e.getMessage());
                }
            }
            ROUTING_WIDTHS_OK = true;
        }
    }

    private static volatile boolean ROUTING_WIDTHS_OK = false;

    /**
     * 制程参数：一行 = 项目组 × 制程 × 周次。
     * 固定列（机种/项目名称/项目代码/上阶/大制程/制程端/周期）取自本行，
     * 周列（表头是日期，如 26/12/15）各写一行 yield_rate。
     */
    private List<Object[]> buildRoutingRows(Map<Integer, Map<Integer, String>> sheet,
            int headerRow0, Map<Integer, String> colByIndex, String batchNo,
            String sourceFile, String operator, LocalDateTime now) {
        List<Object[]> out = new ArrayList<>();
        Map<Integer, String> header = sheet.get(Integer.valueOf(headerRow0));
        if (header == null) {
            return out;
        }
        // 识别周列：表头形如 26/12/15 或 2026/12/15
        Map<Integer, LocalDate> weekCols = new LinkedHashMap<>();
        Map<Integer, String> weekLabels = new LinkedHashMap<>();
        for (Map.Entry<Integer, String> e : header.entrySet()) {
            String label = e.getValue() == null ? "" : e.getValue().trim();
            LocalDate d = parseWeekLabel(label);
            if (d != null) {
                weekCols.put(e.getKey(), d);
                weekLabels.put(e.getKey(), label);
            }
        }
        if (weekCols.isEmpty()) {
            return out;
        }
        int rowOrd = 0;
        Timestamp ts = Timestamp.valueOf(now);
        for (Map.Entry<Integer, Map<Integer, String>> e : sheet.entrySet()) {
            if (e.getKey().intValue() <= headerRow0) {
                continue;
            }
            Map<Integer, String> row = e.getValue();
            Map<String, Object> values = readRowStream(row, colByIndex, "routing");
            String code = str(values.get("project_code"));
            if (!StringUtils.hasText(code)) {
                continue;
            }
            String processPlant = str(values.get("process_plant"));
            if (!StringUtils.hasText(processPlant)) {
                processPlant = null;
            }
            for (Map.Entry<Integer, LocalDate> w : weekCols.entrySet()) {
                String text = row.get(w.getKey());
                BigDecimal rate = decimal(text == null ? null : text.replace("%", ""));
                if (rate == null) {
                    continue;
                }
                // 百分比 → 0~1
                if (rate.doubleValue() > 1.0000001d) {
                    rate = rate.divide(BigDecimal.valueOf(100), 6, java.math.RoundingMode.HALF_UP);
                } else {
                    rate = rate.setScale(6, java.math.RoundingMode.HALF_UP);
                }
                out.add(new Object[] {
                        java.util.UUID.randomUUID().toString(),
                        values.get("machine_model"),
                        values.get("project_name"),
                        code,
                        values.get("pc"),
                        values.get("prev_process"),
                        values.get("main_process"),
                        values.get("process_end_part"),
                        processPlant,
                        values.get("cycle_weeks"),
                        Integer.valueOf(rowOrd),
                        weekLabels.get(w.getKey()),
                        Date.valueOf(w.getValue()),
                        rate,
                        batchNo,
                        sourceFile,
                        operator,
                        ts
                });
            }
            rowOrd++;
        }
        return out;
    }

    /** 表头日期：26/12/15 或 2026/12/15。 */
    private static LocalDate parseWeekLabel(String label) {
        if (!StringUtils.hasText(label)) {
            return null;
        }
        String[] p = label.trim().split("/");
        if (p.length != 3) {
            return null;
        }
        try {
            int y = Integer.parseInt(p[0].trim());
            int m = Integer.parseInt(p[1].trim());
            int d = Integer.parseInt(p[2].trim());
            if (y < 100) {
                y += 2000;
            }
            return LocalDate.of(y, m, d);
        } catch (Exception ex) {
            return null;
        }
    }

    /** 优先 BulkCopy；失败再退回逐行 batch。 */
    private void insertRows(String view, String table, List<Object[]> batch) {
        try {
            if ("stock_opo".equals(view)) {
                MrpBaseDataBulkCopy.write(jdbc, table, MrpBaseDataBulkCopy.STOCK_COLUMNS,
                        MrpBaseDataBulkCopy.STOCK_TYPES, MrpBaseDataBulkCopy.STOCK_PRECISION,
                        MrpBaseDataBulkCopy.STOCK_SCALE, batch);
            } else {
                MrpBaseDataBulkCopy.write(jdbc, table, MrpBaseDataBulkCopy.ROUTING_COLUMNS,
                        MrpBaseDataBulkCopy.ROUTING_TYPES, MrpBaseDataBulkCopy.ROUTING_PRECISION,
                        MrpBaseDataBulkCopy.ROUTING_SCALE, batch);
            }
        } catch (Exception e) {
            log.warn("BulkCopy {} 失败（{}），回退逐行插入", table, e.getMessage());
            int[] precision = "stock_opo".equals(view)
                    ? MrpBaseDataBulkCopy.STOCK_PRECISION
                    : MrpBaseDataBulkCopy.ROUTING_PRECISION;
            List<Object[]> safe = new ArrayList<>(batch.size());
            for (Object[] row : batch) {
                Object[] copy = MrpBaseDataBulkCopy.clipStrings(row, precision);
                if (copy[0] instanceof String) {
                    copy[0] = java.util.UUID.fromString(((String) copy[0]).trim());
                }
                safe.add(copy);
            }
            jdbc.batchUpdate(insertSql(view), safe);
        }
    }

    /**
     * 只保留最近 N 个导入批次（按 updated_at 倒序），更早的整批删除。
     * 先按批次计数快速返回，避免每次导入都扫全表。
     */
    void pruneOldBatches(String table, int keep) {
        Integer batchCount = jdbc.queryForObject(
                "SELECT COUNT(DISTINCT upload_batch) FROM dbo." + table
                        + " WHERE upload_batch IS NOT NULL",
                Integer.class);
        if (batchCount == null || batchCount <= keep) {
            return;
        }
        List<Map<String, Object>> batches = jdbc.queryForList(
                "SELECT upload_batch AS batch, MAX(updated_at) AS t FROM dbo." + table
                        + " WHERE upload_batch IS NOT NULL"
                        + " GROUP BY upload_batch ORDER BY MAX(updated_at) DESC");
        int removed = 0;
        for (int i = keep; i < batches.size(); i++) {
            Object batch = batches.get(i).get("batch");
            removed += jdbc.update("DELETE FROM dbo." + table + " WHERE upload_batch = ?", batch);
        }
        log.info("mrp base data prune table={} keptBatches={} removedRows={}", table, keep, removed);
    }

    public static String tableOf(String view) {
        if ("stock_opo".equals(view)) {
            return TABLE_STOCK;
        }
        if ("routing".equals(view)) {
            return TABLE_ROUTING;
        }
        throw new IllegalArgumentException("不支持的导入类型：" + view);
    }

    private static Map<String, String> headersOf(String view) {
        if ("stock_opo".equals(view)) {
            return STOCK_HEADERS;
        }
        if ("routing".equals(view)) {
            return ROUTING_HEADERS;
        }
        throw new IllegalArgumentException("不支持的导入类型：" + view);
    }

    /** 无表头时按列位落库，与 exporTKU/exportopo 的 19 列顺序一致。 */
    private static Map<Integer, String> positionalColumns(String view) {
        Map<Integer, String> out = new LinkedHashMap<>();
        if ("stock_opo".equals(view)) {
            out.put(0, "plant");
            out.put(1, "material_no");
            out.put(2, "version");
            out.put(3, "material_desc");
            out.put(4, "machine_model");
            out.put(5, "storage_location");
            out.put(6, "location_desc");
            out.put(7, "mes_qc_qty");
            out.put(8, "stock_qty");
            out.put(9, "reserved_qty");
            out.put(10, "stock_summary");
            out.put(11, "intercompany_open_qty");
            out.put(12, "prpo_pending_qty");
            out.put(13, "rd_opr_qty");
            out.put(14, "po_executing_qty");
            out.put(15, "unit_price");
            out.put(16, "shipped_qty");
            out.put(17, "in_transit_qty");
            out.put(18, "so_open_qty");
        }
        return out;
    }

    /** 第一行有数据的行（无表头时从这里开始读）。 */
    private static int firstDataRow(Sheet sheet) {
        int limit = Math.min(30, sheet.getLastRowNum());
        for (int r = 0; r <= limit; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            int filled = 0;
            for (int c = 0; c < Math.min(6, row.getLastCellNum()); c++) {
                if (StringUtils.hasText(cellText(row.getCell(c)))) {
                    filled++;
                }
            }
            if (filled >= 3) {
                return r - 1; // 返回上一行，主循环从 r 开始
            }
        }
        return 0;
    }

    /**
     * 部分 SAP 导出把表头写成 {@code <row r="0">}（行号应从 1 开始），
     * POI 会整行丢掉。这里把 r 与单元格引用整体 +1。
     */
    /** 直接打开：SAP 导出可能把表头写成 row r="0"，先尝试原样打开，失败再修行号。 */
    private static Workbook openWorkbook(byte[] bytes) throws Exception {
        org.apache.poi.openxml4j.util.ZipSecureFile.setMinInflateRatio(0.001d);
        try {
            return org.apache.poi.ss.usermodel.WorkbookFactory.create(
                    new java.io.ByteArrayInputStream(bytes));
        } catch (Throwable direct) {
            byte[] repaired = repairRowIndexes(bytes);
            if (repaired != bytes) {
                try {
                    return org.apache.poi.ss.usermodel.WorkbookFactory.create(
                            new java.io.ByteArrayInputStream(repaired));
                } catch (Throwable second) {
                    log.warn("open repaired workbook failed: {}", second.getMessage());
                }
            }
            if (direct instanceof Exception) {
                throw (Exception) direct;
            }
            throw new IllegalStateException("工作簿打开失败：" + direct.getMessage(), direct);
        }
    }

    /**
     * SAP 导出会把表头写成 {@code <row r="0">}（行号应从 1 开始），
     * POI 会直接判定为不支持的文件。这里把行号整体 +1 后重写。
     */
    static byte[] repairRowIndexes(byte[] bytes) {
        try {
            java.util.Map<String, byte[]> entries = new java.util.LinkedHashMap<>();
            try (java.util.zip.ZipInputStream zin =
                         new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(bytes))) {
                java.util.zip.ZipEntry entry;
                while ((entry = zin.getNextEntry()) != null) {
                    entries.put(entry.getName(), zin.readAllBytes());
                }
            }
            boolean changed = false;
            for (java.util.Map.Entry<String, byte[]> e : entries.entrySet()) {
                if (!e.getKey().startsWith("xl/worksheets/sheet") || !e.getKey().endsWith(".xml")) {
                    continue;
                }
                String xml = new String(e.getValue(), java.nio.charset.StandardCharsets.UTF_8);
                if (xml.contains("<row r=\"0\"")) {
                    e.setValue(shiftRowIndexes(xml).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    changed = true;
                }
            }
            if (!changed) {
                return bytes;
            }
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream(bytes.length + 1024);
            try (java.util.zip.ZipOutputStream zip = new java.util.zip.ZipOutputStream(out)) {
                zip.setLevel(java.util.zip.Deflater.BEST_SPEED);
                for (java.util.Map.Entry<String, byte[]> e : entries.entrySet()) {
                    zip.putNextEntry(new java.util.zip.ZipEntry(e.getKey()));
                    zip.write(e.getValue());
                    zip.closeEntry();
                }
            }
            return out.toByteArray();
        } catch (Exception e) {
            log.warn("repairRowIndexes failed: {}", e.getMessage());
            return bytes;
        }
    }

    /** 行号整体 +1，单元格引用同步（A1 → A2）。 */
    private static String shiftRowIndexes(String xml) {
        java.util.regex.Matcher rowM = java.util.regex.Pattern
                .compile("<row r=\"(\\d+)\"").matcher(xml);
        StringBuilder sb = new StringBuilder(xml.length() + 256);
        while (rowM.find()) {
            int r = Integer.parseInt(rowM.group(1));
            rowM.appendReplacement(sb, "<row r=\"" + (r + 1) + "\"");
        }
        rowM.appendTail(sb);
        String text = sb.toString();
        java.util.regex.Matcher cellM = java.util.regex.Pattern
                .compile("(<c r=\"[A-Z]+)(\\d+)\"").matcher(text);
        StringBuilder out = new StringBuilder(text.length() + 256);
        while (cellM.find()) {
            int row = Integer.parseInt(cellM.group(2));
            cellM.appendReplacement(out, cellM.group(1) + (row + 1) + "\"");
        }
        cellM.appendTail(out);
        return out.toString();
    }

    /** 优先「库存」「制程」Sheet，否则第一张有数据的表。 */
    private static Sheet firstDataSheet(Workbook wb, String view) {
        String[] prefer = "stock_opo".equals(view)
                ? new String[] {"库存", "库存与在途", "库存和到料", "库存到料"}
                : new String[] {"制程", "制程参数", "制程链路"};
        for (String name : prefer) {
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                if (name.equals(wb.getSheetName(i))) {
                    return wb.getSheetAt(i);
                }
            }
        }
        return wb.getNumberOfSheets() > 0 ? wb.getSheetAt(0) : null;
    }

    /** 前 20 行里找表头：命中映射列最多的一行。 */
    private static int findHeaderRow(Sheet sheet) {
        int best = 0;
        int bestHits = -1;
        int limit = Math.min(20, sheet.getLastRowNum());
        for (int r = 0; r <= limit; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            int hits = 0;
            for (int c = 0; c < row.getLastCellNum(); c++) {
                String text = cellText(row.getCell(c));
                if (text != null && (STOCK_HEADERS.containsKey(text) || ROUTING_HEADERS.containsKey(text))) {
                    hits++;
                }
            }
            if (hits > bestHits) {
                bestHits = hits;
                best = r;
            }
        }
        return best;
    }

    private static Map<Integer, String> mapColumns(Row header, Map<String, String> headerMap) {
        Map<Integer, String> out = new LinkedHashMap<>();
        if (header == null) {
            return out;
        }
        for (int c = 0; c < header.getLastCellNum(); c++) {
            String text = cellText(header.getCell(c));
            if (text == null) {
                continue;
            }
            String column = headerMap.get(text);
            if (column != null) {
                out.putIfAbsent(c, column);
            }
        }
        return out;
    }

    private static Map<String, Object> readRow(Row row, Map<Integer, String> colByIndex, String view) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<Integer, String> e : colByIndex.entrySet()) {
            Cell cell = row.getCell(e.getKey());
            if (cell == null) {
                continue;
            }
            String column = e.getValue();
            if ("stock_opo".equals(view) && STOCK_NUMERIC.contains(column)) {
                BigDecimal n = number(cell);
                if (n != null) {
                    out.put(column, n);
                }
            } else if ("routing".equals(view) && "cycle_weeks".equals(column)) {
                BigDecimal n = MrpRoutingCycleWeeks.normalize(number(cell));
                if (n != null) {
                    out.put(column, n);
                }
            } else if ("eta_date".equals(column)) {
                LocalDate d = date(cell);
                if (d != null) {
                    out.put(column, Date.valueOf(d));
                }
            } else {
                String text = cellText(cell);
                if (StringUtils.hasText(text)) {
                    out.put(column, text.trim());
                }
            }
        }
        return out;
    }

    private static Object[] toArgs(String view, Map<String, Object> v, String batchNo,
            String sourceFile, String operator, LocalDateTime now) {
        Timestamp ts = Timestamp.valueOf(now);
        if ("stock_opo".equals(view)) {
            return new Object[] {
                    java.util.UUID.randomUUID().toString(),
                    v.get("plant"), v.get("material_no"), v.get("version"), v.get("material_desc"),
                    v.get("machine_model"), v.get("storage_location"), v.get("location_desc"),
                    v.get("mes_qc_qty"), v.get("stock_qty"), v.get("reserved_qty"), v.get("stock_summary"),
                    v.get("intercompany_open_qty"), v.get("prpo_pending_qty"), v.get("rd_opr_qty"),
                    v.get("po_executing_qty"), v.get("unit_price"), v.get("shipped_qty"),
                    v.get("in_transit_qty"), v.get("so_open_qty"), v.get("eta_date"),
                    v.get("import_date"), batchNo, sourceFile, operator, ts
            };
        }
        String processPlant = str(v.get("process_plant"));
        if (!StringUtils.hasText(processPlant)) {
            processPlant = null;
        }
        return new Object[] {
                java.util.UUID.randomUUID().toString(),
                v.get("machine_model"), v.get("project_name"), v.get("project_code"), v.get("pc"),
                v.get("prev_process"), v.get("main_process"), v.get("process_end_part"),
                processPlant,
                v.get("cycle_weeks"), Integer.valueOf(0), null, null, null,
                batchNo, sourceFile, operator, ts
        };
    }

    private static String insertSql(String view) {
        if ("stock_opo".equals(view)) {
            return "INSERT INTO dbo.mrp_stock_opo (id, plant, material_no, version, material_desc,"
                    + " machine_model, storage_location, location_desc, mes_qc_qty, stock_qty,"
                    + " reserved_qty, stock_summary, intercompany_open_qty, prpo_pending_qty,"
                    + " rd_opr_qty, po_executing_qty, unit_price, shipped_qty, in_transit_qty,"
                    + " so_open_qty, eta_date, import_date, upload_batch, source_file,"
                    + " updated_by, updated_at)"
                    + " VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)";
        }
        return "INSERT INTO dbo.mrp_routing (id, machine_model, project_name, project_code, pc,"
                + " prev_process, main_process, process_end_part, process_plant, cycle_weeks, row_ord,"
                + " time_label, bucket_start, yield_rate, upload_batch, source_file,"
                + " updated_by, updated_at)"
                + " VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)";
    }

    private static BigDecimal number(Cell cell) {
        if (cell == null) {
            return null;
        }
        CellType t = cell.getCellType();
        if (t == CellType.NUMERIC) {
            return BigDecimal.valueOf(cell.getNumericCellValue());
        }
        if (t == CellType.FORMULA) {
            try {
                if (cell.getCachedFormulaResultType() == CellType.NUMERIC) {
                    return BigDecimal.valueOf(cell.getNumericCellValue());
                }
            } catch (Exception ignored) {
                return null;
            }
            return null;
        }
        String s = cellText(cell);
        if (!StringUtils.hasText(s)) {
            return null;
        }
        try {
            return new BigDecimal(s.trim().replace(",", ""));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static LocalDate date(Cell cell) {
        if (cell == null) {
            return null;
        }
        if (cell.getCellType() == CellType.NUMERIC
                && org.apache.poi.ss.usermodel.DateUtil.isCellDateFormatted(cell)) {
            return cell.getLocalDateTimeCellValue().toLocalDate();
        }
        String s = cellText(cell);
        if (!StringUtils.hasText(s)) {
            return null;
        }
        try {
            return LocalDate.parse(s.trim().replace('/', '-'));
        } catch (Exception e) {
            return null;
        }
    }

    private static String cellText(Cell cell) {
        if (cell == null) {
            return null;
        }
        CellType t = cell.getCellType();
        if (t == CellType.STRING) {
            return cell.getStringCellValue();
        }
        if (t == CellType.NUMERIC) {
            double d = cell.getNumericCellValue();
            return d == Math.floor(d) ? String.valueOf((long) d) : String.valueOf(d);
        }
        if (t == CellType.FORMULA) {
            try {
                if (cell.getCachedFormulaResultType() == CellType.STRING) {
                    return cell.getStringCellValue();
                }
                if (cell.getCachedFormulaResultType() == CellType.NUMERIC) {
                    double d = cell.getNumericCellValue();
                    return d == Math.floor(d) ? String.valueOf((long) d) : String.valueOf(d);
                }
            } catch (Exception ignored) {
                return null;
            }
        }
        return null;
    }

    private static String str(Object v) {
        return v == null ? null : String.valueOf(v);
    }
}
