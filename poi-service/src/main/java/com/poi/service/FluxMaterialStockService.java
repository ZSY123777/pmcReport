package com.poi.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.poi.entity.FluxMaterialStock;
import com.poi.mapper.FluxMaterialStockMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.helpers.DefaultHandler;

import javax.servlet.http.HttpServletResponse;
import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;
import java.io.BufferedWriter;
import java.io.InputStream;
import java.io.OutputStreamWriter;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * FLUX 材料库存导出：解析落库、分页查询、导出。
 * <p>
 * 解析入口（同一套表头校验）：
 * <ul>
 *   <li>用户主动上传：{@code POST /materialStockExport/import}</li>
 *   <li>Agent「WMS材料库存导出（新）」SUCCESS 后联动：{@link com.poi.agent.FluxMaterialStockAgentImportService}</li>
 * </ul>
 * 表头须与 FLUX「材料库存查询(新-PMC)」35 列一致，否则直接报错且不改库。
 * <p>
 * FLUX xlsx：dimension 损坏、全 inlineStr、sharedStrings 为空 → SAX 流式读 sheet1.xml。
 */
@Slf4j
@Service
public class FluxMaterialStockService {

    private static final String[] HEADERS = {
            "收料厂区", "当前厂区", "区域", "PO", "料号", "SN", "母SN", "储位", "容器号",
            "供应商", "供应商描述", "版本", "品名", "规格", "品类", "LineNum", "原始接收数量",
            "数量", "供应商批次", "质量状态", "DateCode", "有效期", "收料时间", "来料日期",
            "收料人", "仓别", "包装方式", "重检次数", "原物料条码", "SAP批次", "禁用",
            "HOLD原因", "HOLD类型", "HOLD人", "HOLD时间"
    };

    private static final int IDX_ORIG_QTY = 16;
    private static final int IDX_QTY = 17;

    private static final String[] COLUMNS = {
            "receiving_plant", "current_plant", "area", "po", "material_no", "sn", "parent_sn",
            "location", "container_no", "supplier", "supplier_desc", "version", "product_name",
            "spec", "category", "line_num", "orig_qty", "qty", "supplier_batch", "quality_status",
            "date_code", "valid_date", "receive_time", "incoming_date", "receiver", "warehouse",
            "package_type", "recheck_count", "raw_barcode", "sap_batch", "disabled", "hold_reason",
            "hold_type", "hold_person", "hold_time"
    };

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final Pattern XLSX_ENTRY = Pattern.compile("(?i)^xl/worksheets/sheet\\d+\\.xml$");
    /** 导入暂存表：解析写入此处，成功后再原子替换正式分区，避免中途失败洗库/条数被 COUNT 污染 */
    private static final String STG_TABLE = "flux_material_stock_stg";

    private final Object importLock = new Object();

    @Autowired
    private FluxMaterialStockMapper stockMapper;

    @Autowired
    private javax.sql.DataSource dataSource;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Value("${flux.stock.source-dir:D:/report/desktop-agent/data/staging}")
    private String sourceDir;

    /** 上传原文件归档目录（按导入日分区保留，供全量导出原文件） */
    @Value("${flux.stock.archive-dir:D:/report/data/flux-material-stock}")
    private String archiveDir;

    /**
     * 服务端路径导入（Agent/RPA 落盘后调用）；页面不再使用路径参数。
     * NOT_SUPPORTED：禁止包进大事务（远程库 20 万+ 行会拖爆事务日志/连接）。
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public Map<String, Object> importStock(String dataDate, String source) throws Exception {
        synchronized (importLock) {
            LocalDate day = resolveDate(dataDate);
            Path file = resolveSource(source);
            if (file == null || !Files.exists(file)) {
                throw new IllegalArgumentException("未找到 FLUX 材料库存导出文件（source-dir=" + sourceDir + "）");
            }
            String sourceName = file.getFileName().toString();
            long sz = Files.size(file);
            log.info("材料库存开始导入 dataDate={} source={} size={}",
                    day, file.toAbsolutePath(), sz);
            progressLog("START dataDate=" + day + " source=" + file.toAbsolutePath() + " size=" + sz);
            Path archived = archiveOriginal(day, file, sourceName);
            return importFromFile(day, archived, sourceName, Files.size(archived), archived.toString());
        }
    }

    /**
     * 前端上传二进制文件：仅传输字节，解析与落库全在后端；原文件归档保留。
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public Map<String, Object> importUploaded(MultipartFile file, String dataDate) throws Exception {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("请选择要导入的 zip/xlsx 文件");
        }
        String original = file.getOriginalFilename();
        if (!hasText(original)) {
            original = "upload.xlsx";
        }
        String lower = original.toLowerCase();
        if (!lower.endsWith(".zip") && !lower.endsWith(".xlsx")) {
            throw new IllegalArgumentException("仅支持 .zip 或 .xlsx 文件");
        }
        String suffix = lower.endsWith(".zip") ? ".zip" : ".xlsx";
        Path tmp = Files.createTempFile("flux-msx-", suffix);
        try {
            file.transferTo(tmp.toFile());
            LocalDate importDate = resolveDate(dataDate);
            Path archived = archiveOriginal(importDate, tmp, original);
            return importFromFile(importDate, archived, original, Files.size(archived), archived.toString());
        } finally {
            try {
                Files.deleteIfExists(tmp);
            } catch (Exception ignore) {
                // temp cleanup best-effort
            }
        }
    }

    private Map<String, Object> importFromFile(LocalDate day, Path file, String sourceName, Long fileSize,
                                               String storedPath) throws Exception {
        long started = System.currentTimeMillis();
        // 1) 先完整解析到本地 TSV（只碰磁盘，条数此时已确定）
        // 2) 再灌入暂存表（可断点续传）
        // 3) 成功后原子替换正式分区，日汇总写入解析条数
        Path tsv = Paths.get(archiveDir, day.toString(), "import-staging.tsv");
        Path rowsFile = Paths.get(archiveDir, day.toString(), "import-staging.rows");
        Files.createDirectories(tsv.getParent());

        long count;
        boolean reused = Files.isRegularFile(tsv) && Files.isRegularFile(rowsFile)
                && Files.size(tsv) > 0
                && Files.getLastModifiedTime(tsv).toMillis() >= Files.getLastModifiedTime(file).toMillis();
        if (reused) {
            count = Long.parseLong(Files.readString(rowsFile, StandardCharsets.UTF_8).trim());
            progressLog("REUSE tsv rows=" + count + " path=" + tsv);
            log.info("材料库存复用已解析 TSV rows={}", count);
        } else {
            try (TsvSink sink = new TsvSink(tsv)) {
                count = parseSheet(file, day, sink);
                sink.flush();
            }
            Files.writeString(rowsFile, String.valueOf(count), StandardCharsets.UTF_8);
            progressLog("PARSED rows=" + count + " tsv=" + tsv + " costMs=" + (System.currentTimeMillis() - started));
            log.info("材料库存解析完成 rows={} tsv={} costMs={}", count, tsv, System.currentTimeMillis() - started);
            // 新解析的 TSV：清空旧暂存，避免与过期前缀错位
            ensureStagingTable();
            jdbc().execute("TRUNCATE TABLE dbo." + STG_TABLE);
        }

        ensureStagingTable();
        loadTsvIntoStaging(tsv, count);
        progressLog("STAGED rows=" + count);

        progressLog("PROMOTE begin rows=" + count);
        promoteStaging(day, count, sourceName, fileSize, storedPath);

        try {
            Files.deleteIfExists(tsv);
            Files.deleteIfExists(rowsFile);
        } catch (Exception ignore) {
            // keep tsv if delete fails
        }

        long costMs = System.currentTimeMillis() - started;
        log.info("FLUX 材料库存导入完成：data_date={}, rows={}, source={}, stored={}, costMs={}",
                day, count, sourceName, storedPath, costMs);
        progressLog("DONE rows=" + count + " costMs=" + costMs);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("dataDate", day.toString());
        result.put("imported", count);
        result.put("sourceFile", sourceName);
        result.put("storedPath", storedPath);
        result.put("costMs", costMs);
        return result;
    }

    /** 将本地 TSV 灌入暂存表；若暂存已有前缀行则跳过（断点续传）。 */
    private void loadTsvIntoStaging(Path tsv, long expected) throws Exception {
        Long already = jdbc().queryForObject(
                "SELECT COUNT_BIG(1) FROM dbo." + STG_TABLE, Long.class);
        long skip = already == null ? 0L : already;
        if (skip > expected) {
            jdbc().execute("TRUNCATE TABLE dbo." + STG_TABLE);
            skip = 0L;
        }
        if (skip == expected) {
            progressLog("LOAD skip-all already=" + skip);
            return;
        }
        progressLog("LOAD begin skip=" + skip + " expected=" + expected);
        try (java.io.BufferedReader reader = Files.newBufferedReader(tsv, StandardCharsets.UTF_8);
             ImportSink sink = new ImportSink(STG_TABLE)) {
            String line;
            long lineNo = 0;
            while ((line = reader.readLine()) != null) {
                if (lineNo < skip) {
                    lineNo++;
                    continue;
                }
                sink.add(parseTsvLine(line));
                lineNo++;
            }
            sink.flush();
        }
        Long staged = jdbc().queryForObject(
                "SELECT COUNT_BIG(1) FROM dbo." + STG_TABLE, Long.class);
        if (staged == null || staged.longValue() != expected) {
            throw new IllegalStateException(
                    "TSV 入库条数不一致: expected=" + expected + ", staged=" + staged);
        }
    }

