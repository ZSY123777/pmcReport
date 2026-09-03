package com.pva.service;

import com.microsoft.sqlserver.jdbc.SQLServerBulkCopy;
import com.microsoft.sqlserver.jdbc.SQLServerBulkCopyOptions;
import com.microsoft.sqlserver.jdbc.SQLServerConnection;
import com.pva.dto.ImportResult;
import com.pva.excel.CellValues;
import com.pva.excel.ColumnDef;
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
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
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
    private final TransactionTemplate transactionTemplate;

    public PvaImportService(JdbcTemplate jdbcTemplate, PvaReportService reportService,
                            PvaInventoryRuleService inventoryRuleService,
                            PlatformTransactionManager transactionManager) {
        this.jdbcTemplate = jdbcTemplate;
        this.reportService = reportService;
        this.inventoryRuleService = inventoryRuleService;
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
        jdbcTemplate.execute(
                "IF OBJECT_ID(N'dbo.PVA_MaterialCategory', N'U') IS NULL "
                        + "CREATE TABLE dbo.PVA_MaterialCategory ("
                        + "MaterialNo NVARCHAR(100) NULL, MaterialCategory NVARCHAR(50) NULL, "
                        + "UploadTime DATETIME NOT NULL "
                        + "CONSTRAINT DF_PVA_MaterialCategory_UploadTime DEFAULT (GETDATE()))");
        jdbcTemplate.execute(
                "IF COL_LENGTH(N'dbo.PVA_MaterialCategory', N'MaterialField') IS NULL "
                        + "ALTER TABLE dbo.PVA_MaterialCategory ADD MaterialField NVARCHAR(20) NULL; "
                        + "IF COL_LENGTH(N'dbo.PVA_MaterialCategory', N'Description') IS NULL "
                        + "ALTER TABLE dbo.PVA_MaterialCategory ADD Description NVARCHAR(500) NULL; "
                        + "IF COL_LENGTH(N'dbo.PVA_MaterialCategory', N'MaterialCategoryDesc') IS NULL "
                        + "ALTER TABLE dbo.PVA_MaterialCategory ADD MaterialCategoryDesc NVARCHAR(100) NULL; "
                        + "IF COL_LENGTH(N'dbo.PVA_MaterialCategory', N'MaterialGroupCode') IS NULL "
                        + "ALTER TABLE dbo.PVA_MaterialCategory ADD MaterialGroupCode NVARCHAR(100) NULL; "
                        + "IF COL_LENGTH(N'dbo.PVA_MaterialCategory', N'MaterialGroupDesc') IS NULL "
                        + "ALTER TABLE dbo.PVA_MaterialCategory ADD MaterialGroupDesc NVARCHAR(255) NULL");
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
        if (!name.toLowerCase().matches(".*\\.(xlsx|xls)$")) {
            throw new IllegalArgumentException("只支持 .xlsx / .xls");
        }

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
        if ("wip".equals(spec.getKey())) {
            ensureWipTable();
        }
        if ("rdInventory".equals(spec.getKey()) || "opo".equals(spec.getKey())) {
            ensureInventoryOpoProjectColumns();
        }
        String version = spec.isUseVersionNo() ? currentMonthVersion() : null;
        long start = System.currentTimeMillis();

        File tmp = null;
        List<Object[]> rows;
        int sheetCount;
        try {
            tmp = File.createTempFile("pva-import-", name.toLowerCase().endsWith(".xls") ? ".xls" : ".xlsx");
            file.transferTo(tmp);
            if (name.toLowerCase().endsWith(".xlsx")) {
                if ("evbBom".equals(spec.getKey())) {
                    int month = Integer.parseInt(currentMonthVersion().substring(4, 6));
                    rows = PvaBomSheetParser.parse(tmp, true, month);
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
        } finally {
            if (tmp != null && tmp.exists() && !tmp.delete()) {
                tmp.deleteOnExit();
            }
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
        if (rows.isEmpty()) {
            throw new IllegalArgumentException(spec.getLabel() + " 没有读到有效数据行，请确认表头与样例文件一致");
        }

        final int[] counts = new int[2];
        final List<Object[]> rowsToInsert = rows;
        long insertStart = System.currentTimeMillis();
        if (spec.isUseVersionNo()) {
            ensureVersionIndex(spec.getTableName());
        }
        transactionTemplate.executeWithoutResult(status -> {
            int deletedNow;
            if (spec.isUseVersionNo()) {
                if ("pr".equals(spec.getKey())) {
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
                fillPersistedProjects(spec.getKey(), version);
            } catch (Exception e) {
                log.warn("fill {} projects after import failed: {}", spec.getTableName(), e.getMessage());
            }
        }
        if ("rdInventory".equals(spec.getKey())) {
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
            item.put("useVersionNo", Boolean.valueOf(spec.isUseVersionNo()));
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
                if (spec.isUseVersionNo()) {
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
            runMatch("inventory from prev", () -> matchInventoryFromPrev(version, prev));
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
            runMatch("opo from prev PO line", () -> matchOpoFromPrevByPoLine(version, prev));
            runMatch("opo from prev PR line", () -> matchOpoFromPrevByPrLine(version, prev));
            runMatch("opo from PR by PR no", () -> matchOpoFromPrByPrNo(version));
            runMatch("opo from PR", () -> matchFromPr("PVA_Opo", version, null));
            runMatch("opo from opo project", () -> matchFromOpoProject(version));
            runMatch("opo from material project", () -> matchFromMaterialProject("PVA_Opo", version, "OPO"));
            runMatch("opo unify by material", () -> unifyOpoProjectByMaterial(version));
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
                        + "t.ConsumeRule = CASE WHEN t.ConsumeManual = 1 OR NOT (" + emptyCol("t.ConsumeRule") + ") "
                        + "THEN t.ConsumeRule ELSE p.ConsumeRule END "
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

    private void matchInventoryFromPrev(String version, String prev) {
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
                        + "    AND ("
                        + "      (NULLIF(LTRIM(RTRIM(p.AuxKey)), N'') IS NOT NULL "
                        + "       AND p.AuxKey = t.AuxKey) "
                        + "      OR (LTRIM(RTRIM(ISNULL(p.Plant, N''))) = LTRIM(RTRIM(ISNULL(t.Plant, N''))) "
                        + "          AND LTRIM(RTRIM(ISNULL(p.MaterialNo, N''))) = LTRIM(RTRIM(ISNULL(t.MaterialNo, N''))))"
                        + "    ) "
                        + "    AND ((NULLIF(LTRIM(RTRIM(p.ProjectNo)), N'') IS NOT NULL "
                        + "          AND UPPER(LTRIM(RTRIM(p.ProjectNo))) <> N'NA') "
                        + "      OR (NULLIF(LTRIM(RTRIM(p.ProjectName)), N'') IS NOT NULL "
                        + "          AND UPPER(LTRIM(RTRIM(p.ProjectName))) <> N'NA')) "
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

    private void matchFromPr(String table, String version, String auxCol) {
        String joinCol = auxCol == null ? "MaterialNo" : auxCol;
        jdbcTemplate.update(
                "UPDATE t SET t.ProjectName = x.ProjectName "
                        + "FROM dbo." + table + " t "
                        + "INNER JOIN ("
                        + "  SELECT LTRIM(RTRIM(pr.MaterialNo)) AS MaterialNo, "
                        + "         LTRIM(RTRIM(pr.ProjectName)) AS ProjectName, "
                        + "         ROW_NUMBER() OVER (PARTITION BY LTRIM(RTRIM(pr.MaterialNo)) "
                        + "                            ORDER BY pr.OrderTime DESC) AS rn "
                        + "  FROM dbo.PVA_Pr pr "
                        + "  WHERE NULLIF(LTRIM(RTRIM(pr.MaterialNo)), N'') IS NOT NULL "
                        + "    AND NULLIF(LTRIM(RTRIM(pr.ProjectName)), N'') IS NOT NULL "
                        + "    AND UPPER(LTRIM(RTRIM(pr.ProjectName))) <> N'NA'"
                        + ") x ON x.rn = 1 "
                        + " AND x.MaterialNo = LTRIM(RTRIM(ISNULL(t." + joinCol + ", N''))) "
                        + "WHERE t.VersionNo = ? AND t.ProjectManual = 0 AND " + EMPTY_PROJECT,
                version);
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
                        + "  WHERE LTRIM(RTRIM(ISNULL(mp.MaterialNo, N''))) = LTRIM(RTRIM(ISNULL(t.MaterialNo, N''))) "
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
                        + "ProjectListName NVARCHAR(255) NULL, ProjectGroup NVARCHAR(100) NULL, "
                        + "MaterialType NVARCHAR(50) NULL, Model NVARCHAR(100) NULL, "
                        + "ProjectCode NVARCHAR(50) NULL, ProcessPcbaPn NVARCHAR(80) NULL, "
                        + "PcbaEvbVersion NVARCHAR(50) NULL, TopPn NVARCHAR(50) NULL, "
                        + "ParentPn NVARCHAR(50) NULL, MaterialNo NVARCHAR(50) NULL, "
                        + "BomVersion NVARCHAR(50) NULL, OwnerName NVARCHAR(100) NULL, "
                        + "PartType NVARCHAR(200) NULL, Description NVARCHAR(500) NULL, "
                        + "QtyBom DECIMAL(18,6) NULL, ScrapRate DECIMAL(18,6) NULL, "
                        + "Supplier NVARCHAR(2000) NULL, Remark NVARCHAR(500) NULL, "
                        + "AlternateGroup NVARCHAR(50) NULL, Priority NVARCHAR(20) NULL, "
                        + "MaterialPhase NVARCHAR(50) NULL, MainAlternateGroup NVARCHAR(50) NULL, "
                        + "DemandQty DECIMAL(18,4) NULL, SixMonthDemand DECIMAL(18,4) NULL, "
                        + "TotalDemand DECIMAL(18,4) NULL, "
                        + "UploadTime DATETIME NOT NULL CONSTRAINT DF_PVA_BomCatalog_UploadTime DEFAULT (GETDATE()))");
        jdbcTemplate.execute(
                "IF COL_LENGTH(N'dbo.PVA_BomCatalog', N'ProjectListName') IS NULL "
                        + "ALTER TABLE dbo.PVA_BomCatalog ADD ProjectListName NVARCHAR(255) NULL; "
                        + "IF COL_LENGTH(N'dbo.PVA_BomCatalog', N'ProjectGroup') IS NULL "
                        + "ALTER TABLE dbo.PVA_BomCatalog ADD ProjectGroup NVARCHAR(100) NULL; "
                        + "IF COL_LENGTH(N'dbo.PVA_BomCatalog', N'MaterialType') IS NULL "
                        + "ALTER TABLE dbo.PVA_BomCatalog ADD MaterialType NVARCHAR(50) NULL; "
                        + "IF COL_LENGTH(N'dbo.PVA_BomCatalog', N'Model') IS NULL "
                        + "ALTER TABLE dbo.PVA_BomCatalog ADD Model NVARCHAR(100) NULL; "
                        + "IF COL_LENGTH(N'dbo.PVA_BomCatalog', N'ProjectCode') IS NULL "
                        + "ALTER TABLE dbo.PVA_BomCatalog ADD ProjectCode NVARCHAR(50) NULL; "
                        + "IF COL_LENGTH(N'dbo.PVA_BomCatalog', N'ProcessPcbaPn') IS NULL "
                        + "ALTER TABLE dbo.PVA_BomCatalog ADD ProcessPcbaPn NVARCHAR(80) NULL; "
                        + "IF COL_LENGTH(N'dbo.PVA_BomCatalog', N'PcbaEvbVersion') IS NULL "
                        + "ALTER TABLE dbo.PVA_BomCatalog ADD PcbaEvbVersion NVARCHAR(50) NULL; "
                        + "IF COL_LENGTH(N'dbo.PVA_BomCatalog', N'TopPn') IS NULL "
                        + "ALTER TABLE dbo.PVA_BomCatalog ADD TopPn NVARCHAR(50) NULL; "
                        + "IF COL_LENGTH(N'dbo.PVA_BomCatalog', N'ParentPn') IS NULL "
                        + "ALTER TABLE dbo.PVA_BomCatalog ADD ParentPn NVARCHAR(50) NULL; "
                        + "IF COL_LENGTH(N'dbo.PVA_BomCatalog', N'BomVersion') IS NULL "
                        + "ALTER TABLE dbo.PVA_BomCatalog ADD BomVersion NVARCHAR(50) NULL; "
                        + "IF COL_LENGTH(N'dbo.PVA_BomCatalog', N'OwnerName') IS NULL "
                        + "ALTER TABLE dbo.PVA_BomCatalog ADD OwnerName NVARCHAR(100) NULL; "
                        + "IF COL_LENGTH(N'dbo.PVA_BomCatalog', N'PartType') IS NULL "
                        + "ALTER TABLE dbo.PVA_BomCatalog ADD PartType NVARCHAR(200) NULL; "
                        + "IF COL_LENGTH(N'dbo.PVA_BomCatalog', N'Description') IS NULL "
                        + "ALTER TABLE dbo.PVA_BomCatalog ADD Description NVARCHAR(500) NULL; "
                        + "IF COL_LENGTH(N'dbo.PVA_BomCatalog', N'QtyBom') IS NULL "
                        + "ALTER TABLE dbo.PVA_BomCatalog ADD QtyBom DECIMAL(18,6) NULL; "
                        + "IF COL_LENGTH(N'dbo.PVA_BomCatalog', N'ScrapRate') IS NULL "
                        + "ALTER TABLE dbo.PVA_BomCatalog ADD ScrapRate DECIMAL(18,6) NULL; "
                        + "IF COL_LENGTH(N'dbo.PVA_BomCatalog', N'Supplier') IS NULL "
                        + "ALTER TABLE dbo.PVA_BomCatalog ADD Supplier NVARCHAR(2000) NULL; "
                        + "IF COL_LENGTH(N'dbo.PVA_BomCatalog', N'Remark') IS NULL "
                        + "ALTER TABLE dbo.PVA_BomCatalog ADD Remark NVARCHAR(500) NULL; "
                        + "IF COL_LENGTH(N'dbo.PVA_BomCatalog', N'AlternateGroup') IS NULL "
                        + "ALTER TABLE dbo.PVA_BomCatalog ADD AlternateGroup NVARCHAR(50) NULL; "
                        + "IF COL_LENGTH(N'dbo.PVA_BomCatalog', N'Priority') IS NULL "
                        + "ALTER TABLE dbo.PVA_BomCatalog ADD Priority NVARCHAR(20) NULL; "
                        + "IF COL_LENGTH(N'dbo.PVA_BomCatalog', N'MaterialPhase') IS NULL "
                        + "ALTER TABLE dbo.PVA_BomCatalog ADD MaterialPhase NVARCHAR(50) NULL; "
                        + "IF COL_LENGTH(N'dbo.PVA_BomCatalog', N'MainAlternateGroup') IS NULL "
                        + "ALTER TABLE dbo.PVA_BomCatalog ADD MainAlternateGroup NVARCHAR(50) NULL; "
                        + "IF COL_LENGTH(N'dbo.PVA_BomCatalog', N'SixMonthDemand') IS NULL "
                        + "ALTER TABLE dbo.PVA_BomCatalog ADD SixMonthDemand DECIMAL(18,4) NULL; "
                        + "IF COL_LENGTH(N'dbo.PVA_BomCatalog', N'TotalDemand') IS NULL "
                        + "ALTER TABLE dbo.PVA_BomCatalog ADD TotalDemand DECIMAL(18,4) NULL");
        jdbcTemplate.execute(
                "IF EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_PVA_BomCatalog_VersionNo' "
                        + "AND object_id = OBJECT_ID(N'dbo.PVA_BomCatalog')) "
                        + "DROP INDEX IX_PVA_BomCatalog_VersionNo ON dbo.PVA_BomCatalog");
        jdbcTemplate.execute(
                "IF EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_PVA_BomCatalog_Version_Material' "
                        + "AND object_id = OBJECT_ID(N'dbo.PVA_BomCatalog')) "
                        + "DROP INDEX IX_PVA_BomCatalog_Version_Material ON dbo.PVA_BomCatalog");
        jdbcTemplate.execute(
                "IF COL_LENGTH(N'dbo.PVA_BomCatalog', N'VersionNo') IS NOT NULL "
                        + "ALTER TABLE dbo.PVA_BomCatalog DROP COLUMN VersionNo");
        jdbcTemplate.execute(
                "IF OBJECT_ID(N'dbo.PVA_EvbBom', N'U') IS NULL "
                        + "CREATE TABLE dbo.PVA_EvbBom ("
                        + "MaterialNo NVARCHAR(50) NULL, DemandQty DECIMAL(18,4) NULL, "
                        + "UploadTime DATETIME NOT NULL CONSTRAINT DF_PVA_EvbBom_UploadTime DEFAULT (GETDATE()), "
                        + "VersionNo CHAR(6) NOT NULL)");
        jdbcTemplate.execute(
                "IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_PVA_BomCatalog_MaterialNo' "
                        + "AND object_id = OBJECT_ID(N'dbo.PVA_BomCatalog')) "
                        + "CREATE NONCLUSTERED INDEX IX_PVA_BomCatalog_MaterialNo ON dbo.PVA_BomCatalog(MaterialNo)");
        jdbcTemplate.execute(
                "IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_PVA_EvbBom_VersionNo' "
                        + "AND object_id = OBJECT_ID(N'dbo.PVA_EvbBom')) "
                        + "CREATE NONCLUSTERED INDEX IX_PVA_EvbBom_VersionNo ON dbo.PVA_EvbBom(VersionNo)");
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
        return writeExport(spec, cols, versionNo, true);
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
                final boolean filterVersion = spec.isUseVersionNo()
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
