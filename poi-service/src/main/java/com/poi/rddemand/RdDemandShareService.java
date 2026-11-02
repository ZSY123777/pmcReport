package com.poi.rddemand;

import com.alibaba.druid.pool.DruidDataSource;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import javax.sql.DataSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
public class RdDemandShareService {

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final TypeReference<List<String>> COLUMNS_TYPE = new TypeReference<List<String>>() {
    };
    private static final TypeReference<List<Map<String, String>>> ROWS_TYPE = new TypeReference<List<Map<String, String>>>() {
    };

    @Autowired
    private DataSource dataSource;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private RdDemandProperties properties;

    private final Object schemaLock = new Object();
    private volatile boolean localReady;
    private volatile boolean prodReady;
    private volatile JdbcTemplate prodJdbc;

    public Map<String, Object> importUploaded(MultipartFile file, String source, Long reportedSize) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new RdDemandRejectException("文件是空的，未入库");
        }
        String fileName = fileNameOf(file.getOriginalFilename());
        byte[] bytes = file.getBytes();
        if (bytes.length == 0) {
            throw new RdDemandRejectException("文件是空的，未入库");
        }
        RdDemandExcelParser.ParsedWorkbook parsed = RdDemandExcelParser.parse(bytes);
        return finishImport(fileName, bytes, source, reportedSize, parsed);
    }

    /**
     * 本机监视程序已用 Excel 读成 JSON（亿赛通密文无法被 POI 直接打开）。
     * file 仍按共享目录原字节归档；表头按各 sheet 动态列存 JSON。
     */
    public Map<String, Object> importParsed(MultipartFile file, String source, Long reportedSize, String sheetsJson)
            throws IOException {
        if (file == null || file.isEmpty()) {
            throw new RdDemandRejectException("文件是空的，未入库");
        }
        if (sheetsJson == null || sheetsJson.trim().isEmpty()) {
            throw new RdDemandRejectException("没有解析数据，未入库");
        }
        String fileName = fileNameOf(file.getOriginalFilename());
        byte[] bytes = file.getBytes();
        if (bytes.length == 0) {
            throw new RdDemandRejectException("文件是空的，未入库");
        }
        RdDemandExcelParser.ParsedWorkbook parsed = parseSheetsJson(sheetsJson);
        if (parsed.sheets.isEmpty() || parsed.totalRows == 0) {
            throw new RdDemandRejectException("读取结果为 0 行，未入库");
        }
        return finishImport(fileName, bytes, source, reportedSize, parsed);
    }

    private Map<String, Object> finishImport(String fileName, byte[] bytes, String source, Long reportedSize,
                                            RdDemandExcelParser.ParsedWorkbook parsed) {
        LocalDateTime started = LocalDateTime.now();
        LocalDate dataDate = started.toLocalDate();
        long fileSize = reportedSize != null && reportedSize > 0 ? reportedSize : bytes.length;
        String src = normalizeSource(source);
        ensureLocal();
        boolean copyEnabled = copyEnabled();
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        Long importId = tx.execute(status -> insertLocal(dataDate, fileName, fileSize, bytes, src, started, parsed, !copyEnabled));
        if (importId == null) {
            throw new IllegalStateException("导入未写入");
        }
        String prodError = null;
        boolean prodCopied = !copyEnabled;
        if (copyEnabled) {
            prodError = copyOne(importId);
            prodCopied = prodError == null;
        }
        log.info("RD需求汇总导入 file={} date={} rows={} prodCopied={}", fileName, dataDate, parsed.totalRows, prodCopied);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("importId", importId);
        result.put("dataDate", dataDate.toString());
        result.put("fileName", fileName);
        result.put("fileSize", fileSize);
        result.put("sheetCount", parsed.sheets.size());
        result.put("rowCount", parsed.totalRows);
        result.put("prodCopied", prodCopied);
        result.put("prodCopyError", prodError);
        List<Map<String, Object>> sheets = new ArrayList<>();
        for (RdDemandExcelParser.ParsedSheet sheet : parsed.sheets) {
            Map<String, Object> one = new LinkedHashMap<>();
            one.put("sheetName", sheet.name);
            one.put("headerRow", sheet.headerRow);
            one.put("rowCount", sheet.rows.size());
            sheets.add(one);
        }
        result.put("sheets", sheets);
        return result;
    }

    @SuppressWarnings("unchecked")
    private RdDemandExcelParser.ParsedWorkbook parseSheetsJson(String sheetsJson) throws IOException {
        Map<String, Object> root = objectMapper.readValue(sheetsJson, Map.class);
        Object sheetsNode = root.get("sheets");
        if (!(sheetsNode instanceof List)) {
            throw new RdDemandRejectException("解析数据格式不对，未入库");
        }
        RdDemandExcelParser.ParsedWorkbook parsed = new RdDemandExcelParser.ParsedWorkbook();
        int index = 0;
        for (Object item : (List<?>) sheetsNode) {
            if (!(item instanceof Map)) {
                continue;
            }
            Map<?, ?> sheetMap = (Map<?, ?>) item;
            RdDemandExcelParser.ParsedSheet sheet = new RdDemandExcelParser.ParsedSheet();
            sheet.index = index++;
            Object name = sheetMap.get("name");
            if (name == null) {
                name = sheetMap.get("sheetName");
            }
            sheet.name = name == null ? ("Sheet" + sheet.index) : String.valueOf(name);
            Object headerRow = sheetMap.get("headerRow");
            sheet.headerRow = headerRow == null ? 1 : Integer.parseInt(String.valueOf(headerRow));
            Object columnsNode = sheetMap.get("columns");
            if (columnsNode instanceof List) {
                for (Object col : (List<?>) columnsNode) {
                    sheet.columns.add(col == null ? "" : String.valueOf(col));
                }
            }
            Object rowsNode = sheetMap.get("rows");
            if (rowsNode instanceof List) {
                for (Object rowObj : (List<?>) rowsNode) {
                    if (!(rowObj instanceof Map)) {
                        continue;
                    }
                    Map<String, String> row = new LinkedHashMap<>();
                    for (Map.Entry<?, ?> e : ((Map<?, ?>) rowObj).entrySet()) {
                        row.put(String.valueOf(e.getKey()), e.getValue() == null ? "" : String.valueOf(e.getValue()));
                    }
                    if (!row.isEmpty()) {
                        sheet.rows.add(row);
                    }
                }
            }
            if (sheet.columns.isEmpty() && !sheet.rows.isEmpty()) {
                sheet.columns.addAll(sheet.rows.get(0).keySet());
            }
            if (sheet.columns.isEmpty()) {
                continue;
            }
            parsed.sheets.add(sheet);
            parsed.totalRows += sheet.rows.size();
        }
        return parsed;
    }

    public List<Map<String, Object>> listDates() {
        ensureLocal();
        return localJdbc().query(
                "SELECT CONVERT(varchar(10), data_date, 23), COUNT(*), SUM(row_count), MAX(imported_at) "
                        + "FROM dbo.rd_demand_import GROUP BY data_date ORDER BY data_date DESC",
                (rs, n) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("dataDate", rs.getString(1));
                    row.put("fileCount", rs.getInt(2));
                    row.put("rowCount", rs.getLong(3));
                    row.put("lastImported", formatTs(rs.getTimestamp(4)));
                    return row;
                });
    }

    public List<Map<String, Object>> listFiles(String dataDate) {
        LocalDate date = parseDate(dataDate);
        ensureLocal();
        return localJdbc().query(
                "SELECT id, file_name, file_size, sheet_count, row_count, source, imported_at, prod_copied, prod_copy_error "
                        + "FROM dbo.rd_demand_import WHERE data_date = ? ORDER BY imported_at DESC, id DESC",
                (rs, n) -> fileRow(rs),
                Date.valueOf(date));
    }

    public List<Map<String, Object>> listSheets(long importId) {
        ensureLocal();
        return localJdbc().query(
                "SELECT id, sheet_index, sheet_name, header_row, row_count "
                        + "FROM dbo.rd_demand_sheet WHERE import_id = ? ORDER BY sheet_index",
                (rs, n) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", rs.getLong(1));
                    row.put("sheetIndex", rs.getInt(2));
                    row.put("sheetName", rs.getString(3));
                    row.put("headerRow", rs.getInt(4));
                    row.put("rowCount", rs.getInt(5));
                    return row;
                },
                importId);
    }

    public Map<String, Object> pageRows(long sheetId, Integer page, Integer pageSize) throws IOException {
        int p = page == null || page < 1 ? 1 : page;
        int size = pageSize == null || pageSize < 1 ? 100 : Math.min(pageSize, 500);
        ensureLocal();
        List<Map<String, Object>> found = localJdbc().query(
                "SELECT sheet_name, header_row, row_count, columns_json, rows_json FROM dbo.rd_demand_sheet WHERE id = ?",
                (rs, n) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("sheetName", rs.getString(1));
                    row.put("headerRow", rs.getInt(2));
                    row.put("rowCount", rs.getInt(3));
                    row.put("columnsJson", rs.getString(4));
                    row.put("rowsJson", rs.getString(5));
                    return row;
                },
                sheetId);
        if (found.isEmpty()) {
            throw new RdDemandRejectException("没有这张表");
        }
        Map<String, Object> raw = found.get(0);
        List<String> columns = objectMapper.readValue(String.valueOf(raw.get("columnsJson")), COLUMNS_TYPE);
        List<Map<String, String>> rows = objectMapper.readValue(String.valueOf(raw.get("rowsJson")), ROWS_TYPE);
        Map<String, String> monthLabels = RdDemandExcelParser.monthSerialHeaderRenames(columns);
        if (!monthLabels.isEmpty()) {
            List<String> labeled = new ArrayList<>();
            for (String column : columns) {
                labeled.add(monthLabels.getOrDefault(column, column));
            }
            columns = labeled;
        }
        int total = rows.size();
        int from = Math.min((p - 1) * size, total);
        int to = Math.min(from + size, total);
        List<Map<String, String>> pageRows = new ArrayList<>();
        for (Map<String, String> row : rows.subList(from, to)) {
            pageRows.add(RdDemandExcelParser.renameRowKeys(row, monthLabels));
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("sheetId", sheetId);
        result.put("sheetName", raw.get("sheetName"));
        result.put("headerRow", raw.get("headerRow"));
        result.put("columns", columns);
        result.put("rows", pageRows);
        result.put("total", total);
        result.put("page", p);
        result.put("pageSize", size);
        return result;
    }

    public Map<String, Object> original(long importId) {
        ensureLocal();
        List<Map<String, Object>> found = localJdbc().query(
                "SELECT file_name, file_bytes FROM dbo.rd_demand_import WHERE id = ?",
                (rs, n) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("fileName", rs.getString(1));
                    row.put("bytes", rs.getBytes(2));
                    return row;
                },
                importId);
        if (found.isEmpty() || found.get(0).get("bytes") == null) {
            throw new RdDemandRejectException("原文件不存在");
        }
        return found.get(0);
    }

    /** 每个文件名只返回最近一次导入的大小，供监视程序比对。 */
    public List<Map<String, Object>> watchManifest() {
        ensureLocal();
        return localJdbc().query(
                "SELECT file_name, file_size, imported_at, id FROM ("
                        + "SELECT file_name, file_size, imported_at, id, "
                        + "ROW_NUMBER() OVER (PARTITION BY file_name ORDER BY imported_at DESC, id DESC) AS rn "
                        + "FROM dbo.rd_demand_import) t WHERE rn = 1",
                (rs, n) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("fileName", rs.getString(1));
                    row.put("fileSize", rs.getLong(2));
                    row.put("importedAt", formatTs(rs.getTimestamp(3)));
                    row.put("importId", rs.getLong(4));
                    return row;
                });
    }

    public Map<String, Object> retryProdCopy() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("enabled", copyEnabled());
        if (!copyEnabled()) {
            result.put("retried", 0);
            result.put("failed", 0);
            return result;
        }
        ensureLocal();
        List<Long> ids = localJdbc().query(
                "SELECT id FROM dbo.rd_demand_import WHERE prod_copied = 0 ORDER BY id",
                (rs, n) -> rs.getLong(1));
        int failed = 0;
        for (Long id : ids) {
            if (copyOne(id) != null) {
                failed++;
            }
        }
        result.put("retried", ids.size());
        result.put("failed", failed);
        return result;
    }

    private Long insertLocal(LocalDate dataDate, String fileName, long fileSize, byte[] bytes, String source,
                             LocalDateTime importedAt, RdDemandExcelParser.ParsedWorkbook parsed, boolean markCopied) {
        long importId = insertImport(localJdbc(), dataDate, fileName, fileSize, bytes, parsed.sheets.size(),
                parsed.totalRows, source, importedAt, markCopied, null, null);
        for (RdDemandExcelParser.ParsedSheet sheet : parsed.sheets) {
            insertSheet(localJdbc(), importId, dataDate, sheet);
        }
        return importId;
    }

    /** @return null 表示生产库已写上；否则是失败原因 */
    private String copyOne(long localId) {
        try {
            JdbcTemplate prod = prodJdbc();
            ensureProd(prod);
            List<Long> existing = prod.query(
                    "SELECT TOP 1 id FROM dbo.rd_demand_import WHERE local_import_id = ?",
                    (rs, n) -> rs.getLong(1),
                    localId);
            if (!existing.isEmpty()) {
                markProd(localId, true, null);
                return null;
            }
            List<Object[]> imports = localJdbc().query(
                    "SELECT data_date, file_name, file_size, file_bytes, sheet_count, row_count, source, imported_at "
                            + "FROM dbo.rd_demand_import WHERE id = ?",
                    (rs, n) -> new Object[] {
                            rs.getDate(1).toLocalDate(),
                            rs.getString(2),
                            rs.getLong(3),
                            rs.getBytes(4),
                            rs.getInt(5),
                            rs.getInt(6),
                            rs.getString(7),
                            rs.getTimestamp(8).toLocalDateTime()
                    },
                    localId);
            if (imports.isEmpty()) {
                return "本地记录不存在";
            }
            Object[] head = imports.get(0);
            List<Object[]> sheets = localJdbc().query(
                    "SELECT sheet_index, sheet_name, header_row, columns_json, rows_json, row_count "
                            + "FROM dbo.rd_demand_sheet WHERE import_id = ? ORDER BY sheet_index",
                    (rs, n) -> new Object[] {
                            rs.getInt(1), rs.getString(2), rs.getInt(3), rs.getString(4), rs.getString(5), rs.getInt(6)
                    },
                    localId);
            prod.execute((Connection conn) -> {
                boolean auto = conn.getAutoCommit();
                conn.setAutoCommit(false);
                try {
                    long prodId = insertImport(conn,
                            (LocalDate) head[0],
                            (String) head[1],
                            (Long) head[2],
                            (byte[]) head[3],
                            (Integer) head[4],
                            (Integer) head[5],
                            (String) head[6],
                            (LocalDateTime) head[7],
                            true,
                            null,
                            localId);
                    for (Object[] sheet : sheets) {
                        insertSheet(conn, prodId, (LocalDate) head[0],
                                (Integer) sheet[0], (String) sheet[1], (Integer) sheet[2],
                                (String) sheet[3], (String) sheet[4], (Integer) sheet[5]);
                    }
                    conn.commit();
                } catch (Exception e) {
                    conn.rollback();
                    if (e instanceof SQLException) {
                        throw (SQLException) e;
                    }
                    throw new SQLException(e.getMessage(), e);
                } finally {
                    conn.setAutoCommit(auto);
                }
                return null;
            });
            markProd(localId, true, null);
            return null;
        } catch (Exception e) {
            String msg = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            log.warn("RD需求汇总复制到生产库失败 id={}: {}", localId, msg);
            try {
                markProd(localId, false, msg);
            } catch (Exception ignored) {
                log.warn("回写生产复制失败状态也失败 id={}", localId);
            }
            return clip(msg, 900);
        }
    }

    private long insertImport(JdbcTemplate jdbc, LocalDate dataDate, String fileName, long fileSize, byte[] bytes,
                              int sheetCount, int rowCount, String source, LocalDateTime importedAt,
                              boolean prodCopied, String prodError, Long localImportId) {
        Long id = jdbc.execute((Connection conn) -> insertImport(conn, dataDate, fileName, fileSize, bytes,
                sheetCount, rowCount, source, importedAt, prodCopied, prodError, localImportId));
        if (id == null) {
            throw new IllegalStateException("未取得导入编号");
        }
        return id;
    }

    private long insertImport(Connection conn, LocalDate dataDate, String fileName, long fileSize, byte[] bytes,
                              int sheetCount, int rowCount, String source, LocalDateTime importedAt,
                              boolean prodCopied, String prodError, Long localImportId) throws SQLException {
        String sql = "INSERT INTO dbo.rd_demand_import "
                + "(data_date, file_name, file_size, file_bytes, sheet_count, row_count, source, imported_at, prod_copied, prod_copy_error, local_import_id) "
                + "OUTPUT INSERTED.id VALUES (?,?,?,?,?,?,?,?,?,?,?)";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setDate(1, Date.valueOf(dataDate));
            ps.setNString(2, clip(fileName, 500));
            ps.setLong(3, fileSize);
            ps.setBytes(4, bytes);
            ps.setInt(5, sheetCount);
            ps.setInt(6, rowCount);
            if (source == null) {
                ps.setNull(7, Types.NVARCHAR);
            } else {
                ps.setNString(7, source);
            }
            ps.setTimestamp(8, Timestamp.valueOf(importedAt));
            ps.setBoolean(9, prodCopied);
            if (prodError == null) {
                ps.setNull(10, Types.NVARCHAR);
            } else {
                ps.setNString(10, clip(prodError, 1000));
            }
            if (localImportId == null) {
                ps.setNull(11, Types.BIGINT);
            } else {
                ps.setLong(11, localImportId);
            }
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw new SQLException("未取得导入编号");
                }
                long id = rs.getLong(1);
                if (rs.wasNull() || id <= 0) {
                    throw new SQLException("未取得导入编号");
                }
                return id;
            }
        }
    }

    private void insertSheet(JdbcTemplate jdbc, long importId, LocalDate dataDate, RdDemandExcelParser.ParsedSheet sheet) {
        try {
            String columnsJson = objectMapper.writeValueAsString(sheet.columns);
            String rowsJson = objectMapper.writeValueAsString(sheet.rows);
            jdbc.update(
                    "INSERT INTO dbo.rd_demand_sheet "
                            + "(import_id, data_date, sheet_index, sheet_name, header_row, columns_json, rows_json, row_count) "
                            + "VALUES (?,?,?,?,?,?,?,?)",
                    importId,
                    Date.valueOf(dataDate),
                    sheet.index,
                    sheet.name,
                    sheet.headerRow,
                    columnsJson,
                    rowsJson,
                    sheet.rows.size());
        } catch (IOException e) {
            throw new IllegalStateException("表格 JSON 生成失败", e);
        }
    }

    private void insertSheet(Connection conn, long importId, LocalDate dataDate, int sheetIndex, String sheetName,
                             int headerRow, String columnsJson, String rowsJson, int rowCount) throws SQLException {
        String sql = "INSERT INTO dbo.rd_demand_sheet "
                + "(import_id, data_date, sheet_index, sheet_name, header_row, columns_json, rows_json, row_count) "
                + "VALUES (?,?,?,?,?,?,?,?)";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, importId);
            ps.setDate(2, Date.valueOf(dataDate));
            ps.setInt(3, sheetIndex);
            ps.setNString(4, clip(sheetName, 200));
            ps.setInt(5, headerRow);
            ps.setNString(6, columnsJson);
            ps.setNString(7, rowsJson);
            ps.setInt(8, rowCount);
            ps.executeUpdate();
        }
    }

    private void markProd(long localId, boolean copied, String error) {
        localJdbc().update(
                "UPDATE dbo.rd_demand_import SET prod_copied = ?, prod_copy_error = ? WHERE id = ?",
                copied,
                error == null ? null : clip(error, 1000),
                localId);
    }

    private Map<String, Object> fileRow(ResultSet rs) throws SQLException {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", rs.getLong(1));
        row.put("fileName", rs.getString(2));
        row.put("fileSize", rs.getLong(3));
        row.put("sheetCount", rs.getInt(4));
        row.put("rowCount", rs.getInt(5));
        row.put("source", rs.getString(6));
        row.put("importedAt", formatTs(rs.getTimestamp(7)));
        row.put("prodCopied", rs.getBoolean(8));
        row.put("prodCopyError", rs.getString(9));
        return row;
    }

    /**
     * 监视程序日志只写本地库。同一时刻、同一句话不重复插入。
     * body 可以是单条 {loggedAt, message}，或 {lines:[...]}。
     */
    public Map<String, Object> appendWatchLogs(Map<String, Object> body) {
        ensureLocal();
        List<Map<String, String>> lines = new ArrayList<>();
        if (body != null && body.get("lines") instanceof List) {
            for (Object item : (List<?>) body.get("lines")) {
                if (item instanceof Map) {
                    lines.add(readLogLine((Map<?, ?>) item));
                }
            }
        } else if (body != null) {
            lines.add(readLogLine(body));
        }
        if (lines.isEmpty()) {
            throw new RdDemandRejectException("没有要记录的日志");
        }
        if (lines.size() > 500) {
            throw new RdDemandRejectException("一次最多记录 500 条");
        }
        JdbcTemplate jdbc = localJdbc();
        int inserted = 0;
        for (Map<String, String> line : lines) {
            String message = line.get("message");
            if (message == null || message.trim().isEmpty()) {
                continue;
            }
            message = message.trim();
            if (message.length() > 2000) {
                message = message.substring(0, 2000);
            }
            LocalDateTime at = parseLogTime(line.get("loggedAt"));
            String kind = watchEventKind(message);
            String hash = sha256(TS.format(at) + "\n" + message);
            int n = jdbc.update(
                    "IF NOT EXISTS (SELECT 1 FROM dbo.rd_demand_watch_log WHERE msg_hash = ?) "
                            + "INSERT INTO dbo.rd_demand_watch_log (logged_at, event_kind, message, msg_hash) VALUES (?, ?, ?, ?)",
                    hash, Timestamp.valueOf(at), kind, message, hash);
            inserted += n;
            // 本地库写入后同步生产（失败不回滚本地；与文件 prod-copy 同策略）
            copyWatchLogToProd(at, kind, message, hash);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("received", lines.size());
        out.put("inserted", inserted);
        out.put("prodCopyEnabled", copyEnabled());
        return out;
    }

    private void copyWatchLogToProd(LocalDateTime at, String kind, String message, String hash) {
        if (!copyEnabled()) {
            return;
        }
        try {
            JdbcTemplate prod = prodJdbc();
            ensureProd(prod);
            prod.update(
                    "IF NOT EXISTS (SELECT 1 FROM dbo.rd_demand_watch_log WHERE msg_hash = ?) "
                            + "INSERT INTO dbo.rd_demand_watch_log (logged_at, event_kind, message, msg_hash) VALUES (?, ?, ?, ?)",
                    hash, Timestamp.valueOf(at), kind, message, hash);
        } catch (Exception e) {
            log.warn("RD监视日志同步生产失败: {}", e.getMessage());
        }
    }

    public Map<String, Object> pageWatchLogs(String date, String keyword, String eventKind, Integer page, Integer pageSize) {
        ensureLocal();
        LocalDate day = (date == null || date.trim().isEmpty()) ? LocalDate.now() : parseDate(date.trim());
        int size = pageSize == null || pageSize < 1 ? 100 : Math.min(pageSize, 200);
        int pageNo = page == null || page < 1 ? 1 : page;
        int offset = (pageNo - 1) * size;
        String word = keyword == null ? "" : keyword.trim();
        String kind = eventKind == null ? "" : eventKind.trim();
        List<Object> args = new ArrayList<>();
        StringBuilder where = new StringBuilder(" WHERE logged_at >= ? AND logged_at < ?");
        args.add(Timestamp.valueOf(day.atStartOfDay()));
        args.add(Timestamp.valueOf(day.plusDays(1).atStartOfDay()));
        if (!word.isEmpty()) {
            where.append(" AND message LIKE ? ESCAPE '\\'");
            args.add("%" + escapeLike(word) + "%");
        }
        if ("problem".equals(kind)) {
            where.append(" AND event_kind IN ('failed', 'rejected')");
        } else if ("scan".equals(kind)) {
            where.append(" AND event_kind IN ('start', 'end')");
        } else if (!kind.isEmpty() && !"all".equals(kind)) {
            where.append(" AND event_kind = ?");
            args.add(kind);
        }
        JdbcTemplate jdbc = localJdbc();
        Integer total = jdbc.queryForObject(
                "SELECT COUNT(1) FROM dbo.rd_demand_watch_log" + where, Integer.class, args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(offset);
        pageArgs.add(size);
        List<Map<String, Object>> rows = jdbc.query(
                "SELECT id, logged_at, event_kind, message FROM dbo.rd_demand_watch_log"
                        + where + " ORDER BY logged_at DESC, id DESC OFFSET ? ROWS FETCH NEXT ? ROWS ONLY",
                (rs, i) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", rs.getLong("id"));
                    row.put("loggedAt", formatTs(rs.getTimestamp("logged_at")));
                    row.put("eventKind", rs.getString("event_kind"));
                    row.put("message", rs.getString("message"));
                    return row;
                },
                pageArgs.toArray());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("date", day.toString());
        out.put("total", total == null ? 0 : total);
        out.put("page", pageNo);
        out.put("pageSize", size);
        out.put("rows", rows);
        return out;
    }

    private static Map<String, String> readLogLine(Map<?, ?> raw) {
        Map<String, String> line = new LinkedHashMap<>();
        Object at = raw.get("loggedAt");
        Object message = raw.get("message");
        line.put("loggedAt", at == null ? "" : String.valueOf(at));
        line.put("message", message == null ? "" : String.valueOf(message));
        return line;
    }

    private static LocalDateTime parseLogTime(String text) {
        if (text == null || text.trim().isEmpty()) {
            return LocalDateTime.now();
        }
        String value = text.trim().replace('T', ' ');
        if (value.length() >= 19) {
            value = value.substring(0, 19);
        }
        try {
            return LocalDateTime.parse(value, TS);
        } catch (Exception e) {
            return LocalDateTime.now();
        }
    }

    static String watchEventKind(String message) {
        String text = message == null ? "" : message;
        if (text.contains("开始扫描")) {
            return "start";
        }
        if (text.contains("扫描结束")) {
            return "end";
        }
        if (text.contains("已上传")) {
            return "uploaded";
        }
        if (text.contains("未入库")) {
            return "rejected";
        }
        if (text.contains("失败") || text.contains("不可用") || text.contains("无响应")) {
            return "failed";
        }
        return "info";
    }

    private static String escapeLike(String word) {
        return word.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static String sha256(String raw) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] dig = md.digest(raw.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(dig.length * 2);
            for (byte b : dig) {
                sb.append(String.format("%02x", b & 0xff));
            }
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(raw.hashCode());
        }
    }

    private JdbcTemplate localJdbc() {
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        jdbc.setQueryTimeout(600);
        return jdbc;
    }

    private void ensureLocal() {
        if (localReady) {
            return;
        }
        synchronized (schemaLock) {
            if (localReady) {
                return;
            }
            JdbcTemplate local = localJdbc();
            RdDemandSchema.ensure(local);
            RdDemandSchema.ensureWatchLog(local);
            localReady = true;
        }
    }

    private void ensureProd(JdbcTemplate prod) {
        if (prodReady) {
            return;
        }
        synchronized (schemaLock) {
            if (prodReady) {
                return;
            }
            RdDemandSchema.ensure(prod);
            RdDemandSchema.ensureWatchLog(prod);
            prodReady = true;
        }
    }

    private JdbcTemplate prodJdbc() {
        if (prodJdbc != null) {
            return prodJdbc;
        }
        synchronized (schemaLock) {
            if (prodJdbc != null) {
                return prodJdbc;
            }
            RdDemandProperties.ProdCopy cfg = properties.getProdCopy();
            if (cfg.getUrl() == null || cfg.getUrl().trim().isEmpty()) {
                throw new IllegalStateException("未配置生产库地址");
            }
            DruidDataSource ds = new DruidDataSource();
            ds.setDriverClassName("com.microsoft.sqlserver.jdbc.SQLServerDriver");
            ds.setUrl(cfg.getUrl().trim());
            ds.setUsername(cfg.getUsername());
            ds.setPassword(cfg.getPassword());
            ds.setInitialSize(0);
            ds.setMinIdle(0);
            ds.setMaxActive(2);
            ds.setMaxWait(20000);
            ds.setBreakAfterAcquireFailure(true);
            ds.setConnectionErrorRetryAttempts(0);
            ds.setTestWhileIdle(true);
            ds.setValidationQuery("SELECT 1");
            ds.setName("rdDemandProd");
            prodJdbc = new JdbcTemplate(ds);
            return prodJdbc;
        }
    }

    private boolean copyEnabled() {
        return properties.getProdCopy() != null && properties.getProdCopy().isEnabled();
    }

    private static LocalDate parseDate(String dataDate) {
        if (dataDate == null || dataDate.trim().isEmpty()) {
            throw new RdDemandRejectException("请选择导入日期");
        }
        try {
            return LocalDate.parse(dataDate.trim());
        } catch (Exception e) {
            throw new RdDemandRejectException("导入日期不正确");
        }
    }

    private static String fileNameOf(String original) {
        String name = original == null ? "" : original.trim();
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        if (slash >= 0) {
            name = name.substring(slash + 1).trim();
        }
        if (name.isEmpty()) {
            name = "未命名.xlsx";
        }
        return name;
    }

    private static String normalizeSource(String source) {
        String text = source == null ? "" : source.trim();
        if (text.isEmpty()) {
            return "manual";
        }
        return text.length() > 40 ? text.substring(0, 40) : text;
    }

    private static String formatTs(Timestamp ts) {
        if (ts == null) {
            return "";
        }
        return TS.format(ts.toLocalDateTime());
    }

    private static String clip(String text, int max) {
        if (text == null) {
            return null;
        }
        return text.length() <= max ? text : text.substring(0, max);
    }
}