    private static Object[] parseTsvLine(String line) {
        String[] parts = line.split("\t", -1);
        Object[] row = new Object[36];
        for (int i = 0; i < 36; i++) {
            String raw = i < parts.length ? unescapeTsv(parts[i]) : "";
            if (raw.isEmpty()) {
                row[i] = null;
            } else if (i == 0) {
                row[i] = Date.valueOf(raw);
            } else if (i == IDX_ORIG_QTY + 1 || i == IDX_QTY + 1) {
                row[i] = new BigDecimal(raw);
            } else {
                row[i] = raw;
            }
        }
        return row;
    }

    private static String escapeTsv(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n").replace("\r", "\\r");
    }

    private static String unescapeTsv(String s) {
        if (s == null || s.isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                if (n == 't') {
                    out.append('\t');
                } else if (n == 'n') {
                    out.append('\n');
                } else if (n == 'r') {
                    out.append('\r');
                } else if (n == '\\') {
                    out.append('\\');
                } else {
                    out.append(n);
                }
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    /** 暂存 → 正式分区：同一事务内删除旧分区 + 插入 + 写解析条数。 */
    private void promoteStaging(LocalDate day, long rowCount, String sourceFile, Long fileSize,
                                String storedPath) {
        TransactionTemplate tt = new TransactionTemplate(transactionManager);
        tt.setTimeout(3600);
        tt.executeWithoutResult(status -> {
            jdbc().update("DELETE FROM flux_material_stock WHERE data_date = ?", Date.valueOf(day));
            String cols = "data_date," + String.join(",", COLUMNS);
            jdbc().update("INSERT INTO flux_material_stock (" + cols + ") SELECT " + cols
                    + " FROM dbo." + STG_TABLE);
            upsertDaySummary(day, rowCount, sourceFile, fileSize, storedPath);
            jdbc().execute("TRUNCATE TABLE dbo." + STG_TABLE);
        });
    }

    private void ensureStagingTable() {
        try {
            Integer missing = jdbc().queryForObject(
                    "SELECT CASE WHEN OBJECT_ID(N'dbo." + STG_TABLE + "', N'U') IS NULL THEN 1 ELSE 0 END",
                    Integer.class);
            if (missing != null && missing == 1) {
                // SELECT INTO 不复制 DEFAULT；INSERT 已显式写 imported_at=SYSUTCDATETIME()
                jdbc().execute("SELECT TOP 0 * INTO dbo." + STG_TABLE + " FROM dbo.flux_material_stock");
                try {
                    jdbc().execute("ALTER TABLE dbo." + STG_TABLE
                            + " ADD CONSTRAINT DF_" + STG_TABLE + "_imported "
                            + "DEFAULT (SYSUTCDATETIME()) FOR imported_at");
                } catch (Exception ignore) {
                    // INSERT 已带 SYSUTCDATETIME()，缺 DEFAULT 也可
                }
                log.info("已创建导入暂存表 {}", STG_TABLE);
            }
        } catch (Exception e) {
            throw new IllegalStateException("创建导入暂存表失败: " + e.getMessage(), e);
        }
    }

    /** 归档原文件到 archive-dir/{导入日}/{原文件名}，同日覆盖。 */
    private Path archiveOriginal(LocalDate day, Path source, String originalName) throws Exception {
        String safe = sanitizeFileName(originalName);
        Path dir = Paths.get(archiveDir, day.toString());
        Files.createDirectories(dir);
        Path target = dir.resolve(safe);
        Files.copy(source, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        return target.toAbsolutePath().normalize();
    }

    private String sanitizeFileName(String name) {
        String n = name == null ? "upload.xlsx" : name.replace('\\', '/');
        int slash = n.lastIndexOf('/');
        if (slash >= 0) {
            n = n.substring(slash + 1);
        }
        n = n.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
        return n.isEmpty() ? "upload.xlsx" : n;
    }

    /** 日期列表（含行数），走日汇总表；表未就绪时回退明细 DISTINCT。 */
    public List<Map<String, Object>> listDates() {
        ensureDaySummaryBackfill();
        ensureStoredPathColumn();
        try {
            // 别名勿用 rowCount：SQL Server 保留字 @@ROWCOUNT / ROWCOUNT
            // 条数以导入解析时写入的日汇总为准（勿用事后 COUNT 覆盖）
            List<Map<String, Object>> rows = jdbc().queryForList(
                    "SELECT CONVERT(varchar(10), d.data_date, 120) AS data_date_text, "
                            + "d.row_count AS cnt, d.source_file AS source_file, d.stored_path AS stored_path "
                            + "FROM flux_material_stock_day d ORDER BY d.data_date DESC");
            List<Map<String, Object>> out = new ArrayList<>();
            for (Map<String, Object> row : rows) {
                Map<String, Object> item = new LinkedHashMap<>();
                Object dateVal = firstNonNull(row, "data_date_text", "DATA_DATE_TEXT");
                item.put("dataDate", dateVal == null ? null : String.valueOf(dateVal).trim());
                Object rc = firstNonNull(row, "cnt", "CNT");
                item.put("rowCount", rc instanceof Number ? ((Number) rc).longValue() : 0L);
                item.put("sourceFile", firstNonNull(row, "source_file", "SOURCE_FILE"));
                item.put("storedPath", firstNonNull(row, "stored_path", "STORED_PATH"));
                out.add(item);
            }
            if (!out.isEmpty()) {
                return out;
            }
        } catch (Exception e) {
            log.warn("日汇总日期列表失败，回退明细 DISTINCT: {}", e.getMessage());
        }
        List<Map<String, Object>> legacy = jdbc().queryForList(
                "SELECT CONVERT(varchar(10), data_date, 120) AS d FROM flux_material_stock "
                        + "GROUP BY data_date ORDER BY data_date DESC");
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> row : legacy) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("dataDate", String.valueOf(row.get("d")).trim());
            item.put("rowCount", null);
            item.put("sourceFile", null);
            out.add(item);
        }
        return out;
    }

    public String latestDate() {
        Map<String, Object> wm = watermark();
        Object d = wm.get("dataDate");
        return d == null ? null : String.valueOf(d);
    }

    /** 水位：最近导入日期分区（倒序第一条），供初次查询。 */
    public Map<String, Object> watermark() {
        ensureDaySummaryBackfill();
        try {
            List<Map<String, Object>> rows = jdbc().queryForList(
                    "SELECT TOP 1 CONVERT(varchar(10), data_date, 120) AS data_date_text, "
                            + "row_count AS cnt, source_file AS source_file, stored_path AS stored_path "
                            + "FROM flux_material_stock_day ORDER BY data_date DESC");
            if (!rows.isEmpty()) {
                Map<String, Object> row = rows.get(0);
                Map<String, Object> out = new LinkedHashMap<>();
                Object dateVal = firstNonNull(row, "data_date_text", "DATA_DATE_TEXT");
                Object rc = firstNonNull(row, "cnt", "CNT");
                out.put("dataDate", dateVal == null ? null : String.valueOf(dateVal).trim());
                out.put("rowCount", rc instanceof Number ? ((Number) rc).longValue() : 0L);
                out.put("sourceFile", firstNonNull(row, "source_file", "SOURCE_FILE"));
                out.put("storedPath", firstNonNull(row, "stored_path", "STORED_PATH"));
                return out;
            }
        } catch (Exception e) {
            log.warn("水位查询失败，回退 listDates: {}", e.getMessage());
        }
        List<Map<String, Object>> dates = listDates();
        if (dates.isEmpty()) {
            Map<String, Object> empty = new LinkedHashMap<>();
            empty.put("dataDate", null);
            empty.put("rowCount", 0L);
            empty.put("sourceFile", null);
            return empty;
        }
        return dates.get(0);
    }

    public Map<String, Object> query(String dataDate, String materialNo, String po, String sn,
                                     String supplier, String qualityStatus, String receivingPlant,
                                     String currentPlant, String productName, String spec,
                                     String category, String location,
                                     Integer page, Integer pageSize) {
        long started = System.currentTimeMillis();
        int pageNum = (page == null || page < 1) ? 1 : page;
        int size = (pageSize == null || pageSize < 1) ? 50 : Math.min(pageSize, 500);

        String day = (dataDate == null || dataDate.trim().isEmpty()) ? latestDate() : dataDate.trim();
        LocalDate parsedDay = parseDateIfAny(day);

        QueryFilters filters = QueryFilters.of(materialNo, po, sn, supplier, qualityStatus,
                receivingPlant, currentPlant, productName, spec, category, location);

        LambdaQueryWrapper<FluxMaterialStock> qw = buildWrapper(parsedDay, filters);

        long total;
        if (parsedDay != null && !filters.hasAny()) {
            total = dayRowCount(parsedDay);
            if (total < 0) {
                total = stockMapper.selectCount(qw);
            }
        } else {
            total = stockMapper.selectCount(qw);
        }

        qw.orderByDesc(FluxMaterialStock::getId);
        Page<FluxMaterialStock> p = stockMapper.selectPage(new Page<>(pageNum, size, false), qw);
        // selectPage(searchCount=false) 不跑 COUNT；自行填 total
        p.setTotal(total);

        long costMs = System.currentTimeMillis() - started;
        if (costMs > 2000) {
            log.warn("材料库存查询偏慢 costMs={} dataDate={} filters={} page={} size={}",
                    costMs, parsedDay, filters.hasAny(), pageNum, size);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", total);
        result.put("page", (long) pageNum);
        result.put("pageSize", (long) size);
        result.put("dataDate", parsedDay != null ? parsedDay.toString() : null);
        result.put("rows", p.getRecords());
        result.put("queryMs", costMs);
        return result;
    }

    /**
     * 导出：scope=all/full → 下载该分区归档的<strong>原文件</strong>；
     * scope=filtered → 按筛选组装 CSV。
     */
    public void exportCsv(HttpServletResponse response, String scope, String dataDate,
                          String materialNo, String po, String sn, String supplier,
                          String qualityStatus, String receivingPlant, String currentPlant,
                          String productName, String spec, String category, String location)
            throws Exception {
        String day = (dataDate == null || dataDate.trim().isEmpty()) ? latestDate() : dataDate.trim();
        LocalDate parsedDay = parseDateIfAny(day);
        if (parsedDay == null) {
            throw new IllegalArgumentException("请先选择导入日期分区");
        }

        boolean all = scope == null || "all".equalsIgnoreCase(scope) || "full".equalsIgnoreCase(scope);
        if (all) {
            exportOriginalFile(response, parsedDay);
            return;
        }

        QueryFilters filters = QueryFilters.of(materialNo, po, sn, supplier, qualityStatus,
                receivingPlant, currentPlant, productName, spec, category, location);

        String fileName = "材料库存_筛选_" + parsedDay + ".csv";
        String encoded = URLEncoder.encode(fileName, StandardCharsets.UTF_8).replace("+", "%20");
        response.setContentType("text/csv;charset=UTF-8");
        response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''" + encoded);
        response.setHeader("Cache-Control", "no-store");

        StringBuilder sql = new StringBuilder(
                "SELECT receiving_plant, current_plant, area, po, material_no, sn, parent_sn, "
                        + "location, container_no, supplier, supplier_desc, version, product_name, "
                        + "spec, category, line_num, orig_qty, qty, supplier_batch, quality_status, "
                        + "date_code, valid_date, receive_time, incoming_date, receiver, warehouse, "
                        + "package_type, recheck_count, raw_barcode, sap_batch, disabled, hold_reason, "
                        + "hold_type, hold_person, hold_time "
                        + "FROM flux_material_stock WHERE data_date = ?");
        List<Object> args = new ArrayList<>();
        args.add(Date.valueOf(parsedDay));
        appendFilterSql(sql, args, filters);
        sql.append(" ORDER BY id DESC");

        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql.toString(),
                     ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY)) {
            for (int i = 0; i < args.size(); i++) {
                ps.setObject(i + 1, args.get(i));
            }
            ps.setFetchSize(1000);
            try (ResultSet rs = ps.executeQuery();
                 BufferedWriter writer = new BufferedWriter(
                         new OutputStreamWriter(response.getOutputStream(), StandardCharsets.UTF_8),
                         1 << 16)) {
                writer.write('\uFEFF');
                writeCsvLine(writer, HEADERS);
                int cols = HEADERS.length;
                while (rs.next()) {
                    String[] line = new String[cols];
                    for (int i = 0; i < cols; i++) {
                        Object v = rs.getObject(i + 1);
                        line[i] = v == null ? "" : String.valueOf(v);
                    }
                    writeCsvLine(writer, line);
                }
                writer.flush();
            }
        }
    }

