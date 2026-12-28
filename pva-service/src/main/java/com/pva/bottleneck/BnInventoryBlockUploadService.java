package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 「库存禁用上传」页后端：读 WMS 禁用导出 xlsx 的「WMS禁用合并」sheet，
 * 按表头名解析（fac/strPartNumber/Qty…），全表替换到全局统一 BN_InventoryBlock。
 * 各人瓶颈导入时按 BOM 料号自动补齐（{@link BnInventoryBlockAutoFill}）。
 */
@Service
public class BnInventoryBlockUploadService {

    private static final Logger log = LoggerFactory.getLogger(BnInventoryBlockUploadService.class);

    /** WMS 禁用导出列名 → BN_InventoryBlock 列（与瓶颈模板「库存禁用」一一对应）。 */
    private static final String[][] COLUMN_MAP = {
            {"fac", "Plant"},
            {"dtReceive", "StockInTime"},
            {"strPartNumber", "MaterialNo"},
            {"strVersion", "MaterialRev"},
            {"strPNSN", "Barcode"},
            {"strStoreID", "StorageLocation"},
            {"strPartName", "ShortDesc"},
            {"Qty", "Qty"},
            {"strVendorCode", "VendorCode"},
            {"strVendorName", "VendorName"},
            {"strLotNo", "BatchNo"},
            {"strDateCode", "IncomingDate"},
            {"strLocation", "StrLocation"},
            {"dt_Validity", "ValidityDate"},
            {"MFRNR", "OriginalFactory"},
            {"MFRNAME", "OriginalFactoryName"},
            {"MFRPN", "MfrPn"},
            {"EMATN", "MaterialMpn"},
            {"numIsDisabled", "IsBlocked"},
    };

    private static final String SHEET_NAME = "WMS禁用合并";

    private final JdbcTemplate jdbcTemplate;

    @Value("${pva.inventory-block.directory:./data/inventory-block}")
    private String originalDir;

