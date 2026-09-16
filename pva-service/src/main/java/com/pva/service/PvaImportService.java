package com.pva.service;

import com.microsoft.sqlserver.jdbc.SQLServerBulkCopy;
import com.microsoft.sqlserver.jdbc.SQLServerBulkCopyOptions;
import com.microsoft.sqlserver.jdbc.SQLServerConnection;
import com.pva.dto.ImportResult;
import com.pva.excel.CellValues;
import com.pva.excel.ColumnDef;
import com.pva.excel.ColumnType;
import com.pva.excel.PvaBomCatalogSheetParser;
import com.pva.excel.PvaBomSheetParser;
import com.pva.excel.PvaBulkData;
import com.pva.excel.PvaTableRegistry;
import com.pva.excel.PvaXlsxStreamParser;
import com.pva.excel.TableSpec;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class PvaImportService {

    private static final Logger log = LoggerFactory.getLogger(PvaImportService.class);
    private static final int BATCH_SIZE = 2000;
    private static final int EMPTY_ROW_STOP = 20;
    private static final DateTimeFormatter VERSION_FMT = DateTimeFormatter.ofPattern("yyyyMM");

    private final JdbcTemplate jdbcTemplate;
    private final PvaReportService reportService;
    private final PvaInventoryRuleService inventoryRuleService;
    private final PvaMtrProjectRepository mtrProjectRepository;
    private final TransactionTemplate transactionTemplate;

    public PvaImportService(JdbcTemplate jdbcTemplate, PvaReportService reportService,
                            PvaInventoryRuleService inventoryRuleService,
                            PvaMtrProjectRepository mtrProjectRepository,
                            PlatformTransactionManager transactionManager) {
        this.jdbcTemplate = jdbcTemplate;
        this.reportService = reportService;
        this.inventoryRuleService = inventoryRuleService;
        this.mtrProjectRepository = mtrProjectRepository;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.transactionTemplate.setTimeout(600);
    }

    public List<String> listRelatedTables() {
        return jdbcTemplate.queryForList(
                "SELECT name FROM sys.tables WHERE name LIKE N'PVA%' OR name LIKE N'%WIP%' "
                        + "OR name LIKE N'%OPO%' OR name LIKE N'%库存%' OR name LIKE N'%工单%' "
                        + "ORDER BY name",
                String.class);
    }

    public String currentMonthVersion() {
        return YearMonth.now().format(VERSION_FMT);
    }

    private void ensureVersionIndex(String tableName) {
        String indexName = "IX_" + tableName + "_VersionNo";
        jdbcTemplate.execute(
                "IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'" + indexName
                        + "' AND object_id = OBJECT_ID(N'dbo." + tableName + "')) "
                        + "CREATE NONCLUSTERED INDEX " + indexName
                        + " ON dbo." + tableName + "(VersionNo)");
    }

    /** BOM清册按 VersionNo 分月存储，导入只替换当月，与 useVersionNo 表行为一致。 */
    private static boolean isVersionPartitioned(TableSpec spec) {
        return spec.isUseVersionNo() || "bomCatalog".equals(spec.getKey());
    }

    private void ensureMaterialProjectTable() {
        jdbcTemplate.execute(
                "IF OBJECT_ID(N'dbo.PVA_MaterialProject', N'U') IS NULL "
                        + "CREATE TABLE dbo.PVA_MaterialProject ("
                        + "MaterialNo NVARCHAR(100) NULL, ProjectNo NVARCHAR(100) NULL, "
                        + "MatchType NVARCHAR(50) NULL, "
                        + "UploadTime DATETIME NOT NULL "
                        + "CONSTRAINT DF_PVA_MaterialProject_UploadTime DEFAULT (GETDATE()))");
        jdbcTemplate.execute(
                "IF COL_LENGTH(N'dbo.PVA_MaterialProject', N'VersionNo') IS NOT NULL "
                        + "ALTER TABLE dbo.PVA_MaterialProject DROP COLUMN VersionNo");
        jdbcTemplate.execute(
                "IF COL_LENGTH(N'dbo.PVA_MaterialProject', N'ProjectName') IS NOT NULL "
                        + "ALTER TABLE dbo.PVA_MaterialProject DROP COLUMN ProjectName");
        jdbcTemplate.execute(
                "IF COL_LENGTH(N'dbo.PVA_MaterialProject', N'MatchType') IS NULL "
                        + "ALTER TABLE dbo.PVA_MaterialProject ADD MatchType NVARCHAR(50) NULL");
    }

    private void ensureOpoProjectTable() {
        jdbcTemplate.execute(
                "IF OBJECT_ID(N'dbo.PVA_OpoProject', N'U') IS NULL "
                        + "CREATE TABLE dbo.PVA_OpoProject ("
                        + "MaterialNo NVARCHAR(100) NULL, "
                        + "ProjectName NVARCHAR(255) NULL, "
                        + "ProjectNo NVARCHAR(50) NULL, "
                        + "UploadTime DATETIME NOT NULL "
                        + "CONSTRAINT DF_PVA_OpoProject_UploadTime DEFAULT (GETDATE()))");
        jdbcTemplate.execute(
                "IF COL_LENGTH(N'dbo.PVA_OpoProject', N'ProjectName') IS NULL "
                        + "ALTER TABLE dbo.PVA_OpoProject ADD ProjectName NVARCHAR(255) NULL");
        jdbcTemplate.execute(
                "IF COL_LENGTH(N'dbo.PVA_OpoProject', N'ProjectNo') IS NULL "
                        + "ALTER TABLE dbo.PVA_OpoProject ADD ProjectNo NVARCHAR(50) NULL");
        jdbcTemplate.execute(
                "IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_PVA_OpoProject_Material' "
                        + "AND object_id = OBJECT_ID(N'dbo.PVA_OpoProject')) "
                        + "CREATE NONCLUSTERED INDEX IX_PVA_OpoProject_Material ON dbo.PVA_OpoProject(MaterialNo)");
    }

    private void ensureMaterialCategoryTable() {
        if (!tableExists("PVA_MaterialCategory")) {
            createMaterialCategoryTable();
            return;
        }
        Integer legacy = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM sys.columns "
                        + "WHERE object_id = OBJECT_ID(N'dbo.PVA_MaterialCategory') "
                        + "AND name IN (N'MaterialNo', N'Description')",
                Integer.class);
        if (legacy != null && legacy.intValue() > 0) {
            rebuildMaterialCategoryTable();
        }
    }

    private void createMaterialCategoryTable() {
        jdbcTemplate.execute(
                "CREATE TABLE dbo.PVA_MaterialCategory ("
                        + "MaterialField NVARCHAR(20) NULL, "
                        + "MaterialCategory NVARCHAR(50) NULL, "
                        + "MaterialCategoryDesc NVARCHAR(100) NULL, "
                        + "MaterialGroupCode NVARCHAR(100) NULL, "
                        + "MaterialGroupDesc NVARCHAR(255) NULL, "
                        + "CategoryName NVARCHAR(50) NULL, "
                        + "UploadTime DATETIME NOT NULL "
                        + "CONSTRAINT DF_PVA_MaterialCategory_UploadTime DEFAULT (GETDATE()))");
        jdbcTemplate.execute(
                "IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_PVA_MaterialCategory_Field' "
                        + "AND object_id = OBJECT_ID(N'dbo.PVA_MaterialCategory')) "
                        + "CREATE NONCLUSTERED INDEX IX_PVA_MaterialCategory_Field "
                        + "ON dbo.PVA_MaterialCategory(MaterialField)");
        jdbcTemplate.execute(
                "IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_PVA_MaterialCategory_FieldCat' "
                        + "AND object_id = OBJECT_ID(N'dbo.PVA_MaterialCategory')) "
                        + "CREATE NONCLUSTERED INDEX IX_PVA_MaterialCategory_FieldCat "
                        + "ON dbo.PVA_MaterialCategory(MaterialField, MaterialCategory)");
    }

    /** 旧表含 MaterialNo/Description 等历史列，列序与 Excel 不一致，整表重建。 */
    private void rebuildMaterialCategoryTable() {
        jdbcTemplate.execute("DROP TABLE dbo.PVA_MaterialCategory");
        createMaterialCategoryTable();
    }

    private void ensurePlantWarehouseTable() {
        jdbcTemplate.execute(
                "IF OBJECT_ID(N'dbo.PVA_PlantWarehouse', N'U') IS NULL "
                        + "CREATE TABLE dbo.PVA_PlantWarehouse ("
                        + "Plant NVARCHAR(20) NOT NULL, "
                        + "StorageLocation NVARCHAR(20) NOT NULL, "
                        + "Description NVARCHAR(100) NULL, "
                        + "Ownership NVARCHAR(50) NULL, "
                        + "UploadTime DATETIME NOT NULL "
                        + "CONSTRAINT DF_PVA_PlantWarehouse_UploadTime DEFAULT (GETDATE()), "
                        + "CONSTRAINT PK_PVA_PlantWarehouse PRIMARY KEY (Plant, StorageLocation))");
    }

    private void ensureWipTable() {
        jdbcTemplate.execute(
                "IF OBJECT_ID(N'dbo.PVA_Wip', N'U') IS NULL "
                        + "CREATE TABLE dbo.PVA_Wip ("
                        + "Seq INT NULL, Plant NVARCHAR(20) NULL, ProjectGroup NVARCHAR(100) NULL, "
                        + "ProductionYear INT NULL, IssueQuarter NVARCHAR(10) NULL, IssueMonth NVARCHAR(10) NULL, "
                        + "ProjectCode NVARCHAR(50) NULL, ProjectName NVARCHAR(255) NULL, "
                        + "WoType NVARCHAR(50) NULL, WoNo NVARCHAR(50) NULL, WoStatus NVARCHAR(50) NULL, "
                        + "ProductionLine NVARCHAR(50) NULL, MaterialNo NVARCHAR(50) NULL, Version NVARCHAR(20) NULL, "
                        + "WoPurpose NVARCHAR(500) NULL, CreateTime DATE NULL, IssueTime DATE NULL, CloseTime DATE NULL, "
                        + "IssueQty DECIMAL(18,3) NULL, GoodOutputQty DECIMAL(18,3) NULL, DefectOutputQty DECIMAL(18,3) NULL, "
                        + "ScrapQty DECIMAL(18,3) NULL, WipQty DECIMAL(18,3) NULL, "
                        + "GoodOutputAmt DECIMAL(18,4) NULL, DefectOutputAmt DECIMAL(18,4) NULL, "
                        + "StdCostMovingAvg DECIMAL(18,4) NULL, StdCostLatestPo DECIMAL(18,4) NULL, "
                        + "IssueTotalAmt DECIMAL(18,4) NULL, OutputTotalAmt DECIMAL(18,4) NULL, WipTotalAmt DECIMAL(18,4) NULL, "
                        + "Requester NVARCHAR(100) NULL, Creator NVARCHAR(100) NULL, WoQty DECIMAL(18,3) NULL, "
                        + "ProcessEnd NVARCHAR(50) NULL, EstimatedYield NVARCHAR(20) NULL, "
                        + "PendingGoodQty DECIMAL(18,3) NULL, PendingGoodAmt DECIMAL(18,4) NULL, "
                        + "UploadTime DATETIME NOT NULL CONSTRAINT DF_PVA_Wip_UploadTime DEFAULT (GETDATE()), "
                        + "VersionNo CHAR(6) NOT NULL)");
        jdbcTemplate.execute(
                "IF COL_LENGTH(N'dbo.PVA_Wip', N'ProjectCode') IS NULL "
                        + "ALTER TABLE dbo.PVA_Wip ADD ProjectCode NVARCHAR(50) NULL; "
                        + "IF COL_LENGTH(N'dbo.PVA_Wip', N'WipTotalAmt') IS NULL "
                        + "ALTER TABLE dbo.PVA_Wip ADD WipTotalAmt DECIMAL(18,4) NULL; "
                        + "IF COL_LENGTH(N'dbo.PVA_Wip', N'WipQty') IS NULL "
                        + "ALTER TABLE dbo.PVA_Wip ADD WipQty DECIMAL(18,3) NULL; "
                        + "IF COL_LENGTH(N'dbo.PVA_Wip', N'ProjectName') IS NULL "
                        + "ALTER TABLE dbo.PVA_Wip ADD ProjectName NVARCHAR(255) NULL; "
                        + "IF COL_LENGTH(N'dbo.PVA_Wip', N'Plant') IS NULL "
                        + "ALTER TABLE dbo.PVA_Wip ADD Plant NVARCHAR(20) NULL; "
                        + "IF COL_LENGTH(N'dbo.PVA_Wip', N'WoNo') IS NULL "
                        + "ALTER TABLE dbo.PVA_Wip ADD WoNo NVARCHAR(50) NULL; "
                        + "IF COL_LENGTH(N'dbo.PVA_Wip', N'MaterialNo') IS NULL "
                        + "ALTER TABLE dbo.PVA_Wip ADD MaterialNo NVARCHAR(50) NULL");
        jdbcTemplate.execute(
                "IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_PVA_Wip_Version_Project' "
                        + "AND object_id = OBJECT_ID(N'dbo.PVA_Wip')) "
                        + "CREATE NONCLUSTERED INDEX IX_PVA_Wip_Version_Project "
                        + "ON dbo.PVA_Wip (VersionNo, ProjectCode)");
    }

    public ImportResult importExcel(String tableKey, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("请选择 Excel 文件");
        }
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        requireExcelFileName(name);
        File tmp = null;
        try {
            tmp = createImportTempFile(name);
            copyUploadToTemp(file, tmp);
            return importExcelFromLocalFile(tableKey, tmp, name);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("读取 Excel 失败：" + e.getMessage(), e);
        } finally {
            if (tmp != null && tmp.exists() && !tmp.delete()) {
                tmp.deleteOnExit();
            }
        }
    }

    /** 从共享目录等本地路径导入（先读入内存再写临时文件，避免 NAS/UNC 上 POI 打不开 zip）。 */
    public ImportResult importExcelFromPath(String tableKey, Path sourcePath) {
        if (sourcePath == null || !Files.isRegularFile(sourcePath)) {
            throw new IllegalArgumentException("文件不存在或不可读: " + sourcePath);
        }
        String name = sourcePath.getFileName().toString();
        requireExcelFileName(name);
        File tmp = null;
        try {
            byte[] data = loadExcelBytes(sourcePath);
            tmp = createImportTempFile(name);
            return importExcelFromLocalFile(tableKey, tmp, name, data);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("读取 Excel 失败：" + e.getMessage(), e);
        } finally {
            if (tmp != null && tmp.exists() && !tmp.delete()) {
                tmp.deleteOnExit();
            }
        }
    }

    private static void requireExcelFileName(String name) {
        if (!name.toLowerCase().matches(".*\\.(xlsx|xlsm|xls)$")) {
            throw new IllegalArgumentException("只支持 .xlsx / .xlsm / .xls");
        }
    }

    private static void copyUploadToTemp(MultipartFile file, File tmp) throws IOException {
        try (InputStream in = file.getInputStream()) {
            Files.copy(in, tmp.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
        long expected = file.getSize();
        if (expected > 0 && tmp.length() != expected) {
            throw new IOException("上传文件复制不完整: expected=" + expected + " actual=" + tmp.length());
        }
    }

    /**
     * 读取 Excel 原始字节。企业加密环境下 Java 直读往往是加密包装，需退回 python 助手读取。
     */
    private static byte[] loadExcelBytes(Path sourcePath) throws IOException {
        byte[] data = readAllBytesReliable(sourcePath);
        if (!hasZipMagic(data)) {
            log.warn("Java 直读不是 zip，改用 python 读取: {}", sourcePath);
            data = readBytesViaPython(sourcePath);
        }
        if (!hasZipMagic(data)) {
            log.error("invalid excel zip magic path={} size={} head={}",
                    sourcePath, data.length, hexHead(data, 8));
            throw new IOException("Excel 不是有效的 xlsx/xlsm zip 包");
        }
        return data;
    }

    private static byte[] readAllBytesReliable(Path sourcePath) throws IOException {
        try (InputStream in = new FileInputStream(sourcePath.toFile())) {
            return in.readAllBytes();
        } catch (IOException fromFile) {
            log.warn("FileInputStream read failed for {}, fallback to NIO: {}", sourcePath, fromFile.getMessage());
            return Files.readAllBytes(sourcePath);
        }
    }

    private static byte[] readBytesViaPython(Path sourcePath) throws IOException {
        Path script = Path.of(System.getProperty("user.dir")).resolve("scripts/read_binary.py");
        if (!Files.isRegularFile(script)) {
            throw new IOException("缺少 scripts/read_binary.py，无法读取加密 Excel");
        }
        IOException last = null;
        for (String python : new String[]{"python", "py"}) {
            try {
                return runPythonRead(python, script, sourcePath);
            } catch (IOException ex) {
                last = ex;
            }
        }
        throw last == null ? new IOException("未找到 python，无法读取加密 Excel") : last;
    }

    private static byte[] runPythonRead(String python, Path script, Path sourcePath) throws IOException {
        ProcessBuilder pb = new ProcessBuilder(
                python,
                script.toAbsolutePath().toString(),
                sourcePath.toAbsolutePath().toString());
        pb.redirectErrorStream(false);
        Process process = pb.start();
        byte[] data;
        String errText = "";
        try (InputStream out = process.getInputStream();
             InputStream err = process.getErrorStream()) {
            data = out.readAllBytes();
            errText = new String(err.readAllBytes(), StandardCharsets.UTF_8).trim();
            int code = process.waitFor();
            if (code != 0) {
                throw new IOException("python 读取 Excel 失败: " + errText);
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IOException("python 读取被中断", ex);
        }
        if (data.length == 0) {
            throw new IOException("python 读取 Excel 为空" + (errText.isEmpty() ? "" : ": " + errText));
        }
        return data;
    }

    private static boolean hasZipMagic(byte[] data) {
        return data != null && data.length >= 4 && data[0] == 'P' && data[1] == 'K';
    }

    private static String hexHead(byte[] data, int max) {
        if (data == null || data.length == 0) {
            return "";
        }
        int limit = Math.min(max, data.length);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < limit; i++) {
            if (i > 0) {
                sb.append(' ');
            }
            sb.append(String.format("%02x", data[i]));
        }
        return sb.toString();
    }

    /** 避免 Windows 用户短路径 Temp（如 EVA~1.ZHA）导致 POI 无法读 xlsx zip。 */
    private static File createImportTempFile(String originalName) throws IOException {
        String lower = originalName == null ? "" : originalName.toLowerCase();
        String suffix = lower.endsWith(".xls") && !lower.endsWith(".xlsm") ? ".xls" : ".xlsx";
        Path dir = Path.of("target", "import-tmp");
        if (!dir.isAbsolute()) {
            dir = Path.of(System.getProperty("user.dir")).resolve(dir);
        }
        Files.createDirectories(dir);
        return Files.createTempFile(dir, "pva-import-", suffix).toFile();
    }

    private ImportResult importExcelFromLocalFile(String tableKey, File tmp, String name) {
        return importExcelFromLocalFile(tableKey, tmp, name, null);
    }

    private ImportResult importExcelFromLocalFile(String tableKey, File tmp, String name, byte[] rawBytes) {
        TableSpec spec = PvaTableRegistry.require(tableKey);
        if ("rdConsume".equals(spec.getKey())) {
            ensureRdConsumeTable();
        }
        if ("projectBudget".equals(spec.getKey())) {
            ensureProjectBudgetTable();
        }
        if ("bomCatalog".equals(spec.getKey()) || "evbBom".equals(spec.getKey())) {
            ensureBomDemandTables();
        }
        if ("materialProject".equals(spec.getKey())) {
            ensureMaterialProjectTable();
        }
        if ("opoProject".equals(spec.getKey())) {
            ensureOpoProjectTable();
        }
        if ("materialCategory".equals(spec.getKey())) {
            ensureMaterialCategoryTable();
        }
        if ("plantWarehouse".equals(spec.getKey())) {
            ensurePlantWarehouseTable();
        }
        if ("wip".equals(spec.getKey())) {
            ensureWipTable();
        }
        if ("rdInventory".equals(spec.getKey()) || "opo".equals(spec.getKey())) {
            ensureInventoryOpoProjectColumns();
        }
        String version = isVersionPartitioned(spec) ? currentMonthVersion() : null;
        long start = System.currentTimeMillis();

        List<Object[]> rows;
        int sheetCount;
        try {
            if (name.toLowerCase().endsWith(".xlsx") || name.toLowerCase().endsWith(".xlsm")) {
                if ("evbBom".equals(spec.getKey())) {
                    int month = Integer.parseInt(currentMonthVersion().substring(4, 6));
                    rows = PvaBomSheetParser.parse(tmp, true, month);
                    sheetCount = rows.isEmpty() ? 0 : 1;
                } else if ("bomCatalog".equals(spec.getKey())) {
                    rows = rawBytes != null
                            ? PvaBomCatalogSheetParser.parseBytes(rawBytes, spec, version)
                            : PvaBomCatalogSheetParser.parse(tmp, spec, version);
                    sheetCount = rows.isEmpty() ? 0 : 1;
                } else {
                    // 库存、OPO、工单等一律读单元格原始值，不用「显示 7 / 实际 6.8067」那种格式化文本。
                    PvaXlsxStreamParser.ParseResult streamed = PvaXlsxStreamParser.parse(tmp, spec);
                    rows = streamed.rows;
                    sheetCount = streamed.sheetCount;
                }
            } else {
                if ("evbBom".equals(spec.getKey())) {
                    int month = Integer.parseInt(currentMonthVersion().substring(4, 6));
                    rows = PvaBomSheetParser.parse(tmp, true, month);
                    sheetCount = rows.isEmpty() ? 0 : 1;
                } else if ("bomCatalog".equals(spec.getKey())) {
                    rows = rawBytes != null
                            ? PvaBomCatalogSheetParser.parseBytes(rawBytes, spec, version)
                            : PvaBomCatalogSheetParser.parse(tmp, spec, version);
                    sheetCount = rows.isEmpty() ? 0 : 1;
                } else {
                    try (Workbook workbook = WorkbookFactory.create(tmp)) {
                        ParseOutcome outcome = parseWorkbook(workbook, spec);
                        rows = outcome.rows;
                        sheetCount = outcome.sheetCount;
                    }
                }
            }
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("读取 Excel 失败：" + e.getMessage(), e);
        }
        long parseMs = System.currentTimeMillis() - start;

        if ("materialProject".equals(spec.getKey())) {
            normalizeMaterialProjectRows(rows);
        }
        if ("opoProject".equals(spec.getKey())) {
            normalizeOpoProjectRows(spec, rows);
        }
        if ("wip".equals(spec.getKey())) {
            normalizeWipProjectCodes(spec, rows);
        }
        if ("opo".equals(spec.getKey())) {
            rows = dedupeOpoRows(spec, rows);
        }
        // 库存/OPO：物料号为空的合计行、空行不入库
        if ("rdInventory".equals(spec.getKey()) || "opo".equals(spec.getKey())) {
            rows = dropRowsWithoutMaterialNo(spec, rows);
            // SAP 原始表不带项目；匹配只在查询/导出时内存完成，不入库
            stripSapImportedProjectColumns(spec, rows);
        }
        if ("bomCatalog".equals(spec.getKey())) {
            normalizeBomCatalogRows(rows, version);
        }
        if (rows.isEmpty()) {
            throw new IllegalArgumentException(spec.getLabel() + " 没有读到有效数据行，请确认表头与样例文件一致");
        }

        final int[] counts = new int[2];
        final List<Object[]> rowsToInsert = rows;
        long insertStart = System.currentTimeMillis();
        if (isVersionPartitioned(spec)) {
            ensureVersionIndex(spec.getTableName());
        }
        transactionTemplate.executeWithoutResult(status -> {
            int deletedNow;
            if (isVersionPartitioned(spec)) {
                if (spec.isUseVersionNo() && "pr".equals(spec.getKey())) {
                    String oldestVersion = YearMonth.now().minusMonths(2).format(VERSION_FMT);
                    jdbcTemplate.update(
                            "DELETE FROM dbo." + spec.getTableName() + " WHERE VersionNo < ?",
                            oldestVersion);
                }
                deletedNow = jdbcTemplate.update(
                        "DELETE FROM dbo." + spec.getTableName() + " WHERE VersionNo = ?",
                        version);
            } else {
                deletedNow = jdbcTemplate.update("DELETE FROM dbo." + spec.getTableName());
            }
            counts[0] = deletedNow;
            counts[1] = insertRows(spec, rowsToInsert, version);
        });
        int deleted = counts[0];
        int inserted = counts[1];
        long bulkMs = System.currentTimeMillis() - insertStart;
        long fillStart = System.currentTimeMillis();
        if ("opoProject".equals(spec.getKey())) {
            try {
                applyOpoProjectToCurrentMonth();
            } catch (Exception e) {
                log.warn("apply OPO project mapping after import failed: {}", e.getMessage());
            }
        }
        if ("rdInventory".equals(spec.getKey())) {
            try {
                markImportedConsumeManual(version);
            } catch (Exception e) {
                log.warn("mark inventory consume manual failed: {}", e.getMessage());
            }
        }
        if ("rdInventory".equals(spec.getKey()) || "opo".equals(spec.getKey())) {
            try {
                clearImportedProjectFields(spec.getKey(), version);
            } catch (Exception e) {
                log.warn("clear {} project fields after import failed: {}", spec.getTableName(), e.getMessage());
            }
            try {
                prepareProjectAuxKeys(spec.getKey(), version);
            } catch (Exception e) {
                log.warn("prepare {} aux keys after import failed: {}", spec.getTableName(), e.getMessage());
            }
            clearProjectMatchCache();
        }
        if ("rdInventory".equals(spec.getKey())) {
            try {
                String prev = previousMonthVersion(version);
                copyLastMonthInventoryFields(version, prev);
            } catch (Exception e) {
                log.warn("copy last month inventory fields failed: {}", e.getMessage());
            }
            try {
                inventoryRuleService.fillMissingOnImport(version);
            } catch (Exception e) {
                log.warn("fill inventory consume rules after import failed: {}", e.getMessage());
            }
        }
        long insertMs = System.currentTimeMillis() - insertStart;
        long fillMs = System.currentTimeMillis() - fillStart;
        ImportResult result = new ImportResult();
        result.setTableKey(spec.getKey());
        result.setTableName(spec.getTableName());
        result.setLabel(spec.getLabel());
        result.setFileName(name);
        result.setVersionNo(version);
        result.setSheetCount(sheetCount);
        result.setDeletedRows(deleted);
        result.setInsertedRows(inserted);
        result.setElapsedMs(System.currentTimeMillis() - start);
        log.info("imported {} rows into {} version={} deleted={} parse={}ms bulk={}ms fill={}ms totalInsert={}ms",
                inserted, spec.getTableName(), version, deleted, parseMs, bulkMs, fillMs, insertMs);
        reportService.clearFactsCache();
        return result;
    }

    public List<Map<String, Object>> versionStats() {
        List<Map<String, Object>> list = new ArrayList<Map<String, Object>>();
        for (TableSpec spec : PvaTableRegistry.all().values()) {
            Map<String, Object> item = new HashMap<String, Object>();
            item.put("tableKey", spec.getKey());
            item.put("tableName", spec.getTableName());
            item.put("label", spec.getLabel());
            item.put("useVersionNo", Boolean.valueOf(isVersionPartitioned(spec)));
            if (!tableExists(spec.getTableName())) {
                item.put("totalRows", 0L);
                item.put("versions", new ArrayList<Map<String, Object>>());
                list.add(item);
                continue;
            }
            try {
                item.put("totalRows", approxRowCount(spec.getTableName()));
            } catch (Exception e) {
                log.warn("approx count {} failed: {}", spec.getTableName(), e.getMessage());
                item.put("totalRows", 0);
                item.put("versions", new ArrayList<Map<String, Object>>());
                item.put("error", "无法读取表 " + spec.getTableName());
                list.add(item);
                continue;
            }
            try {
                if (isVersionPartitioned(spec)) {
                    item.put("versions", versionBreakdown(spec.getTableName()));
                } else {
                    item.put("versions", new ArrayList<Map<String, Object>>());
                }
            } catch (Exception e) {
                log.warn("version breakdown {} failed: {}", spec.getTableName(), e.getMessage());
                item.put("versions", new ArrayList<Map<String, Object>>());
                item.put("error", "表较大，版本明细统计超时，数据已在库中");
            }
            list.add(item);
        }
        return list;
    }

    private void ensureInventoryOpoProjectColumns() {
        addColumnIfMissing("PVA_RdInventory", "ProjectName", "NVARCHAR(255) NULL");
        addColumnIfMissing("PVA_RdInventory", "ProjectNo", "NVARCHAR(50) NULL");
        addColumnIfMissing("PVA_RdInventory", "AuxKey", "NVARCHAR(100) NULL");
        addBitColumnIfMissing("PVA_RdInventory", "ProjectManual", "DF_PVA_RdInventory_ProjectManual");
        addColumnIfMissing("PVA_RdInventory", "MaterialBelong", "NVARCHAR(50) NULL");
        addColumnIfMissing("PVA_RdInventory", "Advice", "NVARCHAR(50) NULL");
        addColumnIfMissing("PVA_RdInventory", "SharedType", "NVARCHAR(50) NULL");
        addColumnIfMissing("PVA_RdInventory", "Remark", "NVARCHAR(500) NULL");
        addColumnIfMissing("PVA_RdInventory", "ConsumeRule", "NVARCHAR(50) NULL");
        addColumnIfMissing("PVA_RdInventory", "ConsumeRemark", "NVARCHAR(500) NULL");
        addColumnIfMissing("PVA_RdInventory", "PrevConsumeRule", "NVARCHAR(50) NULL");
        addBitColumnIfMissing("PVA_RdInventory", "ConsumeManual", "DF_PVA_RdInventory_ConsumeManual");
        addColumnIfMissing("PVA_RdInventory", "LastSubmitUser", "NVARCHAR(80) NULL");
        addColumnIfMissing("PVA_RdInventory", "LastSubmitTime", "DATETIME NULL");
        addColumnIfMissing("PVA_RdInventory", "UpdatedFlag", "NVARCHAR(2) NULL");
        addColumnIfMissing("PVA_Opo", "ProjectName", "NVARCHAR(255) NULL");
        addColumnIfMissing("PVA_Opo", "ProjectNo", "NVARCHAR(50) NULL");
        addColumnIfMissing("PVA_Opo", "AuxKeyB", "NVARCHAR(100) NULL");
        addColumnIfMissing("PVA_Opo", "AuxKeyC", "NVARCHAR(100) NULL");
        addBitColumnIfMissing("PVA_Opo", "ProjectManual", "DF_PVA_Opo_ProjectManual");
    }

    private void addColumnIfMissing(String table, String column, String definition) {
        jdbcTemplate.execute(
                "IF COL_LENGTH(N'dbo." + table + "', N'" + column + "') IS NULL "
                        + "ALTER TABLE dbo." + table + " ADD " + column + " " + definition);
    }

    private void addBitColumnIfMissing(String table, String column, String constraint) {
        jdbcTemplate.execute(
                "IF COL_LENGTH(N'dbo." + table + "', N'" + column + "') IS NULL "
                        + "ALTER TABLE dbo." + table + " ADD " + column + " BIT NOT NULL "
                        + "CONSTRAINT " + constraint + " DEFAULT (0)");
    }

    /**
     * 库存/OPO：先按原逻辑（上期 → 当月 PR）匹配；
     * 仍没有项目号的，再查 MTR 料号库；再没有则保持空项目，由孙静/赵永晓认领。
     */
    /** 导入时只写辅助列；项目匹配在查询/看板加载时内存完成，不回写库。 */
    private void prepareProjectAuxKeys(String tableKey, String version) {
        if (version == null || version.trim().isEmpty()) {
            return;
        }
        if ("rdInventory".equals(tableKey)) {
            jdbcTemplate.update(
                    "UPDATE dbo.PVA_RdInventory SET AuxKey = "
                            + "LTRIM(RTRIM(ISNULL(Plant, N''))) + LTRIM(RTRIM(ISNULL(MaterialNo, N''))) "
                            + "WHERE VersionNo = ?",
                    version);
        } else if ("opo".equals(tableKey)) {
            jdbcTemplate.update(
                    "UPDATE dbo.PVA_Opo SET "
                            + "AuxKeyB = LTRIM(RTRIM(ISNULL(CompanyCode, N''))) + LTRIM(RTRIM(ISNULL(MaterialNo, N''))), "
                            + "AuxKeyC = LTRIM(RTRIM(ISNULL(MaterialNo, N''))) "
                            + "WHERE VersionNo = ?",
                    version);
        }
    }

    /** SAP 库存/OPO 原始表无项目列；解析行里若有残留也强制清空。 */
    static void stripSapImportedProjectColumns(TableSpec spec, List<Object[]> rows) {
        if (spec == null || rows == null || rows.isEmpty()) {
            return;
        }
        int nameIdx = -1;
        int noIdx = -1;
        List<ColumnDef> cols = spec.getColumns();
        for (int i = 0; i < cols.size(); i++) {
            String db = cols.get(i).getDbColumn();
            if ("ProjectName".equals(db)) {
                nameIdx = i;
            } else if ("ProjectNo".equals(db)) {
                noIdx = i;
            }
        }
        if (nameIdx < 0 && noIdx < 0) {
            return;
        }
        for (Object[] row : rows) {
            if (nameIdx >= 0 && nameIdx < row.length) {
                row[nameIdx] = null;
            }
            if (noIdx >= 0 && noIdx < row.length) {
                row[noIdx] = null;
            }
        }
    }

    /** 清掉非手工行的库内项目，避免历史落库匹配污染本月 SAP 导入。 */
    private void clearImportedProjectFields(String tableKey, String version) {
        if (version == null || version.trim().isEmpty()) {
            return;
        }
        String table = null;
        if ("rdInventory".equals(tableKey)) {
            table = "PVA_RdInventory";
        } else if ("opo".equals(tableKey)) {
            table = "PVA_Opo";
        }
        if (table == null) {
            return;
        }
        jdbcTemplate.update(
                "UPDATE dbo." + table + " SET ProjectName = NULL, ProjectNo = NULL "
                        + "WHERE VersionNo = ? AND ISNULL(ProjectManual, 0) = 0",
                version);
    }

    /** 手工触发落库匹配（正常查询走内存，不必调用）。 */
    public void applyProjectMatch(String tableKey, String version) {
        fillPersistedProjects(tableKey, version);
    }

    public boolean inventoryNeedsProjectFill(String version) {
        if (version == null || version.trim().isEmpty() || !tableExists("PVA_RdInventory")) {
            return false;
        }
        Integer n = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM dbo.PVA_RdInventory WITH (NOLOCK) "
                        + "WHERE LTRIM(RTRIM(CONVERT(varchar(20), VersionNo))) = ? "
                        + "AND ISNULL(ProjectManual, 0) = 0 "
                        + "AND (NULLIF(LTRIM(RTRIM(ProjectNo)), N'') IS NULL OR UPPER(LTRIM(RTRIM(ProjectNo))) = N'NA') "
                        + "AND (NULLIF(LTRIM(RTRIM(ProjectName)), N'') IS NULL OR UPPER(LTRIM(RTRIM(ProjectName))) = N'NA')",
                Integer.class, version.trim());
        return n != null && n.intValue() > 0;
    }

    private void fillPersistedProjects(String tableKey, String version) {
        if (version == null || version.trim().isEmpty()) {
            return;
        }
        String prev = previousMonthVersion(version);
        if ("rdInventory".equals(tableKey)) {
            ensurePrMaterialIndex();
            runMatch("inventory aux key", () -> jdbcTemplate.update(
                    "UPDATE dbo.PVA_RdInventory SET AuxKey = "
                            + "LTRIM(RTRIM(ISNULL(Plant, N''))) + LTRIM(RTRIM(ISNULL(MaterialNo, N''))) "
                            + "WHERE VersionNo = ?",
                    version));
            runMatch("inventory mark manual", () -> markManualProjects("PVA_RdInventory", version));
            runMatch("inventory from prev aux A", () -> matchInventoryFromPrevByAuxKey(version, prev));
            runMatch("inventory from PR", () -> matchFromPr("PVA_RdInventory", version, null));
            runMatch("inventory from material project", () -> matchFromMaterialProject("PVA_RdInventory", version, "库存"));
            runMatch("inventory complete project", () -> completeProjectPair("PVA_RdInventory", version));
            runMatch("inventory copy last month", () -> copyLastMonthInventoryFields(version, prev));
        } else if ("opo".equals(tableKey)) {
            ensurePrMaterialIndex();
            runMatch("opo aux key", () -> jdbcTemplate.update(
                    "UPDATE dbo.PVA_Opo SET "
                            + "AuxKeyB = LTRIM(RTRIM(ISNULL(CompanyCode, N''))) + LTRIM(RTRIM(ISNULL(MaterialNo, N''))), "
                            + "AuxKeyC = LTRIM(RTRIM(ISNULL(MaterialNo, N''))) "
                            + "WHERE VersionNo = ?",
                    version));
            runMatch("opo mark manual", () -> markManualProjects("PVA_Opo", version));
            runMatch("opo from prev aux B", () -> matchOpoFromPrevByAuxB(version, prev));
            runMatch("opo from PR by aux C", () -> matchFromPr("PVA_Opo", version, "AuxKeyC"));
            runMatch("opo from PR by material", () -> matchFromPr("PVA_Opo", version, null));
            runMatch("opo from material project", () -> matchFromMaterialProject("PVA_Opo", version, "OPO"));
            runMatch("opo complete project", () -> completeProjectPair("PVA_Opo", version));
        }
    }

    private void runMatch(String step, Runnable action) {
        long t0 = System.currentTimeMillis();
        try {
            action.run();
            log.info("{} {}ms", step, Long.valueOf(System.currentTimeMillis() - t0));
        } catch (Exception e) {
            log.warn("{} failed after {}ms: {}", step, Long.valueOf(System.currentTimeMillis() - t0), e.getMessage());
        }
    }

    private void ensurePrMaterialIndex() {
        try {
            jdbcTemplate.execute(
                    "IF OBJECT_ID(N'dbo.PVA_Pr', N'U') IS NOT NULL "
                            + "AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_PVA_Pr_MaterialNo' "
                            + "AND object_id = OBJECT_ID(N'dbo.PVA_Pr')) "
                            + "CREATE NONCLUSTERED INDEX IX_PVA_Pr_MaterialNo ON dbo.PVA_Pr(MaterialNo)");
        } catch (Exception e) {
            log.warn("ensure PVA_Pr material index skipped: {}", e.getMessage());
        }
        try {
            jdbcTemplate.execute(
                    "IF OBJECT_ID(N'dbo.PVA_Pr', N'U') IS NOT NULL "
                            + "AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_PVA_Pr_PrNo_MaterialNo' "
                            + "AND object_id = OBJECT_ID(N'dbo.PVA_Pr')) "
                            + "CREATE NONCLUSTERED INDEX IX_PVA_Pr_PrNo_MaterialNo ON dbo.PVA_Pr(PrNo, MaterialNo)");
        } catch (Exception e) {
            log.warn("ensure PVA_Pr PR-no index skipped: {}", e.getMessage());
        }
        try {
            jdbcTemplate.execute(
                    "IF OBJECT_ID(N'dbo.PVA_Opo', N'U') IS NOT NULL "
                            + "AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_PVA_Opo_PrevPoLine' "
                            + "AND object_id = OBJECT_ID(N'dbo.PVA_Opo')) "
                            + "CREATE NONCLUSTERED INDEX IX_PVA_Opo_PrevPoLine "
                            + "ON dbo.PVA_Opo(VersionNo, PurchaseOrder, ItemNo, MaterialNo)");
        } catch (Exception e) {
            log.warn("ensure PVA_Opo PO-line index skipped: {}", e.getMessage());
        }
        try {
            jdbcTemplate.execute(
                    "IF OBJECT_ID(N'dbo.PVA_Opo', N'U') IS NOT NULL "
                            + "AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_PVA_Opo_PrevPrLine' "
                            + "AND object_id = OBJECT_ID(N'dbo.PVA_Opo')) "
                            + "CREATE NONCLUSTERED INDEX IX_PVA_Opo_PrevPrLine "
                            + "ON dbo.PVA_Opo(VersionNo, PrNo, PrItemNo, MaterialNo)");
        } catch (Exception e) {
            log.warn("ensure PVA_Opo PR-line index skipped: {}", e.getMessage());
        }
        try {
            jdbcTemplate.execute(
                    "IF OBJECT_ID(N'dbo.PVA_RdInventory', N'U') IS NOT NULL "
                            + "AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_PVA_RdInventory_Ver_Aux' "
                            + "AND object_id = OBJECT_ID(N'dbo.PVA_RdInventory')) "
                            + "CREATE NONCLUSTERED INDEX IX_PVA_RdInventory_Ver_Aux "
                            + "ON dbo.PVA_RdInventory(VersionNo, AuxKey)");
        } catch (Exception e) {
            log.warn("ensure PVA_RdInventory aux index skipped: {}", e.getMessage());
        }
        try {
            jdbcTemplate.execute(
                    "IF OBJECT_ID(N'dbo.PVA_RdInventory', N'U') IS NOT NULL "
                            + "AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_PVA_RdInventory_Ver_Mat' "
                            + "AND object_id = OBJECT_ID(N'dbo.PVA_RdInventory')) "
                            + "CREATE NONCLUSTERED INDEX IX_PVA_RdInventory_Ver_Mat "
                            + "ON dbo.PVA_RdInventory(VersionNo, MaterialNo)");
        } catch (Exception e) {
            log.warn("ensure PVA_RdInventory material index skipped: {}", e.getMessage());
        }
    }

    private void copyLastMonthInventoryFields(String version, String prev) {
        if (prev == null) {
            return;
        }
        jdbcTemplate.update(
                "UPDATE t SET "
                        + "t.MaterialBelong = CASE WHEN " + emptyCol("t.MaterialBelong")
                        + " THEN p.MaterialBelong ELSE t.MaterialBelong END, "
                        + "t.Advice = CASE WHEN " + emptyCol("t.Advice")
                        + " THEN p.Advice ELSE t.Advice END, "
                        + "t.SharedType = CASE WHEN " + emptyCol("t.SharedType")
                        + " THEN p.SharedType ELSE t.SharedType END, "
                        + "t.Remark = CASE WHEN " + emptyCol("t.Remark")
                        + " THEN p.Remark ELSE t.Remark END, "
                        + "t.ConsumeRemark = CASE WHEN " + emptyCol("t.ConsumeRemark")
                        + " THEN p.ConsumeRemark ELSE t.ConsumeRemark END, "
                        + "t.PrevConsumeRule = CASE WHEN " + emptyCol("t.PrevConsumeRule")
                        + " THEN p.ConsumeRule ELSE t.PrevConsumeRule END, "
                        + "t.ConsumeRule = CASE WHEN t.ConsumeManual = 1 THEN t.ConsumeRule "
                        + "WHEN (t.MaterialCategory LIKE N'%半成品%' OR t.MaterialCategory = N'成品') "
                        + "AND " + emptyCol("t.ConsumeRule") + " THEN p.ConsumeRule "
                        + "ELSE t.ConsumeRule END "
                        + "FROM dbo.PVA_RdInventory t "
                        + "CROSS APPLY ("
                        + "  SELECT TOP 1 p.MaterialBelong, p.Advice, p.SharedType, p.Remark, "
                        + "         p.ConsumeRemark, p.ConsumeRule "
                        + "  FROM dbo.PVA_RdInventory p "
                        + "  WHERE p.VersionNo = ? "
                        + "    AND ("
                        + "      (NULLIF(LTRIM(RTRIM(t.AuxKey)), N'') IS NOT NULL AND p.AuxKey = t.AuxKey) "
                        + "      OR (LTRIM(RTRIM(ISNULL(p.Plant, N''))) = LTRIM(RTRIM(ISNULL(t.Plant, N''))) "
                        + "          AND LTRIM(RTRIM(ISNULL(p.MaterialNo, N''))) = LTRIM(RTRIM(ISNULL(t.MaterialNo, N''))))"
                        + "    ) "
                        + "  ORDER BY CASE WHEN p.AuxKey = t.AuxKey THEN 0 ELSE 1 END, "
                        + "           CASE WHEN p.ConsumeManual = 1 THEN 0 ELSE 1 END"
                        + ") p WHERE t.VersionNo = ? AND t.ConsumeManual = 0",
                prev, version);
    }

    private static String emptyCol(String col) {
        return "(NULLIF(LTRIM(RTRIM(" + col + ")), N'') IS NULL OR UPPER(LTRIM(RTRIM(" + col + "))) = N'NA')";
    }

    /**
     * 同一料号仍空着的 OPO，跟已匹配行里金额最大的项目补上。
     * 已按采购订单 / PR 行匹配到项目号的行不覆盖。
     */
    private void unifyOpoProjectByMaterial(String version) {
        if (version == null || version.trim().isEmpty()) {
            return;
        }
        jdbcTemplate.update(
                "WITH src AS ("
                        + "  SELECT REPLACE(REPLACE(LTRIM(RTRIM(ISNULL(MaterialNo, N''))), N' ', N''), NCHAR(160), N'') AS MatKey, "
                        + "         CASE "
                        + "           WHEN NULLIF(LTRIM(RTRIM(ProjectNo)), N'') IS NOT NULL "
                        + "                AND UPPER(LTRIM(RTRIM(ProjectNo))) <> N'NA' "
                        + "             THEN LTRIM(RTRIM(ProjectNo)) "
                        + "           WHEN NULLIF(LTRIM(RTRIM(ProjectName)), N'') IS NOT NULL "
                        + "                AND UPPER(LTRIM(RTRIM(ProjectName))) <> N'NA' "
                        + "             THEN LTRIM(RTRIM(ProjectName)) "
                        + "           ELSE N'NA' "
                        + "         END AS ProjKey, "
                        + "         LTRIM(RTRIM(ISNULL(ProjectName, N''))) AS ProjectName, "
                        + "         ISNULL(NetPrice, 0) * ISNULL(LocalCurrencyRate, 1) * ISNULL(OpenQty, 0) AS Amt "
                        + "  FROM dbo.PVA_Opo WHERE VersionNo = ?"
                        + "), agg AS ("
                        + "  SELECT MatKey, ProjKey, SUM(Amt) AS Amt, "
                        + "         MAX(CASE WHEN ProjectName <> N'' AND UPPER(ProjectName) <> N'NA' "
                        + "             THEN ProjectName END) AS ProjectName "
                        + "  FROM src GROUP BY MatKey, ProjKey"
                        + "), filtered AS ("
                        + "  SELECT a.* FROM agg a "
                        + "  WHERE a.ProjKey <> N'NA' "
                        + "     OR NOT EXISTS (SELECT 1 FROM agg b WHERE b.MatKey = a.MatKey AND b.ProjKey <> N'NA')"
                        + "), winner AS ("
                        + "  SELECT *, ROW_NUMBER() OVER (PARTITION BY MatKey ORDER BY Amt DESC, ProjKey) AS rn "
                        + "  FROM filtered"
                        + ") "
                        + "UPDATE t SET t.ProjectNo = w.ProjKey, "
                        + "t.ProjectName = CASE WHEN NULLIF(w.ProjectName, N'') IS NULL "
                        + "THEN t.ProjectName ELSE w.ProjectName END "
                        + "FROM dbo.PVA_Opo t "
                        + "INNER JOIN winner w ON w.rn = 1 "
                        + " AND w.MatKey = REPLACE(REPLACE(LTRIM(RTRIM(ISNULL(t.MaterialNo, N''))), N' ', N''), NCHAR(160), N'') "
                        + "WHERE t.VersionNo = ? AND ISNULL(t.ProjectManual, 0) = 0 AND " + EMPTY_PROJECT,
                version, version);
    }

    private String previousMonthVersion(String version) {
        try {
            return YearMonth.parse(version.trim(), VERSION_FMT).minusMonths(1).format(VERSION_FMT);
        } catch (Exception e) {
            return null;
        }
    }

    private static final int INVENTORY_IDENT_LEVELS = 7;

    private static final String EMPTY_PROJECT =
            "(NULLIF(LTRIM(RTRIM(t.ProjectNo)), N'') IS NULL OR UPPER(LTRIM(RTRIM(t.ProjectNo))) = N'NA') "
                    + "AND (NULLIF(LTRIM(RTRIM(t.ProjectName)), N'') IS NULL OR UPPER(LTRIM(RTRIM(t.ProjectName))) = N'NA')";

    private static final String HAS_PROJECT =
            "((NULLIF(LTRIM(RTRIM(ProjectNo)), N'') IS NOT NULL AND UPPER(LTRIM(RTRIM(ProjectNo))) <> N'NA') "
                    + "OR (NULLIF(LTRIM(RTRIM(ProjectName)), N'') IS NOT NULL AND UPPER(LTRIM(RTRIM(ProjectName))) <> N'NA'))";

    private void markImportedConsumeManual(String version) {
        if (version == null || version.trim().isEmpty()) {
            return;
        }
        jdbcTemplate.update(
                "UPDATE dbo.PVA_RdInventory SET ConsumeManual = 1 WHERE VersionNo = ? "
                        + "AND ConsumeManual = 0 AND ("
                        + "NULLIF(LTRIM(RTRIM(ConsumeRule)), N'') IS NOT NULL "
                        + "OR NULLIF(LTRIM(RTRIM(MaterialBelong)), N'') IS NOT NULL "
                        + "OR NULLIF(LTRIM(RTRIM(Advice)), N'') IS NOT NULL "
                        + "OR NULLIF(LTRIM(RTRIM(SharedType)), N'') IS NOT NULL "
                        + "OR NULLIF(LTRIM(RTRIM(Remark)), N'') IS NOT NULL "
                        + "OR NULLIF(LTRIM(RTRIM(ConsumeRemark)), N'') IS NOT NULL)",
                version);
    }

    private void markManualProjects(String table, String version) {
        jdbcTemplate.update(
                "UPDATE dbo." + table + " SET ProjectManual = 1 WHERE VersionNo = ? "
                        + "AND ProjectManual = 0 AND " + HAS_PROJECT,
                version);
    }

    private void completeProjectPair(String table, String version) {
        jdbcTemplate.update(
                "UPDATE t SET "
                        + "t.ProjectNo = CASE WHEN NULLIF(LTRIM(RTRIM(t.ProjectNo)), N'') IS NULL "
                        + "OR UPPER(LTRIM(RTRIM(t.ProjectNo))) = N'NA' THEN x.ProjectNo ELSE t.ProjectNo END, "
                        + "t.ProjectName = CASE WHEN NULLIF(LTRIM(RTRIM(t.ProjectName)), N'') IS NULL "
                        + "OR UPPER(LTRIM(RTRIM(t.ProjectName))) = N'NA' THEN x.ProjectName ELSE t.ProjectName END "
                        + "FROM dbo." + table + " t "
                        + "CROSS APPLY ("
                        + "  SELECT TOP 1 LTRIM(RTRIM(pl.ProjectNo)) AS ProjectNo, "
                        + "         LTRIM(RTRIM(pl.ProjectName)) AS ProjectName "
                        + "  FROM dbo.PVA_ProjectList pl "
                        + "  WHERE NULLIF(LTRIM(RTRIM(pl.ProjectNo)), N'') IS NOT NULL "
                        + "    AND ("
                        + "      LTRIM(RTRIM(pl.ProjectNo)) = LTRIM(RTRIM(t.ProjectNo)) "
                        + "      OR LTRIM(RTRIM(pl.ProjectName)) = LTRIM(RTRIM(t.ProjectName)) "
                        + "      OR LTRIM(RTRIM(pl.ProjectName)) = LTRIM(RTRIM(t.ProjectNo)) "
                        + "      OR LTRIM(RTRIM(pl.ProjectCode)) = LTRIM(RTRIM(t.ProjectName)) "
                        + "      OR LTRIM(RTRIM(pl.ProjectCode)) = LTRIM(RTRIM(t.ProjectNo)) "
                        + "      OR LTRIM(RTRIM(pl.ProjectAlias)) = LTRIM(RTRIM(t.ProjectName)) "
                        + "      OR LTRIM(RTRIM(pl.ProjectAlias)) = LTRIM(RTRIM(t.ProjectNo))"
                        + "    ) "
                        + "  ORDER BY CASE "
                        + "    WHEN LTRIM(RTRIM(pl.ProjectNo)) = LTRIM(RTRIM(t.ProjectNo)) THEN 0 "
                        + "    WHEN LTRIM(RTRIM(pl.ProjectName)) = LTRIM(RTRIM(t.ProjectName)) THEN 1 "
                        + "    ELSE 2 END"
                        + ") x WHERE t.VersionNo = ?",
                version);
    }

    private void matchInventoryFromPrevByAuxKey(String version, String prev) {
        if (prev == null) {
            return;
        }
        jdbcTemplate.update(
                "UPDATE t SET t.ProjectName = x.ProjectName, t.ProjectNo = x.ProjectNo "
                        + "FROM dbo.PVA_RdInventory t "
                        + "CROSS APPLY ("
                        + "  SELECT TOP 1 p.ProjectName, p.ProjectNo "
                        + "  FROM dbo.PVA_RdInventory p "
                        + "  WHERE p.VersionNo = ? "
                        + "    AND NULLIF(LTRIM(RTRIM(p.AuxKey)), N'') IS NOT NULL "
                        + "    AND p.AuxKey = t.AuxKey "
                        + "    AND " + hasProject("p")
                        + "  ORDER BY CASE WHEN p.ProjectManual = 1 THEN 0 ELSE 1 END, p.ProjectNo"
                        + ") x WHERE t.VersionNo = ? AND t.ProjectManual = 0 AND " + EMPTY_PROJECT,
                prev, version);
    }

    private void matchInventoryFromPrev(String version, String prev) {
        if (prev == null) {
            return;
        }
        String[][] keySets = {
                {"Plant", "MaterialField", "MaterialNo", "MaterialDesc", "StorageLocation", "MaterialCategory"},
                {"Plant", "MaterialNo", "StorageLocation", "MaterialField"},
                {"Plant", "MaterialNo", "StorageLocation"},
                {"Plant", "MaterialNo"},
                {"MaterialNo", "StorageLocation", "MaterialField", "MaterialCategory"},
                {"MaterialNo", "StorageLocation"},
                {"MaterialNo"}
        };
        for (int i = 0; i < keySets.length; i++) {
            jdbcTemplate.update(inventoryIdentityMatchSql(keySets[i]), prev, version);
        }
    }

    /** 全新物料：BOM 清册里该料号只对应一个项目才填，多个就空着。 */
    private void matchInventoryFromBom(String version, String prev) {
        String notInPrev = prev == null ? ""
                : " AND NOT EXISTS (SELECT 1 FROM dbo.PVA_RdInventory p "
                + "WHERE p.VersionNo = ? AND " + sqlIdentEq("p", "t", "MaterialNo") + ")";
        String sql = "UPDATE t SET t.ProjectNo = CASE WHEN NULLIF(LTRIM(RTRIM(x.ProjectCode)), N'') IS NULL "
                + "THEN t.ProjectNo ELSE x.ProjectCode END, "
                + "t.ProjectName = CASE WHEN NULLIF(LTRIM(RTRIM(x.ProjectName)), N'') IS NULL "
                + "THEN t.ProjectName ELSE x.ProjectName END "
                + "FROM dbo.PVA_RdInventory t "
                + "INNER JOIN ("
                + "  SELECT " + sqlIdentExpr("b", "MaterialNo") + " AS MaterialNo, "
                + "         MIN(LTRIM(RTRIM(ISNULL(b.ProjectCode, N'')))) AS ProjectCode, "
                + "         MIN(LTRIM(RTRIM(ISNULL(b.Model, N'')))) AS ProjectName "
                + "  FROM dbo.PVA_BomCatalog b "
                + "  WHERE b.VersionNo = ? "
                + "    AND NULLIF(LTRIM(RTRIM(b.MaterialNo)), N'') IS NOT NULL "
                + "    AND (NULLIF(LTRIM(RTRIM(b.ProjectCode)), N'') IS NOT NULL "
                + "      OR NULLIF(LTRIM(RTRIM(b.Model)), N'') IS NOT NULL) "
                + "  GROUP BY " + sqlIdentExpr("b", "MaterialNo")
                + "  HAVING COUNT(DISTINCT COALESCE(NULLIF(LTRIM(RTRIM(b.ProjectCode)), N''), "
                + "      LTRIM(RTRIM(b.Model)))) = 1"
                + ") x ON x.MaterialNo = " + sqlIdentExpr("t", "MaterialNo")
                + " WHERE t.VersionNo = ? AND t.ProjectManual = 0 AND " + EMPTY_PROJECT
                + " AND NULLIF(LTRIM(RTRIM(t.MaterialNo)), N'') IS NOT NULL"
                + notInPrev;
        if (prev == null) {
            jdbcTemplate.update(sql, version, version);
        } else {
            jdbcTemplate.update(sql, version, version, prev);
        }
    }

    private static String inventoryIdentityMatchSql(String[] cols) {
        StringBuilder selectKeys = new StringBuilder();
        StringBuilder groupKeys = new StringBuilder();
        StringBuilder join = new StringBuilder();
        for (int i = 0; i < cols.length; i++) {
            if (i > 0) {
                selectKeys.append(", ");
                groupKeys.append(", ");
                join.append(" AND ");
            }
            String expr = sqlIdentExpr("p", cols[i]);
            selectKeys.append(expr).append(" AS [").append(cols[i]).append("]");
            groupKeys.append(expr);
            join.append("x.[").append(cols[i]).append("] = ").append(sqlIdentExpr("t", cols[i]));
        }
        return "UPDATE t SET t.ProjectName = x.ProjectName, t.ProjectNo = x.ProjectNo "
                + "FROM dbo.PVA_RdInventory t "
                + "INNER JOIN ("
                + "  SELECT " + selectKeys
                + ", MIN(p.ProjectName) AS ProjectName, MIN(p.ProjectNo) AS ProjectNo "
                + "  FROM dbo.PVA_RdInventory p "
                + "  WHERE p.VersionNo = ? "
                + "    AND NULLIF(LTRIM(RTRIM(p.MaterialNo)), N'') IS NOT NULL "
                + "    AND ((NULLIF(LTRIM(RTRIM(p.ProjectNo)), N'') IS NOT NULL "
                + "          AND UPPER(LTRIM(RTRIM(p.ProjectNo))) <> N'NA') "
                + "      OR (NULLIF(LTRIM(RTRIM(p.ProjectName)), N'') IS NOT NULL "
                + "          AND UPPER(LTRIM(RTRIM(p.ProjectName))) <> N'NA')) "
                + "  GROUP BY " + groupKeys
                + "  HAVING COUNT(DISTINCT COALESCE(NULLIF(LTRIM(RTRIM(p.ProjectNo)), N''), "
                + "      LTRIM(RTRIM(p.ProjectName)))) = 1"
                + ") x ON " + join
                + " WHERE t.VersionNo = ? AND t.ProjectManual = 0 AND " + EMPTY_PROJECT
                + " AND NULLIF(LTRIM(RTRIM(t.MaterialNo)), N'') IS NOT NULL";
    }

    private static String sqlMatKeyExpr(String alias, String col) {
        String raw = "LTRIM(RTRIM(ISNULL(" + alias + "." + col + ", N'')))";
        String compact = "REPLACE(REPLACE(" + raw + ", N' ', N''), NCHAR(160), N'')";
        return "UPPER(CASE WHEN CHARINDEX(N'#', " + compact + ") > 0 "
                + "THEN LEFT(" + compact + ", CHARINDEX(N'#', " + compact + ") - 1) "
                + "ELSE " + compact + " END)";
    }

    /** MainMtrCode 完整键：不去 #。 */
    private static String sqlMatKeyKeepRevisionExpr(String alias, String col) {
        String raw = "LTRIM(RTRIM(ISNULL(" + alias + "." + col + ", N'')))";
        return "UPPER(REPLACE(REPLACE(" + raw + ", N' ', N''), NCHAR(160), N''))";
    }

    /** PR 项目名称列：[500259-3]400G… → 项目号 500259-3，项目名 400G… */
    private static String sqlPrProjectNoExpr(String colExpr) {
        String name = "LTRIM(RTRIM(ISNULL(" + colExpr + ", N'')))";
        return "CASE WHEN LEFT(" + name + ", 1) = N'[' AND CHARINDEX(N']', " + name + ") > 1 "
                + "THEN LTRIM(SUBSTRING(" + name + ", 2, CHARINDEX(N']', " + name + ") - 2)) "
                + "ELSE N'' END";
    }

    private static String sqlPrProjectNameExpr(String colExpr) {
        String name = "LTRIM(RTRIM(ISNULL(" + colExpr + ", N'')))";
        return "CASE WHEN LEFT(" + name + ", 1) = N'[' AND CHARINDEX(N']', " + name + ") > 1 "
                + "THEN LTRIM(SUBSTRING(" + name + ", CHARINDEX(N']', " + name + ") + 1, 4000)) "
                + "ELSE " + name + " END";
    }

    private static String sqlIdentExpr(String alias, String col) {
        String raw = "LTRIM(RTRIM(ISNULL(" + alias + "." + col + ", N'')))";
        if ("Plant".equals(col)) {
            return "CASE WHEN " + raw + " LIKE N'%.0' THEN LEFT(" + raw + ", LEN(" + raw + ") - 2) "
                    + "ELSE " + raw + " END";
        }
        if ("MaterialNo".equals(col)) {
            return sqlMatKeyExpr(alias, col);
        }
        return raw;
    }

    private static String sqlIdentEq(String a, String b, String col) {
        return sqlIdentExpr(a, col) + " = " + sqlIdentExpr(b, col);
    }

    private void matchOpoFromPrevByAuxB(String version, String prev) {
        if (prev == null) {
            return;
        }
        jdbcTemplate.update(
                "UPDATE t SET t.ProjectName = x.ProjectName, t.ProjectNo = x.ProjectNo "
                        + "FROM dbo.PVA_Opo t "
                        + "CROSS APPLY ("
                        + "  SELECT TOP 1 p.ProjectName, p.ProjectNo "
                        + "  FROM dbo.PVA_Opo p "
                        + "  WHERE p.VersionNo = ? "
                        + "    AND NULLIF(LTRIM(RTRIM(p.AuxKeyB)), N'') IS NOT NULL "
                        + "    AND p.AuxKeyB = t.AuxKeyB "
                        + "    AND " + hasProject("p")
                        + "  ORDER BY CASE WHEN p.ProjectManual = 1 THEN 0 ELSE 1 END, p.ProjectNo"
                        + ") x WHERE t.VersionNo = ? AND t.ProjectManual = 0 AND " + EMPTY_PROJECT,
                prev, version);
    }

    private void matchOpoFromPrevByPoLine(String version, String prev) {
        if (prev == null) {
            return;
        }
        jdbcTemplate.update(
                "UPDATE t SET t.ProjectName = x.ProjectName, t.ProjectNo = x.ProjectNo "
                        + "FROM dbo.PVA_Opo t "
                        + "INNER JOIN ("
                        + "  SELECT LTRIM(RTRIM(p.PurchaseOrder)) AS PurchaseOrder, "
                        + "         LTRIM(RTRIM(ISNULL(p.ItemNo, N''))) AS ItemNo, "
                        + "         LTRIM(RTRIM(ISNULL(p.MaterialNo, N''))) AS MaterialNo, "
                        + "         p.ProjectName, p.ProjectNo, "
                        + "         ROW_NUMBER() OVER ("
                        + "           PARTITION BY LTRIM(RTRIM(p.PurchaseOrder)), "
                        + "                        LTRIM(RTRIM(ISNULL(p.ItemNo, N''))), "
                        + "                        LTRIM(RTRIM(ISNULL(p.MaterialNo, N''))) "
                        + "           ORDER BY CASE WHEN p.ProjectManual = 1 THEN 0 ELSE 1 END, p.ProjectNo"
                        + "         ) AS rn "
                        + "  FROM dbo.PVA_Opo p "
                        + "  WHERE p.VersionNo = ? "
                        + "    AND NULLIF(LTRIM(RTRIM(p.PurchaseOrder)), N'') IS NOT NULL "
                        + "    AND " + hasProject("p")
                        + ") x ON x.rn = 1 "
                        + " AND x.PurchaseOrder = LTRIM(RTRIM(ISNULL(t.PurchaseOrder, N''))) "
                        + " AND x.ItemNo = LTRIM(RTRIM(ISNULL(t.ItemNo, N''))) "
                        + " AND x.MaterialNo = LTRIM(RTRIM(ISNULL(t.MaterialNo, N''))) "
                        + "WHERE t.VersionNo = ? AND t.ProjectManual = 0 AND " + EMPTY_PROJECT,
                prev, version);
    }

    private void matchOpoFromPrevByPrLine(String version, String prev) {
        if (prev == null) {
            return;
        }
        jdbcTemplate.update(
                "UPDATE t SET t.ProjectName = x.ProjectName, t.ProjectNo = x.ProjectNo "
                        + "FROM dbo.PVA_Opo t "
                        + "INNER JOIN ("
                        + "  SELECT LTRIM(RTRIM(p.PrNo)) AS PrNo, "
                        + "         LTRIM(RTRIM(ISNULL(p.PrItemNo, N''))) AS PrItemNo, "
                        + "         LTRIM(RTRIM(ISNULL(p.MaterialNo, N''))) AS MaterialNo, "
                        + "         p.ProjectName, p.ProjectNo, "
                        + "         ROW_NUMBER() OVER ("
                        + "           PARTITION BY LTRIM(RTRIM(p.PrNo)), "
                        + "                        LTRIM(RTRIM(ISNULL(p.PrItemNo, N''))), "
                        + "                        LTRIM(RTRIM(ISNULL(p.MaterialNo, N''))) "
                        + "           ORDER BY CASE WHEN p.ProjectManual = 1 THEN 0 ELSE 1 END, p.ProjectNo"
                        + "         ) AS rn "
                        + "  FROM dbo.PVA_Opo p "
                        + "  WHERE p.VersionNo = ? "
                        + "    AND NULLIF(LTRIM(RTRIM(p.PrNo)), N'') IS NOT NULL "
                        + "    AND " + hasProject("p")
                        + ") x ON x.rn = 1 "
                        + " AND x.PrNo = LTRIM(RTRIM(ISNULL(t.PrNo, N''))) "
                        + " AND x.PrItemNo = LTRIM(RTRIM(ISNULL(t.PrItemNo, N''))) "
                        + " AND x.MaterialNo = LTRIM(RTRIM(ISNULL(t.MaterialNo, N''))) "
                        + "WHERE t.VersionNo = ? AND t.ProjectManual = 0 AND " + EMPTY_PROJECT,
                prev, version);
    }

    private void matchOpoFromPrByPrNo(String version) {
        jdbcTemplate.update(
                "UPDATE t SET t.ProjectName = x.ProjectName "
                        + "FROM dbo.PVA_Opo t "
                        + "INNER JOIN ("
                        + "  SELECT LTRIM(RTRIM(pr.PrNo)) AS PrNo, "
                        + "         LTRIM(RTRIM(pr.MaterialNo)) AS MaterialNo, "
                        + "         LTRIM(RTRIM(pr.ProjectName)) AS ProjectName, "
                        + "         ROW_NUMBER() OVER ("
                        + "           PARTITION BY LTRIM(RTRIM(pr.PrNo)), LTRIM(RTRIM(pr.MaterialNo)) "
                        + "           ORDER BY pr.OrderTime DESC"
                        + "         ) AS rn "
                        + "  FROM dbo.PVA_Pr pr "
                        + "  WHERE NULLIF(LTRIM(RTRIM(pr.PrNo)), N'') IS NOT NULL "
                        + "    AND NULLIF(LTRIM(RTRIM(pr.MaterialNo)), N'') IS NOT NULL "
                        + "    AND NULLIF(LTRIM(RTRIM(pr.ProjectName)), N'') IS NOT NULL "
                        + "    AND UPPER(LTRIM(RTRIM(pr.ProjectName))) <> N'NA'"
                        + ") x ON x.rn = 1 "
                        + " AND x.PrNo = LTRIM(RTRIM(ISNULL(t.PrNo, N''))) "
                        + " AND x.MaterialNo = LTRIM(RTRIM(ISNULL(t.MaterialNo, N''))) "
                        + "WHERE t.VersionNo = ? AND t.ProjectManual = 0 AND " + EMPTY_PROJECT,
                version);
    }

    private static String hasProject(String alias) {
        return "((NULLIF(LTRIM(RTRIM(" + alias + ".ProjectNo)), N'') IS NOT NULL "
                + "AND UPPER(LTRIM(RTRIM(" + alias + ".ProjectNo))) <> N'NA') "
                + "OR (NULLIF(LTRIM(RTRIM(" + alias + ".ProjectName)), N'') IS NOT NULL "
                + "AND UPPER(LTRIM(RTRIM(" + alias + ".ProjectName))) <> N'NA'))";
    }

    private void matchFromPr(String table, String version, String joinCol) {
        String targetCol = joinCol == null ? "MaterialNo" : joinCol;
        String tMatKeyStrip = "MaterialNo".equals(targetCol)
                ? sqlMatKeyExpr("t", "MaterialNo")
                : sqlMatKeyExpr("t", targetCol);
        String tMatKeyFull = "MaterialNo".equals(targetCol)
                ? sqlMatKeyKeepRevisionExpr("t", "MaterialNo")
                : sqlMatKeyKeepRevisionExpr("t", targetCol);
        String prMatStrip = sqlMatKeyExpr("pr", "MaterialNo");
        String prMainFull = sqlMatKeyKeepRevisionExpr("pr", "MainMtrCode");
        jdbcTemplate.update(
                "UPDATE t SET t.ProjectName = x.ProjectName, t.ProjectNo = x.ProjectNo "
                        + "FROM dbo." + table + " t "
                        + "INNER JOIN ("
                        + "  SELECT MatKey, ProjectName, ProjectNo, "
                        + "         ROW_NUMBER() OVER (PARTITION BY MatKey ORDER BY OrderTime DESC) AS rn "
                        + "  FROM ("
                        + "    SELECT " + prMatStrip + " AS MatKey, "
                        + sqlPrProjectNameExpr("pr.ProjectName") + " AS ProjectName, "
                        + sqlPrProjectNoExpr("pr.ProjectName") + " AS ProjectNo, "
                        + "           pr.OrderTime "
                        + "    FROM dbo.PVA_Pr pr "
                        + "    WHERE NULLIF(LTRIM(RTRIM(pr.MaterialNo)), N'') IS NOT NULL "
                        + "      AND NULLIF(LTRIM(RTRIM(pr.ProjectName)), N'') IS NOT NULL "
                        + "      AND UPPER(LTRIM(RTRIM(pr.ProjectName))) <> N'NA'"
                        + "      AND LTRIM(RTRIM(CONVERT(varchar(20), pr.VersionNo))) = ?"
                        + "    UNION ALL "
                        + "    SELECT " + prMainFull + " AS MatKey, "
                        + sqlPrProjectNameExpr("pr.ProjectName") + " AS ProjectName, "
                        + sqlPrProjectNoExpr("pr.ProjectName") + " AS ProjectNo, "
                        + "           pr.OrderTime "
                        + "    FROM dbo.PVA_Pr pr "
                        + "    WHERE NULLIF(LTRIM(RTRIM(pr.MainMtrCode)), N'') IS NOT NULL "
                        + "      AND NULLIF(LTRIM(RTRIM(pr.ProjectName)), N'') IS NOT NULL "
                        + "      AND UPPER(LTRIM(RTRIM(pr.ProjectName))) <> N'NA'"
                        + "      AND LTRIM(RTRIM(CONVERT(varchar(20), pr.VersionNo))) = ?"
                        + "  ) u "
                        + ") x ON x.rn = 1 AND (x.MatKey = " + tMatKeyFull + " OR x.MatKey = " + tMatKeyStrip + ")"
                        + " WHERE t.VersionNo = ? AND t.ProjectManual = 0 AND " + EMPTY_PROJECT,
                version, version, version);
    }

    private void applyOpoProjectToCurrentMonth() {
        if (!tableExists("PVA_Opo") || !tableExists("PVA_OpoProject")) {
            return;
        }
        String version = currentMonthVersion();
        matchFromOpoProject(version);
        completeProjectPair("PVA_Opo", version);
        unifyOpoProjectByMaterial(version);
    }

    private void matchFromOpoProject(String version) {
        if (version == null || version.trim().isEmpty() || !tableExists("PVA_OpoProject")) {
            return;
        }
        jdbcTemplate.update(
                "UPDATE t SET t.ProjectName = CASE WHEN NULLIF(LTRIM(RTRIM(x.ProjectName)), N'') IS NULL "
                        + "THEN t.ProjectName ELSE x.ProjectName END, "
                        + "t.ProjectNo = CASE WHEN NULLIF(LTRIM(RTRIM(x.ProjectNo)), N'') IS NULL "
                        + "THEN t.ProjectNo ELSE x.ProjectNo END "
                        + "FROM dbo.PVA_Opo t "
                        + "CROSS APPLY ("
                        + "  SELECT TOP 1 LTRIM(RTRIM(mp.ProjectName)) AS ProjectName, "
                        + "         LTRIM(RTRIM(mp.ProjectNo)) AS ProjectNo "
                        + "  FROM dbo.PVA_OpoProject mp "
                        + "  WHERE LTRIM(RTRIM(ISNULL(mp.MaterialNo, N''))) = LTRIM(RTRIM(ISNULL(t.MaterialNo, N''))) "
                        + "    AND ("
                        + "      (NULLIF(LTRIM(RTRIM(mp.ProjectNo)), N'') IS NOT NULL "
                        + "       AND UPPER(LTRIM(RTRIM(mp.ProjectNo))) <> N'NA') "
                        + "      OR (NULLIF(LTRIM(RTRIM(mp.ProjectName)), N'') IS NOT NULL "
                        + "          AND UPPER(LTRIM(RTRIM(mp.ProjectName))) <> N'NA')"
                        + "    ) "
                        + "  ORDER BY CASE WHEN NULLIF(LTRIM(RTRIM(mp.ProjectNo)), N'') IS NULL THEN 1 ELSE 0 END, "
                        + "           mp.ProjectNo"
                        + ") x WHERE t.VersionNo = ? AND t.ProjectManual = 0 AND " + EMPTY_PROJECT,
                version);
    }

    private void matchFromMaterialProject(String table, String version, String matchType) {
        jdbcTemplate.update(
                "UPDATE t SET t.ProjectNo = x.ProjectNo "
                        + "FROM dbo." + table + " t "
                        + "CROSS APPLY ("
                        + "  SELECT TOP 1 LTRIM(RTRIM(mp.ProjectNo)) AS ProjectNo "
                        + "  FROM dbo.PVA_MaterialProject mp "
                        + "  WHERE " + sqlMatKeyExpr("mp", "MaterialNo") + " = "
                        + sqlMatKeyExpr("t", "MaterialNo")
                        + "    AND NULLIF(LTRIM(RTRIM(mp.ProjectNo)), N'') IS NOT NULL "
                        + "    AND UPPER(LTRIM(RTRIM(mp.ProjectNo))) <> N'NA' "
                        + "    AND (mp.MatchType LIKE N'%' + ? + N'%' OR mp.MatchType IS NULL) "
                        + "  ORDER BY mp.ProjectNo"
                        + ") x WHERE t.VersionNo = ? AND t.ProjectManual = 0 AND " + EMPTY_PROJECT,
                matchType, version);
    }

    private boolean tableExists(String tableName) {
        Integer n = jdbcTemplate.queryForObject(
                "SELECT CASE WHEN OBJECT_ID(N'dbo." + tableName + "', N'U') IS NULL THEN 0 ELSE 1 END",
                Integer.class);
        return n != null && n.intValue() == 1;
    }

    private long approxRowCount(String tableName) {
        Long n = jdbcTemplate.queryForObject(
                "SELECT ISNULL(SUM(rows), 0) FROM sys.partitions "
                        + "WHERE object_id = OBJECT_ID(N'dbo." + tableName + "') AND index_id IN (0, 1)",
                Long.class);
        return n == null ? 0L : n;
    }

    private List<Map<String, Object>> versionBreakdown(String tableName) {
        String sql = "SELECT VersionNo AS versionNo, COUNT_BIG(*) AS rowCnt, MAX(UploadTime) AS lastUploadTime "
                + "FROM dbo." + tableName + " WITH (NOLOCK) GROUP BY VersionNo ORDER BY VersionNo DESC";
        return jdbcTemplate.query(sql, ps -> ps.setQueryTimeout(12), (rs, rowNum) -> {
            Map<String, Object> row = new HashMap<String, Object>();
            row.put("versionNo", rs.getString("versionNo"));
            row.put("rowCnt", rs.getLong("rowCnt"));
            row.put("lastUploadTime", rs.getTimestamp("lastUploadTime"));
            return row;
        });
    }

    private void ensureRdConsumeTable() {
        jdbcTemplate.execute(
                "IF OBJECT_ID(N'dbo.PVA_RdConsume', N'U') IS NULL "
                        + "CREATE TABLE dbo.PVA_RdConsume ("
                        + "Plant NVARCHAR(20) NULL, PeriodMonth NVARCHAR(10) NULL, MaterialNo NVARCHAR(50) NULL, "
                        + "MaterialDesc NVARCHAR(500) NULL, Qty DECIMAL(18,3) NULL, ReportCurrencyAmt DECIMAL(18,4) NULL, "
                        + "HeaderText NVARCHAR(500) NULL, MaterialDoc NVARCHAR(50) NULL, CoDocNo NVARCHAR(50) NULL, "
                        + "MoveType NVARCHAR(20) NULL, MoveTypeDesc NVARCHAR(200) NULL, NameText NVARCHAR(200) NULL, "
                        + "ApplyWoMaterial NVARCHAR(50) NULL, ApplyWoQty DECIMAL(18,3) NULL, OrderNo NVARCHAR(50) NULL, "
                        + "OrderDesc NVARCHAR(255) NULL, ProjectNo NVARCHAR(50) NULL, ProjectDesc NVARCHAR(255) NULL, "
                        + "GlAccount NVARCHAR(50) NULL, GlAccountDesc NVARCHAR(200) NULL, CostCenter NVARCHAR(50) NULL, "
                        + "CostCenterDesc NVARCHAR(255) NULL, PurchaseDoc NVARCHAR(50) NULL, PostingDate DATE NULL, "
                        + "VoucherNo NVARCHAR(50) NULL, LineItem NVARCHAR(20) NULL, Assignment NVARCHAR(50) NULL, "
                        + "MaterialType NVARCHAR(50) NULL, ValuationClass NVARCHAR(20) NULL, FeeType1 NVARCHAR(50) NULL, "
                        + "CategoryL3 NVARCHAR(50) NULL, FxRate DECIMAL(18,6) NULL, ReportCnyAmt DECIMAL(18,4) NULL, "
                        + "MaintProjectName NVARCHAR(255) NULL, MaintProjectNo NVARCHAR(50) NULL, ProjectTeam NVARCHAR(100) NULL, "
                        + "FeeType12 NVARCHAR(50) NULL, FeeType2 NVARCHAR(50) NULL, FeeTypeFinal NVARCHAR(50) NULL, "
                        + "FeeCategory NVARCHAR(50) NULL, WoYear2025 NVARCHAR(20) NULL, SpecialAdj NVARCHAR(20) NULL, "
                        + "FeeTypeInboundSplit NVARCHAR(50) NULL, FeeType3 NVARCHAR(50) NULL, FeeTypeDetail NVARCHAR(100) NULL, "
                        + "Remark NVARCHAR(500) NULL, EcxScrapDetail NVARCHAR(100) NULL, ScrapReason NVARCHAR(200) NULL, "
                        + "UploadTime DATETIME NOT NULL CONSTRAINT DF_PVA_RdConsume_UploadTime DEFAULT (GETDATE()), "
                        + "VersionNo CHAR(6) NOT NULL)");
        jdbcTemplate.execute(
                "IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_PVA_RdConsume_VersionNo' "
                        + "AND object_id = OBJECT_ID(N'dbo.PVA_RdConsume')) "
                        + "CREATE NONCLUSTERED INDEX IX_PVA_RdConsume_VersionNo ON dbo.PVA_RdConsume(VersionNo)");
        jdbcTemplate.execute(
                "IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_PVA_RdConsume_Version_Project_Period' "
                        + "AND object_id = OBJECT_ID(N'dbo.PVA_RdConsume')) "
                        + "CREATE NONCLUSTERED INDEX IX_PVA_RdConsume_Version_Project_Period "
                        + "ON dbo.PVA_RdConsume(VersionNo, MaintProjectName, PeriodMonth) "
                        + "INCLUDE (ReportCnyAmt, FeeType3, FeeTypeDetail, SpecialAdj, WoYear2025, MaintProjectNo)");
    }

    private void ensureProjectBudgetTable() {
        jdbcTemplate.execute(
                "IF OBJECT_ID(N'dbo.PVA_ProjectBudget', N'U') IS NULL "
                        + "CREATE TABLE dbo.PVA_ProjectBudget ("
                        + "BudgetYear INT NULL, ProjectName NVARCHAR(255) NULL, BudgetAmt DECIMAL(18,4) NULL, "
                        + "UploadTime DATETIME NOT NULL CONSTRAINT DF_PVA_ProjectBudget_UploadTime DEFAULT (GETDATE()))");
        jdbcTemplate.execute(
                "IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_PVA_ProjectBudget_Year_Project' "
                        + "AND object_id = OBJECT_ID(N'dbo.PVA_ProjectBudget')) "
                        + "CREATE NONCLUSTERED INDEX IX_PVA_ProjectBudget_Year_Project "
                        + "ON dbo.PVA_ProjectBudget(BudgetYear, ProjectName)");
    }

    private void ensureBomDemandTables() {
        jdbcTemplate.execute(
                "IF OBJECT_ID(N'dbo.PVA_BomCatalog', N'U') IS NULL "
                        + "CREATE TABLE dbo.PVA_BomCatalog ("
                        + "Model NVARCHAR(100) NULL, ProjectCode NVARCHAR(50) NULL, "
                        + "ProcessPcbaPn NVARCHAR(80) NULL, PcbaEvbVersion NVARCHAR(50) NULL, "
                        + "TopPn NVARCHAR(50) NULL, ParentPn NVARCHAR(50) NULL, MaterialNo NVARCHAR(50) NULL, "
                        + "BomVersion NVARCHAR(50) NULL, OwnerName NVARCHAR(100) NULL, "
                        + "PartType NVARCHAR(200) NULL, Description NVARCHAR(500) NULL, "
                        + "QtyBom DECIMAL(18,6) NULL, ScrapRate DECIMAL(18,6) NULL, "
                        + "Supplier NVARCHAR(2000) NULL, Remark NVARCHAR(500) NULL, "
                        + "AlternateGroup NVARCHAR(50) NULL, Priority NVARCHAR(20) NULL, "
                        + "MaterialPhase NVARCHAR(50) NULL, MainAlternateGroup NVARCHAR(50) NULL, "
                        + "DemandQty DECIMAL(18,4) NULL, SixMonthDemand DECIMAL(18,4) NULL, "
                        + "VersionNo CHAR(6) NULL, "
                        + "UploadTime DATETIME NOT NULL CONSTRAINT DF_PVA_BomCatalog_UploadTime DEFAULT (GETDATE()))");
        dropObsoleteBomCatalogColumns();
        addColumnIfMissing("PVA_BomCatalog", "DemandQty", "DECIMAL(18,4) NULL");
        addColumnIfMissing("PVA_BomCatalog", "SixMonthDemand", "DECIMAL(18,4) NULL");
        addColumnIfMissing("PVA_BomCatalog", "VersionNo", "CHAR(6) NULL");
        jdbcTemplate.execute(
                "IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_PVA_BomCatalog_MaterialNo' "
                        + "AND object_id = OBJECT_ID(N'dbo.PVA_BomCatalog')) "
                        + "CREATE NONCLUSTERED INDEX IX_PVA_BomCatalog_MaterialNo ON dbo.PVA_BomCatalog(MaterialNo)");
        ensureVersionIndex("PVA_BomCatalog");
        jdbcTemplate.execute(
                "IF OBJECT_ID(N'dbo.PVA_EvbBom', N'U') IS NULL "
                        + "CREATE TABLE dbo.PVA_EvbBom ("
                        + "MaterialNo NVARCHAR(50) NULL, DemandQty DECIMAL(18,4) NULL, "
                        + "UploadTime DATETIME NOT NULL CONSTRAINT DF_PVA_EvbBom_UploadTime DEFAULT (GETDATE()), "
                        + "VersionNo CHAR(6) NOT NULL)");
        jdbcTemplate.execute(
                "IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_PVA_EvbBom_VersionNo' "
                        + "AND object_id = OBJECT_ID(N'dbo.PVA_EvbBom')) "
                        + "CREATE NONCLUSTERED INDEX IX_PVA_EvbBom_VersionNo ON dbo.PVA_EvbBom(VersionNo)");
    }

    /** 旧版 BOM 清册废弃列；上传时自动删掉，避免表结构被旧迁移逻辑污染。 */
    /** 旧版 BOM 清册废弃列；上传时自动删掉，避免表结构被旧迁移逻辑污染。 */
    private void dropObsoleteBomCatalogColumns() {
        if (!tableExists("PVA_BomCatalog")) {
            return;
        }
        String[] obsolete = {"ProjectListName", "ProjectGroup", "MaterialType", "TotalDemand"};
        for (String column : obsolete) {
            try {
                jdbcTemplate.execute(
                        "IF COL_LENGTH(N'dbo.PVA_BomCatalog', N'" + column + "') IS NOT NULL "
                                + "ALTER TABLE dbo.PVA_BomCatalog DROP COLUMN [" + column + "]");
            } catch (Exception e) {
                log.warn("drop obsolete PVA_BomCatalog.{} failed: {}", column, e.getMessage());
            }
        }
    }

    private void normalizeBomCatalogRows(List<Object[]> rows, String versionNo) {
        TableSpec spec = PvaTableRegistry.require("bomCatalog");
        String version = versionNo == null ? "" : versionNo.trim();
        for (Object[] row : rows) {
            for (int i = 0; i < spec.getColumns().size(); i++) {
                ColumnDef col = spec.getColumns().get(i);
                if ("VersionNo".equals(col.getDbColumn())) {
                    row[i] = version;
                    continue;
                }
                if (col.getType() != ColumnType.DECIMAL) {
                    continue;
                }
                int scale = PvaBulkData.decimalScaleForColumn(col.getDbColumn());
                if (row[i] instanceof BigDecimal) {
                    row[i] = fitDecimal((BigDecimal) row[i], 18, scale);
                }
            }
        }
    }

    static BigDecimal fitDecimal(BigDecimal value, int precision, int scale) {
        if (value == null) {
            return null;
        }
        try {
            BigDecimal normalized = value.setScale(scale, RoundingMode.HALF_UP);
            int maxIntDigits = precision - scale;
            BigDecimal limit = BigDecimal.TEN.pow(maxIntDigits);
            if (normalized.abs().compareTo(limit) >= 0) {
                return null;
            }
            return normalized;
        } catch (ArithmeticException ex) {
            return null;
        }
    }

    private ParseOutcome parseWorkbook(Workbook workbook, TableSpec spec) {
        ParseOutcome named = parseWorkbookSheets(workbook, spec, true);
        if (!named.rows.isEmpty() || !spec.hasSheetName()) {
            return named;
        }
        log.warn("{} sheet={} not found, fallback to first header-matching sheet",
                spec.getTableName(), spec.getSheetName());
        return parseWorkbookSheets(workbook, spec, false);
    }

    private ParseOutcome parseWorkbookSheets(Workbook workbook, TableSpec spec, boolean enforceSheetName) {
        List<Object[]> allRows = new ArrayList<Object[]>();
        int usedSheets = 0;
        int sheetTotal = workbook.getNumberOfSheets();
        for (int s = 0; s < sheetTotal; s++) {
            Sheet sheet = workbook.getSheetAt(s);
            if (sheet == null) {
                continue;
            }
            if (enforceSheetName && spec.hasSheetName() && sheetTotal > 1
                    && !spec.matchesSheet(sheet.getSheetName())) {
                continue;
            }
            int headerRowIdx = findHeaderRow(sheet, spec);
            if (headerRowIdx < 0) {
                continue;
            }
            int[] colIndex = mapColumns(sheet.getRow(headerRowIdx), spec);
            int lastCol = 0;
            for (int idx : colIndex) {
                if (idx > lastCol) {
                    lastCol = idx;
                }
            }
            int added = 0;
            int emptyStreak = 0;
            int lastRow = sheet.getLastRowNum();
            for (int r = headerRowIdx + 1; r <= lastRow; r++) {
                Row row = sheet.getRow(r);
                if (row == null || CellValues.isRowEmpty(row, lastCol)) {
                    emptyStreak++;
                    if (emptyStreak >= EMPTY_ROW_STOP) {
                        log.info("{} sheet={} lastRowNum={} stop at empty streak row {}",
                                spec.getTableName(), sheet.getSheetName(), lastRow, r);
                        break;
                    }
                    continue;
                }
                emptyStreak = 0;
                Object[] values = new Object[spec.getColumns().size()];
                boolean any = false;
                for (int c = 0; c < spec.getColumns().size(); c++) {
                    if (colIndex[c] < 0) {
                        continue;
                    }
                    Object v = CellValues.read(row.getCell(colIndex[c]), spec.getColumns().get(c).getType());
                    values[c] = v;
                    if (v != null) {
                        any = true;
                    }
                }
                if (any) {
                    allRows.add(values);
                    added++;
                }
            }
            log.info("{} sheet={} parsed {} rows (excel lastRowNum={})",
                    spec.getTableName(), sheet.getSheetName(), added, lastRow);
            if (added > 0) {
                usedSheets++;
                if (!spec.isReadAllSheets()) {
                    break;
                }
            }
        }
        ParseOutcome outcome = new ParseOutcome();
        outcome.rows = allRows;
        outcome.sheetCount = usedSheets;
        return outcome;
    }

    private int findHeaderRow(Sheet sheet, TableSpec spec) {
        int last = Math.min(sheet.getLastRowNum(), 15);
        for (int i = 0; i <= last; i++) {
            Row row = sheet.getRow(i);
            if (row == null) {
                continue;
            }
            if (countHeaderHits(row, spec) >= headerHitThreshold(spec)) {
                return i;
            }
        }
        return -1;
    }

    private static int headerHitThreshold(TableSpec spec) {
        return PvaTableRegistry.headerHitThreshold(spec);
    }

    private int countHeaderHits(Row row, TableSpec spec) {
        int hits = 0;
        short last = row.getLastCellNum();
        for (int i = 0; i < last; i++) {
            String header = CellValues.headerText(row.getCell(i));
            if (header.isEmpty()) {
                continue;
            }
            for (ColumnDef col : spec.getColumns()) {
                if (matchesHeader(spec, col, header)) {
                    hits++;
                    break;
                }
            }
        }
        return hits;
    }

    /**
     * 按表头中文名映射到 Excel 列。同名列按出现顺序分别对应（如两个「系统状态」「产线」）。
     */
    private int[] mapColumns(Row headerRow, TableSpec spec) {
        int[] result = new int[spec.getColumns().size()];
        for (int i = 0; i < result.length; i++) {
            result[i] = -1;
        }
        boolean[] used = new boolean[spec.getColumns().size()];
        short last = headerRow.getLastCellNum();
        for (int excelCol = 0; excelCol < last; excelCol++) {
            String header = CellValues.headerText(headerRow.getCell(excelCol));
            if (header.isEmpty()) {
                continue;
            }
            for (int c = 0; c < spec.getColumns().size(); c++) {
                if (used[c]) {
                    continue;
                }
                if (matchesHeader(spec, spec.getColumns().get(c), header)) {
                    result[c] = excelCol;
                    used[c] = true;
                    break;
                }
            }
        }
        PvaTableRegistry.fillPositionalMatchType(spec, result);
        List<String> missing = new ArrayList<String>();
        for (int c = 0; c < spec.getColumns().size(); c++) {
            if (result[c] < 0) {
                missing.add(spec.getColumns().get(c).getExcelHeader() + "(" + spec.getColumns().get(c).getDbColumn() + ")");
            }
        }
        if (missing.size() > spec.getColumns().size() / 3) {
            throw new IllegalArgumentException(
                    spec.getLabel() + " 表头匹配不足，缺少例如：" + join(missing, 8));
        }
        return result;
    }

    private static boolean matchesHeader(TableSpec spec, ColumnDef column, String header) {
        return PvaTableRegistry.matchesHeader(spec, column, header);
    }

    private void normalizeMaterialProjectRows(List<Object[]> rows) {
        Map<String, String> toProjectNo = loadProjectNoAliases();
        for (Object[] row : rows) {
            if (row == null || row.length == 0) {
                continue;
            }
            if (row[0] != null) {
                String raw = String.valueOf(row[0]).trim();
                String mapped = toProjectNo.get(raw);
                if (mapped != null) {
                    row[0] = mapped;
                }
            }
            if (row.length >= 3 && row[2] != null) {
                row[2] = normalizeMatchType(String.valueOf(row[2]));
            }
        }
    }

    private void normalizeOpoProjectRows(TableSpec spec, List<Object[]> rows) {
        int nameIdx = colIndex(spec, "ProjectName");
        int noIdx = colIndex(spec, "ProjectNo");
        Map<String, String> toProjectNo = loadProjectNoAliases();
        Map<String, String> toProjectName = loadProjectNameAliases();
        for (Object[] row : rows) {
            if (row == null) {
                continue;
            }
            String name = cellText(row, nameIdx);
            String no = cellText(row, noIdx);
            if ((no.isEmpty() || "NA".equalsIgnoreCase(no)) && !name.isEmpty()) {
                String mapped = toProjectNo.get(name);
                if (mapped != null && noIdx >= 0 && noIdx < row.length) {
                    row[noIdx] = mapped;
                    no = mapped;
                }
            } else if (!no.isEmpty() && toProjectNo.containsKey(no) && noIdx >= 0 && noIdx < row.length) {
                row[noIdx] = toProjectNo.get(no);
                no = toProjectNo.get(no);
            }
            if ((name.isEmpty() || "NA".equalsIgnoreCase(name)) && !no.isEmpty()) {
                String mappedName = toProjectName.get(no);
                if (mappedName != null && nameIdx >= 0 && nameIdx < row.length) {
                    row[nameIdx] = mappedName;
                }
            }
        }
    }

    private Map<String, String> loadProjectNameAliases() {
        Map<String, String> toName = new HashMap<String, String>();
        try {
            List<Map<String, Object>> list = jdbcTemplate.queryForList(
                    "SELECT ProjectCode, ProjectName, ProjectNo, ProjectAlias FROM dbo.PVA_ProjectList");
            for (Map<String, Object> row : list) {
                String name = stringOrEmpty(row.get("ProjectName"));
                if (name.isEmpty()) {
                    continue;
                }
                putAlias(toName, stringOrEmpty(row.get("ProjectNo")), name);
                putAlias(toName, stringOrEmpty(row.get("ProjectCode")), name);
                putAlias(toName, stringOrEmpty(row.get("ProjectAlias")), name);
                putAlias(toName, name, name);
            }
        } catch (Exception e) {
            log.warn("load project name aliases skipped: {}", e.getMessage());
        }
        return toName;
    }

    private void normalizeWipProjectCodes(TableSpec spec, List<Object[]> rows) {
        int idx = -1;
        for (int i = 0; i < spec.getColumns().size(); i++) {
            if ("ProjectCode".equals(spec.getColumns().get(i).getDbColumn())) {
                idx = i;
                break;
            }
        }
        if (idx < 0) {
            return;
        }
        Map<String, String> toProjectNo = loadProjectNoAliases();
        if (toProjectNo.isEmpty()) {
            return;
        }
        for (Object[] row : rows) {
            if (row == null || idx >= row.length || row[idx] == null) {
                continue;
            }
            String raw = String.valueOf(row[idx]).trim();
            if (raw.isEmpty() || "NA".equalsIgnoreCase(raw)) {
                continue;
            }
            String mapped = toProjectNo.get(raw);
            if (mapped != null) {
                row[idx] = mapped;
            }
        }
    }

    /** 物料号为空（合计行等）直接跳过，不导入。 */
    private List<Object[]> dropRowsWithoutMaterialNo(TableSpec spec, List<Object[]> rows) {
        int mat = colIndex(spec, "MaterialNo");
        if (mat < 0 || rows == null || rows.isEmpty()) {
            return rows;
        }
        List<Object[]> kept = new ArrayList<Object[]>();
        int skipped = 0;
        for (Object[] row : rows) {
            if (row == null || cellText(row, mat).isEmpty()) {
                skipped++;
                continue;
            }
            kept.add(row);
        }
        if (skipped > 0) {
            log.info("{} 跳过无物料号行: {} 条，保留 {} 条",
                    spec.getLabel(), Integer.valueOf(skipped), Integer.valueOf(kept.size()));
        }
        return kept;
    }

    private List<Object[]> dedupeOpoRows(TableSpec spec, List<Object[]> rows) {
        int po = colIndex(spec, "PurchaseOrder");
        int item = colIndex(spec, "ItemNo");
        int mat = colIndex(spec, "MaterialNo");
        int year = colIndex(spec, "Year");
        int month = colIndex(spec, "Month");
        if (po < 0 || item < 0) {
            return rows;
        }
        Map<String, Object[]> kept = new LinkedHashMap<String, Object[]>();
        for (Object[] row : rows) {
            if (row == null) {
                continue;
            }
            String key = cellText(row, po) + "\u0001" + cellText(row, item) + "\u0001" + cellText(row, mat);
            Object[] old = kept.get(key);
            if (old == null || opoImportNewer(row, old, year, month)) {
                kept.put(key, row);
            }
        }
        if (kept.size() == rows.size()) {
            return rows;
        }
        log.info("OPO dedupe {} -> {} rows", Integer.valueOf(rows.size()), Integer.valueOf(kept.size()));
        return new ArrayList<Object[]>(kept.values());
    }

    private static boolean opoImportNewer(Object[] row, Object[] old, int yearIdx, int monthIdx) {
        return opoImportYearMonth(row, yearIdx, monthIdx) >= opoImportYearMonth(old, yearIdx, monthIdx);
    }

    private static int opoImportYearMonth(Object[] row, int yearIdx, int monthIdx) {
        int y = 0;
        int m = 0;
        try {
            if (yearIdx >= 0 && yearIdx < row.length && row[yearIdx] != null) {
                y = new BigDecimal(String.valueOf(row[yearIdx]).replace(".0", "").trim()).intValue();
            }
            if (monthIdx >= 0 && monthIdx < row.length && row[monthIdx] != null) {
                String month = String.valueOf(row[monthIdx]).replace(".0", "").trim();
                if (!month.isEmpty()) {
                    m = Integer.parseInt(month);
                }
            }
        } catch (Exception ignored) {
            return y * 100 + m;
        }
        return y * 100 + m;
    }

    private static int colIndex(TableSpec spec, String dbColumn) {
        for (int i = 0; i < spec.getColumns().size(); i++) {
            if (dbColumn.equals(spec.getColumns().get(i).getDbColumn())) {
                return i;
            }
        }
        return -1;
    }

    private static String cellText(Object[] row, int idx) {
        if (idx < 0 || idx >= row.length || row[idx] == null) {
            return "";
        }
        return String.valueOf(row[idx]).trim();
    }

    private Map<String, String> loadProjectNoAliases() {
        Map<String, String> toProjectNo = new HashMap<String, String>();
        try {
            List<Map<String, Object>> list = jdbcTemplate.queryForList(
                    "SELECT ProjectCode, ProjectName, ProjectNo, ProjectAlias FROM dbo.PVA_ProjectList");
            for (Map<String, Object> row : list) {
                String no = stringOrEmpty(row.get("ProjectNo"));
                if (no.isEmpty()) {
                    continue;
                }
                putAlias(toProjectNo, stringOrEmpty(row.get("ProjectCode")), no);
                putAlias(toProjectNo, stringOrEmpty(row.get("ProjectName")), no);
                putAlias(toProjectNo, stringOrEmpty(row.get("ProjectAlias")), no);
                putAlias(toProjectNo, no, no);
            }
        } catch (Exception e) {
            log.warn("load project list aliases skipped: {}", e.getMessage());
        }
        return toProjectNo;
    }

    private static void putAlias(Map<String, String> map, String alias, String projectNo) {
        if (alias == null || alias.isEmpty()) {
            return;
        }
        map.putIfAbsent(alias, projectNo);
    }

    private static String stringOrEmpty(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private static String normalizeMatchType(String raw) {
        if (raw == null) {
            return null;
        }
        String text = raw.trim().replace('／', '/').replace('，', ',');
        if (text.isEmpty()) {
            return null;
        }
        String upper = text.toUpperCase();
        boolean stock = text.contains("库存") || upper.contains("STOCK") || upper.contains("INV");
        boolean opo = upper.contains("OPO");
        if (stock && opo) {
            return "库存,OPO";
        }
        if (opo) {
            return "OPO";
        }
        if (stock) {
            return "库存";
        }
        return text;
    }

    private int insertRows(TableSpec spec, List<Object[]> rows, String version) {
        Timestamp uploadTime = new Timestamp(System.currentTimeMillis());
        boolean useVersionNo = spec.isUseVersionNo();
        int extra = useVersionNo ? 2 : 1;
        List<Object[]> payload = new ArrayList<Object[]>(rows.size());
        for (Object[] src : rows) {
            Object[] params = new Object[src.length + extra];
            System.arraycopy(src, 0, params, 0, src.length);
            params[src.length] = uploadTime;
            if (useVersionNo) {
                params[src.length + 1] = version;
            }
            payload.add(params);
        }

        List<String> names = new ArrayList<String>();
        for (ColumnDef col : spec.getColumns()) {
            names.add(col.getDbColumn());
        }
        names.add("UploadTime");
        if (useVersionNo) {
            names.add("VersionNo");
        }
        int n = names.size();
        int[] types = new int[n];
        int[] precision = new int[n];
        int[] scale = new int[n];
        PvaBulkData.fillMeta(spec.getColumns(), types, precision, scale, useVersionNo);
        final PvaBulkData bulkData = new PvaBulkData(names, types, precision, scale, payload);
        final String tableName = spec.getTableName();

        Integer written = jdbcTemplate.execute((ConnectionCallback<Integer>) conn -> {
            Connection nativeConn = conn;
            if (conn.isWrapperFor(SQLServerConnection.class)) {
                nativeConn = conn.unwrap(SQLServerConnection.class);
            }
            SQLServerBulkCopyOptions options = new SQLServerBulkCopyOptions();
            options.setBulkCopyTimeout(600);
            options.setBatchSize(4000);
            options.setKeepNulls(true);
            options.setTableLock(true);
            options.setUseInternalTransaction(false);
            try (SQLServerBulkCopy bulk = new SQLServerBulkCopy(nativeConn)) {
                bulk.setBulkCopyOptions(options);
                bulk.setDestinationTableName("dbo." + tableName);
                for (int i = 0; i < names.size(); i++) {
                    bulk.addColumnMapping(i + 1, names.get(i));
                }
                bulk.writeToServer(bulkData);
            }
            return Integer.valueOf(payload.size());
        });
        return written == null ? 0 : written;
    }

    public byte[] exportTemplate(String tableKey) throws Exception {
        TableSpec spec = PvaTableRegistry.require(tableKey);
        return writeExport(spec, spec.getColumns(), null, false);
    }

    public byte[] exportTable(String tableKey, String versionNo) throws Exception {
        TableSpec spec = PvaTableRegistry.require(tableKey);
        if (!tableExists(spec.getTableName())) {
            throw new IllegalArgumentException("表不存在：" + spec.getTableName());
        }
        List<ColumnDef> cols = existingSpecColumns(spec);
        if (cols.isEmpty()) {
            throw new IllegalArgumentException("库表列与模板对不上：" + spec.getTableName());
        }
        if ("rdInventory".equals(tableKey)) {
            return exportInventoryForCheck(spec, cols, versionNo);
        }
        return writeExport(spec, cols, versionNo, true);
    }

    /** 库存导出核对：不回写库。库里已有项目/消耗规则原样带出；空的按匹配步骤和消耗规则填进 Excel，并标明来源。 */
    private byte[] exportInventoryForCheck(TableSpec spec, List<ColumnDef> cols, String versionNo)
            throws Exception {
        String version = versionNo == null ? "" : versionNo.trim();
        String sql = "SELECT * FROM dbo.PVA_RdInventory";
        List<Map<String, Object>> rows;
        if (spec.isUseVersionNo() && !version.isEmpty()) {
            rows = jdbcTemplate.queryForList(sql + " WHERE VersionNo = ?", version);
        } else {
            rows = jdbcTemplate.queryForList(sql);
        }
        fillInventoryProjectsInMemory(rows, version.isEmpty() ? null : version);
        inventoryRuleService.applyForExport(rows, version.isEmpty() ? null : version);
        List<ColumnDef> exportCols = new ArrayList<ColumnDef>(cols);
        exportCols.add(new ColumnDef("项目来源", "项目来源", ColumnType.STRING));
        exportCols.add(new ColumnDef("消耗规则来源", "消耗规则来源", ColumnType.STRING));
        return writeExportRows(spec, exportCols, rows);
    }

    /** 库存项目匹配，只改内存行，不回写库。看板/查询页打开即算，无需重跑。 */
    public void fillInventoryProjectsInMemory(List<Map<String, Object>> rows, String version) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        InventoryProjectBundle bundle = inventoryProjectBundle(version);
        Map<String, String[]> prevByAuxKey = buildInventoryPrevByAuxKey(version, bundle.projectList, rows);
        applyInventoryProjectMatch(rows, prevByAuxKey, bundle.prByMat, bundle.projectList, null, null);
        Map<String, String[]> mtrByMat = loadMtrProjectsForRows(unmatchedMaterialRows(rows));
        applyInventoryProjectMatch(rows, prevByAuxKey, bundle.prByMat, bundle.projectList, mtrByMat, null);
    }

    public void clearProjectMatchCache() {
        inventoryProjectBundles.clear();
        opoProjectBundles.clear();
    }

    private static final class InventoryProjectBundle {
        Map<String, String[]> prevByAuxKey;
        Map<String, String[]> prByMat;
        Map<String, String[]> projectList;
        String[] rdCommon;
    }

    private final java.util.concurrent.ConcurrentHashMap<String, InventoryProjectBundle> inventoryProjectBundles =
            new java.util.concurrent.ConcurrentHashMap<String, InventoryProjectBundle>();
    private final java.util.concurrent.ConcurrentHashMap<String, InventoryProjectBundle> opoProjectBundles =
            new java.util.concurrent.ConcurrentHashMap<String, InventoryProjectBundle>();

    private InventoryProjectBundle inventoryProjectBundle(String version) {
        String key = version == null ? "" : version.trim();
        InventoryProjectBundle cached = inventoryProjectBundles.get(key);
        if (cached != null) {
            return cached;
        }
        InventoryProjectBundle bundle = new InventoryProjectBundle();
        bundle.projectList = loadProjectListLookup();
        bundle.rdCommon = resolveRdCommonProject(bundle.projectList);
        bundle.prByMat = loadPrProjectsByMaterialKey(version);
        inventoryProjectBundles.put(key, bundle);
        return bundle;
    }

    private InventoryProjectBundle opoProjectBundle(String version) {
        String key = version == null ? "" : version.trim();
        InventoryProjectBundle cached = opoProjectBundles.get(key);
        if (cached != null) {
            return cached;
        }
        InventoryProjectBundle bundle = new InventoryProjectBundle();
        bundle.projectList = loadProjectListLookup();
        bundle.rdCommon = resolveRdCommonProject(bundle.projectList);
        bundle.prByMat = loadPrProjectsByMaterialKey(version);
        bundle.prevByAuxKey = buildOpoPrevByAuxB(version, bundle.projectList);
        opoProjectBundles.put(key, bundle);
        return bundle;
    }

    private Map<String, String[]> buildInventoryPrevByAuxKey(String version,
                                                             Map<String, String[]> projectList,
                                                             List<Map<String, Object>> scopeRows) {
        String prev = version == null ? null : previousMonthVersion(version);
        if (prev == null || !tableExists("PVA_RdInventory")) {
            return new HashMap<String, String[]>();
        }
        List<Map<String, Object>> prevRows = queryInventoryPrevRows(prev, scopeRows);
        Map<String, String[]> prevPr = loadPrProjectsByMaterialKey(prev);
        // 上期索引只按「上期+PR」原逻辑算，不把 MTR/研发公用灌进上期，避免本月全变成「上月A列」
        applyInventoryProjectMatch(prevRows, new HashMap<String, String[]>(), prevPr,
                projectList, null, null);
        Map<String, String[]> index = new HashMap<String, String[]>();
        for (Map<String, Object> row : prevRows) {
            String name = exportText(firstMap(row, "ProjectName", "项目"));
            String no = exportText(firstMap(row, "ProjectNo", "项目号"));
            if (isEmptyProject(name, no)) {
                continue;
            }
            String auxKey = exportText(firstMap(row, "AuxKey", "辅助列"));
            if (auxKey.isEmpty()) {
                auxKey = exportText(firstMap(row, "Plant", "工厂"))
                        + exportText(firstMap(row, "MaterialNo", "物料号"));
            }
            if (!auxKey.isEmpty()) {
                index.put(auxKey, new String[]{name, no});
            }
        }
        return index;
    }

    private List<Map<String, Object>> queryInventoryPrevRows(String prevVersion,
                                                             List<Map<String, Object>> scopeRows) {
        Set<String> materials = new LinkedHashSet<String>();
        if (scopeRows != null) {
            for (Map<String, Object> row : scopeRows) {
                String mat = exportText(firstMap(row, "MaterialNo", "物料号"));
                if (!mat.isEmpty()) {
                    materials.add(mat);
                }
            }
        }
        if (materials.isEmpty()) {
            return jdbcTemplate.queryForList(
                    "SELECT Plant, MaterialNo, AuxKey, ProjectName, ProjectNo, ProjectManual "
                            + "FROM dbo.PVA_RdInventory WITH (NOLOCK) WHERE VersionNo = ?", prevVersion);
        }
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        List<String> mats = new ArrayList<String>(materials);
        int batch = 400;
        for (int i = 0; i < mats.size(); i += batch) {
            int end = Math.min(i + batch, mats.size());
            StringBuilder sql = new StringBuilder(
                    "SELECT Plant, MaterialNo, AuxKey, ProjectName, ProjectNo, ProjectManual "
                            + "FROM dbo.PVA_RdInventory WITH (NOLOCK) WHERE VersionNo = ? AND MaterialNo IN (");
            for (int j = i; j < end; j++) {
                if (j > i) {
                    sql.append(", ");
                }
                sql.append("?");
            }
            sql.append(")");
            List<Object> args = new ArrayList<Object>();
            args.add(prevVersion);
            for (int j = i; j < end; j++) {
                args.add(mats.get(j));
            }
            out.addAll(jdbcTemplate.queryForList(sql.toString(), args.toArray()));
        }
        return out;
    }

    private void applyInventoryProjectMatch(List<Map<String, Object>> rows,
                                            Map<String, String[]> prevByAuxKey,
                                            Map<String, String[]> prByMat,
                                            Map<String, String[]> projectList,
                                            Map<String, String[]> mtrByMat,
                                            String[] rdCommon) {
        for (Map<String, Object> row : rows) {
            String name = exportText(firstMap(row, "ProjectName", "项目"));
            String no = exportText(firstMap(row, "ProjectNo", "项目号"));
            if (isProjectManualRow(row) && !isEmptyProject(name, no)) {
                completeInventoryProject(row, name, no, projectList, "库内");
                continue;
            }
            // 仅跳过本轮已匹配行；库内 ProjectName 可能是导入 PR 残留，不能挡住 ①上月A列
            if (!exportText(row.get("项目来源")).isEmpty()) {
                continue;
            }
            if (!isEmptyProject(name, no)) {
                row.put("ProjectName", "");
                row.put("项目", "");
                row.put("ProjectNo", "");
                row.put("项目号", "");
                name = "";
                no = "";
            }
            String matRaw = exportText(firstMap(row, "MaterialNo", "物料号"));
            String auxKey = exportText(firstMap(row, "AuxKey", "辅助列"));
            if (auxKey.isEmpty()) {
                auxKey = exportText(firstMap(row, "Plant", "工厂")) + matRaw;
            }
            // ①② 上期 → 当月 PR；命中为空/NA 视为未匹配，继续往下
            String[] hit = null;
            String source = null;
            if (prevByAuxKey != null) {
                hit = usableProjectHit(prevByAuxKey.get(auxKey));
                if (hit != null) {
                    source = "上月A列";
                }
            }
            if (hit == null && !matRaw.isEmpty()) {
                hit = usableProjectHit(lookupPrProject(prByMat, matRaw));
                if (hit != null) {
                    source = "PR";
                }
            }
            // ③ 上期/PR 都没有有效项目 → 再查 MTR（有料号才查）
            if (hit == null && mtrByMat != null && !matRaw.isEmpty()) {
                hit = usableProjectHit(lookupMtrProject(mtrByMat, matRaw));
                if (hit != null) {
                    source = "MTR料号";
                }
            }
            // ④ 仍无：仅当显式传入 rdCommon 时落到研发公用（上期索引构建传 null，不兜底）
            if (hit == null) {
                if (rdCommon == null) {
                    continue;
                }
                hit = rdCommon;
                source = "研发公用";
            }
            completeInventoryProject(row, hit[0], hit[1], projectList, source);
        }
    }

    /** OPO 项目匹配，只改内存行，不回写库。看板/查询页打开即算，无需重跑。 */
    public void fillOpoProjectsInMemory(List<Map<String, Object>> rows, String version) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        InventoryProjectBundle bundle = opoProjectBundle(version);
        applyOpoProjectMatch(rows, bundle.prevByAuxKey, bundle.prByMat, bundle.projectList, null, null);
        Map<String, String[]> mtrByMat = loadMtrProjectsForRows(unmatchedMaterialRows(rows));
        applyOpoProjectMatch(rows, bundle.prevByAuxKey, bundle.prByMat, bundle.projectList, mtrByMat,
                bundle.rdCommon);
    }

    private Map<String, String[]> buildOpoPrevByAuxB(String version,
                                                     Map<String, String[]> projectList) {
        String prev = version == null ? null : previousMonthVersion(version);
        if (prev == null || !tableExists("PVA_Opo")) {
            return new HashMap<String, String[]>();
        }
        List<Map<String, Object>> prevRows = jdbcTemplate.queryForList(
                "SELECT CompanyCode, MaterialNo, AuxKeyB, AuxKeyC, ProjectName, ProjectNo, ProjectManual "
                        + "FROM dbo.PVA_Opo WITH (NOLOCK) WHERE VersionNo = ?", prev);
        Map<String, String[]> prevPr = loadPrProjectsByMaterialKey(prev);
        applyOpoProjectMatch(prevRows, new HashMap<String, String[]>(), prevPr,
                projectList, null, null);
        Map<String, String[]> index = new HashMap<String, String[]>();
        for (Map<String, Object> row : prevRows) {
            String name = exportText(firstMap(row, "ProjectName", "项目"));
            String no = exportText(firstMap(row, "ProjectNo", "项目号"));
            if (isEmptyProject(name, no)) {
                continue;
            }
            String auxB = exportText(firstMap(row, "AuxKeyB", "辅助列B"));
            if (auxB.isEmpty()) {
                auxB = exportText(firstMap(row, "CompanyCode", "公司代码"))
                        + exportText(firstMap(row, "MaterialNo", "物料号"));
            }
            if (!auxB.isEmpty()) {
                index.put(auxB, new String[]{name, no});
            }
        }
        return index;
    }

    private void applyOpoProjectMatch(List<Map<String, Object>> rows,
                                      Map<String, String[]> prevByAuxB,
                                      Map<String, String[]> prByMat,
                                      Map<String, String[]> projectList,
                                      Map<String, String[]> mtrByMat,
                                      String[] rdCommon) {
        for (Map<String, Object> row : rows) {
            String name = exportText(firstMap(row, "ProjectName", "项目"));
            String no = exportText(firstMap(row, "ProjectNo", "项目号"));
            if (isProjectManualRow(row) && !needsOpoProjectFill(name, no)) {
                normalizeOpoProjectFromStored(row, name, no, projectList);
                continue;
            }
            if (!exportText(row.get("项目来源")).isEmpty()) {
                continue;
            }
            if (!isEmptyProject(name, no)) {
                row.put("ProjectName", "");
                row.put("项目", "");
                row.put("ProjectNo", "");
                row.put("项目号", "");
                name = "";
                no = "";
            }
            String matRaw = exportText(firstMap(row, "MaterialNo", "物料号"));
            String auxB = exportText(firstMap(row, "AuxKeyB", "辅助列B"));
            if (auxB.isEmpty()) {
                auxB = exportText(firstMap(row, "CompanyCode", "公司代码")) + matRaw;
            }
            String auxC = exportText(firstMap(row, "AuxKeyC", "辅助列C"));
            if (auxC.isEmpty()) {
                auxC = matRaw;
            }
            // ①② 上期 → PR；命中为空/NA 视为未匹配，继续往下
            String[] hit = null;
            String source = null;
            if (prevByAuxB != null) {
                hit = usableProjectHit(prevByAuxB.get(auxB));
                if (hit != null) {
                    source = "上月B列";
                }
            }
            if (hit == null && !matRaw.isEmpty()) {
                hit = usableProjectHit(lookupPrProject(prByMat, auxC));
                if (hit != null) {
                    source = "PR-C列";
                }
            }
            if (hit == null && !matRaw.isEmpty()) {
                hit = usableProjectHit(lookupPrProject(prByMat, matRaw));
                if (hit != null) {
                    source = "PR";
                }
            }
            // ③ 上期/PR 都没有有效项目 → 再查 MTR
            if (hit == null && mtrByMat != null && !matRaw.isEmpty()) {
                hit = usableProjectHit(lookupMtrProject(mtrByMat, matRaw));
                if (hit != null) {
                    source = "MTR料号";
                }
            }
            // ④ 仍无：仅当显式传入 rdCommon 时落到研发公用
            if (hit == null) {
                if (rdCommon == null) {
                    continue;
                }
                hit = rdCommon;
                source = "研发公用";
            }
            completeOpoProject(row, hit[0], hit[1], projectList, source);
        }
    }

    private static List<Map<String, Object>> unmatchedMaterialRows(List<Map<String, Object>> rows) {
        List<Map<String, Object>> need = new ArrayList<Map<String, Object>>();
        if (rows == null) {
            return need;
        }
        for (Map<String, Object> row : rows) {
            if (!exportText(row.get("项目来源")).isEmpty()) {
                continue;
            }
            String mat = exportText(firstMap(row, "MaterialNo", "物料号"));
            if (!mat.isEmpty()) {
                need.add(row);
            }
        }
        return need;
    }

    private static final String[] RD_COMMON_DEFAULT = new String[]{"研发公用项目", "500000"};

    private Map<String, String[]> loadMtrProjectsForRows(List<Map<String, Object>> rows) {
        if (rows == null || rows.isEmpty() || mtrProjectRepository == null) {
            return new HashMap<String, String[]>();
        }
        List<String> partNos = new ArrayList<String>();
        for (Map<String, Object> row : rows) {
            String matRaw = exportText(firstMap(row, "MaterialNo", "物料号"));
            if (!matRaw.isEmpty()) {
                partNos.add(matRaw);
            }
        }
        try {
            Map<String, String[]> found = mtrProjectRepository.findProjectPairsByPartNos(partNos);
            log.info("MTR 料号项目匹配: 查询料号={} 命中键={}", partNos.size(), found.size());
            return found;
        } catch (Exception e) {
            log.warn("MTR 料号项目查询失败，跳过该级匹配: {}", e.getMessage());
            return new HashMap<String, String[]>();
        }
    }

    private static String[] lookupMtrProject(Map<String, String[]> mtrByMat, String matRaw) {
        if (mtrByMat == null || mtrByMat.isEmpty()) {
            return null;
        }
        String raw = exportText(matRaw);
        if (!raw.isEmpty() && mtrByMat.containsKey(raw)) {
            return mtrByMat.get(raw);
        }
        String full = CellValues.partMatchKeyKeepRevision(matRaw);
        if (!full.isEmpty() && mtrByMat.containsKey(full)) {
            return mtrByMat.get(full);
        }
        String stripped = CellValues.partMatchKey(matRaw);
        if (!stripped.isEmpty() && mtrByMat.containsKey(stripped)) {
            return mtrByMat.get(stripped);
        }
        return null;
    }

    /** 空/NA 命中不算有效项目，继续走后续匹配。 */
    private static String[] usableProjectHit(String[] hit) {
        if (hit == null || hit.length < 2) {
            return null;
        }
        String name = exportText(hit[0]);
        String no = exportText(hit[1]);
        if (isEmptyProject(name, no)) {
            return null;
        }
        return hit;
    }

    /** 项目清单「研发公用项目 / 500000」；找不到则固定兜底，避免落到 NA。 */
    private static String[] resolveRdCommonProject(Map<String, String[]> projectList) {
        if (projectList != null) {
            String[] byNo = lookupProjectList(projectList, "500000", "研发公用项目");
            if (byNo != null) {
                return byNo;
            }
            String[] byName = lookupProjectList(projectList, "", "研发公用项目");
            if (byName != null) {
                String name = firstNonEmpty(exportText(byName[0]), "研发公用项目");
                String no = firstNonEmpty(exportText(byName[1]), "500000");
                return new String[]{name, no};
            }
            for (Map.Entry<String, String[]> e : projectList.entrySet()) {
                String key = exportText(e.getKey());
                String[] val = e.getValue();
                if (key.contains("研发公用")
                        || (val != null && exportText(val[0]).contains("研发公用"))) {
                    String name = firstNonEmpty(exportText(val[0]), "研发公用项目");
                    String no = firstNonEmpty(exportText(val[1]), "500000");
                    return new String[]{name, no};
                }
            }
        }
        return RD_COMMON_DEFAULT;
    }

    private Map<String, String[]> loadPrProjectByPrLine() {
        Map<String, String[]> result = new HashMap<String, String[]>();
        if (!tableExists("PVA_Pr")) {
            return result;
        }
        jdbcTemplate.query(
                "SELECT LTRIM(RTRIM(PrNo)) AS PrNo, LTRIM(RTRIM(MaterialNo)) AS MaterialNo, "
                        + "LTRIM(RTRIM(ProjectName)) AS ProjectName, OrderTime "
                        + "FROM dbo.PVA_Pr WITH (NOLOCK) "
                        + "WHERE NULLIF(LTRIM(RTRIM(PrNo)), N'') IS NOT NULL "
                        + "AND NULLIF(LTRIM(RTRIM(MaterialNo)), N'') IS NOT NULL "
                        + "AND NULLIF(LTRIM(RTRIM(ProjectName)), N'') IS NOT NULL "
                        + "AND UPPER(LTRIM(RTRIM(ProjectName))) <> N'NA' "
                        + "ORDER BY OrderTime",
                rs -> {
                    String key = exportText(rs.getString("PrNo")) + "|"
                            + exportText(rs.getString("MaterialNo"));
                    String[] parsed = parsePrProject(rs.getString("ProjectName"));
                    if (!exportText(parsed[0]).isEmpty() || !exportText(parsed[1]).isEmpty()) {
                        result.put(key, parsed);
                    }
                });
        return result;
    }

    private static boolean needsOpoProjectFill(String name, String no) {
        if (isEmptyProject(name, no)) {
            return true;
        }
        return exportText(no).isEmpty();
    }

    private static void normalizeOpoProjectFromStored(Map<String, Object> row, String name, String no,
                                                      Map<String, String[]> projectList) {
        if (!exportText(no).isEmpty()) {
            completeOpoProject(row, name, no, projectList, exportText(row.get("项目来源")).isEmpty()
                    ? "库内" : exportText(row.get("项目来源")));
            return;
        }
        String[] parsed = parsePrProject(name);
        if (!exportText(parsed[1]).isEmpty() || !exportText(parsed[0]).isEmpty()) {
            completeOpoProject(row, parsed[0], parsed[1], projectList, "库内");
        }
    }

    private static void completeOpoProject(Map<String, Object> row, String name, String no,
                                           Map<String, String[]> projectList, String source) {
        String[] tokens = PvaProjectText.normalizeProjectNameNo(exportText(name), exportText(no));
        String outName = tokens[0];
        String outNo = tokens[1];
        String[] official = lookupProjectList(projectList, outNo, outName);
        if (official != null) {
            if (outName.isEmpty()) {
                outName = official[0];
            }
            if (outNo.isEmpty()) {
                outNo = official[1];
            }
        }
        if (!outName.isEmpty()) {
            row.put("ProjectName", outName);
            row.put("项目", outName);
        }
        if (!outNo.isEmpty()) {
            row.put("ProjectNo", outNo);
            row.put("项目号", outNo);
        }
        row.put("项目来源", source);
    }

    private static void markOpoUnmatched(Map<String, Object> row) {
        row.put("ProjectName", "");
        row.put("项目", "");
        row.put("ProjectNo", "");
        row.put("项目号", "");
        row.put("项目来源", "未匹配");
    }

    private Map<String, String[]> loadOpoProjectByMaterial() {
        Map<String, String[]> result = new HashMap<String, String[]>();
        if (!tableExists("PVA_OpoProject")) {
            return result;
        }
        jdbcTemplate.query(
                "SELECT MaterialNo, ProjectName, ProjectNo FROM dbo.PVA_OpoProject WITH (NOLOCK)",
                rs -> {
                    String key = CellValues.partMatchKey(rs.getString("MaterialNo"));
                    String name = exportText(rs.getString("ProjectName"));
                    String no = exportText(rs.getString("ProjectNo"));
                    if (!key.isEmpty() && !isEmptyProject(name, no) && !isCatchAllProject(name, no)
                            && !result.containsKey(key)) {
                        result.put(key, new String[]{name, no});
                    }
                });
        return result;
    }

    private Map<String, String[]> loadPrProjectsByMaterialKey(String versionNo) {
        Map<String, String[]> result = new HashMap<String, String[]>();
        if (!tableExists("PVA_Pr")) {
            return result;
        }
        StringBuilder sql = new StringBuilder(
                "SELECT LTRIM(RTRIM(MaterialNo)) AS MaterialNo, "
                        + "LTRIM(RTRIM(MainMtrCode)) AS MainMtrCode, "
                        + "LTRIM(RTRIM(ProjectName)) AS ProjectName "
                        + "FROM dbo.PVA_Pr WITH (NOLOCK) "
                        + "WHERE ("
                        + "  NULLIF(LTRIM(RTRIM(MaterialNo)), N'') IS NOT NULL "
                        + "  OR NULLIF(LTRIM(RTRIM(MainMtrCode)), N'') IS NOT NULL"
                        + ") "
                        + "AND NULLIF(LTRIM(RTRIM(ProjectName)), N'') IS NOT NULL "
                        + "AND UPPER(LTRIM(RTRIM(ProjectName))) <> N'NA'");
        List<Object> args = new ArrayList<Object>();
        if (versionNo != null && !versionNo.trim().isEmpty()) {
            sql.append(" AND LTRIM(RTRIM(CONVERT(varchar(20), VersionNo))) = ?");
            args.add(versionNo.trim());
        }
        sql.append(" ORDER BY OrderTime");
        jdbcTemplate.query(sql.toString(), args.toArray(), rs -> {
            String[] parsed = parsePrProject(rs.getString("ProjectName"));
            if (exportText(parsed[0]).isEmpty() && exportText(parsed[1]).isEmpty()) {
                return;
            }
            // MaterialNo：仍可按去 # 的键兜底
            putPrProjectKey(result, rs.getString("MaterialNo"), parsed);
            // MainMtrCode：用完整料号匹配，不去掉 #A/#B
            putPrProjectKeyKeepRevision(result, rs.getString("MainMtrCode"), parsed);
        });
        return result;
    }

    /** 库存料号对 PR MaterialNo：去掉 #A/#B 等后缀再比。 */
    private static void putPrProjectKey(Map<String, String[]> result, String rawKey, String[] parsed) {
        String key = CellValues.partMatchKey(rawKey);
        if (key.isEmpty()) {
            return;
        }
        result.put(key, parsed);
    }

    /** 库存料号对 PR MainMtrCode：完整匹配，保留 # 后缀。 */
    private static void putPrProjectKeyKeepRevision(Map<String, String[]> result, String rawKey, String[] parsed) {
        String key = CellValues.partMatchKeyKeepRevision(rawKey);
        if (key.isEmpty()) {
            return;
        }
        result.put(key, parsed);
    }

    /** 先按完整料号（含 #）对 MainMtrCode，再按去 # 对 MaterialNo。 */
    private static String[] lookupPrProject(Map<String, String[]> prByMat, String matRaw) {
        if (prByMat == null || prByMat.isEmpty()) {
            return null;
        }
        String full = CellValues.partMatchKeyKeepRevision(matRaw);
        if (!full.isEmpty() && prByMat.containsKey(full)) {
            return prByMat.get(full);
        }
        String stripped = CellValues.partMatchKey(matRaw);
        if (!stripped.isEmpty() && prByMat.containsKey(stripped)) {
            return prByMat.get(stripped);
        }
        return null;
    }

    private Map<String, String> loadMaterialProjectByMaterial(String matchType) {
        Map<String, String> preferred = new HashMap<String, String>();
        Map<String, String> fallback = new HashMap<String, String>();
        if (!tableExists("PVA_MaterialProject")) {
            return preferred;
        }
        final String want = matchType == null ? "" : matchType.trim();
        jdbcTemplate.query(
                "SELECT MaterialNo, ProjectNo, MatchType FROM dbo.PVA_MaterialProject WITH (NOLOCK) "
                        + "WHERE NULLIF(LTRIM(RTRIM(ProjectNo)), N'') IS NOT NULL "
                        + "AND UPPER(LTRIM(RTRIM(ProjectNo))) <> N'NA'",
                rs -> {
                    String key = CellValues.partMatchKey(rs.getString("MaterialNo"));
                    String no = exportText(rs.getString("ProjectNo"));
                    if (key.isEmpty() || no.isEmpty()) {
                        return;
                    }
                    String type = exportText(rs.getString("MatchType"));
                    boolean prefer = want.isEmpty() || type.isEmpty() || type.indexOf(want) >= 0;
                    if (prefer) {
                        if (!preferred.containsKey(key)) {
                            preferred.put(key, no);
                        }
                    } else if (!fallback.containsKey(key)) {
                        fallback.put(key, no);
                    }
                });
        for (Map.Entry<String, String> entry : fallback.entrySet()) {
            if (!preferred.containsKey(entry.getKey())) {
                preferred.put(entry.getKey(), entry.getValue());
            }
        }
        return preferred;
    }

    private Map<String, String[]> loadBomUniqueProject() {
        Map<String, String[]> unique = new HashMap<String, String[]>();
        Set<String> conflict = new HashSet<String>();
        if (!tableExists("PVA_BomCatalog")) {
            return unique;
        }
        jdbcTemplate.query(
                "SELECT MaterialNo, ProjectCode, Model FROM dbo.PVA_BomCatalog WITH (NOLOCK) "
                        + "WHERE NULLIF(LTRIM(RTRIM(MaterialNo)), N'') IS NOT NULL "
                        + "AND (NULLIF(LTRIM(RTRIM(ProjectCode)), N'') IS NOT NULL "
                        + "  OR NULLIF(LTRIM(RTRIM(Model)), N'') IS NOT NULL)",
                rs -> {
                    String key = CellValues.partMatchKey(rs.getString("MaterialNo"));
                    String no = exportText(rs.getString("ProjectCode"));
                    String name = exportText(rs.getString("Model"));
                    if (key.isEmpty() || (no.isEmpty() && name.isEmpty()) || isCatchAllProject(name, no)) {
                        return;
                    }
                    putUniqueProject(unique, conflict, key, new String[]{name, no});
                });
        return unique;
    }

    private Map<String, String[]> loadProjectListLookup() {
        Map<String, String[]> result = new HashMap<String, String[]>();
        if (!tableExists("PVA_ProjectList")) {
            return result;
        }
        jdbcTemplate.query(
                "SELECT ProjectNo, ProjectName, ProjectCode, ProjectAlias FROM dbo.PVA_ProjectList WITH (NOLOCK)",
                rs -> {
                    String no = exportText(rs.getString("ProjectNo"));
                    String name = exportText(rs.getString("ProjectName"));
                    if (no.isEmpty() && name.isEmpty()) {
                        return;
                    }
                    String[] val = new String[]{name, no};
                    putIfKey(result, no, val);
                    putIfKey(result, name, val);
                    putIfKey(result, exportText(rs.getString("ProjectCode")), val);
                    putIfKey(result, exportText(rs.getString("ProjectAlias")), val);
                });
        return result;
    }

    private static String[] lookupProjectList(Map<String, String[]> lookup, String no, String name) {
        if (!exportText(no).isEmpty() && lookup.containsKey(no)) {
            return lookup.get(no);
        }
        if (!exportText(name).isEmpty() && lookup.containsKey(name)) {
            return lookup.get(name);
        }
        return null;
    }

    private static void putPreferred(Map<String, String[]> map, String key, String[] val, boolean manual) {
        if (key == null || key.isEmpty()) {
            return;
        }
        if (!map.containsKey(key) || manual) {
            map.put(key, val);
        }
    }

    private static void putUniqueProject(Map<String, String[]> map, Set<String> conflict,
                                         String key, String[] val) {
        if (key == null || key.isEmpty() || conflict.contains(key)) {
            return;
        }
        String[] old = map.get(key);
        if (old == null) {
            map.put(key, val);
            return;
        }
        if (!sameInventoryProject(old, val)) {
            map.remove(key);
            conflict.add(key);
        }
    }

    private static boolean sameInventoryProject(String[] a, String[] b) {
        String aNo = exportText(a[1]);
        String bNo = exportText(b[1]);
        if (!aNo.isEmpty() && !bNo.isEmpty()) {
            return aNo.equalsIgnoreCase(bNo);
        }
        String aName = exportText(a[0]);
        String bName = exportText(b[0]);
        return !aName.isEmpty() && aName.equalsIgnoreCase(bName);
    }

    private static String[] inventoryIdentKeys(String plant, String field, String mat,
                                               String desc, String loc, String cat) {
        return new String[]{
                plant + "\u0001" + field + "\u0001" + mat + "\u0001" + desc + "\u0001" + loc + "\u0001" + cat,
                plant + "\u0001" + mat + "\u0001" + loc + "\u0001" + field,
                plant + "\u0001" + mat + "\u0001" + loc,
                plant + "\u0001" + mat,
                mat + "\u0001" + loc + "\u0001" + field + "\u0001" + cat,
                mat + "\u0001" + loc,
                mat
        };
    }

    private static String identPlant(Object value) {
        String text = identText(value);
        if (text.endsWith(".0") && text.indexOf('.') == text.length() - 2) {
            return text.substring(0, text.length() - 2);
        }
        return text;
    }

    private static String identText(Object value) {
        return exportText(value).replace('\u00A0', ' ').trim();
    }

    private static void completeInventoryProject(Map<String, Object> row, String name, String no,
                                                 Map<String, String[]> projectList, String source) {
        String[] tokens = PvaProjectText.normalizeProjectNameNo(exportText(name), exportText(no));
        String outName = tokens[0];
        String outNo = tokens[1];
        String[] official = lookupProjectList(projectList, outNo, outName);
        if (official == null && !outNo.isEmpty()) {
            official = lookupProjectList(projectList, outNo, outNo);
        }
        if (official != null) {
            outName = firstNonEmpty(official[0], outName);
            outNo = firstNonEmpty(official[1], outNo);
        }
        if (!outName.isEmpty()) {
            row.put("ProjectName", outName);
            row.put("项目", outName);
        }
        if (!outNo.isEmpty()) {
            row.put("ProjectNo", outNo);
            row.put("项目号", outNo);
        }
        row.put("项目来源", source);
    }

    private static void markInventoryUnmatched(Map<String, Object> row) {
        row.put("ProjectName", "");
        row.put("项目", "");
        row.put("ProjectNo", "");
        row.put("项目号", "");
        row.put("项目来源", "未匹配");
    }

    private static void putIfKey(Map<String, String[]> map, String key, String[] val) {
        if (key != null && !key.isEmpty() && !"NA".equalsIgnoreCase(key)) {
            map.put(key, val);
        }
    }

    private static Object firstMap(Map<String, Object> row, String... keys) {
        for (String key : keys) {
            if (row.containsKey(key) && row.get(key) != null) {
                return row.get(key);
            }
        }
        return null;
    }

    private static String exportText(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private static String firstNonEmpty(String a, String b) {
        if (a != null && !a.isEmpty()) {
            return a;
        }
        return b == null ? "" : b;
    }

    private static boolean isProjectManualRow(Map<String, Object> row) {
        return isTruthy(row == null ? null : row.get("ProjectManual"));
    }

    private static boolean isEmptyProject(String name, String no) {
        return (name.isEmpty() || "NA".equalsIgnoreCase(name))
                && (no.isEmpty() || "NA".equalsIgnoreCase(no));
    }

    /** 公用/测试池项目不能当「对不上就灌进去」的默认归属，金额仍归未匹配。 */
    private static boolean isCatchAllProject(String name, String no) {
        String n = exportText(name);
        String p = exportText(no);
        if ("530003".equals(p) || n.contains("桌面型测试")) {
            return true;
        }
        return p.contains("桌面型测试") || n.contains("测试池");
    }

    /** PR 项目列是「[项目号]项目名」，拆开才能对上八月那种项目号。 */
    private static String[] parsePrProject(String raw) {
        return PvaProjectText.parseBracketProject(exportText(raw));
    }

    private static boolean isTruthy(Object value) {
        if (value instanceof Boolean) {
            return ((Boolean) value).booleanValue();
        }
        if (value instanceof Number) {
            return ((Number) value).intValue() != 0;
        }
        String text = exportText(value);
        return "1".equals(text) || "true".equalsIgnoreCase(text);
    }

    private List<ColumnDef> existingSpecColumns(TableSpec spec) {
        Set<String> names = new HashSet<String>(jdbcTemplate.queryForList(
                "SELECT name FROM sys.columns WHERE object_id = OBJECT_ID(N'dbo." + spec.getTableName() + "')",
                String.class));
        List<ColumnDef> cols = new ArrayList<ColumnDef>();
        for (ColumnDef col : spec.getColumns()) {
            if (names.contains(col.getDbColumn())) {
                cols.add(col);
            }
        }
        return cols;
    }

    private byte[] writeExport(TableSpec spec, List<ColumnDef> cols, String versionNo, boolean withData)
            throws Exception {
        String sheetName = spec.hasSheetName() ? spec.getSheetName() : spec.getLabel();
        if (sheetName.length() > 31) {
            sheetName = sheetName.substring(0, 31);
        }
        SXSSFWorkbook workbook = new SXSSFWorkbook(200);
        try {
            Sheet sheet = workbook.createSheet(sheetName);
            Row header = sheet.createRow(0);
            for (int i = 0; i < cols.size(); i++) {
                header.createCell(i).setCellValue(cols.get(i).getExcelHeader());
                int width = Math.min(40, Math.max(12, cols.get(i).getExcelHeader().length() + 4));
                sheet.setColumnWidth(i, width * 256);
            }
            sheet.createFreezePane(0, 1);
            if (cols.size() > 0) {
                sheet.setAutoFilter(new org.apache.poi.ss.util.CellRangeAddress(0, 0, 0, cols.size() - 1));
            }
            if (withData) {
                StringBuilder sql = new StringBuilder("SELECT ");
                for (int i = 0; i < cols.size(); i++) {
                    if (i > 0) {
                        sql.append(", ");
                    }
                    sql.append("[").append(cols.get(i).getDbColumn()).append("]");
                }
                sql.append(" FROM dbo.").append(spec.getTableName());
                final boolean filterVersion = isVersionPartitioned(spec)
                        && versionNo != null && !versionNo.trim().isEmpty();
                if (filterVersion) {
                    sql.append(" WHERE VersionNo = ?");
                }
                final int[] rowNum = {1};
                jdbcTemplate.query(sql.toString(), ps -> {
                    ps.setFetchSize(500);
                    if (filterVersion) {
                        ps.setString(1, versionNo.trim());
                    }
                }, rs -> {
                    Row row = sheet.createRow(rowNum[0]++);
                    for (int i = 0; i < cols.size(); i++) {
                        setExportCell(row.createCell(i), rs.getObject(i + 1));
                    }
                });
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            workbook.write(out);
            return out.toByteArray();
        } finally {
            workbook.dispose();
            workbook.close();
        }
    }

    private byte[] writeExportRows(TableSpec spec, List<ColumnDef> cols, List<Map<String, Object>> rows)
            throws Exception {
        String sheetName = spec.hasSheetName() ? spec.getSheetName() : spec.getLabel();
        if (sheetName.length() > 31) {
            sheetName = sheetName.substring(0, 31);
        }
        SXSSFWorkbook workbook = new SXSSFWorkbook(200);
        try {
            Sheet sheet = workbook.createSheet(sheetName);
            Row header = sheet.createRow(0);
            for (int i = 0; i < cols.size(); i++) {
                header.createCell(i).setCellValue(cols.get(i).getExcelHeader());
                int width = Math.min(40, Math.max(12, cols.get(i).getExcelHeader().length() + 4));
                sheet.setColumnWidth(i, width * 256);
            }
            sheet.createFreezePane(0, 1);
            if (cols.size() > 0) {
                sheet.setAutoFilter(new org.apache.poi.ss.util.CellRangeAddress(0, 0, 0, cols.size() - 1));
            }
            int rowNum = 1;
            for (Map<String, Object> src : rows) {
                Row row = sheet.createRow(rowNum++);
                for (int i = 0; i < cols.size(); i++) {
                    ColumnDef col = cols.get(i);
                    Object value = src.get(col.getDbColumn());
                    if (value == null) {
                        value = src.get(col.getExcelHeader());
                    }
                    setExportCell(row.createCell(i), value);
                }
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            workbook.write(out);
            return out.toByteArray();
        } finally {
            workbook.dispose();
            workbook.close();
        }
    }

    private static void setExportCell(Cell cell, Object value) {
        if (value == null) {
            return;
        }
        if (value instanceof Number) {
            cell.setCellValue(((Number) value).doubleValue());
            return;
        }
        if (value instanceof Timestamp) {
            cell.setCellValue(value.toString());
            return;
        }
        if (value instanceof Date) {
            cell.setCellValue(value.toString());
            return;
        }
        if (value instanceof java.util.Date) {
            cell.setCellValue(new java.sql.Timestamp(((java.util.Date) value).getTime()).toString());
            return;
        }
        if (value instanceof BigDecimal) {
            cell.setCellValue(((BigDecimal) value).doubleValue());
            return;
        }
        String text = String.valueOf(value).trim();
        if (!text.isEmpty()) {
            cell.setCellValue(text);
        }
    }

    private static String join(List<String> items, int limit) {
        StringBuilder sb = new StringBuilder();
        int n = Math.min(items.size(), limit);
        for (int i = 0; i < n; i++) {
            if (i > 0) {
                sb.append("、");
            }
            sb.append(items.get(i));
        }
        if (items.size() > limit) {
            sb.append("…");
        }
        return sb.toString();
    }

    private static class ParseOutcome {
        List<Object[]> rows;
        int sheetCount;
    }
}