    /** 全量导出：直接回传导入时归档的原 zip/xlsx。 */
    private void exportOriginalFile(HttpServletResponse response, LocalDate day) throws Exception {
        ensureStoredPathColumn();
        Map<String, Object> meta = null;
        try {
            List<Map<String, Object>> rows = jdbc().queryForList(
                    "SELECT source_file, stored_path FROM flux_material_stock_day WHERE data_date = ?",
                    Date.valueOf(day));
            if (!rows.isEmpty()) {
                meta = rows.get(0);
            }
        } catch (Exception e) {
            log.warn("读取归档元数据失败: {}", e.getMessage());
        }
        if (meta == null) {
            throw new IllegalArgumentException("该导入日无归档记录，无法全量导出原文件");
        }
        Object pathObj = firstNonNull(meta, "stored_path", "STORED_PATH");
        Object nameObj = firstNonNull(meta, "source_file", "SOURCE_FILE");
        if (pathObj == null || !hasText(String.valueOf(pathObj))) {
            throw new IllegalArgumentException("该分区未保留原文件（请重新上传导入后再全量导出）");
        }
        Path file = Paths.get(String.valueOf(pathObj).trim());
        if (!Files.isRegularFile(file)) {
            throw new IllegalArgumentException("原文件不存在或已被清理: " + file);
        }
        String downloadName = nameObj == null || !hasText(String.valueOf(nameObj))
                ? file.getFileName().toString()
                : String.valueOf(nameObj).trim();
        String encoded = URLEncoder.encode(downloadName, StandardCharsets.UTF_8).replace("+", "%20");
        String lower = downloadName.toLowerCase();
        String ctype = lower.endsWith(".zip")
                ? "application/zip"
                : "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
        response.setContentType(ctype);
        response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''" + encoded);
        response.setHeader("Cache-Control", "no-store");
        response.setContentLengthLong(Files.size(file));
        Files.copy(file, response.getOutputStream());
        response.getOutputStream().flush();
    }