    public BnInventoryBlockUploadService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Map<String, Object> importWmsBlock(MultipartFile file, String operator) throws Exception {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("文件是空的");
        }
        byte[] bytes = file.getBytes();
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            Sheet sheet = wb.getSheet(SHEET_NAME);
            if (sheet == null) {
                sheet = findSheetByHeader(wb);
            }
            if (sheet == null) {
                throw new IllegalArgumentException("没找到「" + SHEET_NAME + "」sheet，请上传 WMS 禁用导出原表");
            }
            Map<String, Object> out = importSheet(sheet, operator);
            saveOriginal(bytes, file.getOriginalFilename());
            out.put("original", originalInfo());
            return out;
        }
    }

    public byte[] originalBytes() throws Exception {
        Path file = originalFile();
        if (file == null || !Files.isRegularFile(file)) {
            throw new IllegalArgumentException("还没有可下载的原 Excel，请先上传一次");
        }
        return Files.readAllBytes(file);
    }

    public String originalDownloadName() {
        Map<String, Object> info = originalInfo();
        Object name = info.get("fileName");
        return name == null || String.valueOf(name).trim().isEmpty()
                ? "库存禁用原表.xlsx" : String.valueOf(name).trim();
    }

    Map<String, Object> importSheet(Sheet sheet, String operator) {
        DataFormatter formatter = new DataFormatter();
        HeaderMap header = findHeader(sheet, formatter);
        if (header == null) {
            throw new IllegalArgumentException("表头不对：没找到 strPartNumber 列，请用 WMS 禁用导出原表");
        }
        int[] idx = new int[COLUMN_MAP.length];
        List<String> missing = new ArrayList<String>();
        for (int i = 0; i < COLUMN_MAP.length; i++) {
            idx[i] = header.col(COLUMN_MAP[i][0]);
            if (idx[i] < 0 && !"numIsDisabled".equals(COLUMN_MAP[i][0])) {
                missing.add(COLUMN_MAP[i][0]);
            }
        }
        if (header.col("strPartNumber") < 0) {
            throw new IllegalArgumentException("表头缺少 strPartNumber 列");
        }

        String user = BnInventoryBlockScope.INVENTORY_BLOCK_UPLOAD_USER;
        Timestamp now = Timestamp.valueOf(LocalDateTime.now());
        long batchId = BnImportBatch.newBatchId();
        boolean batchImport = BnImportBatch.isEnabled(jdbcTemplate);
        if (!batchImport) {
            BnUploadUserCleaner.deleteByUploadUser(jdbcTemplate, "BN_InventoryBlock", user);
        }
        BnBulkInserter bulk = BnImportBatch.bulk(jdbcTemplate, "BN_InventoryBlock",
                new String[]{"Plant", "StockInTime", "MaterialNo", "MaterialRev", "Barcode", "StorageLocation",
                        "ShortDesc", "Qty", "VendorCode", "VendorName", "BatchNo", "IncomingDate", "StrLocation",
                        "ValidityDate", "OriginalFactory", "OriginalFactoryName", "MfrPn", "MaterialMpn",
                        "IsBlocked", "UploadUser"},
                BnBulkInserter.mix(NV, NV, NV, NV, NV, NV, NV, DEC, NV, NV, NV, NV, NV, NV, NV, NV, NV, NV, NV, NV),
                batchId);
        int count = 0;
        for (int r = header.row + 2; r <= sheet.getLastRowNum() + 1; r++) {
            Row row = sheet.getRow(r - 1);
            String pn = str(row, idx[2], formatter);
            if (pn.isEmpty()) {
                continue;
            }
            bulk.add(str(row, idx[0], formatter), str(row, idx[1], formatter), pn,
                    str(row, idx[3], formatter), str(row, idx[4], formatter), str(row, idx[5], formatter),
                    str(row, idx[6], formatter), dec(row, idx[7], formatter), str(row, idx[8], formatter),
                    str(row, idx[9], formatter), str(row, idx[10], formatter), str(row, idx[11], formatter),
                    str(row, idx[12], formatter), str(row, idx[13], formatter), str(row, idx[14], formatter),
                    str(row, idx[15], formatter), str(row, idx[16], formatter), str(row, idx[17], formatter),
                    str(row, idx[18], formatter), user);
            count++;
        }
        bulk.finish();
        if (batchImport) {
            BnImportBatch.activate(jdbcTemplate, user, batchId);
            BnImportBatch.purgeStaleAsync(jdbcTemplate, user, batchId);
        }
        String by = operator == null || operator.trim().isEmpty() ? user : operator.trim();
        jdbcTemplate.update(
                "INSERT INTO dbo.BN_UploadLog(UploadUser, SheetName, ImportedRows, UploadTime) VALUES (?,?,?,?)",
                user, BnSheetNames.INVENTORY_BLOCK + "(WMS上传)", count, now);
        log.info("库存禁用上传：rows={} by={}", count, by);

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("rows", count);
        if (!missing.isEmpty()) {
            out.put("missingColumns", String.join("、", missing));
        }
        return out;
    }

    /** 全局状态 + 最近上传历史（页面顶栏统计与「最近上传」面板用）。 */
    public Map<String, Object> status() {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        String user = BnInventoryBlockScope.INVENTORY_BLOCK_UPLOAD_USER;
        Integer rows = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM dbo.BN_InventoryBlock WHERE UploadUser=?", Integer.class, user);
        out.put("globalRows", rows == null ? 0 : rows);
        List<Map<String, Object>> history = jdbcTemplate.queryForList(
                "SELECT TOP 10 CONVERT(varchar(19), UploadTime, 120) AS UploadTime, ImportedRows, SheetName "
                        + "FROM dbo.BN_UploadLog WHERE SheetName=? ORDER BY Id DESC",
                BnSheetNames.INVENTORY_BLOCK + "(WMS上传)");
        out.put("history", history);
        out.put("original", originalInfo());
        return out;
    }

    private void saveOriginal(byte[] bytes, String originalName) throws Exception {
        Path dir = originalBaseDir();
        Files.createDirectories(dir);
        String safe = safeFileName(originalName);
        String ext = safe.toLowerCase().endsWith(".xls") && !safe.toLowerCase().endsWith(".xlsx") ? ".xls" : ".xlsx";
        Path target = dir.resolve("original" + ext);
        Path other = dir.resolve(ext.equals(".xls") ? "original.xlsx" : "original.xls");
        Files.write(target, bytes);
        Files.deleteIfExists(other);
        String meta = "fileName=" + safe + "\n"
                + "savedAt=" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")) + "\n"
                + "size=" + bytes.length + "\n"
                + "stored=" + target.getFileName() + "\n";
        Files.write(dir.resolve("original.meta"), meta.getBytes(StandardCharsets.UTF_8));
        log.info("库存禁用原 Excel 已保存 name={} bytes={}", safe, bytes.length);
    }

    private Map<String, Object> originalInfo() {
        Map<String, Object> info = new LinkedHashMap<String, Object>();
        try {
            Path file = originalFile();
            if (file == null || !Files.isRegularFile(file)) {
                info.put("available", false);
                return info;
            }
            info.put("available", true);
            info.put("fileName", originalDownloadNameFromMeta());
            info.put("size", Files.size(file));
            info.put("savedAt", metaValue("savedAt"));
            return info;
        } catch (Exception ex) {
            info.put("available", false);
            return info;
        }
    }

    private Path originalFile() throws Exception {
        Path dir = originalBaseDir();
        String stored = metaValue("stored");
        if (stored != null && !stored.isEmpty()) {
            Path named = dir.resolve(stored).normalize();
            if (named.startsWith(dir) && Files.isRegularFile(named)) {
                return named;
            }
        }
        Path xlsx = dir.resolve("original.xlsx");
        if (Files.isRegularFile(xlsx)) {
            return xlsx;
        }
        Path xls = dir.resolve("original.xls");
        return Files.isRegularFile(xls) ? xls : null;
    }

    private String originalDownloadNameFromMeta() {
        String name = metaValue("fileName");
        return name == null || name.isEmpty() ? "库存禁用原表.xlsx" : name;
    }

    private String metaValue(String key) {
        try {
            Path meta = originalBaseDir().resolve("original.meta");
            if (!Files.isRegularFile(meta)) {
                return "";
            }
            for (String line : Files.readAllLines(meta, StandardCharsets.UTF_8)) {
                int eq = line.indexOf('=');
                if (eq > 0 && key.equals(line.substring(0, eq))) {
                    return line.substring(eq + 1).trim();
                }
            }
        } catch (Exception ignored) {
            return "";
        }
        return "";
    }

    private Path originalBaseDir() {
        return Paths.get(originalDir).toAbsolutePath().normalize();
    }

    private static String safeFileName(String originalName) {
        String name = originalName == null ? "" : originalName.trim().replace('\\', '/');
        int slash = name.lastIndexOf('/');
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        name = name.replaceAll("[\\\\/:*?\"<>|]", "_");
        return name.isEmpty() ? "库存禁用原表.xlsx" : name;
    }

    private Sheet findSheetByHeader(Workbook wb) {
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (findHeader(sheet, new DataFormatter()) != null) {
                return sheet;
            }
        }
        return null;
    }

    private HeaderMap findHeader(Sheet sheet, DataFormatter formatter) {
        int scan = Math.min(sheet.getLastRowNum() + 1, 5);
        for (int r = 1; r <= scan; r++) {
            HeaderMap map = new HeaderMap(sheet.getRow(r - 1), r, formatter);
            if (map.has("strPartNumber")) {
                return map;
            }
        }
        return null;
    }

    private static String str(Row row, int idx, DataFormatter formatter) {
        if (row == null || idx < 0) {
            return "";
        }
        String s = formatter.formatCellValue(row.getCell(idx));
        return s == null ? "" : s.trim();
    }

    private static Object dec(Row row, int idx, DataFormatter formatter) {
        String s = str(row, idx, formatter).replace(",", "");
        if (s.isEmpty() || "-".equals(s)) {
            return null;
        }
        try {
            return new java.math.BigDecimal(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static final int NV = java.sql.Types.NVARCHAR;
    private static final int DEC = java.sql.Types.DECIMAL;

    /** 表头行：列名（trim、忽略大小写）→ 下标。 */
    private static final class HeaderMap {
        private final int row;
        private final Map<String, Integer> cols = new LinkedHashMap<String, Integer>();

        HeaderMap(Row row, int rowNo, DataFormatter formatter) {
            this.row = rowNo;
            if (row == null) {
                return;
            }
            for (int c = row.getFirstCellNum(); c >= 0 && c < row.getLastCellNum(); c++) {
                String name = normalize(formatter.formatCellValue(row.getCell(c)));
                if (!name.isEmpty() && !cols.containsKey(name)) {
                    cols.put(name, c);
                }
            }
        }

        boolean has(String name) {
            return cols.containsKey(normalize(name));
        }

        int col(String name) {
            Integer idx = cols.get(normalize(name));
            return idx == null ? -1 : idx.intValue();
        }

        private static String normalize(String s) {
            return (s == null ? "" : s.replace("\r", "").replace("\n", "").replace(" ", "").trim())
                    .toLowerCase();
        }
    }
}
