package com.pva.service;

import com.microsoft.sqlserver.jdbc.SQLServerBulkCopy;
import com.microsoft.sqlserver.jdbc.SQLServerBulkCopyOptions;
import com.microsoft.sqlserver.jdbc.SQLServerConnection;
import com.pva.dto.ImportResult;
import com.pva.excel.CellValues;
import com.pva.excel.OpoExcelDates;
import com.pva.excel.ColumnDef;
import com.pva.excel.ColumnType;
import com.pva.excel.PvaBomCatalogSheetParser;
import com.pva.excel.PvaBomSheetParser;
import com.pva.excel.PvaExportDates;
import com.pva.excel.PvaEvbBomSheetParser;
import com.pva.excel.PvaBulkData;
import com.pva.excel.PvaExcelBytes;
import com.pva.excel.PvaSapTsvParser;
import com.pva.excel.PvaTableRegistry;
import com.pva.excel.PvaXlsxStreamParser;
import com.pva.excel.TableSpec;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.openxml4j.opc.OPCPackage;
import org.apache.poi.openxml4j.opc.PackageAccess;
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
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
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
    private final PvaProjectListService projectListService;
    private final RdConsumeMaterialCostSync rdConsumeMaterialCostSync;
    private final TransactionTemplate transactionTemplate;

    public PvaImportService(JdbcTemplate jdbcTemplate, PvaReportService reportService,
                            PvaInventoryRuleService inventoryRuleService,
                            PvaMtrProjectRepository mtrProjectRepository,
                            PvaProjectListService projectListService,
                            RdConsumeMaterialCostSync rdConsumeMaterialCostSync,
                            PlatformTransactionManager transactionManager) {
        this.jdbcTemplate = jdbcTemplate;
        this.reportService = reportService;
        this.inventoryRuleService = inventoryRuleService;
        this.mtrProjectRepository = mtrProjectRepository;
        this.projectListService = projectListService;
        this.rdConsumeMaterialCostSync = rdConsumeMaterialCostSync;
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

    /**
     * 提交/维护用 VersionNo：自然月的上一个月（YYYYMM）。
     * 例：11 月提交 → 202610；2027-01-01 提交 → 202612；2027-02-03 → 202701。
     * 仅该版本可 MC/PC 维护；更早版本只读。
     */
    public String currentMonthVersion() {
        return submitVersionFor(YearMonth.now());
    }

    public static String submitVersionFor(YearMonth asOfCalendarMonth) {
        if (asOfCalendarMonth == null) {
            asOfCalendarMonth = YearMonth.now();
        }
        return asOfCalendarMonth.minusMonths(1).format(VERSION_FMT);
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
        return spec.isUseVersionNo() || "bomCatalog".equals(spec.getKey()) || "evbBom".equals(spec.getKey())
                || "materialMaster".equals(spec.getKey()) || "sapInventory".equals(spec.getKey());
    }

    private static boolean useOpoStyleDateParse(TableSpec spec) {
        return "opo".equals(spec.getKey()) || "materialMaster".equals(spec.getKey());
    }

    private void ensureMaterialProjectTable() {
        jdbcTemplate.execute(
                "IF OBJECT_ID(N'dbo.PVA_MaterialProject', N'U') IS NULL "
                        + "CREATE TABLE dbo.PVA_MaterialProject ("
                        + "MaterialNo NVARCHAR(100) NULL, ProjectNo NVARCHAR(100) NULL, "
                        + "MatchType NVARCHAR(50) NULL, "
                        + "UploadTime DATETIME NOT NULL "
                        + "CONSTRAINT DF_PVA_MaterialProject_UploadTime DEFAULT (GETDATE()))");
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

    private void ensureMaterialMasterTable() {        jdbcTemplate.execute(
                "IF OBJECT_ID(N'dbo.SAP_MAINMATERIAL', N'U') IS NULL "
                        + "CREATE TABLE dbo.SAP_MAINMATERIAL ("
                        + "CreateDate DATE NULL, MaterialNo NVARCHAR(50) NULL, MaterialRevision NVARCHAR(20) NULL, "
                        + "MaterialDesc NVARCHAR(500) NULL, PurchaseGroupDesc NVARCHAR(100) NULL, "
                        + "MrpControllerName NVARCHAR(100) NULL, Manufacturer NVARCHAR(200) NULL, "
                        + "BaseUnit NVARCHAR(20) NULL, ValuationArea NVARCHAR(20) NULL, "
                        + "MinOrderQty DECIMAL(18, 3) NULL, MinPackQty DECIMAL(18, 3) NULL, "
                        + "DeliveryLeadTime INT NULL, GrProcessingTime INT NULL, "
                        + "CategoryL1 NVARCHAR(50) NULL, CategoryL2 NVARCHAR(50) NULL, CategoryL3 NVARCHAR(100) NULL, "
                        + "MaterialAttrDesc NVARCHAR(100) NULL, AssemblyScrapRate DECIMAL(18, 4) NULL, "
                        + "InHouseProd NVARCHAR(20) NULL, InHouseTime DECIMAL(18, 4) NULL, "
                        + "PriceControl NVARCHAR(20) NULL, MaterialType NVARCHAR(20) NULL, "
                        + "ProcessName NVARCHAR(50) NULL, PurchaseGroup NVARCHAR(20) NULL, "
                        + "PlanningType NVARCHAR(20) NULL, LastChangeTime DATE NULL, "
                        + "PlantStatus NVARCHAR(50) NULL, MaterialGroup1 NVARCHAR(50) NULL, "
                        + "ModelName NVARCHAR(100) NULL, VersionNo CHAR(6) NOT NULL, "
                        + "UploadTime DATETIME NOT NULL "
                        + "CONSTRAINT DF_SAP_MAINMATERIAL_UploadTime DEFAULT (GETDATE()))");
        ensureVersionIndex("SAP_MAINMATERIAL");
        jdbcTemplate.execute(
                "IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_SAP_MAINMATERIAL_Ver_Mat' "
                        + "AND object_id = OBJECT_ID(N'dbo.SAP_MAINMATERIAL')) "
                        + "CREATE NONCLUSTERED INDEX IX_SAP_MAINMATERIAL_Ver_Mat "
                        + "ON dbo.SAP_MAINMATERIAL(VersionNo, MaterialNo)");
    }

    /** SAP_INVENTORY：ZPPR041 全工厂库存（全局一份，按月版本替换；瓶颈自动补齐按料号取）。 */
    private void ensureSapInventoryTable() {
        jdbcTemplate.execute(
                "IF OBJECT_ID(N'dbo.SAP_INVENTORY', N'U') IS NULL "
                        + "CREATE TABLE dbo.SAP_INVENTORY ("
                        + "Plant NVARCHAR(20) NULL, MaterialNo NVARCHAR(50) NULL, MaterialDesc NVARCHAR(500) NULL, "
                        + "MaterialRev NVARCHAR(20) NULL, StorageLocation NVARCHAR(40) NULL, "
                        + "StorageDesc NVARCHAR(200) NULL, ModelName NVARCHAR(300) NULL, "
                        + "StockQty DECIMAL(18, 4) NULL, ReservedQty DECIMAL(18, 4) NULL, StockTotal DECIMAL(18, 4) NULL, "
                        + "ExternalOrder DECIMAL(18, 4) NULL, PrPoInReview DECIMAL(18, 4) NULL, "
                        + "PoInExecution DECIMAL(18, 4) NULL, MesQcStock DECIMAL(18, 4) NULL, "
                        + "UnitPrice DECIMAL(18, 6) NULL, ShippedQty DECIMAL(18, 4) NULL, InTransitQty DECIMAL(18, 4) NULL, "
                        + "SoOpen DECIMAL(18, 4) NULL, SoOpenAlt DECIMAL(18, 4) NULL, RdOpr DECIMAL(18, 4) NULL, "
                        + "NonReservedIssue DECIMAL(18, 4) NULL, StockTotalInclNonReserved DECIMAL(18, 4) NULL, "
                        + "VersionNo CHAR(6) NOT NULL, "
                        + "UploadTime DATETIME NOT NULL "
                        + "CONSTRAINT DF_SAP_INVENTORY_UploadTime DEFAULT (GETDATE()))");
        ensureVersionIndex("SAP_INVENTORY");
        jdbcTemplate.execute(
                "IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_SAP_INVENTORY_Ver_Mat' "
                        + "AND object_id = OBJECT_ID(N'dbo.SAP_INVENTORY')) "
                        + "CREATE NONCLUSTERED INDEX IX_SAP_INVENTORY_Ver_Mat "
                        + "ON dbo.SAP_INVENTORY(VersionNo, MaterialNo)");
    }

    private void createMaterialCategoryTable() {        jdbcTemplate.execute(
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
            // SAP 导出的 GBK TSV（扩展名 .xls 的纯文本）：不经 loadExcelBytes 的 python 解密分支
            if (("materialMaster".equals(tableKey) || "sapInventory".equals(tableKey))
                    && !PvaExcelBytes.hasOfficeMagicOnDisk(sourcePath)) {
                byte[] data = PvaExcelBytes.readAllBytesFromDisk(sourcePath);
                tmp = createImportTempFile(name);
                Files.write(tmp.toPath(), data);
                return importExcelFromLocalFile(tableKey, tmp, name, data);
            }
            if (name.toLowerCase().endsWith(".xlsx") || name.toLowerCase().endsWith(".xlsm")) {
                if (PvaExcelBytes.hasZipMagicOnDisk(sourcePath)) {
                    tmp = PvaExcelBytes.createImportTempFile(name);
                    Files.copy(sourcePath, tmp.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    return importExcelFromLocalFile(tableKey, tmp, name, null);
                }
            }
            byte[] data = PvaExcelBytes.loadExcelBytes(sourcePath);
            tmp = createImportTempFile(name);
            Files.write(tmp.toPath(), data);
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

    /** 部分 Excel 保存的 zip 中央目录 POI 读不了，用 openpyxl 重写后再解析。 */
    private File repairXlsxForPoiIfNeeded(File src) {
        try (OPCPackage ignored = OPCPackage.open(src, PackageAccess.READ)) {
            return src;
        } catch (Exception openErr) {
            log.info("EVB xlsx POI open failed ({}), try openpyxl repair", openErr.getMessage());
        }
        try {
            File out = PvaExcelBytes.repairXlsxViaOpenpyxlFile(src.toPath());
            try (OPCPackage ignored = OPCPackage.open(out, PackageAccess.READ)) {
                return out;
            }
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("EVB BOM Excel 修复失败：" + e.getMessage(), e);
        }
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
        if ("materialMaster".equals(spec.getKey())) {
            ensureMaterialMasterTable();
        }
        if ("sapInventory".equals(spec.getKey())) {
            ensureSapInventoryTable();
        }
        if ("wip".equals(spec.getKey())) {
            ensureWipTable();
        }
        String version = isVersionPartitioned(spec) ? currentMonthVersion() : null;
        long start = System.currentTimeMillis();

        List<Object[]> rows;
        int sheetCount;
        try {
            boolean realExcel = PvaExcelBytes.hasOfficeMagicOnDisk(tmp.toPath());
            if (!realExcel && ("materialMaster".equals(spec.getKey()) || "sapInventory".equals(spec.getKey()))) {
                // SAP 导出的 GBK TSV（扩展名 .xls、实为制表符文本）；主数据只取 1000 工厂，库存全工厂
                String onlyPlant = "materialMaster".equals(spec.getKey()) ? "1000" : null;
                rows = PvaSapTsvParser.parse(tmp, spec, onlyPlant);
                sheetCount = rows.isEmpty() ? 0 : 1;
            } else if (name.toLowerCase().endsWith(".xlsx") || name.toLowerCase().endsWith(".xlsm")) {
                if ("evbBom".equals(spec.getKey())) {
                    File evbFile = repairXlsxForPoiIfNeeded(tmp);
                    rows = PvaEvbBomSheetParser.parse(evbFile, spec);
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
                    File evbFile = repairXlsxForPoiIfNeeded(tmp);
                    rows = PvaEvbBomSheetParser.parse(evbFile, spec);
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
        if ("wip".equals(spec.getKey())) {
            rows = filterWipImportRows(spec, rows);
        }
        if ("doWip".equals(spec.getKey())) {
            rows = dropDoWipSummaryRows(spec, rows);
        }
        // 库存/OPO：物料号为空的合计行、空行不入库
        if ("materialMaster".equals(spec.getKey()) || "sapInventory".equals(spec.getKey())) {
            rows = dropRowsWithoutMaterialNo(spec, rows);
            rows = stripSapMaterialRevisionSuffix(spec, rows);
        }
        if ("rdInventory".equals(spec.getKey()) || "opo".equals(spec.getKey())) {
            rows = dropRowsWithoutMaterialNo(spec, rows);
            // SAP 原始表不带项目；匹配只在查询/导出时内存完成，不入库
            stripSapImportedProjectColumns(spec, rows);
        }
        if ("bomCatalog".equals(spec.getKey())) {
            normalizeBomCatalogRows(rows, version);
        } else if ("evbBom".equals(spec.getKey())) {
            normalizeEvbBomRows(spec, rows);
            normalizeImportDecimals(spec, rows);
        } else {
            normalizeImportDecimals(spec, rows);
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
        if ("projectList".equals(spec.getKey())) {
            projectListService.ensureColumns();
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
            if ("projectList".equals(spec.getKey())) {
                syncProjectListProjectNoFromCode();
            }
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
        if ("evbBom".equals(spec.getKey())) {
            clearProjectMatchCache();
            inventoryRuleService.clearContextCache();
        }
        if ("rdInventory".equals(spec.getKey())) {
            try {
                String prev = previousMonthVersion(version);
                copyLastMonthInventoryFields(version, prev);
            } catch (Exception e) {
                log.warn("copy last month inventory fields failed: {}", e.getMessage());
            }
            try {
                persistInventoryCarryFieldsOnImport(version);
            } catch (Exception e) {
                log.warn("persist inventory carry fields after import failed: {}", e.getMessage());
            }
            try {
                inventoryRuleService.fillMissingOnImport(version);
            } catch (Exception e) {
                log.warn("fill inventory consume rules after import failed: {}", e.getMessage());
            }
        }
        if ("opo".equals(spec.getKey())) {
            try {
                persistOpoCarryFieldsOnImport(version);
            } catch (Exception e) {
                log.warn("persist opo carry fields after import failed: {}", e.getMessage());
            }
        }
        if ("sapInventory".equals(spec.getKey())) {
            syncBnQuietly("BN_Inventory", () -> com.pva.bottleneck.BnGlobalBnSync.syncInventoryFromSap(jdbcTemplate));
        }
        if ("materialMaster".equals(spec.getKey())) {
            syncBnQuietly("BN_MaterialMaster",
                    () -> com.pva.bottleneck.BnGlobalBnSync.syncMaterialMasterFromSap(jdbcTemplate));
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
        if ("rdConsume".equals(spec.getKey()) && version != null && tmp != null && tmp.isFile()) {
            result.setMaterialCostSync(rdConsumeMaterialCostSync.afterImport(version, name, tmp.toPath()));
        }
        return result;
    }

    /** BN 公共表同步失败只重试一次并记日志，不回滚已成功的 SAP 全表导入。 */
    private void syncBnQuietly(String label, java.util.function.IntSupplier sync) {
        try {
            sync.getAsInt();
        } catch (Exception first) {
            log.warn("sync {} failed, retry once: {}", label, first.getMessage());
            try {
                sync.getAsInt();
            } catch (Exception second) {
                log.warn("sync {} retry failed, keep previous BN table: {}", label, second.getMessage());
            }
        }
    }

    /** 价值分析里全部研发物料消耗上传。只按版本号计数，避免 MAX(上传时间) 把大表扫超时。 */
    public List<Map<String, Object>> listRdConsumeUploads() {
        TableSpec spec = PvaTableRegistry.require("rdConsume");
        if (!tableExists(spec.getTableName())) {
            return new ArrayList<Map<String, Object>>();
        }
        String sql = "SELECT VersionNo AS versionNo, COUNT_BIG(*) AS rowCnt "
                + "FROM dbo." + spec.getTableName() + " WITH (NOLOCK) "
                + "GROUP BY VersionNo ORDER BY VersionNo DESC";
        return jdbcTemplate.query(sql, ps -> ps.setQueryTimeout(120), (rs, rowNum) -> {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            String version = rs.getString("versionNo");
            row.put("versionNo", version == null ? "" : version.trim());
            row.put("rowCnt", rs.getLong("rowCnt"));
            return row;
        });
    }

    /** 某一版研发物料消耗的全部行，列名用 Excel 表头。 */
    public Map<String, Object> rdConsumeRows(String versionNo) {
        String version = RdConsumeOriginalStore.requireVersion(versionNo);
        TableSpec spec = PvaTableRegistry.require("rdConsume");
        if (!tableExists(spec.getTableName())) {
            throw new IllegalArgumentException("还没有研发物料消耗数据");
        }
        List<ColumnDef> cols = existingSpecColumns(spec);
        if (cols.isEmpty()) {
            throw new IllegalArgumentException("库表列与模板对不上：" + spec.getTableName());
        }
        StringBuilder sql = new StringBuilder("SELECT ");
        List<String> columnOrder = new ArrayList<String>();
        Set<String> usedHeaders = new HashSet<String>();
        for (int i = 0; i < cols.size(); i++) {
            if (i > 0) {
                sql.append(", ");
            }
            sql.append("[").append(cols.get(i).getDbColumn()).append("]");
            String header = cols.get(i).getExcelHeader();
            if (!usedHeaders.add(header)) {
                header = header + " " + cols.get(i).getDbColumn();
            }
            columnOrder.add(header);
        }
        sql.append(" FROM dbo.").append(spec.getTableName()).append(" WHERE VersionNo = ?");
        List<Map<String, Object>> rows = jdbcTemplate.query(connection -> {
            java.sql.PreparedStatement ps = connection.prepareStatement(sql.toString());
            ps.setQueryTimeout(180);
            ps.setString(1, version);
            return ps;
        }, (rs, rowNum) -> {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            for (int i = 0; i < columnOrder.size(); i++) {
                row.put(columnOrder.get(i), plainExportValue(rs.getObject(i + 1)));
            }
            return row;
        });
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("versionNo", version);
        result.put("columnOrder", columnOrder);
        result.put("rows", rows);
        result.put("rowCount", rows.size());
        return result;
    }

    private static Object plainExportValue(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof java.sql.Timestamp) {
            return new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(value);
        }
        if (value instanceof java.sql.Date || value instanceof java.util.Date) {
            return new java.text.SimpleDateFormat("yyyy-MM-dd").format(value);
        }
        return value;
    }

    /** 物耗预解析要扫的月份：只取四张快照表的 VersionNo，不逐表计数。 */
    public List<String> analysisSnapshotVersions() {
        String[] tables = new String[]{"PVA_Opo", "PVA_RdInventory", "PVA_Wip", "PVA_RdConsume"};
        java.util.Set<String> versions = new java.util.TreeSet<String>(java.util.Collections.reverseOrder());
        for (String table : tables) {
            if (!tableExists(table)) {
                continue;
            }
            try {
                List<String> rows = jdbcTemplate.query(
                        "SELECT DISTINCT VersionNo FROM dbo." + table + " WITH (NOLOCK) WHERE VersionNo IS NOT NULL",
                        ps -> ps.setQueryTimeout(5),
                        (rs, rowNum) -> {
                            String no = rs.getString(1);
                            return no == null ? "" : no.trim();
                        });
                for (String no : rows) {
                    if (no.matches("\\d{6}")) {
                        versions.add(no);
                    }
                }
            } catch (Exception e) {
                log.warn("读取 {} 版本号失败: {}", table, e.getMessage());
            }
        }
        return new ArrayList<String>(versions);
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

    /**
     * 库存：BOM+EVB 近六月需求最大项目 → 上月同料号 → PR → MTR 料号；OPO 仍走辅助列/PR 链。
     * 仍无项目的保持空，由业务认领。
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
            runMatch("inventory from bom evb demand", () -> matchInventoryFromBomEvbDemand(version));
            runMatch("inventory from prev material", () -> matchInventoryFromPrevByMaterial(version, prev));
            runMatch("inventory from PR", () -> matchFromPr("PVA_RdInventory", version, null));
            runMatch("inventory from material project", () -> matchFromMaterialProject("PVA_RdInventory", version, "库存"));
            runMatch("inventory complete project", () -> completeProjectPair("PVA_RdInventory", version));
            runMatch("inventory copy last month", () -> copyLastMonthInventoryFields(version, prev));
            runMatch("inventory persist carry fields", () -> persistInventoryCarryFieldsOnImport(version));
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
            runMatch("opo from prev PO line", () -> matchOpoFromPrevByPoLine(version, prev));
            runMatch("opo from prev PR line", () -> matchOpoFromPrevByPrLine(version, prev));
            runMatch("opo from PR by prno+material", () -> matchOpoFromPrByPrNo(version));
            runMatch("opo from PR by material", () -> matchFromPr("PVA_Opo", version, null));
            runMatch("opo from material project", () -> matchFromMaterialProject("PVA_Opo", version, "OPO"));
            runMatch("opo complete project", () -> completeProjectPair("PVA_Opo", version));
            runMatch("opo persist carry fields", () -> persistOpoCarryFieldsOnImport(version));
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

    private static final int INVENTORY_CARRY_LOOKBACK_MONTHS = 36;

    /**
     * 传库存表时落库的往月带出列。物料归属 / 处理建议 / 消耗规则 / 公用专用走当月规则，不从上月抄入。
     * 备注类当月为空则逐月向前，直到取到非空。
     */
    private static final String[] INVENTORY_CARRY_DB_COLUMNS = {
            "Remark", "ConsumeRemark"
    };

    private static final Map<String, String> INVENTORY_CARRY_DISPLAY_KEYS;
    static {
        Map<String, String> map = new LinkedHashMap<String, String>();
        map.put("Remark", "备注");
        map.put("ConsumeRemark", "消耗原因备注");
        INVENTORY_CARRY_DISPLAY_KEYS = Collections.unmodifiableMap(map);
    }

    private void copyLastMonthInventoryFields(String version, String prev) {
        if (prev == null || prev.trim().isEmpty()) {
            return;
        }
        jdbcTemplate.update(
                "UPDATE t SET "
                        + carryFromPrevWhenBlank("Remark", "Remark") + ", "
                        + carryFromPrevWhenBlank("ConsumeRemark", "ConsumeRemark") + ", "
                        + prevConsumeRuleFromPrevSql() + " "
                        + "FROM dbo.PVA_RdInventory t "
                        + "CROSS APPLY ("
                        + "  SELECT TOP 1 p.Remark, p.ConsumeRemark, p.ConsumeRule, p.PrevConsumeRule "
                        + "  FROM dbo.PVA_RdInventory p "
                        + "  WHERE p.VersionNo = ? "
                        + "    AND ("
                        + "      (NULLIF(LTRIM(RTRIM(t.AuxKey)), N'') IS NOT NULL AND p.AuxKey = t.AuxKey) "
                        + "      OR (LTRIM(RTRIM(ISNULL(p.Plant, N''))) = LTRIM(RTRIM(ISNULL(t.Plant, N''))) "
                        + "          AND LTRIM(RTRIM(ISNULL(p.MaterialNo, N''))) = LTRIM(RTRIM(ISNULL(t.MaterialNo, N''))))"
                        + "    ) "
                        + "  ORDER BY CASE WHEN p.AuxKey = t.AuxKey THEN 0 ELSE 1 END, "
                        + "           CASE WHEN p.ConsumeManual = 1 THEN 0 ELSE 1 END"
                        + ") p WHERE t.VersionNo = ? AND t.ConsumeManual = 0 "
                        + "AND NULLIF(LTRIM(RTRIM(ISNULL(t.LastSubmitUser, N''))), N'') IS NULL",
                prev, version);
    }

    private static String emptyCol(String col) {
        return "(NULLIF(LTRIM(RTRIM(" + col + ")), N'') IS NULL OR UPPER(LTRIM(RTRIM(" + col + "))) = N'NA')";
    }

    /** 当月为空且上月该列有值时才覆盖（配合逐月回扫，跳过「空上月」）。 */
    private static String carryFromPrevWhenBlank(String targetCol, String sourceCol) {
        return "t." + targetCol + " = CASE WHEN " + emptyCol("t." + targetCol)
                + " AND NOT " + emptyCol("p." + sourceCol)
                + " THEN p." + sourceCol + " ELSE t." + targetCol + " END";
    }

    private static String prevConsumeRuleFromPrevSql() {
        return "t.PrevConsumeRule = CASE WHEN " + emptyCol("t.PrevConsumeRule")
                + " AND NOT " + emptyCol("p.PrevConsumeRule") + " THEN p.PrevConsumeRule WHEN "
                + emptyCol("t.PrevConsumeRule") + " AND NOT " + emptyCol("p.ConsumeRule")
                + " THEN p.ConsumeRule ELSE t.PrevConsumeRule END";
    }

    /**
     * 传库存表后：备注、消耗原因备注仍空时，按辅助列逐月向前取非空值并写回库。
     * 不写物料归属、处理建议、消耗规则、公用/专用。
     */
    public void persistInventoryCarryFieldsOnImport(String version) {
        if (version == null || version.trim().isEmpty() || !tableExists("PVA_RdInventory")) {
            return;
        }
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT Plant, MaterialNo, StorageLocation, AuxKey, "
                        + inventoryCarrySelectColumnsSql()
                        + " FROM dbo.PVA_RdInventory WITH (NOLOCK) "
                        + "WHERE VersionNo = ? AND ISNULL(ConsumeManual, 0) = 0 "
                        + "AND NULLIF(LTRIM(RTRIM(ISNULL(LastSubmitUser, N''))), N'') IS NULL",
                version.trim());
        batchPersistInventoryCarryRows(rows, version.trim());
    }

    /** Excel「全部提交」mark-all 前：仅本次导出行、提交人为空时把备注类往月带出写库。 */
    public void persistInventoryCarryForExportStamp(String mc, String version) {
        if (version == null || version.trim().isEmpty() || !tableExists("PVA_RdInventory")
                || !tableExists("PVA_InventoryExportStamp")) {
            return;
        }
        String mcTrim = mc == null ? "" : mc.trim();
        String ver = version.trim();
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT r.Plant, r.MaterialNo, r.StorageLocation, r.AuxKey, "
                        + inventoryCarrySelectColumnsSql()
                        + " FROM dbo.PVA_RdInventory r WITH (NOLOCK) "
                        + "INNER JOIN dbo.PVA_InventoryExportStamp s WITH (NOLOCK) ON "
                        + "s.VersionNo = r.VersionNo "
                        + "AND LTRIM(RTRIM(ISNULL(s.Plant, N''))) = LTRIM(RTRIM(ISNULL(r.Plant, N''))) "
                        + "AND LTRIM(RTRIM(ISNULL(s.MaterialNo, N''))) = LTRIM(RTRIM(ISNULL(r.MaterialNo, N''))) "
                        + "AND LTRIM(RTRIM(ISNULL(s.StorageLocation, N''))) = LTRIM(RTRIM(ISNULL(r.StorageLocation, N''))) "
                        + "AND LTRIM(RTRIM(ISNULL(s.SpecialStock, N''))) = LTRIM(RTRIM(ISNULL(r.SpecialStock, N''))) "
                        + "AND LTRIM(RTRIM(ISNULL(s.SpecialStockIndicator, N''))) = LTRIM(RTRIM(ISNULL(r.SpecialStockIndicator, N''))) "
                        + "WHERE r.VersionNo = ? AND s.VersionNo = ? AND s.Mc = ? "
                        + "AND ISNULL(r.ConsumeManual, 0) = 0 "
                        + "AND NULLIF(LTRIM(RTRIM(ISNULL(r.LastSubmitUser, N''))), N'') IS NULL",
                ver, ver, mcTrim);
        batchPersistInventoryCarryRows(rows, ver);
    }

    private void batchPersistInventoryCarryRows(List<Map<String, Object>> rows, String version) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        List<Map<String, String>> before = snapshotInventoryCarry(rows);
        fillInventoryCarryFieldsFromPrev(rows, version);
        List<Object[]> batch = new ArrayList<Object[]>();
        for (int i = 0; i < rows.size(); i++) {
            Map<String, Object> row = rows.get(i);
            if (!inventoryCarryChanged(before.get(i), row)) {
                continue;
            }
            Object[] args = new Object[INVENTORY_CARRY_DB_COLUMNS.length + 4];
            int ai = 0;
            for (String col : INVENTORY_CARRY_DB_COLUMNS) {
                args[ai++] = blankToNull(exportText(row.get(col)));
            }
            args[ai++] = version;
            args[ai++] = exportText(row.get("Plant"));
            args[ai++] = exportText(row.get("MaterialNo"));
            args[ai] = exportText(row.get("StorageLocation"));
            batch.add(args);
        }
        if (batch.isEmpty()) {
            return;
        }
        jdbcTemplate.batchUpdate(
                "UPDATE dbo.PVA_RdInventory SET "
                        + inventoryCarryUpdateSetSql()
                        + " WHERE VersionNo = ? AND Plant = ? AND MaterialNo = ? AND StorageLocation = ? "
                        + "AND ISNULL(ConsumeManual, 0) = 0 "
                        + "AND NULLIF(LTRIM(RTRIM(ISNULL(LastSubmitUser, N''))), N'') IS NULL",
                batch);
        log.info("persist inventory carry fields version={} rows={}", version, Integer.valueOf(batch.size()));
    }

    private static List<Map<String, String>> snapshotInventoryCarry(List<Map<String, Object>> rows) {
        List<Map<String, String>> out = new ArrayList<Map<String, String>>(rows.size());
        for (Map<String, Object> row : rows) {
            Map<String, String> snap = new LinkedHashMap<String, String>();
            for (String col : INVENTORY_CARRY_DB_COLUMNS) {
                snap.put(col, exportText(row.get(col)));
            }
            out.add(snap);
        }
        return out;
    }

    private static boolean inventoryCarryChanged(Map<String, String> before, Map<String, Object> after) {
        for (String col : INVENTORY_CARRY_DB_COLUMNS) {
            String was = before.get(col);
            String now = exportText(after.get(col));
            if (was == null) {
                was = "";
            }
            if (!was.equals(now)) {
                return true;
            }
        }
        return false;
    }

    private static String blankToNull(String value) {
        if (value == null || value.trim().isEmpty() || "NA".equalsIgnoreCase(value.trim())) {
            return null;
        }
        return value.trim();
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

    private static final String EMPTY_PROJECT_UNALIASED =
            "(NULLIF(LTRIM(RTRIM(ProjectNo)), N'') IS NULL OR UPPER(LTRIM(RTRIM(ProjectNo))) = N'NA') "
                    + "AND (NULLIF(LTRIM(RTRIM(ProjectName)), N'') IS NULL OR UPPER(LTRIM(RTRIM(ProjectName))) = N'NA')";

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

    private void matchInventoryFromPrevByMaterial(String version, String prev) {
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
                        + "    AND NULLIF(LTRIM(RTRIM(p.MaterialNo)), N'') IS NOT NULL "
                        + "    AND LTRIM(RTRIM(p.MaterialNo)) = LTRIM(RTRIM(t.MaterialNo)) "
                        + "    AND " + hasProject("p")
                        + "  ORDER BY CASE WHEN p.ProjectManual = 1 THEN 0 ELSE 1 END, p.ProjectNo"
                        + ") x WHERE t.VersionNo = ? AND t.ProjectManual = 0 AND " + EMPTY_PROJECT,
                prev, version);
    }

    /** 落库匹配：BOM 清册 + EVB BOM 按料号+项目汇总近六月需求，取需求最大的项目。 */
    private void matchInventoryFromBomEvbDemand(String version) {
        Map<String, String[]> winners = loadBomEvbProjectByMaxDemand(version);
        if (winners.isEmpty()) {
            return;
        }
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT MaterialNo FROM dbo.PVA_RdInventory WITH (NOLOCK) "
                        + "WHERE VersionNo = ? AND ISNULL(ProjectManual, 0) = 0 AND " + EMPTY_PROJECT_UNALIASED,
                version);
        for (Map<String, Object> row : rows) {
            String matRaw = exportText(row.get("MaterialNo"));
            String[] hit = winners.get(CellValues.partMatchKey(matRaw));
            if (hit == null || isEmptyProject(hit[0], hit[1])) {
                continue;
            }
            jdbcTemplate.update(
                    "UPDATE dbo.PVA_RdInventory SET ProjectName = ?, ProjectNo = ? "
                            + "WHERE VersionNo = ? AND ISNULL(ProjectManual, 0) = 0 AND "
                            + EMPTY_PROJECT_UNALIASED + " AND LTRIM(RTRIM(MaterialNo)) = LTRIM(RTRIM(?))",
                    hit[0], hit[1], version, matRaw);
        }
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
        String prMatStrip = sqlMatKeyExpr("pr", "MaterialNo");
        String prMatFull = sqlMatKeyKeepRevisionExpr("pr", "MaterialNo");
        String prMainStrip = sqlMatKeyExpr("pr", "MainMtrCode");
        String prMainFull = sqlMatKeyKeepRevisionExpr("pr", "MainMtrCode");
        String tMatStrip = sqlMatKeyExpr("t", "MaterialNo");
        String tMatFull = sqlMatKeyKeepRevisionExpr("t", "MaterialNo");
        String prLineSub = ""
                + "    SELECT LTRIM(RTRIM(pr.PrNo)) AS PrNo, "
                + prMatFull + " AS MatKey, "
                + sqlPrProjectNameExpr("pr.ProjectName") + " AS ProjectName, "
                + sqlPrProjectNoExpr("pr.ProjectName") + " AS ProjectNo, "
                + "           pr.OrderTime, pr.OrderQty "
                + "    FROM dbo.PVA_Pr pr "
                + "    WHERE NULLIF(LTRIM(RTRIM(pr.PrNo)), N'') IS NOT NULL "
                + "      AND NULLIF(LTRIM(RTRIM(pr.MaterialNo)), N'') IS NOT NULL "
                + "      AND NULLIF(LTRIM(RTRIM(pr.ProjectName)), N'') IS NOT NULL "
                + "      AND UPPER(LTRIM(RTRIM(pr.ProjectName))) <> N'NA'"
                + "      AND LTRIM(RTRIM(CONVERT(varchar(20), pr.VersionNo))) = ?"
                + "    UNION ALL "
                + "    SELECT LTRIM(RTRIM(pr.PrNo)) AS PrNo, "
                + prMatStrip + " AS MatKey, "
                + sqlPrProjectNameExpr("pr.ProjectName") + " AS ProjectName, "
                + sqlPrProjectNoExpr("pr.ProjectName") + " AS ProjectNo, "
                + "           pr.OrderTime, pr.OrderQty "
                + "    FROM dbo.PVA_Pr pr "
                + "    WHERE NULLIF(LTRIM(RTRIM(pr.PrNo)), N'') IS NOT NULL "
                + "      AND NULLIF(LTRIM(RTRIM(pr.MaterialNo)), N'') IS NOT NULL "
                + "      AND NULLIF(LTRIM(RTRIM(pr.ProjectName)), N'') IS NOT NULL "
                + "      AND UPPER(LTRIM(RTRIM(pr.ProjectName))) <> N'NA'"
                + "      AND LTRIM(RTRIM(CONVERT(varchar(20), pr.VersionNo))) = ?"
                + "    UNION ALL "
                + "    SELECT LTRIM(RTRIM(pr.PrNo)) AS PrNo, "
                + prMainFull + " AS MatKey, "
                + sqlPrProjectNameExpr("pr.ProjectName") + " AS ProjectName, "
                + sqlPrProjectNoExpr("pr.ProjectName") + " AS ProjectNo, "
                + "           pr.OrderTime, pr.OrderQty "
                + "    FROM dbo.PVA_Pr pr "
                + "    WHERE NULLIF(LTRIM(RTRIM(pr.PrNo)), N'') IS NOT NULL "
                + "      AND NULLIF(LTRIM(RTRIM(pr.MainMtrCode)), N'') IS NOT NULL "
                + "      AND NULLIF(LTRIM(RTRIM(pr.ProjectName)), N'') IS NOT NULL "
                + "      AND UPPER(LTRIM(RTRIM(pr.ProjectName))) <> N'NA'"
                + "      AND LTRIM(RTRIM(CONVERT(varchar(20), pr.VersionNo))) = ?"
                + "    UNION ALL "
                + "    SELECT LTRIM(RTRIM(pr.PrNo)) AS PrNo, "
                + prMainStrip + " AS MatKey, "
                + sqlPrProjectNameExpr("pr.ProjectName") + " AS ProjectName, "
                + sqlPrProjectNoExpr("pr.ProjectName") + " AS ProjectNo, "
                + "           pr.OrderTime, pr.OrderQty "
                + "    FROM dbo.PVA_Pr pr "
                + "    WHERE NULLIF(LTRIM(RTRIM(pr.PrNo)), N'') IS NOT NULL "
                + "      AND NULLIF(LTRIM(RTRIM(pr.MainMtrCode)), N'') IS NOT NULL "
                + "      AND NULLIF(LTRIM(RTRIM(pr.ProjectName)), N'') IS NOT NULL "
                + "      AND UPPER(LTRIM(RTRIM(pr.ProjectName))) <> N'NA'"
                + "      AND LTRIM(RTRIM(CONVERT(varchar(20), pr.VersionNo))) = ?";
        jdbcTemplate.update(
                "UPDATE t SET t.ProjectName = x.ProjectName, t.ProjectNo = x.ProjectNo "
                        + "FROM dbo.PVA_Opo t "
                        + "OUTER APPLY ("
                        + "  SELECT TOP 1 u.ProjectName, u.ProjectNo "
                        + "  FROM (" + prLineSub + "  ) u "
                        + "  WHERE u.PrNo = LTRIM(RTRIM(ISNULL(t.PrNo, N''))) "
                        + "    AND (u.MatKey = " + tMatFull + " OR u.MatKey = " + tMatStrip + ") "
                        + "  ORDER BY CASE WHEN ISNULL(u.OrderQty, -1) = ISNULL(t.PoQty, -2) THEN 0 ELSE 1 END, "
                        + "           CASE WHEN u.OrderTime IS NULL THEN 1 ELSE 0 END, "
                        + "           u.OrderTime DESC, "
                        + "           ISNULL(u.OrderQty, -1) DESC "
                        + ") x "
                        + "WHERE t.VersionNo = ? AND t.ProjectManual = 0 AND " + EMPTY_PROJECT
                        + " AND x.ProjectName IS NOT NULL",
                version, version, version, version, version);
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
                        + "BudgetYear INT NULL, ProductGroup NVARCHAR(100) NULL, "
                        + "ProjectName NVARCHAR(255) NULL, BudgetAmt DECIMAL(18,4) NULL, "
                        + "UploadTime DATETIME NOT NULL CONSTRAINT DF_PVA_ProjectBudget_UploadTime DEFAULT (GETDATE()))");
        jdbcTemplate.execute(
                "IF COL_LENGTH(N'dbo.PVA_ProjectBudget', N'ProductGroup') IS NULL "
                        + "ALTER TABLE dbo.PVA_ProjectBudget ADD ProductGroup NVARCHAR(100) NULL");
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
        ensureEvbBomColumns();
    }

    /** 与 sql/PVA_EvbBom.sql 一致：单表竖存月份列。 */
    private void ensureEvbBomColumns() {
        String[] alters = {
                "IF COL_LENGTH(N'dbo.PVA_EvbBom', N'SourceRowNo') IS NULL ALTER TABLE dbo.PVA_EvbBom ADD SourceRowNo INT NULL",
                "IF COL_LENGTH(N'dbo.PVA_EvbBom', N'ProjectNo') IS NULL ALTER TABLE dbo.PVA_EvbBom ADD ProjectNo NVARCHAR(50) NULL",
                "IF COL_LENGTH(N'dbo.PVA_EvbBom', N'Pcba') IS NULL ALTER TABLE dbo.PVA_EvbBom ADD Pcba NVARCHAR(80) NULL",
                "IF COL_LENGTH(N'dbo.PVA_EvbBom', N'PcbaVersion') IS NULL ALTER TABLE dbo.PVA_EvbBom ADD PcbaVersion NVARCHAR(50) NULL",
                "IF COL_LENGTH(N'dbo.PVA_EvbBom', N'TopPn') IS NULL ALTER TABLE dbo.PVA_EvbBom ADD TopPn NVARCHAR(50) NULL",
                "IF COL_LENGTH(N'dbo.PVA_EvbBom', N'ParentPn') IS NULL ALTER TABLE dbo.PVA_EvbBom ADD ParentPn NVARCHAR(50) NULL",
                "IF COL_LENGTH(N'dbo.PVA_EvbBom', N'Rev') IS NULL ALTER TABLE dbo.PVA_EvbBom ADD Rev NVARCHAR(50) NULL",
                "IF COL_LENGTH(N'dbo.PVA_EvbBom', N'OwnerName') IS NULL ALTER TABLE dbo.PVA_EvbBom ADD OwnerName NVARCHAR(100) NULL",
                "IF COL_LENGTH(N'dbo.PVA_EvbBom', N'PartType') IS NULL ALTER TABLE dbo.PVA_EvbBom ADD PartType NVARCHAR(200) NULL",
                "IF COL_LENGTH(N'dbo.PVA_EvbBom', N'Description') IS NULL ALTER TABLE dbo.PVA_EvbBom ADD Description NVARCHAR(500) NULL",
                "IF COL_LENGTH(N'dbo.PVA_EvbBom', N'QtyBom') IS NULL ALTER TABLE dbo.PVA_EvbBom ADD QtyBom DECIMAL(18, 6) NULL",
                "IF COL_LENGTH(N'dbo.PVA_EvbBom', N'ScrapRate') IS NULL ALTER TABLE dbo.PVA_EvbBom ADD ScrapRate DECIMAL(18, 6) NULL",
                "IF COL_LENGTH(N'dbo.PVA_EvbBom', N'Supplier') IS NULL ALTER TABLE dbo.PVA_EvbBom ADD Supplier NVARCHAR(2000) NULL",
                "IF COL_LENGTH(N'dbo.PVA_EvbBom', N'Remark') IS NULL ALTER TABLE dbo.PVA_EvbBom ADD Remark NVARCHAR(500) NULL",
                "IF COL_LENGTH(N'dbo.PVA_EvbBom', N'AlternateGroup') IS NULL ALTER TABLE dbo.PVA_EvbBom ADD AlternateGroup NVARCHAR(50) NULL",
                "IF COL_LENGTH(N'dbo.PVA_EvbBom', N'Priority') IS NULL ALTER TABLE dbo.PVA_EvbBom ADD Priority NVARCHAR(20) NULL",
                "IF COL_LENGTH(N'dbo.PVA_EvbBom', N'MaterialPhase') IS NULL ALTER TABLE dbo.PVA_EvbBom ADD MaterialPhase NVARCHAR(50) NULL",
                "IF COL_LENGTH(N'dbo.PVA_EvbBom', N'MonthSort') IS NULL ALTER TABLE dbo.PVA_EvbBom ADD MonthSort INT NULL",
                "IF COL_LENGTH(N'dbo.PVA_EvbBom', N'MonthLabel') IS NULL ALTER TABLE dbo.PVA_EvbBom ADD MonthLabel NVARCHAR(20) NULL",
                "IF COL_LENGTH(N'dbo.PVA_EvbBom', N'MonthQty') IS NULL ALTER TABLE dbo.PVA_EvbBom ADD MonthQty DECIMAL(18, 4) NULL",
                "IF COL_LENGTH(N'dbo.PVA_EvbBom', N'SixMonthDemand') IS NULL ALTER TABLE dbo.PVA_EvbBom ADD SixMonthDemand DECIMAL(18, 4) NULL",
                "IF COL_LENGTH(N'dbo.PVA_EvbBom', N'UploadProjectName') IS NULL ALTER TABLE dbo.PVA_EvbBom ADD UploadProjectName NVARCHAR(200) NULL",
                "IF COL_LENGTH(N'dbo.PVA_EvbBom', N'UploadMc') IS NULL ALTER TABLE dbo.PVA_EvbBom ADD UploadMc NVARCHAR(50) NULL",
                "IF COL_LENGTH(N'dbo.PVA_EvbBom', N'ProjectName') IS NULL ALTER TABLE dbo.PVA_EvbBom ADD ProjectName NVARCHAR(200) NULL",
                "IF COL_LENGTH(N'dbo.PVA_EvbBom', N'Mc') IS NULL ALTER TABLE dbo.PVA_EvbBom ADD Mc NVARCHAR(50) NULL"
        };
        for (String sql : alters) {
            try {
                jdbcTemplate.execute(sql);
            } catch (Exception e) {
                log.warn("ensure EVB BOM column skipped: {}", e.getMessage());
            }
        }
    }

    private void normalizeEvbBomRows(TableSpec spec, List<Object[]> rows) {
        int projectNoIdx = colIndex(spec, "ProjectNo");
        int projectNameIdx = colIndex(spec, "ProjectName");
        int mcIdx = colIndex(spec, "Mc");
        int materialIdx = colIndex(spec, "MaterialNo");
        Map<String, String> nameByNo = loadProjectNameAliases();
        Map<String, String> mcByNo = loadProjectMcByNo();
        for (Object[] row : rows) {
            if (row == null) {
                continue;
            }
            if (materialIdx >= 0 && materialIdx < row.length && row[materialIdx] != null) {
                row[materialIdx] = CellValues.normalizePartNo(String.valueOf(row[materialIdx]));
            }
            String projectNo = cellText(row, projectNoIdx);
            if (projectNo.isEmpty()) {
                continue;
            }
            if (projectNameIdx >= 0 && projectNameIdx < row.length) {
                String name = nameByNo.get(projectNo);
                if (name != null && !name.isEmpty()) {
                    row[projectNameIdx] = name;
                }
            }
            if (mcIdx >= 0 && mcIdx < row.length) {
                String mc = mcByNo.get(projectNo);
                if (mc != null && !mc.isEmpty()) {
                    row[mcIdx] = mc;
                }
            }
        }
    }

    private Map<String, String> loadProjectMcByNo() {
        Map<String, String> map = new HashMap<String, String>();
        if (!tableExists("PVA_ProjectList")) {
            return map;
        }
        try {
            List<Map<String, Object>> list = jdbcTemplate.queryForList(
                    "SELECT ProjectNo, ProjectCode, Mc FROM dbo.PVA_ProjectList");
            for (Map<String, Object> row : list) {
                String mc = stringOrEmpty(row.get("Mc"));
                if (mc.isEmpty()) {
                    continue;
                }
                putAlias(map, stringOrEmpty(row.get("ProjectNo")), mc);
                putAlias(map, stringOrEmpty(row.get("ProjectCode")), mc);
            }
        } catch (Exception e) {
            log.warn("load project MC by no skipped: {}", e.getMessage());
        }
        return map;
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

    private void normalizeImportDecimals(TableSpec spec, List<Object[]> rows) {
        for (Object[] row : rows) {
            for (int i = 0; i < spec.getColumns().size(); i++) {
                ColumnDef col = spec.getColumns().get(i);
                if (col.getType() != ColumnType.DECIMAL) {
                    continue;
                }
                if (!(row[i] instanceof BigDecimal)) {
                    continue;
                }
                int scale = PvaBulkData.decimalScaleForColumn(col.getDbColumn());
                int precision = PvaBulkData.decimalPrecision(col.getDbColumn());
                if ("opo".equals(spec.getKey())) {
                    row[i] = keepDecimal((BigDecimal) row[i], precision, scale);
                } else {
                    row[i] = fitDecimal((BigDecimal) row[i], precision, scale);
                }
            }
        }
    }

    /** 小数位不超过列标度时原样保留，不补零、不四舍五入。 */
    static BigDecimal keepDecimal(BigDecimal value, int precision, int scale) {
        if (value == null) {
            return null;
        }
        BigDecimal normalized = value;
        if (normalized.scale() > scale) {
            normalized = normalized.setScale(scale, RoundingMode.HALF_UP);
        }
        int maxIntDigits = precision - scale;
        if (normalized.abs().compareTo(BigDecimal.TEN.pow(maxIntDigits)) >= 0) {
            return null;
        }
        return normalized;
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
        if (!named.rows.isEmpty() || !spec.hasSheetName() || spec.isSheetNamePrefixPattern()) {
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
            if (spec.isExcludedSheet(sheet.getSheetName())) {
                log.info("{} sheet={} skipped (excluded)",
                        spec.getTableName(), sheet.getSheetName());
                continue;
            }
            if (enforceSheetName && spec.hasSheetName() && !spec.matchesSheet(sheet.getSheetName())) {
                if (sheetTotal > 1 || spec.isSheetNamePrefixPattern()) {
                    log.info("{} sheet={} skipped (name filter {})",
                            spec.getTableName(), sheet.getSheetName(), spec.getSheetName());
                    continue;
                }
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
                    ColumnDef col = spec.getColumns().get(c);
                    Object v;
                    if (useOpoStyleDateParse(spec) && col.getType() == ColumnType.DATE) {
                        v = OpoExcelDates.parse(CellValues.displayCellText(row.getCell(colIndex[c])));
                    } else {
                        v = CellValues.read(row.getCell(colIndex[c]), col.getType());
                    }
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

    private static final Set<String> WIP_IMPORT_PLANTS = new HashSet<String>(
            Arrays.asList("1000", "5000"));

    /** WIP 只保留工厂 1000、5000。 */
    private List<Object[]> filterWipImportRows(TableSpec spec, List<Object[]> rows) {
        int plantIdx = colIndex(spec, "Plant");
        if (plantIdx < 0 || rows == null || rows.isEmpty()) {
            return rows;
        }
        List<Object[]> kept = new ArrayList<Object[]>();
        int skipped = 0;
        for (Object[] row : rows) {
            if (row == null) {
                continue;
            }
            String plant = normalizePlantCode(cellText(row, plantIdx));
            if (!WIP_IMPORT_PLANTS.contains(plant)) {
                skipped++;
                continue;
            }
            kept.add(row);
        }
        if (skipped > 0) {
            log.info("{} 跳过非 1000/5000 工厂行: {} 条，保留 {} 条",
                    spec.getLabel(), Integer.valueOf(skipped), Integer.valueOf(kept.size()));
        }
        return kept;
    }

    /** DO 工单末行合计等：订单号为空或含「合计」不入库。 */
    private List<Object[]> dropDoWipSummaryRows(TableSpec spec, List<Object[]> rows) {
        int orderIdx = colIndex(spec, "OrderNo");
        int descIdx = colIndex(spec, "Description");
        if (orderIdx < 0 || rows == null || rows.isEmpty()) {
            return rows;
        }
        List<Object[]> kept = new ArrayList<Object[]>();
        int skipped = 0;
        for (Object[] row : rows) {
            if (row == null) {
                continue;
            }
            String order = cellText(row, orderIdx);
            String desc = descIdx >= 0 ? cellText(row, descIdx) : "";
            if (order.isEmpty() || order.contains("合计") || desc.contains("合计")) {
                skipped++;
                continue;
            }
            kept.add(row);
        }
        if (skipped > 0) {
            log.info("{} 跳过合计/无订单行: {} 条，保留 {} 条",
                    spec.getLabel(), Integer.valueOf(skipped), Integer.valueOf(kept.size()));
        }
        return kept;
    }

    private static String normalizePlantCode(String raw) {
        if (raw == null) {
            return "";
        }
        String text = raw.trim().replace(".", "");
        if (text.length() >= 4) {
            return text.substring(0, 4);
        }
        return text;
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

    /**
     * 公盘 SAP 库存/主数据：物料号去掉 {@code #A}/{@code #B} 等版次后缀，
     * {@code 280-0051#A} 写成 {@code 280-0051}。库存按工厂+料号+库位合并数量；主数据同料号留一行。
     */
    private List<Object[]> stripSapMaterialRevisionSuffix(TableSpec spec, List<Object[]> rows) {
        int mat = colIndex(spec, "MaterialNo");
        if (mat < 0 || rows == null || rows.isEmpty()) {
            return rows;
        }
        int stripped = 0;
        for (Object[] row : rows) {
            if (row == null || mat >= row.length) {
                continue;
            }
            String raw = cellText(row, mat);
            String clean = CellValues.stripRevisionSuffix(raw).trim();
            if (!clean.equals(raw)) {
                stripped++;
            }
            row[mat] = clean.isEmpty() ? null : clean;
        }
        List<Object[]> out;
        if ("sapInventory".equals(spec.getKey())) {
            out = mergeSapInventoryAfterStrip(spec, rows);
        } else {
            out = dedupeMaterialMasterAfterStrip(spec, rows);
        }
        if (stripped > 0 || out.size() != rows.size()) {
            log.info("{} 去掉物料号#后缀: {} 条，合并后 {} 条",
                    spec.getLabel(), Integer.valueOf(stripped), Integer.valueOf(out.size()));
        }
        return out;
    }

    private List<Object[]> mergeSapInventoryAfterStrip(TableSpec spec, List<Object[]> rows) {
        int plant = colIndex(spec, "Plant");
        int mat = colIndex(spec, "MaterialNo");
        int storage = colIndex(spec, "StorageLocation");
        Map<String, Object[]> merged = new LinkedHashMap<String, Object[]>();
        for (Object[] row : rows) {
            if (row == null) {
                continue;
            }
            String key = cellText(row, plant) + "\t" + cellText(row, mat) + "\t" + cellText(row, storage);
            Object[] exist = merged.get(key);
            if (exist == null) {
                merged.put(key, row);
                continue;
            }
            for (int c = 0; c < spec.getColumns().size() && c < exist.length && c < row.length; c++) {
                ColumnDef col = spec.getColumns().get(c);
                if (col.getType() == ColumnType.DECIMAL && !"UnitPrice".equals(col.getDbColumn())) {
                    exist[c] = addDecimal(exist[c], row[c]);
                } else if (isBlankCell(exist[c]) && !isBlankCell(row[c])) {
                    exist[c] = row[c];
                }
            }
        }
        return new ArrayList<Object[]>(merged.values());
    }

    private List<Object[]> dedupeMaterialMasterAfterStrip(TableSpec spec, List<Object[]> rows) {
        int mat = colIndex(spec, "MaterialNo");
        Map<String, Object[]> kept = new LinkedHashMap<String, Object[]>();
        for (Object[] row : rows) {
            if (row == null) {
                continue;
            }
            String pn = cellText(row, mat);
            if (pn.isEmpty()) {
                continue;
            }
            String key = pn.toUpperCase(Locale.ROOT);
            if (!kept.containsKey(key)) {
                kept.put(key, row);
            }
        }
        return new ArrayList<Object[]>(kept.values());
    }

    private static boolean isBlankCell(Object value) {
        return value == null || String.valueOf(value).trim().isEmpty();
    }

    private static Object addDecimal(Object a, Object b) {
        java.math.BigDecimal left = toDecimal(a);
        java.math.BigDecimal right = toDecimal(b);
        if (left == null) {
            return right;
        }
        if (right == null) {
            return left;
        }
        return left.add(right);
    }

    private static java.math.BigDecimal toDecimal(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof java.math.BigDecimal) {
            return (java.math.BigDecimal) value;
        }
        if (value instanceof Number) {
            return java.math.BigDecimal.valueOf(((Number) value).doubleValue());
        }
        String text = String.valueOf(value).trim().replace(",", "");
        if (text.isEmpty()) {
            return null;
        }
        try {
            return new java.math.BigDecimal(text);
        } catch (NumberFormatException ex) {
            return null;
        }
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

    /** 项目清单 Excel 无「项目号」列；入库后 ProjectNo = 代码，供库存/OPO 等沿用 ProjectNo 匹配。 */
    private void syncProjectListProjectNoFromCode() {
        jdbcTemplate.update(
                "UPDATE dbo.PVA_ProjectList SET ProjectNo = LTRIM(RTRIM(ISNULL(ProjectCode, N''))) "
                        + "WHERE NULLIF(LTRIM(RTRIM(ISNULL(ProjectCode, N''))), N'') IS NOT NULL");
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
        if ("evbBom".equals(tableKey)) {
            return exportEvbBomWide(null, false);
        }
        TableSpec spec = PvaTableRegistry.require(tableKey);
        return writeExport(spec, spec.getColumns(), null, false);
    }

    public byte[] exportTable(String tableKey, String versionNo) throws Exception {
        TableSpec spec = PvaTableRegistry.require(tableKey);
        if (!tableExists(spec.getTableName())) {
            throw new IllegalArgumentException("表不存在：" + spec.getTableName());
        }
        if ("evbBom".equals(tableKey)) {
            if (versionNo == null || versionNo.trim().isEmpty()) {
                throw new IllegalArgumentException("请选择要导出的版本号");
            }
            return exportEvbBomWide(versionNo.trim(), true);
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

    /**
     * 库里已有研发物料消耗、但没有留下原文件时，按物耗页的表头行（第 2 行）回写一份 Excel。
     */
    public byte[] exportRdConsumeForMaterialCost(String versionNo) throws Exception {
        String version = RdConsumeOriginalStore.requireVersion(versionNo);
        TableSpec spec = PvaTableRegistry.require("rdConsume");
        if (!tableExists(spec.getTableName())) {
            throw new IllegalArgumentException("表不存在：" + spec.getTableName());
        }
        List<ColumnDef> cols = existingSpecColumns(spec);
        if (cols.isEmpty()) {
            throw new IllegalArgumentException("库表列与模板对不上：" + spec.getTableName());
        }
        return writeExport(spec, cols, version, true, 1);
    }

    private static final String[] EVB_EXPORT_FIXED_HEADERS = {
            "项目号", "PCBA", "PCBA 版本", "Top PN", "Parent PN", "Innolight P/N", "Rev.", "Owner",
            "Part Type", "Description", "Qty", "报废率", "Suppier", "Remark", "AlternateGroup",
            "Priority", "Material Phase", "需求用量"
    };

    private static final String[] EVB_EXPORT_FIXED_COLS = {
            "ProjectNo", "Pcba", "PcbaVersion", "TopPn", "ParentPn", "MaterialNo", "Rev", "OwnerName",
            "PartType", "Description", "QtyBom", "ScrapRate", "Supplier", "Remark", "AlternateGroup",
            "Priority", "MaterialPhase", "DemandQty"
    };

    /** 库内导出：竖存月份还原为与上传一致的宽表（动态月份列 + Total + 项目名称 + MC）。 */
    private byte[] exportEvbBomWide(String versionNo, boolean withData) throws Exception {
        ensureBomDemandTables();
        List<Map<String, Object>> dbRows = new ArrayList<Map<String, Object>>();
        if (withData) {
            dbRows = jdbcTemplate.queryForList(
                    "SELECT * FROM dbo.PVA_EvbBom WHERE VersionNo = ? ORDER BY SourceRowNo, MonthSort",
                    versionNo);
            if (dbRows.isEmpty()) {
                throw new IllegalArgumentException("该版本无 EVB BOM 数据：" + versionNo);
            }
        }
        java.util.TreeMap<Integer, String> monthOrder = new java.util.TreeMap<Integer, String>();
        for (Map<String, Object> row : dbRows) {
            Integer sort = intObj(row.get("MonthSort"));
            String label = stringOrEmpty(row.get("MonthLabel"));
            if (sort != null && sort.intValue() > 0 && !label.isEmpty()) {
                monthOrder.putIfAbsent(sort, label);
            }
        }
        if (monthOrder.isEmpty() && !withData) {
            monthOrder.put(1, "9月");
            monthOrder.put(2, "10月");
            monthOrder.put(3, "11月");
            monthOrder.put(4, "12月");
            monthOrder.put(5, "1月");
            monthOrder.put(6, "2月");
            monthOrder.put(7, "3月");
            monthOrder.put(8, "4月");
        }
        java.util.LinkedHashMap<Integer, EvbWideRow> grouped = new java.util.LinkedHashMap<Integer, EvbWideRow>();
        for (Map<String, Object> row : dbRows) {
            Integer sourceRow = intObj(row.get("SourceRowNo"));
            if (sourceRow == null) {
                continue;
            }
            EvbWideRow wide = grouped.get(sourceRow);
            if (wide == null) {
                wide = new EvbWideRow();
                wide.fixedValues = new Object[EVB_EXPORT_FIXED_COLS.length];
                for (int i = 0; i < EVB_EXPORT_FIXED_COLS.length; i++) {
                    wide.fixedValues[i] = row.get(EVB_EXPORT_FIXED_COLS[i]);
                }
                wide.total = row.get("SixMonthDemand");
                wide.projectName = firstNonEmptyStr(row.get("ProjectName"), row.get("UploadProjectName"));
                wide.mc = firstNonEmptyStr(row.get("Mc"), row.get("UploadMc"));
                grouped.put(sourceRow, wide);
            }
            Integer sort = intObj(row.get("MonthSort"));
            if (sort != null && sort.intValue() > 0) {
                wide.monthQty.put(sort, row.get("MonthQty"));
                if (!stringOrEmpty(row.get("MonthLabel")).isEmpty()) {
                    monthOrder.putIfAbsent(sort, stringOrEmpty(row.get("MonthLabel")));
                }
            }
        }
        SXSSFWorkbook workbook = new SXSSFWorkbook(200);
        try {
            Sheet sheet = workbook.createSheet("EVB BOM");
            Row header = sheet.createRow(0);
            int col = 0;
            for (String h : EVB_EXPORT_FIXED_HEADERS) {
                header.createCell(col++).setCellValue(h);
            }
            for (String monthLabel : monthOrder.values()) {
                header.createCell(col++).setCellValue(monthLabel);
            }
            header.createCell(col++).setCellValue("Total");
            header.createCell(col++).setCellValue("项目名称");
            header.createCell(col).setCellValue("MC");
            int rowNum = 1;
            for (EvbWideRow wide : grouped.values()) {
                Row out = sheet.createRow(rowNum++);
                int c = 0;
                for (Object v : wide.fixedValues) {
                    setExportCell(out.createCell(c++), v);
                }
                for (Integer sort : monthOrder.keySet()) {
                    setExportCell(out.createCell(c++), wide.monthQty.get(sort));
                }
                setExportCell(out.createCell(c++), wide.total);
                setExportCell(out.createCell(c++), wide.projectName);
                setExportCell(out.createCell(c), wide.mc);
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            workbook.write(out);
            return out.toByteArray();
        } finally {
            workbook.dispose();
            workbook.close();
        }
    }

    private static Integer intObj(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number) {
            return Integer.valueOf(((Number) value).intValue());
        }
        try {
            return Integer.valueOf(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String firstNonEmptyStr(Object a, Object b) {
        String sa = a == null ? "" : String.valueOf(a).trim();
        if (!sa.isEmpty()) {
            return sa;
        }
        return b == null ? "" : String.valueOf(b).trim();
    }

    private static final class EvbWideRow {
        Object[] fixedValues;
        java.util.Map<Integer, Object> monthQty = new java.util.HashMap<Integer, Object>();
        Object total;
        String projectName = "";
        String mc = "";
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
        Map<String, String[]> prevByMat = buildInventoryPrevByMaterial(version, rows);
        applyInventoryProjectMatch(rows, prevByMat, bundle.bomEvbByMat, bundle.prByMat, bundle.projectList,
                null, null);
        Map<String, String[]> mtrByMat = loadMtrProjectsForRows(unmatchedMaterialRows(rows));
        applyInventoryProjectMatch(rows, prevByMat, bundle.bomEvbByMat, bundle.prByMat, bundle.projectList,
                mtrByMat, null);
    }

    /** 导出/查询：库内为空的栏位按版本逐月向前匹配，直到取到非空值（与导入 SQL 拷贝语义一致）。 */
    public void fillInventoryCarryFieldsFromPrev(List<Map<String, Object>> rows, String version) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        if (version == null || !tableExists("PVA_RdInventory")) {
            return;
        }
        List<String> prevChain = listPreviousMonthVersions(version, INVENTORY_CARRY_LOOKBACK_MONTHS);
        if (prevChain.isEmpty()) {
            return;
        }
        Map<String, Map<String, Map<String, Object>>> indexByVersion =
                new LinkedHashMap<String, Map<String, Map<String, Object>>>();
        for (String prevVer : prevChain) {
            Map<String, Map<String, Object>> idx = loadInventoryPrevCarryIndex(prevVer, rows);
            if (!idx.isEmpty()) {
                indexByVersion.put(prevVer, idx);
            }
        }
        if (indexByVersion.isEmpty()) {
            return;
        }
        for (Map<String, Object> row : rows) {
            if (!exportText(firstMap(row, "LastSubmitUser", "提交人")).isEmpty()) {
                continue;
            }
            String auxKey = inventoryCarryAuxKey(row);
            if (auxKey.isEmpty()) {
                continue;
            }
            for (String dbCol : INVENTORY_CARRY_DB_COLUMNS) {
                String label = INVENTORY_CARRY_DISPLAY_KEYS.get(dbCol);
                carryFieldFromPrevChain(row, indexByVersion, prevChain, auxKey, dbCol, label);
            }
        }
    }

    private static String inventoryCarryAuxKey(Map<String, Object> row) {
        String auxKey = exportText(firstMap(row, "AuxKey", "辅助列"));
        if (auxKey.isEmpty()) {
            auxKey = exportText(firstMap(row, "Plant", "工厂"))
                    + exportText(firstMap(row, "MaterialNo", "物料号"));
        }
        return auxKey;
    }

    private static void carryFieldFromPrevChain(Map<String, Object> row,
                                                Map<String, Map<String, Map<String, Object>>> indexByVersion,
                                                List<String> prevChain, String auxKey,
                                                String dbKey, String displayKey) {
        if (!isBlankExportField(row.get(dbKey)) || !isBlankExportField(row.get(displayKey))) {
            return;
        }
        for (String prevVer : prevChain) {
            Map<String, Map<String, Object>> idx = indexByVersion.get(prevVer);
            if (idx == null) {
                continue;
            }
            Map<String, Object> hit = idx.get(auxKey);
            if (hit == null) {
                continue;
            }
            Object value = resolveInventoryCarryValue(hit, dbKey, displayKey);
            if (!isBlankExportField(value)) {
                row.put(dbKey, value);
                if (displayKey != null && !displayKey.isEmpty()) {
                    row.put(displayKey, value);
                }
                return;
            }
        }
    }

    private static Object resolveInventoryCarryValue(Map<String, Object> hit, String dbKey, String displayKey) {
        Object value = firstMap(hit, dbKey, displayKey);
        if (!isBlankExportField(value)) {
            return value;
        }
        if ("PrevConsumeRule".equals(dbKey)) {
            return firstMap(hit, "ConsumeRule", "消耗规则");
        }
        return value;
    }

    private static String inventoryCarrySelectColumnsSql() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < INVENTORY_CARRY_DB_COLUMNS.length; i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(INVENTORY_CARRY_DB_COLUMNS[i]);
        }
        return sb.toString();
    }

    private static String inventoryCarryUpdateSetSql() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < INVENTORY_CARRY_DB_COLUMNS.length; i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(INVENTORY_CARRY_DB_COLUMNS[i]).append(" = ?");
        }
        return sb.toString();
    }

    private List<String> listPreviousMonthVersions(String version, int maxMonths) {
        List<String> chain = new ArrayList<String>();
        if (version == null || version.trim().isEmpty() || maxMonths <= 0) {
            return chain;
        }
        String cur = version.trim();
        for (int i = 0; i < maxMonths; i++) {
            cur = previousMonthVersion(cur);
            if (cur == null || cur.isEmpty()) {
                break;
            }
            chain.add(cur);
        }
        return chain;
    }

    private Map<String, Map<String, Object>> loadInventoryPrevCarryIndex(String prevVersion,
                                                                         List<Map<String, Object>> scopeRows) {
        Set<String> auxKeys = new LinkedHashSet<String>();
        if (scopeRows != null) {
            for (Map<String, Object> row : scopeRows) {
                String auxKey = exportText(firstMap(row, "AuxKey", "辅助列"));
                if (auxKey.isEmpty()) {
                    auxKey = exportText(firstMap(row, "Plant", "工厂"))
                            + exportText(firstMap(row, "MaterialNo", "物料号"));
                }
                if (!auxKey.isEmpty()) {
                    auxKeys.add(auxKey);
                }
            }
        }
        String cols = "AuxKey, Plant, MaterialNo, Remark, ConsumeRemark, MaterialBelong, Advice, SharedType, "
                + "ConsumeRule, PrevConsumeRule";
        List<Map<String, Object>> prevRows;
        if (auxKeys.isEmpty()) {
            prevRows = jdbcTemplate.queryForList(
                    "SELECT " + cols + " FROM dbo.PVA_RdInventory WITH (NOLOCK) WHERE VersionNo = ?",
                    prevVersion);
        } else {
            prevRows = new ArrayList<Map<String, Object>>();
            List<String> keys = new ArrayList<String>(auxKeys);
            int batch = 400;
            for (int i = 0; i < keys.size(); i += batch) {
                int end = Math.min(i + batch, keys.size());
                StringBuilder sql = new StringBuilder(
                        "SELECT " + cols + " FROM dbo.PVA_RdInventory WITH (NOLOCK) "
                                + "WHERE VersionNo = ? AND AuxKey IN (");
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
                    args.add(keys.get(j));
                }
                prevRows.addAll(jdbcTemplate.queryForList(sql.toString(), args.toArray()));
            }
        }
        Map<String, Map<String, Object>> index = new HashMap<String, Map<String, Object>>();
        for (Map<String, Object> row : prevRows) {
            String auxKey = exportText(firstMap(row, "AuxKey", "辅助列"));
            if (auxKey.isEmpty()) {
                auxKey = exportText(firstMap(row, "Plant", "工厂"))
                        + exportText(firstMap(row, "MaterialNo", "物料号"));
            }
            if (!auxKey.isEmpty()) {
                index.putIfAbsent(auxKey, row);
            }
        }
        return index;
    }

    private static void copyIfBlank(Map<String, Object> target, Map<String, Object> source,
                                    String dbKey, String displayKey) {
        if (isBlankExportField(target.get(dbKey)) && isBlankExportField(target.get(displayKey))) {
            Object value = firstMap(source, dbKey, displayKey);
            if (!isBlankExportField(value)) {
                target.put(dbKey, value);
                target.put(displayKey, value);
            }
        }
    }

    private static boolean isBlankExportField(Object value) {
        String text = exportText(value);
        return text.isEmpty() || "NA".equalsIgnoreCase(text);
    }

    public void clearProjectMatchCache() {
        inventoryProjectBundles.clear();
        opoProjectBundles.clear();
    }

    private static final class InventoryProjectBundle {
        Map<String, String[]> prevByAuxKey;
        Map<String, String[]> prevByPoLine;
        Map<String, List<PrLineCandidate>> prByPrLine;
        Map<String, String[]> bomEvbByMat;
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
        bundle.bomEvbByMat = loadBomEvbProjectByMaxDemand(version);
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
        bundle.prevByAuxKey = buildOpoPrevByAuxB(version);
        bundle.prevByPoLine = buildOpoPrevByPoLine(version);
        bundle.prByPrLine = loadPrProjectByPrLine(version);
        opoProjectBundles.put(key, bundle);
        return bundle;
    }

    /** 辅助列 B：公司代码 + 物料号（与导入 AuxKeyB 一致）。 */
    private static String opoAuxBKey(Map<String, Object> row) {
        if (row == null) {
            return "";
        }
        String mat = exportText(firstMap(row, "MaterialNo", "物料号"));
        String stored = exportText(firstMap(row, "AuxKeyB", "辅助列B"));
        String company = exportText(firstMap(row, "CompanyCode", "公司代码"));
        String computed = company + mat;
        if (!computed.isEmpty()) {
            if (stored.isEmpty() || stored.equals(mat)) {
                return computed;
            }
        }
        return stored.isEmpty() ? computed : stored;
    }

    /** 采购订单 + 物料号 + 行项目（与上月 OPO 行对齐）。 */
    static String opoLineKey(String purchaseOrder, String materialNo, String itemNo) {
        String po = exportText(purchaseOrder);
        String mat = exportText(materialNo);
        if (po.isEmpty() || mat.isEmpty()) {
            return "";
        }
        return po + "\u0001" + mat + "\u0001" + exportText(itemNo);
    }

    private Map<String, String[]> buildInventoryPrevByMaterial(String version,
                                                               List<Map<String, Object>> scopeRows) {
        String prev = version == null ? null : previousMonthVersion(version);
        if (prev == null || !tableExists("PVA_RdInventory")) {
            return new HashMap<String, String[]>();
        }
        List<Map<String, Object>> prevRows = queryInventoryPrevRows(prev, scopeRows);
        // 与当月一致：上期也走完整匹配链，避免索引只有 PR/落库残留
        fillInventoryProjectsInMemory(prevRows, prev);
        Map<String, String[]> index = new HashMap<String, String[]>();
        for (Map<String, Object> row : prevRows) {
            String name = exportText(firstMap(row, "ProjectName", "项目"));
            String no = exportText(firstMap(row, "ProjectNo", "项目号"));
            if (isEmptyProject(name, no)) {
                continue;
            }
            String matKey = CellValues.partMatchKey(exportText(firstMap(row, "MaterialNo", "物料号")));
            if (!matKey.isEmpty()) {
                putPreferred(index, matKey, new String[]{name, no}, isProjectManualRow(row));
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
                                            Map<String, String[]> prevByMat,
                                            Map<String, String[]> bomEvbByMat,
                                            Map<String, String[]> prByMat,
                                            Map<String, String[]> projectList,
                                            Map<String, String[]> mtrByMat,
                                            String[] rdCommon) {
        for (Map<String, Object> row : rows) {
            String name = exportText(firstMap(row, "ProjectName", "项目"));
            String no = exportText(firstMap(row, "ProjectNo", "项目号"));
            if (isProjectManualRow(row) && !isEmptyProject(name, no)) {
                String storedDisplayName = name;
                completeInventoryProject(row, name, no, projectList, "库内", true);
                // 网页/Excel 手工改项：列表「项目」与库内 ProjectName 一致（如 TEST），不换成清单长名
                row.put("ProjectName", storedDisplayName);
                row.put("项目", storedDisplayName);
                continue;
            }
            // 仅跳过本轮已匹配行；库内 ProjectName 可能是导入 PR 残留，不能挡住后续规则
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
            String matKey = CellValues.partMatchKey(matRaw);
            String[] hit = null;
            String source = null;
            if (bomEvbByMat != null && !matKey.isEmpty()) {
                hit = usableProjectHit(bomEvbByMat.get(matKey));
                if (hit != null) {
                    source = "BOM/EVB需求";
                }
            }
            if (hit == null && prevByMat != null && !matKey.isEmpty()) {
                hit = usableProjectHit(prevByMat.get(matKey));
                if (hit != null) {
                    source = "上月库存";
                }
            }
            if (hit == null && !matRaw.isEmpty()) {
                hit = usableProjectHit(lookupPrProject(prByMat, matRaw));
                if (hit != null) {
                    source = "PR";
                }
            }
            if (hit == null && mtrByMat != null && !matRaw.isEmpty()) {
                hit = usableProjectHit(lookupMtrProject(mtrByMat, matRaw));
                if (hit != null) {
                    source = "MTR料号";
                }
            }
            // 仍无：仅当显式传入 rdCommon 时落到研发公用（库存链不传）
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
        applyOpoProjectMatch(rows, bundle.prevByAuxKey, bundle.prevByPoLine, bundle.prByPrLine,
                bundle.prByMat, bundle.projectList, null, null);
        Map<String, String[]> mtrByMat = loadMtrProjectsForRows(unmatchedMaterialRows(rows));
        applyOpoProjectMatch(rows, bundle.prevByAuxKey, bundle.prevByPoLine, bundle.prByPrLine,
                bundle.prByMat, bundle.projectList, mtrByMat, bundle.rdCommon);
    }

    private static final String[] OPO_CARRY_DB_COLUMNS = {
            "CancelFlag", "McRemark", "PurchaseReply"
    };

    private static final Map<String, String> OPO_CARRY_DISPLAY_KEYS;
    static {
        Map<String, String> map = new LinkedHashMap<String, String>();
        map.put("CancelFlag", "是否取消");
        map.put("McRemark", "备注");
        map.put("PurchaseReply", "采购回复");
        OPO_CARRY_DISPLAY_KEYS = Collections.unmodifiableMap(map);
    }

    /**
     * 传 OPO 表后：提交人为空时，是否取消 / 备注 / 采购回复仍空则按 PO+料号+行项目逐月向前取非空并写回。
     * 提交人已有值时保留当月，包括故意留空。
     */
    public void persistOpoCarryFieldsOnImport(String version) {
        if (version == null || version.trim().isEmpty() || !tableExists("PVA_Opo")) {
            return;
        }
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT CompanyCode, PurchaseOrder, MaterialNo, ItemNo, CancelFlag, McRemark, PurchaseReply "
                        + "FROM dbo.PVA_Opo WITH (NOLOCK) "
                        + "WHERE VersionNo = ? "
                        + "AND NULLIF(LTRIM(RTRIM(ISNULL(LastSubmitUser, N''))), N'') IS NULL",
                version.trim());
        batchPersistOpoCarryRows(rows, version.trim());
    }

    /** Excel「全部提交」mark-all 前：仅本次导出行、提交人为空时把 OPO 备注类往月带出写库。 */
    public void persistOpoCarryForExportStamp(String mc, String version) {
        if (version == null || version.trim().isEmpty() || !tableExists("PVA_Opo")
                || !tableExists("PVA_OpoExportStamp")) {
            return;
        }
        String mcTrim = mc == null ? "" : mc.trim();
        String ver = version.trim();
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT o.CompanyCode, o.PurchaseOrder, o.MaterialNo, o.ItemNo, o.CancelFlag, o.McRemark, o.PurchaseReply "
                        + "FROM dbo.PVA_Opo o WITH (NOLOCK) "
                        + "INNER JOIN dbo.PVA_OpoExportStamp s WITH (NOLOCK) ON "
                        + "s.VersionNo = o.VersionNo "
                        + "AND LTRIM(RTRIM(ISNULL(s.CompanyCode, N''))) = LTRIM(RTRIM(ISNULL(o.CompanyCode, N''))) "
                        + "AND LTRIM(RTRIM(ISNULL(s.PurchaseOrder, N''))) = LTRIM(RTRIM(ISNULL(o.PurchaseOrder, N''))) "
                        + "AND LTRIM(RTRIM(ISNULL(s.ItemNo, N''))) = LTRIM(RTRIM(ISNULL(o.ItemNo, N''))) "
                        + "AND LTRIM(RTRIM(ISNULL(s.MaterialNo, N''))) = LTRIM(RTRIM(ISNULL(o.MaterialNo, N''))) "
                        + "WHERE o.VersionNo = ? AND s.VersionNo = ? AND s.Mc = ? "
                        + "AND NULLIF(LTRIM(RTRIM(ISNULL(o.LastSubmitUser, N''))), N'') IS NULL",
                ver, ver, mcTrim);
        batchPersistOpoCarryRows(rows, ver);
    }

    private void batchPersistOpoCarryRows(List<Map<String, Object>> rows, String version) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        List<Map<String, String>> before = snapshotOpoCarry(rows);
        fillOpoCarryFieldsFromPrev(rows, version);
        List<Object[]> batch = new ArrayList<Object[]>();
        for (int i = 0; i < rows.size(); i++) {
            Map<String, Object> row = rows.get(i);
            if (!opoCarryChanged(before.get(i), row)) {
                continue;
            }
            Object[] args = new Object[OPO_CARRY_DB_COLUMNS.length + 5];
            int ai = 0;
            for (String col : OPO_CARRY_DB_COLUMNS) {
                args[ai++] = blankToNull(exportText(row.get(col)));
            }
            args[ai++] = version;
            args[ai++] = exportText(row.get("CompanyCode"));
            args[ai++] = exportText(row.get("PurchaseOrder"));
            args[ai++] = exportText(row.get("MaterialNo"));
            args[ai] = exportText(row.get("ItemNo"));
            batch.add(args);
        }
        if (batch.isEmpty()) {
            return;
        }
        jdbcTemplate.batchUpdate(
                "UPDATE dbo.PVA_Opo SET "
                        + "CancelFlag = ?, McRemark = ?, PurchaseReply = ? "
                        + "WHERE VersionNo = ? "
                        + "AND LTRIM(RTRIM(ISNULL(CompanyCode, N''))) = ? "
                        + "AND LTRIM(RTRIM(ISNULL(PurchaseOrder, N''))) = ? "
                        + "AND LTRIM(RTRIM(ISNULL(MaterialNo, N''))) = ? "
                        + "AND LTRIM(RTRIM(ISNULL(ItemNo, N''))) = ? "
                        + "AND NULLIF(LTRIM(RTRIM(ISNULL(LastSubmitUser, N''))), N'') IS NULL",
                batch);
        log.info("persist opo carry fields version={} rows={}", version, Integer.valueOf(batch.size()));
    }

    private static List<Map<String, String>> snapshotOpoCarry(List<Map<String, Object>> rows) {
        List<Map<String, String>> out = new ArrayList<Map<String, String>>(rows.size());
        for (Map<String, Object> row : rows) {
            Map<String, String> snap = new LinkedHashMap<String, String>();
            for (String col : OPO_CARRY_DB_COLUMNS) {
                snap.put(col, exportText(row.get(col)));
            }
            out.add(snap);
        }
        return out;
    }

    private static boolean opoCarryChanged(Map<String, String> before, Map<String, Object> after) {
        for (String col : OPO_CARRY_DB_COLUMNS) {
            String was = before.get(col);
            String now = exportText(after.get(col));
            if (was == null) {
                was = "";
            }
            if (!was.equals(now)) {
                return true;
            }
        }
        return false;
    }

    /** 查询/导出：提交人为空时，是否取消、备注、采购回复为空则按 PO+料号+行项目逐月向前带出。 */
    public void fillOpoCarryFieldsFromPrev(List<Map<String, Object>> rows, String version) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        if (version == null || !tableExists("PVA_Opo")) {
            return;
        }
        List<String> prevChain = listPreviousMonthVersions(version, INVENTORY_CARRY_LOOKBACK_MONTHS);
        if (prevChain.isEmpty()) {
            return;
        }
        List<String> oneMonth = new ArrayList<String>(1);
        for (String prevVer : prevChain) {
            if (!opoCarryStillNeeded(rows)) {
                return;
            }
            Map<String, Map<String, Object>> idx = loadOpoPrevMcCarryIndex(prevVer, rows);
            if (idx.isEmpty()) {
                continue;
            }
            Map<String, Map<String, Map<String, Object>>> indexByVersion =
                    new LinkedHashMap<String, Map<String, Map<String, Object>>>();
            indexByVersion.put(prevVer, idx);
            oneMonth.clear();
            oneMonth.add(prevVer);
            for (Map<String, Object> row : rows) {
                if (!exportText(firstMap(row, "LastSubmitUser", "提交人")).isEmpty()) {
                    continue;
                }
                String key = opoLineKey(
                        exportText(firstMap(row, "PurchaseOrder", "采购订单")),
                        exportText(firstMap(row, "MaterialNo", "物料号")),
                        exportText(firstMap(row, "ItemNo", "行项目号")));
                if (key.isEmpty()) {
                    continue;
                }
                for (String dbCol : OPO_CARRY_DB_COLUMNS) {
                    carryFieldFromPrevChain(row, indexByVersion, oneMonth, key, dbCol,
                            OPO_CARRY_DISPLAY_KEYS.get(dbCol));
                }
            }
        }
    }

    private static boolean opoCarryStillNeeded(List<Map<String, Object>> rows) {
        for (Map<String, Object> row : rows) {
            if (!exportText(firstMap(row, "LastSubmitUser", "提交人")).isEmpty()) {
                continue;
            }
            for (String dbCol : OPO_CARRY_DB_COLUMNS) {
                String label = OPO_CARRY_DISPLAY_KEYS.get(dbCol);
                if (isBlankExportField(row.get(dbCol)) && isBlankExportField(row.get(label))) {
                    return true;
                }
            }
        }
        return false;
    }

    private Map<String, Map<String, Object>> loadOpoPrevMcCarryIndex(String prevVersion,
                                                                     List<Map<String, Object>> scopeRows) {
        Set<String> lineKeys = new LinkedHashSet<String>();
        if (scopeRows != null) {
            for (Map<String, Object> row : scopeRows) {
                String key = opoLineKey(
                        exportText(firstMap(row, "PurchaseOrder", "采购订单")),
                        exportText(firstMap(row, "MaterialNo", "物料号")),
                        exportText(firstMap(row, "ItemNo", "行项目号")));
                if (!key.isEmpty()) {
                    lineKeys.add(key);
                }
            }
        }
        String cols = "PurchaseOrder, MaterialNo, ItemNo, CancelFlag, McRemark, PurchaseReply";
        List<Map<String, Object>> prevRows;
        if (lineKeys.isEmpty()) {
            prevRows = jdbcTemplate.queryForList(
                    "SELECT " + cols + " FROM dbo.PVA_Opo WITH (NOLOCK) WHERE VersionNo = ?",
                    prevVersion);
        } else {
            prevRows = jdbcTemplate.queryForList(
                    "SELECT " + cols + " FROM dbo.PVA_Opo WITH (NOLOCK) WHERE VersionNo = ?",
                    prevVersion);
        }
        Map<String, Map<String, Object>> index = new HashMap<String, Map<String, Object>>();
        for (Map<String, Object> row : prevRows) {
            String key = opoLineKey(
                    exportText(firstMap(row, "PurchaseOrder", "采购订单")),
                    exportText(firstMap(row, "MaterialNo", "物料号")),
                    exportText(firstMap(row, "ItemNo", "行项目号")));
            if (!key.isEmpty()) {
                index.putIfAbsent(key, row);
            }
        }
        return index;
    }

    private Map<String, String[]> buildOpoPrevByAuxB(String version) {
        String prev = version == null ? null : previousMonthVersion(version);
        if (prev == null || !tableExists("PVA_Opo")) {
            return new HashMap<String, String[]>();
        }
        List<Map<String, Object>> prevRows = jdbcTemplate.queryForList(
                "SELECT CompanyCode, MaterialNo, AuxKeyB, ProjectName, ProjectNo, ProjectManual "
                        + "FROM dbo.PVA_Opo WITH (NOLOCK) WHERE VersionNo = ?", prev);
        Map<String, String[]> index = new HashMap<String, String[]>();
        for (Map<String, Object> row : prevRows) {
            String name = exportText(firstMap(row, "ProjectName", "项目"));
            String no = exportText(firstMap(row, "ProjectNo", "项目号"));
            if (isEmptyProject(name, no)) {
                continue;
            }
            String auxB = opoAuxBKey(row);
            if (auxB.isEmpty()) {
                continue;
            }
            String[] pair = new String[]{name, no};
            putPreferred(index, auxB, pair, isProjectManualRow(row));
        }
        return index;
    }

    private Map<String, String[]> buildOpoPrevByPoLine(String version) {
        String prev = version == null ? null : previousMonthVersion(version);
        if (prev == null || !tableExists("PVA_Opo")) {
            return new HashMap<String, String[]>();
        }
        List<Map<String, Object>> prevRows = jdbcTemplate.queryForList(
                "SELECT PurchaseOrder, MaterialNo, ItemNo, ProjectName, ProjectNo, ProjectManual "
                        + "FROM dbo.PVA_Opo WITH (NOLOCK) WHERE VersionNo = ?", prev);
        Map<String, String[]> index = new HashMap<String, String[]>();
        for (Map<String, Object> row : prevRows) {
            String name = exportText(firstMap(row, "ProjectName", "项目"));
            String no = exportText(firstMap(row, "ProjectNo", "项目号"));
            if (isEmptyProject(name, no)) {
                continue;
            }
            String key = opoLineKey(
                    exportText(firstMap(row, "PurchaseOrder", "采购订单")),
                    exportText(firstMap(row, "MaterialNo", "物料号")),
                    exportText(firstMap(row, "ItemNo", "行项目号")));
            if (key.isEmpty()) {
                continue;
            }
            String[] pair = new String[]{name, no};
            putPreferred(index, key, pair, isProjectManualRow(row));
        }
        return index;
    }

    private void applyOpoProjectMatch(List<Map<String, Object>> rows,
                                      Map<String, String[]> prevByAuxB,
                                      Map<String, String[]> prevByPoLine,
                                      Map<String, List<PrLineCandidate>> prByPrLine,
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
            String auxB = opoAuxBKey(row);
            String po = exportText(firstMap(row, "PurchaseOrder", "采购订单"));
            String itemNo = exportText(firstMap(row, "ItemNo", "行项目号"));
            String prNo = exportText(firstMap(row, "PrNo", "采购申请单号"));
            String lineKey = opoLineKey(po, matRaw, itemNo);
            // ① 上月 B 列 → ② 上月 PO+料号+行 → ③ PR(PrNo+料号) → ④ PR(料号) → ⑤ MTR
            String[] hit = null;
            String source = null;
            if (prevByAuxB != null && !auxB.isEmpty()) {
                hit = usableProjectHit(prevByAuxB.get(auxB));
                if (hit != null) {
                    source = "上月B列";
                }
            }
            if (hit == null && prevByPoLine != null && !lineKey.isEmpty()) {
                hit = usableProjectHit(prevByPoLine.get(lineKey));
                if (hit != null) {
                    source = "上月PO行";
                }
            }
            if (hit == null) {
                hit = usableProjectHit(
                        lookupPrProjectByPrLine(prByPrLine, prNo, matRaw, opoMatchQty(row)));
                if (hit != null) {
                    source = "PR申请单";
                }
            }
            if (hit == null && !matRaw.isEmpty()) {
                hit = usableProjectHit(lookupPrProject(prByMat, matRaw));
                if (hit != null) {
                    source = "PR";
                }
            }
            // PR 仍无 → MTR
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

    private static final class PrLineCandidate {
        final BigDecimal orderQty;
        final Timestamp orderTime;
        final String[] project;

        PrLineCandidate(BigDecimal orderQty, Timestamp orderTime, String[] project) {
            this.orderQty = orderQty;
            this.orderTime = orderTime;
            this.project = project;
        }
    }

    private Map<String, List<PrLineCandidate>> loadPrProjectByPrLine(String versionNo) {
        Map<String, List<PrLineCandidate>> result = new HashMap<String, List<PrLineCandidate>>();
        if (!tableExists("PVA_Pr")) {
            return result;
        }
        StringBuilder sql = new StringBuilder(
                "SELECT LTRIM(RTRIM(PrNo)) AS PrNo, LTRIM(RTRIM(MaterialNo)) AS MaterialNo, "
                        + "LTRIM(RTRIM(MainMtrCode)) AS MainMtrCode, "
                        + "LTRIM(RTRIM(ProjectName)) AS ProjectName, OrderQty, OrderTime "
                        + "FROM dbo.PVA_Pr WITH (NOLOCK) "
                        + "WHERE NULLIF(LTRIM(RTRIM(PrNo)), N'') IS NOT NULL "
                        + "AND (NULLIF(LTRIM(RTRIM(MaterialNo)), N'') IS NOT NULL "
                        + "     OR NULLIF(LTRIM(RTRIM(MainMtrCode)), N'') IS NOT NULL) "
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
            if (!exportText(parsed[0]).isEmpty() || !exportText(parsed[1]).isEmpty()) {
                BigDecimal qty = rs.getBigDecimal("OrderQty");
                Timestamp orderTime = rs.getTimestamp("OrderTime");
                putPrLineProjectKey(result, rs.getString("PrNo"), rs.getString("MaterialNo"), qty, orderTime, parsed);
                // MainMtrCode 通常无 #A，与 OPO 料号直接对齐
                putPrLineProjectKey(result, rs.getString("PrNo"), rs.getString("MainMtrCode"), qty, orderTime, parsed);
            }
        });
        return result;
    }

    /** PR 申请单+料号：OPO 常无 #A，PR MaterialNo 带 #；MainMtrCode 也可作键。 */
    private static void putPrLineProjectKey(Map<String, List<PrLineCandidate>> result, String prNo,
                                            String materialNo, BigDecimal orderQty, Timestamp orderTime,
                                            String[] parsed) {
        String pr = exportText(prNo);
        if (pr.isEmpty()) {
            return;
        }
        String raw = exportText(materialNo);
        if (raw.isEmpty()) {
            return;
        }
        LinkedHashSet<String> mats = new LinkedHashSet<String>();
        mats.add(raw);
        String full = CellValues.partMatchKeyKeepRevision(raw);
        if (!full.isEmpty()) {
            mats.add(full);
        }
        String stripped = CellValues.partMatchKey(raw);
        if (!stripped.isEmpty()) {
            mats.add(stripped);
        }
        PrLineCandidate candidate = new PrLineCandidate(orderQty, orderTime, parsed);
        for (String m : mats) {
            String key = pr + "|" + m;
            List<PrLineCandidate> list = result.computeIfAbsent(key, k -> new ArrayList<PrLineCandidate>());
            if (!prLineListContains(list, candidate)) {
                list.add(candidate);
            }
        }
    }

    private static boolean prLineListContains(List<PrLineCandidate> list, PrLineCandidate candidate) {
        for (PrLineCandidate c : list) {
            if (prLineCandidateSig(c).equals(prLineCandidateSig(candidate))) {
                return true;
            }
        }
        return false;
    }

    private static String prLineCandidateSig(PrLineCandidate c) {
        String qty = c.orderQty == null ? "" : c.orderQty.stripTrailingZeros().toPlainString();
        String time = c.orderTime == null ? "" : String.valueOf(c.orderTime.getTime());
        return exportText(c.project[1]) + "|" + exportText(c.project[0]) + "|" + qty + "|" + time;
    }

    private static String[] lookupPrProjectByPrLine(Map<String, List<PrLineCandidate>> prByPrLine,
                                                    String prNo, String materialNo, BigDecimal opoQty) {
        if (prByPrLine == null || prByPrLine.isEmpty()) {
            return null;
        }
        String pr = exportText(prNo);
        String mat = exportText(materialNo);
        if (pr.isEmpty() || mat.isEmpty()) {
            return null;
        }
        LinkedHashSet<String> tryMats = new LinkedHashSet<String>();
        tryMats.add(mat);
        String full = CellValues.partMatchKeyKeepRevision(mat);
        if (!full.isEmpty()) {
            tryMats.add(full);
        }
        String stripped = CellValues.partMatchKey(mat);
        if (!stripped.isEmpty()) {
            tryMats.add(stripped);
        }
        List<PrLineCandidate> merged = new ArrayList<PrLineCandidate>();
        for (String m : tryMats) {
            List<PrLineCandidate> part = prByPrLine.get(pr + "|" + m);
            if (part == null) {
                continue;
            }
            for (PrLineCandidate c : part) {
                if (!prLineListContains(merged, c)) {
                    merged.add(c);
                }
            }
        }
        return pickPrLineProject(merged, opoQty);
    }

    /** 同一 PrNo+料号：数量相同优先；没有相同数量则取下单日期最新；日期相同取下单数量最大。 */
    private static String[] pickPrLineProject(List<PrLineCandidate> lines, BigDecimal opoQty) {
        if (lines == null || lines.isEmpty()) {
            return null;
        }
        if (lines.size() == 1) {
            return lines.get(0).project;
        }
        List<PrLineCandidate> pool = lines;
        if (opoQty != null) {
            List<PrLineCandidate> exact = new ArrayList<PrLineCandidate>();
            for (PrLineCandidate c : lines) {
                if (c.orderQty != null && c.orderQty.compareTo(opoQty) == 0) {
                    exact.add(c);
                }
            }
            if (!exact.isEmpty()) {
                pool = exact;
            }
        }
        PrLineCandidate best = null;
        for (PrLineCandidate c : pool) {
            if (best == null || preferPrLine(c, best) < 0) {
                best = c;
            }
        }
        return best == null ? null : best.project;
    }

    /** 负数表示 a 更优：下单日期更新，日期相同则数量更大。 */
    private static int preferPrLine(PrLineCandidate a, PrLineCandidate b) {
        long ta = a.orderTime == null ? Long.MIN_VALUE : a.orderTime.getTime();
        long tb = b.orderTime == null ? Long.MIN_VALUE : b.orderTime.getTime();
        if (ta != tb) {
            return ta > tb ? -1 : 1;
        }
        BigDecimal qa = a.orderQty == null ? BigDecimal.valueOf(-1) : a.orderQty;
        BigDecimal qb = b.orderQty == null ? BigDecimal.valueOf(-1) : b.orderQty;
        return qb.compareTo(qa);
    }

    /** OPO 项目匹配用数量：优先采购订单数量 PoQty。 */
    private static BigDecimal opoMatchQty(Map<String, Object> row) {
        BigDecimal po = decimalFromRow(row, "PoQty", "采购订单数量");
        if (po != null) {
            return po;
        }
        return decimalFromRow(row, "OpenQty", "未清数量");
    }

    private static BigDecimal decimalFromRow(Map<String, Object> row, String dbKey, String displayKey) {
        if (row == null) {
            return null;
        }
        Object value = firstMap(row, dbKey, displayKey);
        if (value == null) {
            return null;
        }
        if (value instanceof BigDecimal) {
            return (BigDecimal) value;
        }
        if (value instanceof Number) {
            return BigDecimal.valueOf(((Number) value).doubleValue());
        }
        String text = exportText(value);
        if (text.isEmpty()) {
            return null;
        }
        try {
            return new BigDecimal(text.replace(",", ""));
        } catch (NumberFormatException ex) {
            return null;
        }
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
        String[] official = null;
        if (!exportText(outNo).isEmpty()) {
            official = lookupProjectList(projectList, outNo, "", false);
        }
        if (official == null) {
            official = lookupProjectList(projectList, outNo, outName, false);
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

    /** BOM 清册 + EVB BOM：按料号在各项目上的近六月需求汇总，取需求最大的项目。 */
    private Map<String, String[]> loadBomEvbProjectByMaxDemand(String versionNo) {
        Map<String, Map<String, BigDecimal>> demandByMatProj = new HashMap<String, Map<String, BigDecimal>>();
        Map<String, Map<String, String[]>> metaByMatProj = new HashMap<String, Map<String, String[]>>();
        String bomVer = resolveTableVersionForDemand("PVA_BomCatalog", versionNo);
        if (bomVer != null && tableExists("PVA_BomCatalog")) {
            jdbcTemplate.query(
                    "SELECT MaterialNo, ProjectCode, Model, SUM(ISNULL(SixMonthDemand, 0)) AS Qty "
                            + "FROM dbo.PVA_BomCatalog WITH (NOLOCK) WHERE VersionNo = ? "
                            + "GROUP BY MaterialNo, ProjectCode, Model",
                    new Object[]{bomVer},
                    (RowCallbackHandler) rs -> accrueBomEvbProjectDemand(
                            demandByMatProj, metaByMatProj,
                            rs.getString("MaterialNo"),
                            exportText(rs.getString("ProjectCode")),
                            exportText(rs.getString("Model")),
                            rs.getBigDecimal("Qty")));
        }
        String evbVer = resolveTableVersionForDemand("PVA_EvbBom", versionNo);
        if (evbVer != null && tableExists("PVA_EvbBom")) {
            jdbcTemplate.query(
                    "SELECT MaterialNo, ProjectNo, ProjectName, SUM(PartTotal) AS Qty FROM ("
                            + "  SELECT MaterialNo, ProjectNo, ProjectName, SourceRowNo, "
                            + "         MAX(ISNULL(SixMonthDemand, 0)) AS PartTotal "
                            + "  FROM dbo.PVA_EvbBom WITH (NOLOCK) WHERE VersionNo = ? "
                            + "  GROUP BY MaterialNo, ProjectNo, ProjectName, SourceRowNo"
                            + ") x GROUP BY MaterialNo, ProjectNo, ProjectName",
                    new Object[]{evbVer},
                    (RowCallbackHandler) rs -> accrueBomEvbProjectDemand(
                            demandByMatProj, metaByMatProj,
                            rs.getString("MaterialNo"),
                            exportText(rs.getString("ProjectNo")),
                            exportText(rs.getString("ProjectName")),
                            rs.getBigDecimal("Qty")));
        }
        Map<String, String[]> winners = new HashMap<String, String[]>();
        for (Map.Entry<String, Map<String, BigDecimal>> matEntry : demandByMatProj.entrySet()) {
            String matKey = matEntry.getKey();
            Map<String, BigDecimal> byProj = matEntry.getValue();
            Map<String, String[]> meta = metaByMatProj.get(matKey);
            if (byProj == null || byProj.isEmpty() || meta == null) {
                continue;
            }
            String bestProjKey = null;
            BigDecimal bestQty = null;
            for (Map.Entry<String, BigDecimal> projEntry : byProj.entrySet()) {
                BigDecimal qty = nvlDemand(projEntry.getValue());
                if (qty.compareTo(BigDecimal.ZERO) <= 0) {
                    continue;
                }
                if (bestQty == null || qty.compareTo(bestQty) > 0) {
                    bestQty = qty;
                    bestProjKey = projEntry.getKey();
                }
            }
            if (bestProjKey != null && meta.containsKey(bestProjKey)) {
                winners.put(matKey, meta.get(bestProjKey));
            }
        }
        return winners;
    }

    private static void accrueBomEvbProjectDemand(Map<String, Map<String, BigDecimal>> demandByMatProj,
                                                  Map<String, Map<String, String[]>> metaByMatProj,
                                                  String materialNo, String projectNo, String projectName,
                                                  BigDecimal qty) {
        String matKey = CellValues.partMatchKey(materialNo);
        String no = exportText(projectNo);
        String name = exportText(projectName);
        if (matKey.isEmpty() || (no.isEmpty() && name.isEmpty()) || isCatchAllProject(name, no)) {
            return;
        }
        BigDecimal add = nvlDemand(qty);
        if (add.compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }
        String projKey = bomEvbProjectAggKey(no, name);
        Map<String, BigDecimal> byProj = demandByMatProj.get(matKey);
        if (byProj == null) {
            byProj = new HashMap<String, BigDecimal>();
            demandByMatProj.put(matKey, byProj);
        }
        BigDecimal cur = byProj.get(projKey);
        byProj.put(projKey, cur == null ? add : cur.add(add));
        Map<String, String[]> meta = metaByMatProj.get(matKey);
        if (meta == null) {
            meta = new HashMap<String, String[]>();
            metaByMatProj.put(matKey, meta);
        }
        if (!meta.containsKey(projKey)) {
            meta.put(projKey, new String[]{name, no});
        }
    }

    private static String bomEvbProjectAggKey(String projectNo, String projectName) {
        String no = exportText(projectNo).toUpperCase(Locale.ROOT);
        if (!no.isEmpty()) {
            return no;
        }
        return exportText(projectName).toUpperCase(Locale.ROOT);
    }

    private static BigDecimal nvlDemand(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private String resolveTableVersionForDemand(String tableName, String versionNo) {
        if (versionNo == null || versionNo.trim().isEmpty()) {
            return latestTableVersion(tableName);
        }
        String v = versionNo.trim();
        if (tableExists(tableName)) {
            try {
                Integer n = jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM dbo." + tableName + " WITH (NOLOCK) WHERE VersionNo = ?",
                        Integer.class, v);
                if (n != null && n.intValue() > 0) {
                    return v;
                }
            } catch (Exception e) {
                log.warn("resolve {} version {} skipped: {}", tableName, v, e.getMessage());
            }
        }
        return latestTableVersion(tableName);
    }

    private String latestTableVersion(String tableName) {
        if (!tableExists(tableName)) {
            return null;
        }
        try {
            return jdbcTemplate.queryForObject(
                    "SELECT MAX(VersionNo) FROM dbo." + tableName + " WITH (NOLOCK)",
                    String.class);
        } catch (Exception e) {
            log.warn("latest version {} skipped: {}", tableName, e.getMessage());
            return null;
        }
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
                    String code = exportText(rs.getString("ProjectCode"));
                    String name = exportText(rs.getString("ProjectName"));
                    String canonical = PvaProjectText.canonicalProjectNo(no, code);
                    if (canonical.isEmpty() && name.isEmpty()) {
                        return;
                    }
                    String[] val = new String[]{name, canonical};
                    putIfKey(result, name, val);
                    putIfKey(result, canonical, val);
                    putIfKey(result, code, val);
                    putProjectListAliasKey(result, exportText(rs.getString("ProjectAlias")),
                            val, canonical, no);
                    if (!no.isEmpty() && !no.equals(canonical)) {
                        putIfKey(result, no, val);
                    }
                });
        return result;
    }

    /**
     * 清单里多行共用 ProjectAlias（如 L00421 与 500421 都标 500421）时，
     * 仅 ProjectNo/ProjectCode 与 alias 一致的那行可占用 alias 键，避免 500421 指到 Gen2-TH。
     */
    private static void putProjectListAliasKey(Map<String, String[]> map, String alias, String[] val,
                                             String canonical, String rawNo) {
        if (alias.isEmpty()) {
            return;
        }
        if (alias.equals(canonical) || alias.equals(rawNo)) {
            map.put(alias, val);
        } else if (!map.containsKey(alias)) {
            map.put(alias, val);
        }
    }

    private static String[] lookupProjectList(Map<String, String[]> lookup, String no, String name) {
        return lookupProjectList(lookup, no, name, false);
    }

    private static String[] lookupProjectList(Map<String, String[]> lookup, String no, String name,
                                              boolean preferName) {
        if (preferName && !exportText(name).isEmpty() && lookup.containsKey(name)) {
            return lookup.get(name);
        }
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
        completeInventoryProject(row, name, no, projectList, source, false);
    }

    private static void completeInventoryProject(Map<String, Object> row, String name, String no,
                                                 Map<String, String[]> projectList, String source,
                                                 boolean preferNameLookup) {
        String[] tokens = PvaProjectText.normalizeProjectNameNo(exportText(name), exportText(no));
        String outName = tokens[0];
        String outNo = tokens[1];
        String[] official = lookupProjectList(projectList, outNo, outName, preferNameLookup);
        if (official == null && !outNo.isEmpty()) {
            official = lookupProjectList(projectList, outNo, outNo, false);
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
        return writeExport(spec, cols, versionNo, withData, 0);
    }

    /**
     * @param blankLeadingRows 月度物耗把第 1 行当分组、第 2 行当列名。从库回写时传 1。
     */
    private byte[] writeExport(TableSpec spec, List<ColumnDef> cols, String versionNo, boolean withData,
                               int blankLeadingRows) throws Exception {
        String sheetName = spec.workbookSheetTitle();
        if (sheetName.length() > 31) {
            sheetName = sheetName.substring(0, 31);
        }
        int headerIdx = Math.max(0, blankLeadingRows);
        SXSSFWorkbook workbook = new SXSSFWorkbook(200);
        try {
            Sheet sheet = workbook.createSheet(sheetName);
            if (headerIdx > 0) {
                sheet.createRow(0);
            }
            Row header = sheet.createRow(headerIdx);
            for (int i = 0; i < cols.size(); i++) {
                header.createCell(i).setCellValue(cols.get(i).getExcelHeader());
                int width = Math.min(40, Math.max(12, cols.get(i).getExcelHeader().length() + 4));
                sheet.setColumnWidth(i, width * 256);
            }
            sheet.createFreezePane(0, headerIdx + 1);
            if (cols.size() > 0) {
                sheet.setAutoFilter(new org.apache.poi.ss.util.CellRangeAddress(
                        headerIdx, headerIdx, 0, cols.size() - 1));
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
                final int[] rowNum = {headerIdx + 1};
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
        String sheetName = spec.workbookSheetTitle();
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
        String dateText = PvaExportDates.formatDisplay(value);
        if (dateText != null) {
            cell.setCellValue(dateText);
            return;
        }
        if (value instanceof BigDecimal) {
            cell.setCellValue(((BigDecimal) value).doubleValue());
            return;
        }
        String text = String.valueOf(value).trim();
        String dateOnly = PvaExportDates.normalizeDateString(text);
        if (dateOnly != null) {
            cell.setCellValue(dateOnly);
            return;
        }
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