    // ==================== 内部 ====================

    private JdbcTemplate jdbc() {
        return new JdbcTemplate(dataSource);
    }

    /** 写入不会被进程重启清空的进度文件，便于排查大文件导入中断。 */
    private void progressLog(String line) {
        try {
            Path dir = Paths.get(archiveDir);
            Files.createDirectories(dir);
            Path p = dir.resolve("import-progress.log");
            String row = java.time.LocalDateTime.now() + " " + line + System.lineSeparator();
            Files.write(p, row.getBytes(StandardCharsets.UTF_8),
                    java.nio.file.StandardOpenOption.CREATE,
                    java.nio.file.StandardOpenOption.WRITE,
                    java.nio.file.StandardOpenOption.APPEND);
        } catch (Exception e) {
            log.debug("progressLog skip: {}", e.getMessage());
        }
    }

    private void deleteByDate(LocalDate day) {
        jdbc().update("DELETE FROM flux_material_stock WHERE data_date = ?", Date.valueOf(day));
        try {
            jdbc().update("DELETE FROM flux_material_stock_day WHERE data_date = ?", Date.valueOf(day));
        } catch (Exception e) {
            log.debug("清理日汇总跳过: {}", e.getMessage());
        }
    }

    private void upsertDaySummary(LocalDate day, long rowCount, String sourceFile, Long fileSize, String storedPath) {
        ensureStoredPathColumn();
        try {
            int updated = jdbc().update(
                    "UPDATE flux_material_stock_day SET row_count = ?, source_file = ?, file_size = ?, "
                            + "stored_path = ?, imported_at = SYSUTCDATETIME(), updated_at = SYSUTCDATETIME() "
                            + "WHERE data_date = ?",
                    rowCount, sourceFile, fileSize, storedPath, Date.valueOf(day));
            if (updated == 0) {
                jdbc().update(
                        "INSERT INTO flux_material_stock_day "
                                + "(data_date, row_count, source_file, file_size, stored_path) VALUES (?,?,?,?,?)",
                        Date.valueOf(day), rowCount, sourceFile, fileSize, storedPath);
            }
        } catch (Exception e) {
            throw new IllegalStateException("写入日汇总失败（解析条数未落库）: " + e.getMessage(), e);
        }
    }

    private void ensureStoredPathColumn() {
        try {
            Integer missing = jdbc().queryForObject(
                    "SELECT CASE WHEN OBJECT_ID(N'dbo.flux_material_stock_day', N'U') IS NULL THEN -1 "
                            + "WHEN COL_LENGTH(N'dbo.flux_material_stock_day', N'stored_path') IS NULL THEN 1 "
                            + "ELSE 0 END",
                    Integer.class);
            if (missing != null && missing == 1) {
                jdbc().execute("ALTER TABLE dbo.flux_material_stock_day ADD stored_path NVARCHAR(1000) NULL");
                log.info("已自动添加 flux_material_stock_day.stored_path");
            }
        } catch (Exception e) {
            log.debug("确保 stored_path 列跳过: {}", e.getMessage());
        }
    }

    /** 无筛选时的总数：用解析入库时写入的日汇总，不用事后 COUNT 覆盖。 */
    private long dayRowCount(LocalDate day) {
        try {
            Long n = jdbc().queryForObject(
                    "SELECT row_count FROM flux_material_stock_day WHERE data_date = ?",
                    Long.class, Date.valueOf(day));
            return n == null ? -1L : n;
        } catch (Exception e) {
            return -1L;
        }
    }

    private void ensureDaySummaryBackfill() {
        try {
            Integer tableMissing = jdbc().queryForObject(
                    "SELECT CASE WHEN OBJECT_ID(N'dbo.flux_material_stock_day', N'U') IS NULL THEN 1 ELSE 0 END",
                    Integer.class);
            if (tableMissing != null && tableMissing == 1) {
                jdbc().execute(
                        "CREATE TABLE dbo.flux_material_stock_day ("
                                + "data_date DATE NOT NULL CONSTRAINT PK_flux_material_stock_day PRIMARY KEY,"
                                + "row_count BIGINT NOT NULL CONSTRAINT DF_flux_msd_row_count DEFAULT (0),"
                                + "source_file NVARCHAR(500) NULL,"
                                + "file_size BIGINT NULL,"
                                + "imported_at DATETIME2 NOT NULL CONSTRAINT DF_flux_msd_imported DEFAULT (SYSUTCDATETIME()),"
                                + "updated_at DATETIME2 NOT NULL CONSTRAINT DF_flux_msd_updated DEFAULT (SYSUTCDATETIME())"
                                + ")");
                log.info("已自动创建 flux_material_stock_day");
            }
            Integer missing = jdbc().queryForObject(
                    "SELECT CASE WHEN EXISTS (SELECT 1 FROM flux_material_stock s "
                            + "  WHERE NOT EXISTS (SELECT 1 FROM flux_material_stock_day d "
                            + "    WHERE d.data_date = s.data_date)) THEN 1 ELSE 0 END",
                    Integer.class);
            if (missing != null && missing == 1) {
                jdbc().update(
                        "INSERT INTO flux_material_stock_day (data_date, row_count, imported_at, updated_at) "
                                + "SELECT s.data_date, COUNT_BIG(1), MAX(s.imported_at), SYSUTCDATETIME() "
                                + "FROM flux_material_stock s "
                                + "WHERE NOT EXISTS (SELECT 1 FROM flux_material_stock_day d "
                                + "  WHERE d.data_date = s.data_date) "
                                + "GROUP BY s.data_date");
                log.info("已回填 flux_material_stock_day");
            }
        } catch (Exception e) {
            log.warn("日汇总回填跳过: {}", e.getMessage());
        }
    }

    private LambdaQueryWrapper<FluxMaterialStock> buildWrapper(LocalDate day, QueryFilters f) {
        LambdaQueryWrapper<FluxMaterialStock> qw = new LambdaQueryWrapper<>();
        if (day != null) {
            qw.eq(FluxMaterialStock::getDataDate, day);
        }
        multiLike(qw, FluxMaterialStock::getMaterialNo, f.materialNo);
        multiLike(qw, FluxMaterialStock::getPo, f.po);
        like(qw, FluxMaterialStock::getSn, f.sn);
        like(qw, FluxMaterialStock::getSupplier, f.supplier);
        eq(qw, FluxMaterialStock::getQualityStatus, f.qualityStatus);
        multiIn(qw, FluxMaterialStock::getReceivingPlant, f.receivingPlant);
        multiIn(qw, FluxMaterialStock::getCurrentPlant, f.currentPlant);
        like(qw, FluxMaterialStock::getProductName, f.productName);
        like(qw, FluxMaterialStock::getSpec, f.spec);
        eq(qw, FluxMaterialStock::getCategory, f.category);
        like(qw, FluxMaterialStock::getLocation, f.location);
        return qw;
    }

    private void appendFilterSql(StringBuilder sql, List<Object> args, QueryFilters f) {
        if (!f.hasAny()) {
            return;
        }
        appendMultiLikeSql(sql, args, "material_no", f.materialNo);
        appendMultiLikeSql(sql, args, "po", f.po);
        if (hasText(f.sn)) {
            sql.append(" AND (sn LIKE ? OR parent_sn LIKE ?)");
            String sn = "%" + f.sn.trim() + "%";
            args.add(sn);
            args.add(sn);
        }
        if (hasText(f.supplier)) {
            sql.append(" AND (supplier LIKE ? OR supplier_desc LIKE ?)");
            String s = "%" + f.supplier.trim() + "%";
            args.add(s);
            args.add(s);
        }
        if (hasText(f.qualityStatus)) {
            sql.append(" AND quality_status = ?");
            args.add(f.qualityStatus.trim());
        }
        appendMultiInSql(sql, args, "receiving_plant", f.receivingPlant);
        appendMultiInSql(sql, args, "current_plant", f.currentPlant);
        if (hasText(f.productName)) {
            sql.append(" AND product_name LIKE ?");
            args.add("%" + f.productName.trim() + "%");
        }
        if (hasText(f.spec)) {
            sql.append(" AND spec LIKE ?");
            args.add("%" + f.spec.trim() + "%");
        }
        if (hasText(f.category)) {
            sql.append(" AND category = ?");
            args.add(f.category.trim());
        }
        if (hasText(f.location)) {
            sql.append(" AND location LIKE ?");
            args.add("%" + f.location.trim() + "%");
        }
    }

    private void appendMultiLikeSql(StringBuilder sql, List<Object> args, String column, String raw) {
        List<String> parts = splitMulti(raw);
        if (parts.isEmpty()) {
            return;
        }
        if (parts.size() == 1) {
            sql.append(" AND ").append(column).append(" LIKE ?");
            args.add("%" + parts.get(0) + "%");
            return;
        }
        sql.append(" AND (");
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) {
                sql.append(" OR ");
            }
            sql.append(column).append(" LIKE ?");
            args.add("%" + parts.get(i) + "%");
        }
        sql.append(')');
    }

    private void multiLike(LambdaQueryWrapper<FluxMaterialStock> qw,
                           com.baomidou.mybatisplus.core.toolkit.support.SFunction<FluxMaterialStock, ?> col,
                           String raw) {
        List<String> parts = splitMulti(raw);
        if (parts.isEmpty()) {
            return;
        }
        if (parts.size() == 1) {
            qw.like(col, parts.get(0));
            return;
        }
        qw.and(w -> {
            for (int i = 0; i < parts.size(); i++) {
                if (i == 0) {
                    w.like(col, parts.get(i));
                } else {
                    w.or().like(col, parts.get(i));
                }
            }
        });
    }

    private void multiIn(LambdaQueryWrapper<FluxMaterialStock> qw,
                         com.baomidou.mybatisplus.core.toolkit.support.SFunction<FluxMaterialStock, ?> col,
                         String raw) {
        List<String> parts = splitMulti(raw);
        if (parts.isEmpty()) {
            return;
        }
        if (parts.size() == 1) {
            qw.eq(col, parts.get(0));
        } else {
            qw.in(col, parts);
        }
    }

    private void appendMultiInSql(StringBuilder sql, List<Object> args, String column, String raw) {
        List<String> parts = splitMulti(raw);
        if (parts.isEmpty()) {
            return;
        }
        if (parts.size() == 1) {
            sql.append(" AND ").append(column).append(" = ?");
            args.add(parts.get(0));
            return;
        }
        sql.append(" AND ").append(column).append(" IN (");
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) {
                sql.append(',');
            }
            sql.append('?');
            args.add(parts.get(i));
        }
        sql.append(')');
    }

    /** 多值：逗号/分号/竖线/空白分隔 */
    private List<String> splitMulti(String raw) {
        List<String> out = new ArrayList<>();
        if (!hasText(raw)) {
            return out;
        }
        String[] parts = raw.trim().split("[,;|\\s]+");
        for (String p : parts) {
            if (p != null) {
                String t = p.trim();
                if (!t.isEmpty()) {
                    out.add(t);
                }
            }
        }
        return out;
    }

    private static Object firstNonNull(Map<String, Object> row, String... keys) {
        for (String k : keys) {
            Object v = row.get(k);
            if (v != null) {
                return v;
            }
        }
        return null;
    }

    private static void writeCsvLine(BufferedWriter writer, String[] cols) throws Exception {
        for (int i = 0; i < cols.length; i++) {
            if (i > 0) {
                writer.write(',');
            }
            writer.write(csvEscape(cols[i]));
        }
        writer.write('\n');
    }

    private static String csvEscape(String raw) {
        if (raw == null) {
            return "";
        }
        boolean needQuote = raw.indexOf(',') >= 0 || raw.indexOf('"') >= 0
                || raw.indexOf('\n') >= 0 || raw.indexOf('\r') >= 0;
        String v = raw.replace("\"", "\"\"");
        return needQuote ? "\"" + v + "\"" : v;
    }

    private LocalDate resolveDate(String dataDate) {
        if (hasText(dataDate)) {
            LocalDate d = parseDateIfAny(dataDate.trim());
            if (d != null) {
                return d;
            }
        }
        return LocalDate.now();
    }

    private LocalDate parseDateIfAny(String s) {
        if (!hasText(s)) {
            return null;
        }
        try {
            return LocalDate.parse(s.trim(), DATE_FMT);
        } catch (Exception e) {
            return null;
        }
    }

    private Path resolveSource(String source) throws Exception {
        if (hasText(source)) {
            return Paths.get(source.trim());
        }
        Path dir = Paths.get(sourceDir);
        if (!Files.isDirectory(dir)) {
            return null;
        }
        List<Path> zips = new ArrayList<>();
        List<Path> xlsx = new ArrayList<>();
        Files.list(dir).forEach(p -> {
            String name = p.getFileName().toString().toLowerCase();
            if (name.endsWith(".zip")) {
                zips.add(p);
            } else if (name.endsWith(".xlsx")) {
                xlsx.add(p);
            }
        });
        Path pick = preferFlux(zips);
        if (pick == null) {
            pick = preferFlux(xlsx);
        }
        if (pick == null) {
            pick = newest(zips);
        }
        if (pick == null) {
            pick = newest(xlsx);
        }
        return pick;
    }

    private Path preferFlux(List<Path> list) {
        Path best = null;
        for (Path p : list) {
            String n = p.getFileName().toString();
            boolean flux = n.toLowerCase().contains("flux") || n.contains("材料库存");
            if (flux) {
                if (best == null || lastModified(p) > lastModified(best)) {
                    best = p;
                }
            }
        }
        return best;
    }

    private Path newest(List<Path> list) {
        Path best = null;
        for (Path p : list) {
            if (best == null || lastModified(p) > lastModified(best)) {
                best = p;
            }
        }
        return best;
    }

    private long lastModified(Path p) {
        try {
            return Files.getLastModifiedTime(p).toMillis();
        } catch (Exception e) {
            return 0;
        }
    }

    private long parseSheet(Path file, LocalDate day, RowSink sink) throws Exception {
        String lower = file.getFileName().toString().toLowerCase();
        if (lower.endsWith(".zip")) {
            try (ZipFile zip = new ZipFile(file.toFile())) {
                ZipEntry inner = firstXlsxEntry(zip);
                if (inner != null) {
                    try (InputStream in = zip.getInputStream(inner)) {
                        return parseNestedXlsx(in, day, sink);
                    }
                }
                ZipEntry sheet = firstMatchingEntry(zip);
                if (sheet == null) {
                    throw new IllegalArgumentException("zip 内未找到 sheet xml: " + file.getFileName());
                }
                try (InputStream in = zip.getInputStream(sheet)) {
                    return parseSheetXml(in, day, sink);
                }
            }
        }
        try (ZipFile zip = new ZipFile(file.toFile())) {
            ZipEntry sheet = firstMatchingEntry(zip);
            if (sheet == null) {
                throw new IllegalArgumentException("xlsx 内未找到 sheet xml: " + file.getFileName());
            }
            try (InputStream in = zip.getInputStream(sheet)) {
                return parseSheetXml(in, day, sink);
            }
        }
    }

    private ZipEntry firstXlsxEntry(ZipFile zip) {
        java.util.Enumeration<? extends ZipEntry> en = zip.entries();
        while (en.hasMoreElements()) {
            ZipEntry e = en.nextElement();
            if (e.isDirectory()) {
                continue;
            }
            if (e.getName().toLowerCase().endsWith(".xlsx")) {
                return e;
            }
        }
        return null;
    }

    private long parseNestedXlsx(InputStream xlsxStream, LocalDate day, RowSink sink) throws Exception {
        try (java.util.zip.ZipInputStream zin = new java.util.zip.ZipInputStream(
                new java.io.BufferedInputStream(xlsxStream, 1 << 20))) {
            java.util.zip.ZipEntry e;
            while ((e = zin.getNextEntry()) != null) {
                if (e.isDirectory()) {
                    continue;
                }
                if (XLSX_ENTRY.matcher(e.getName()).matches()) {
                    return parseSheetXml(zin, day, sink);
                }
            }
        }
        throw new IllegalArgumentException("内层 xlsx 未找到 sheet xml");
    }

    private ZipEntry firstMatchingEntry(ZipFile zip) {
        java.util.Enumeration<? extends ZipEntry> en = zip.entries();
        ZipEntry fallback = null;
        while (en.hasMoreElements()) {
            ZipEntry e = en.nextElement();
            if (e.isDirectory()) {
                continue;
            }
            String n = e.getName();
            if (XLSX_ENTRY.matcher(n).matches()) {
                if (n.endsWith("sheet1.xml")) {
                    return e;
                }
                if (fallback == null) {
                    fallback = e;
                }
            }
        }
        return fallback;
    }

    private long parseSheetXml(InputStream in, LocalDate day, RowSink sink) throws Exception {
        SAXParserFactory factory = SAXParserFactory.newInstance();
        factory.setNamespaceAware(false);
        factory.setXIncludeAware(false);
        try {
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        } catch (Exception ignore) {
            // optional
        }
        SAXParser parser = factory.newSAXParser();
        SheetHandler handler = new SheetHandler(day, sink);
        try {
            parser.parse(new InputSource(in), handler);
        } catch (org.xml.sax.SAXException e) {
            // 表头校验失败：剥出业务 IllegalArgumentException
            Throwable cause = e.getCause();
            if (cause instanceof IllegalArgumentException) {
                throw (IllegalArgumentException) cause;
            }
            if (e.getException() instanceof IllegalArgumentException) {
                throw (IllegalArgumentException) e.getException();
            }
            throw e;
        }
        if (!handler.headerDone) {
            throw new IllegalArgumentException("文件无表头行，无法解析（入口：用户上传 / Agent 定时导出联动）");
        }
        if (handler.headerError != null) {
            throw new IllegalArgumentException(handler.headerError);
        }
        return handler.rowCount;
    }

    /**
     * 表头必须与 FLUX「材料库存查询(新-PMC)」前 35 列完全一致（名称+顺序）。
     * 多出的列忽略；缺列或错位直接失败。
     */
    private static String checkHeaders(String[] cells) {
        int maxCol = -1;
        for (int i = 0; i < cells.length; i++) {
            if (cells[i] != null && !cells[i].trim().isEmpty()) {
                maxCol = i;
            }
        }
        if (maxCol < 0) {
            return "表头为空，请确认是 FLUX「材料库存查询(新-PMC)」导出的 zip/xlsx";
        }
        if (maxCol + 1 < HEADERS.length) {
            return "表头列数不足：期望至少 " + HEADERS.length + " 列，实际 " + (maxCol + 1)
                    + " 列。请使用标准导出文件（勿改表头）";
        }
        List<String> diffs = new ArrayList<>();
        for (int i = 0; i < HEADERS.length; i++) {
            String actual = cells[i] == null ? "" : cells[i].trim();
            if (!HEADERS[i].equals(actual)) {
                diffs.add("第" + (i + 1) + "列期望「" + HEADERS[i] + "」实际「"
                        + (actual.isEmpty() ? "(空)" : actual) + "」");
                if (diffs.size() >= 8) {
                    diffs.add("…");
                    break;
                }
            }
        }
        if (!diffs.isEmpty()) {
            return "表头不匹配，已拒绝导入（两入口相同校验：用户上传 / Agent 联动）。"
                    + String.join("；", diffs);
        }
        return null;
    }

    private boolean hasText(String s) {
        return s != null && !s.trim().isEmpty();
    }

    private void like(LambdaQueryWrapper<FluxMaterialStock> qw,
                      com.baomidou.mybatisplus.core.toolkit.support.SFunction<FluxMaterialStock, ?> col,
                      String v) {
        if (hasText(v)) {
            qw.like(col, v.trim());
        }
    }

    private void eq(LambdaQueryWrapper<FluxMaterialStock> qw,
                    com.baomidou.mybatisplus.core.toolkit.support.SFunction<FluxMaterialStock, ?> col,
                    String v) {
        if (hasText(v)) {
            qw.eq(col, v.trim());
        }
    }

    private BigDecimal parseDecimal(String s) {
        if (!hasText(s)) {
            return null;
        }
        try {
            return new BigDecimal(s.trim()).setScale(4, RoundingMode.HALF_UP);
        } catch (Exception e) {
            return null;
        }
    }

    private String norm(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }

    private static final class QueryFilters {
        final String materialNo;
        final String po;
        final String sn;
        final String supplier;
        final String qualityStatus;
        final String receivingPlant;
        final String currentPlant;
        final String productName;
        final String spec;
        final String category;
        final String location;

        private QueryFilters(String materialNo, String po, String sn, String supplier,
                             String qualityStatus, String receivingPlant, String currentPlant,
                             String productName, String spec, String category, String location) {
            this.materialNo = materialNo;
            this.po = po;
            this.sn = sn;
            this.supplier = supplier;
            this.qualityStatus = qualityStatus;
            this.receivingPlant = receivingPlant;
            this.currentPlant = currentPlant;
            this.productName = productName;
            this.spec = spec;
            this.category = category;
            this.location = location;
        }

        static QueryFilters empty() {
            return new QueryFilters(null, null, null, null, null, null, null,
                    null, null, null, null);
        }

        static QueryFilters of(String materialNo, String po, String sn, String supplier,
                               String qualityStatus, String receivingPlant, String currentPlant,
                               String productName, String spec, String category, String location) {
            return new QueryFilters(materialNo, po, sn, supplier, qualityStatus, receivingPlant,
                    currentPlant, productName, spec, category, location);
        }

        boolean hasAny() {
            return text(materialNo) || text(po) || text(sn) || text(supplier) || text(qualityStatus)
                    || text(receivingPlant) || text(currentPlant) || text(productName) || text(spec)
                    || text(category) || text(location);
        }

        private static boolean text(String s) {
            return s != null && !s.trim().isEmpty();
        }
    }

    private interface RowSink extends AutoCloseable {
        void add(Object[] row) throws Exception;

        void flush() throws Exception;
    }

    /** 解析阶段只写本地 TSV，避免远程 JDBC 拖垮长解析。 */
    private class TsvSink implements RowSink {
        private final java.io.BufferedWriter writer;
        private long written;

        TsvSink(Path file) throws Exception {
            this.writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8,
                    java.nio.file.StandardOpenOption.CREATE,
                    java.nio.file.StandardOpenOption.TRUNCATE_EXISTING,
                    java.nio.file.StandardOpenOption.WRITE);
        }

        @Override
        public void add(Object[] row) throws Exception {
            for (int i = 0; i < row.length; i++) {
                if (i > 0) {
                    writer.write('\t');
                }
                Object v = row[i];
                if (v != null) {
                    writer.write(escapeTsv(String.valueOf(v)));
                }
            }
            writer.newLine();
            written++;
            if (written % 50000 == 0) {
                writer.flush();
                progressLog("TSV rows=" + written);
            }
        }

        @Override
        public void flush() throws Exception {
            writer.flush();
        }

        @Override
        public void close() {
            try {
                writer.flush();
                writer.close();
            } catch (Exception e) {
                log.warn("关闭 TSV 失败: {}", e.getMessage());
            }
        }
    }

    /** 独立连接 + 自动提交，避免远程库大批量插入被外层事务拖死。 */
    private class ImportSink implements RowSink {
        private static final int BATCH = 200;
        private final Connection conn;
        private final PreparedStatement ps;
        private int pending;
        private long flushed;

        ImportSink(String table) throws Exception {
            this.conn = dataSource.getConnection();
            this.conn.setAutoCommit(true);
            this.ps = conn.prepareStatement(buildInsertSql(table));
            try {
                this.conn.setNetworkTimeout(Runnable::run, 600_000);
            } catch (Exception ignore) {
                // JDBC driver may not support
            }
        }

        @Override
        public void add(Object[] row) throws Exception {
            for (int i = 0; i < row.length; i++) {
                ps.setObject(i + 1, row[i]);
            }
            ps.addBatch();
            pending++;
            if (pending >= BATCH) {
                flush();
            }
        }

        @Override
        public void flush() throws Exception {
            if (pending <= 0) {
                return;
            }
            ps.executeBatch();
            ps.clearBatch();
            flushed += pending;
            pending = 0;
            if (flushed % 10000 == 0) {
                log.info("材料库存暂存写入进度 rows={}", flushed);
                progressLog("FLUSH rows=" + flushed);
            }
        }

        @Override
        public void close() {
            try {
                flush();
            } catch (Exception e) {
                log.warn("暂存 flush 失败: {}", e.getMessage());
            }
            try {
                ps.close();
            } catch (Exception ignore) {
                // ignore
            }
            try {
                conn.close();
            } catch (Exception ignore) {
                // ignore
            }
        }
    }

    private String buildInsertSql(String table) {
        StringBuilder cols = new StringBuilder("data_date");
        StringBuilder marks = new StringBuilder("?");
        for (String c : COLUMNS) {
            cols.append(',').append(c);
            marks.append(",?");
        }
        // 显式写入 imported_at，避免暂存表缺 DEFAULT
        cols.append(",imported_at");
        return "INSERT INTO " + table + " (" + cols + ") VALUES (" + marks + ",SYSUTCDATETIME())";
    }

    private class SheetHandler extends DefaultHandler {
        private final LocalDate day;
        private final RowSink sink;
        private final String[] cells = new String[256];
        private Map<String, Integer> headerIndex = new HashMap<>();
        private boolean headerDone = false;
        private int currentCol = -1;
        private final StringBuilder value = new StringBuilder();
        private boolean capture = false;
        private long rowCount = 0;
        private String headerError;

        SheetHandler(LocalDate day, RowSink sink) {
            this.day = day;
            this.sink = sink;
        }

        @Override
        public void startElement(String uri, String localName, String qName, Attributes attrs) {
            if ("c".equals(qName)) {
                currentCol = colIndex(attrs.getValue("r"));
                value.setLength(0);
            } else if ("t".equals(qName) || "v".equals(qName)) {
                value.setLength(0);
                capture = true;
            }
        }

        @Override
        public void characters(char[] ch, int start, int length) {
            if (capture) {
                value.append(ch, start, length);
            }
        }

        @Override
        public void endElement(String uri, String localName, String qName) throws org.xml.sax.SAXException {
            if ("t".equals(qName) || "v".equals(qName)) {
                capture = false;
            } else if ("c".equals(qName)) {
                if (currentCol >= 0 && currentCol < cells.length) {
                    cells[currentCol] = value.toString();
                }
                currentCol = -1;
            } else if ("row".equals(qName)) {
                onRowEnd();
            }
        }

        private void onRowEnd() throws org.xml.sax.SAXException {
            if (!headerDone) {
                headerError = checkHeaders(cells);
                if (headerError != null) {
                    throw new org.xml.sax.SAXException(new IllegalArgumentException(headerError));
                }
                headerIndex = new HashMap<>();
                for (int i = 0; i < HEADERS.length; i++) {
                    headerIndex.put(HEADERS[i], i);
                }
                headerDone = true;
                // 正式分区在暂存全部成功后再替换，此处不删库
                clearCells();
                return;
            }
            Object[] row = new Object[36];
            row[0] = Date.valueOf(day);
            for (int j = 0; j < HEADERS.length; j++) {
                Integer idx = headerIndex.get(HEADERS[j]);
                String val = idx == null ? null : norm(cells[idx]);
                if (j == IDX_ORIG_QTY || j == IDX_QTY) {
                    row[j + 1] = parseDecimal(val);
                } else {
                    row[j + 1] = val;
                }
            }
            try {
                sink.add(row);
            } catch (Exception e) {
                throw new org.xml.sax.SAXException(e);
            }
            rowCount++;
            if (rowCount % 50000 == 0) {
                log.info("材料库存解析进度 rows={}", rowCount);
            }
            clearCells();
        }

        private void clearCells() {
            for (int i = 0; i < cells.length; i++) {
                cells[i] = null;
            }
        }
    }

    private static int colIndex(String ref) {
        if (ref == null) {
            return -1;
        }
        int idx = 0;
        for (int i = 0; i < ref.length(); i++) {
            char ch = ref.charAt(i);
            if (ch >= 'A' && ch <= 'Z') {
                idx = idx * 26 + (ch - 'A' + 1);
            } else if (ch >= 'a' && ch <= 'z') {
                idx = idx * 26 + (ch - 'a' + 1);
            } else {
                break;
            }
        }
        return idx - 1;
    }
}
