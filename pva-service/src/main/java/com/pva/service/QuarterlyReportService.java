package com.pva.service;

import com.pva.excel.PvaTableRegistry;
import com.pva.excel.TableSpec;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import java.util.concurrent.Executors;

/**
 * Y26 季度报告：汇总表 + 项目预算总预算。
 */
@Service
public class QuarterlyReportService {

    private static final int DEFAULT_YEAR = 2026;
    private static final String EXCLUDE_PRODUCT_GROUP = "相干";
    /** 锁板过程约 10s+ 无下行包；JDBC 默认 socket 读约 10s 会误杀，须显式放宽。 */
    private static final int LOCK_BOARD_NETWORK_TIMEOUT_MS = 3_600_000;

    private final JdbcTemplate jdbcTemplate;
    private final QuarterlyReportStockPageSync stockPageSync;

    public QuarterlyReportService(
            @Qualifier("jdbcTemplate") JdbcTemplate jdbcTemplate,
            QuarterlyReportStockPageSync stockPageSync) {
        this.jdbcTemplate = jdbcTemplate;
        this.stockPageSync = stockPageSync;
    }

    public void ensureSummaryTable() {
        jdbcTemplate.execute(
                "IF OBJECT_ID(N'dbo.PVA_QuarterlyReportSummary', N'U') IS NULL "
                        + "CREATE TABLE dbo.PVA_QuarterlyReportSummary ("
                        + "Id BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT PK_PVA_QuarterlyReportSummary PRIMARY KEY, "
                        + "VersionNo CHAR(6) NOT NULL, "
                        + "PageTitle NVARCHAR(200) NOT NULL, "
                        + "Title NVARCHAR(500) NOT NULL, "
                        + "ValueText NVARCHAR(1000) NULL, "
                        + "Reason NVARCHAR(2000) NULL, "
                        + "ProjectName NVARCHAR(500) NULL, "
                        + "ProductGroup NVARCHAR(200) NULL, "
                        + "SortNo INT NOT NULL CONSTRAINT DF_PVA_QR_Summary_SortNo DEFAULT (0), "
                        + "UploadTime DATETIME NOT NULL CONSTRAINT DF_PVA_QR_Summary_UploadTime DEFAULT (GETDATE()))");
        jdbcTemplate.execute(
                "IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_PVA_QuarterlyReportSummary_VersionNo' "
                        + "AND object_id = OBJECT_ID(N'dbo.PVA_QuarterlyReportSummary')) "
                        + "CREATE NONCLUSTERED INDEX IX_PVA_QuarterlyReportSummary_VersionNo "
                        + "ON dbo.PVA_QuarterlyReportSummary(VersionNo, SortNo, Id)");
        ensureSummaryColumns();
    }

    /** 季度报告「研发费用-财务 · 项目分布」规则（单表 PVA_QuarterlyFeePgRule）。 */
    public void ensureFeeProjectDistRuleTable() {
        jdbcTemplate.execute(
                "IF OBJECT_ID(N'dbo.PVA_QuarterlyFeePgRule', N'U') IS NULL "
                        + "CREATE TABLE dbo.PVA_QuarterlyFeePgRule ("
                        + "Id BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT PK_PVA_QuarterlyFeePgRule PRIMARY KEY, "
                        + "BudgetYear INT NOT NULL, "
                        + "BucketLabel NVARCHAR(100) NOT NULL, "
                        + "TopSort INT NOT NULL, "
                        + "ProjectSummary NVARCHAR(500) NOT NULL, "
                        + "ProjectMerge NVARCHAR(4000) NOT NULL CONSTRAINT DF_PVA_QR_FeePg_Merge DEFAULT (N''), "
                        + "Remark NVARCHAR(500) NULL, "
                        + "UpdateTime DATETIME NOT NULL CONSTRAINT DF_PVA_QR_FeePg_Upd DEFAULT (GETDATE()), "
                        + "CONSTRAINT CK_PVA_QR_FeePg_TopSort CHECK (TopSort BETWEEN 1 AND "
                        + QuarterlyReportFeePgRuleExcel.TOP_SORT_MAX + "))");
        jdbcTemplate.execute(
                "IF COL_LENGTH(N'dbo.PVA_QuarterlyFeePgRule', N'TopSort') IS NULL "
                        + "ALTER TABLE dbo.PVA_QuarterlyFeePgRule ADD TopSort INT NULL");
        jdbcTemplate.execute(
                "IF COL_LENGTH(N'dbo.PVA_QuarterlyFeePgRule', N'ProjectSummary') IS NULL "
                        + "ALTER TABLE dbo.PVA_QuarterlyFeePgRule ADD ProjectSummary NVARCHAR(500) NULL");
        jdbcTemplate.execute(
                "IF COL_LENGTH(N'dbo.PVA_QuarterlyFeePgRule', N'ProjectMerge') IS NULL "
                        + "ALTER TABLE dbo.PVA_QuarterlyFeePgRule ADD ProjectMerge NVARCHAR(4000) NULL");
        jdbcTemplate.execute(
                "IF OBJECT_ID(N'dbo.PVA_QuarterlyFeeProjTopRule', N'U') IS NOT NULL "
                        + "INSERT INTO dbo.PVA_QuarterlyFeePgRule (BudgetYear, BucketLabel, TopSort, ProjectSummary, ProjectMerge, Remark) "
                        + "SELECT BudgetYear, BucketLabel, TopSort, ProjectSummary, ProjectMerge, Remark "
                        + "FROM dbo.PVA_QuarterlyFeeProjTopRule");
        jdbcTemplate.execute(
                "IF OBJECT_ID(N'dbo.PVA_QuarterlyFeeProjTopRule', N'U') IS NOT NULL "
                        + "DROP TABLE dbo.PVA_QuarterlyFeeProjTopRule");
        jdbcTemplate.execute(
                "IF COL_LENGTH(N'dbo.PVA_QuarterlyFeePgRule', N'PrefixList') IS NOT NULL "
                        + "DELETE FROM dbo.PVA_QuarterlyFeePgRule "
                        + "WHERE ProjectSummary IS NULL OR LTRIM(RTRIM(ISNULL(ProjectSummary, N''))) = N''");
        jdbcTemplate.execute(
                "IF COL_LENGTH(N'dbo.PVA_QuarterlyFeePgRule', N'PrefixList') IS NOT NULL "
                        + "ALTER TABLE dbo.PVA_QuarterlyFeePgRule DROP COLUMN PrefixList");
        jdbcTemplate.execute(
                "IF COL_LENGTH(N'dbo.PVA_QuarterlyFeePgRule', N'IsCatchAll') IS NOT NULL "
                        + "ALTER TABLE dbo.PVA_QuarterlyFeePgRule DROP COLUMN IsCatchAll");
        jdbcTemplate.execute(
                "IF COL_LENGTH(N'dbo.PVA_QuarterlyFeePgRule', N'SortOrder') IS NOT NULL "
                        + "ALTER TABLE dbo.PVA_QuarterlyFeePgRule DROP COLUMN SortOrder");
        jdbcTemplate.execute(
                "IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_PVA_QuarterlyFeePgRule_YearBucket' "
                        + "AND object_id = OBJECT_ID(N'dbo.PVA_QuarterlyFeePgRule')) "
                        + "CREATE NONCLUSTERED INDEX IX_PVA_QuarterlyFeePgRule_YearBucket "
                        + "ON dbo.PVA_QuarterlyFeePgRule (BudgetYear, BucketLabel, TopSort, Id)");
        widenFeePgTopSortCheck();
    }

    private void widenFeePgTopSortCheck() {
        jdbcTemplate.execute(
                "IF EXISTS (SELECT 1 FROM sys.check_constraints "
                        + "WHERE parent_object_id = OBJECT_ID(N'dbo.PVA_QuarterlyFeePgRule') "
                        + "AND name = N'CK_PVA_QR_FeePg_TopSort') "
                        + "ALTER TABLE dbo.PVA_QuarterlyFeePgRule DROP CONSTRAINT CK_PVA_QR_FeePg_TopSort");
        jdbcTemplate.execute(
                "IF NOT EXISTS (SELECT 1 FROM sys.check_constraints "
                        + "WHERE parent_object_id = OBJECT_ID(N'dbo.PVA_QuarterlyFeePgRule') "
                        + "AND name = N'CK_PVA_QR_FeePg_TopSort') "
                        + "ALTER TABLE dbo.PVA_QuarterlyFeePgRule ADD CONSTRAINT CK_PVA_QR_FeePg_TopSort "
                        + "CHECK (TopSort BETWEEN 1 AND " + QuarterlyReportFeePgRuleExcel.TOP_SORT_MAX + ")");
    }

    public byte[] exportFeeProjectDistRulesExcel(int budgetYear) throws Exception {
        ensureFeeProjectDistRuleTable();
        return QuarterlyReportFeePgRuleExcel.export(listFeeProjectDistRules(budgetYear));
    }

    public int importFeeProjectDistRulesExcel(int budgetYear, MultipartFile file) throws Exception {
        ensureFeeProjectDistRuleTable();
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("请选择 Excel 文件");
        }
        List<Map<String, Object>> rows;
        try (InputStream in = file.getInputStream()) {
            rows = QuarterlyReportFeePgRuleExcel.parse(in);
        }
        saveFeeProjectDistRules(budgetYear, rows);
        return rows.size();
    }

    public List<Map<String, Object>> listFeeProjectDistRules(int budgetYear) {
        ensureFeeProjectDistRuleTable();
        List<Map<String, Object>> raw = jdbcTemplate.queryForList(
                "SELECT Id, BudgetYear, BucketLabel, TopSort, ProjectSummary, ProjectMerge, Remark, UpdateTime "
                        + "FROM dbo.PVA_QuarterlyFeePgRule WITH (NOLOCK) WHERE BudgetYear = ? "
                        + "ORDER BY BucketLabel, TopSort, Id",
                budgetYear);
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> row : raw) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", row.get("Id"));
            m.put("budgetYear", row.get("BudgetYear"));
            m.put("bucketLabel", row.get("BucketLabel"));
            m.put("topSort", row.get("TopSort"));
            m.put("projectSummary", row.get("ProjectSummary"));
            m.put("projectMerge", row.get("ProjectMerge"));
            m.put("remark", row.get("Remark"));
            m.put("updateTime", row.get("UpdateTime"));
            out.add(m);
        }
        return out;
    }

    /** body: [{ bucketLabel, topSort, projectSummary, projectMerge, remark? }] */
    public void saveFeeProjectDistRules(int budgetYear, List<Map<String, Object>> rows) {
        ensureFeeProjectDistRuleTable();
        if (rows == null) {
            rows = List.of();
        }
        for (Map<String, Object> r : rows) {
            String label = String.valueOf(r.getOrDefault("bucketLabel", "")).trim();
            if (label.isEmpty()) {
                throw new IllegalArgumentException("bucketLabel 不能为空");
            }
            String summary = String.valueOf(r.getOrDefault("projectSummary", "")).trim();
            if (summary.isEmpty()) {
                throw new IllegalArgumentException("projectSummary（项目汇总）不能为空");
            }
            int topSort =
                    r.get("topSort") instanceof Number
                            ? ((Number) r.get("topSort")).intValue()
                            : Integer.parseInt(String.valueOf(r.getOrDefault("topSort", "0")));
            if (topSort < 1 || topSort > QuarterlyReportFeePgRuleExcel.TOP_SORT_MAX) {
                throw new IllegalArgumentException(
                        "topSort 须为 1~" + QuarterlyReportFeePgRuleExcel.TOP_SORT_MAX);
            }
        }
        jdbcTemplate.update("DELETE FROM dbo.PVA_QuarterlyFeePgRule WHERE BudgetYear = ?", budgetYear);
        String ins =
                "INSERT INTO dbo.PVA_QuarterlyFeePgRule "
                        + "(BudgetYear, BucketLabel, TopSort, ProjectSummary, ProjectMerge, Remark) VALUES (?,?,?,?,?,?)";
        for (Map<String, Object> r : rows) {
            String remark = r.get("remark") == null ? null : String.valueOf(r.get("remark")).trim();
            if (remark != null && remark.isEmpty()) {
                remark = null;
            }
            jdbcTemplate.update(
                    ins,
                    budgetYear,
                    String.valueOf(r.get("bucketLabel")).trim(),
                    r.get("topSort") instanceof Number
                            ? ((Number) r.get("topSort")).intValue()
                            : Integer.parseInt(String.valueOf(r.get("topSort"))),
                    String.valueOf(r.get("projectSummary")).trim(),
                    String.valueOf(r.getOrDefault("projectMerge", "")),
                    remark);
        }
    }

    private void ensureSummaryColumns() {
        if (!columnExists("PVA_QuarterlyReportSummary", "PageTitle")
                && columnExists("PVA_QuarterlyReportSummary", "ProjectName")) {
            jdbcTemplate.execute(
                    "IF COL_LENGTH(N'dbo.PVA_QuarterlyReportSummary', N'PageTitle') IS NULL "
                            + "ALTER TABLE dbo.PVA_QuarterlyReportSummary ADD PageTitle NVARCHAR(200) NULL, ValueText NVARCHAR(1000) NULL");
            jdbcTemplate.execute(
                    "UPDATE dbo.PVA_QuarterlyReportSummary SET PageTitle = ISNULL(PageTitle, Title), "
                            + "Title = ISNULL(ProjectName, Title), "
                            + "ValueText = CASE WHEN ValueAmt IS NOT NULL THEN CONVERT(NVARCHAR(50), ValueAmt) ELSE ValueText END "
                            + "WHERE PageTitle IS NULL");
        }
        if (columnExists("PVA_QuarterlyReportSummary", "PageTitle")
                && !columnExists("PVA_QuarterlyReportSummary", "ProjectName")) {
            jdbcTemplate.execute(
                    "ALTER TABLE dbo.PVA_QuarterlyReportSummary ADD ProjectName NVARCHAR(500) NULL, ProductGroup NVARCHAR(200) NULL");
        }
        if (columnExists("PVA_QuarterlyReportSummary", "ProjectName")
                && columnExists("PVA_QuarterlyReportSummary", "Title")
                && columnLength("PVA_QuarterlyReportSummary", "ProjectName") < 500) {
            jdbcTemplate.execute(
                    "ALTER TABLE dbo.PVA_QuarterlyReportSummary ALTER COLUMN ProjectName NVARCHAR(500) NULL");
        }
        if (columnExists("PVA_QuarterlyReportSummary", "PageTitle")
                && !columnExists("PVA_QuarterlyReportSummary", "ProductGroup")) {
            jdbcTemplate.execute(
                    "ALTER TABLE dbo.PVA_QuarterlyReportSummary ADD ProductGroup NVARCHAR(200) NULL");
        }
        if (columnExists("PVA_QuarterlyReportSummary", "SortNo")) {
            jdbcTemplate.execute(
                    "UPDATE dbo.PVA_QuarterlyReportSummary SET SortNo = 0 WHERE SortNo IS NULL");
        }
        if (!columnExists("PVA_QuarterlyReportSummary", "ValueAmt")) {
            jdbcTemplate.execute(
                    "ALTER TABLE dbo.PVA_QuarterlyReportSummary ADD ValueAmt DECIMAL(18,4) NULL");
        }
    }

    private int columnLength(String table, String column) {
        Integer len = jdbcTemplate.queryForObject(
                "SELECT max_length FROM sys.columns WHERE object_id = OBJECT_ID(N'dbo." + table + "') AND name = ?",
                Integer.class,
                column);
        return len == null ? 0 : len;
    }

    private boolean columnExists(String table, String column) {
        Integer n = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM sys.columns WHERE object_id = OBJECT_ID(N'dbo." + table + "') AND name = ?",
                Integer.class,
                column);
        return n != null && n > 0;
    }

    /** 季度末月 → 版本号 YYYYMM（Q3 → 202609）；不含库内快照规则，一般用 {@link #resolveVersionNo(int, String)} */
    public static String versionNoForQuarter(int year, String quarterKey) {
        int month = QuarterlyReportVersionLogic.quarterEndMonth(quarterKey);
        return QuarterlyReportVersionLogic.versionNo(year, month);
    }

    /** 按库内已有 YYYYMM 与季度末，解析本页应加载的版本号与 1~N 月文案。 */
    public Map<String, Object> resolveVersionNo(int year, String quarterKey) {
        if (year <= 0) {
            year = DEFAULT_YEAR;
        }
        List<Integer> months = listSummaryMonthsInYear(year);
        int snap = QuarterlyReportVersionLogic.snapshotMonth(months, quarterKey);
        String versionNo = resolveSummaryVersionAtOrBefore(year, snap);
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("versionNo", versionNo);
        meta.put("snapshotMonth", snap);
        meta.put("monthRange", QuarterlyReportVersionLogic.monthRangeLabel(snap));
        meta.put("quarterEndMonth", QuarterlyReportVersionLogic.quarterEndMonth(quarterKey));
        meta.put("quarter", quarterKey);
        return meta;
    }

    /** 汇总表：不超过快照月 YYYYMM 的 MAX(VersionNo)，无则返回快照月版本号。 */
    private String resolveSummaryVersionAtOrBefore(int year, int snapshotMonth) {
        String cap = QuarterlyReportVersionLogic.versionNo(year, snapshotMonth);
        ensureSummaryTable();
        if (!columnExists("PVA_QuarterlyReportSummary", "VersionNo")) {
            return cap;
        }
        String prefix = String.format(Locale.ROOT, "%04d", year);
        try {
            String found = jdbcTemplate.queryForObject(
                    "SELECT MAX(LTRIM(RTRIM(VersionNo))) FROM dbo.PVA_QuarterlyReportSummary "
                            + "WHERE VersionNo LIKE ? AND LTRIM(RTRIM(VersionNo)) <= ?",
                    String.class,
                    prefix + "%",
                    cap);
            if (found != null && !found.trim().isEmpty()) {
                return found.trim();
            }
        } catch (Exception ignored) {
            // use cap
        }
        return cap;
    }

    /** 当年汇总表里出现过的月份（1–12），升序。 */
    public List<Integer> listSummaryMonthsInYear(int year) {
        ensureSummaryTable();
        if (!columnExists("PVA_QuarterlyReportSummary", "VersionNo")) {
            return new ArrayList<>();
        }
        String prefix = String.format(Locale.ROOT, "%04d", year);
        List<String> versions = jdbcTemplate.queryForList(
                "SELECT DISTINCT VersionNo FROM dbo.PVA_QuarterlyReportSummary "
                        + "WHERE VersionNo LIKE ? ORDER BY VersionNo",
                String.class,
                prefix + "%");
        List<Integer> months = new ArrayList<>();
        for (String v : versions) {
            int m = QuarterlyReportVersionLogic.parseMonthFromVersionNo(v);
            if (m >= 1 && m <= 12) {
                months.add(m);
            }
        }
        months.sort(Integer::compareTo);
        return months;
    }

    /** 六页报告 JSON：汇总表 + 总预算（库）。 */
    public Map<String, Object> reportPack(int year, String quarterKey) {
        ensureSummaryTable();
        if (year <= 0) {
            year = DEFAULT_YEAR;
        }
        Map<String, Object> feeMeta = feeSlide(year, quarterKey);
        String versionNo = String.valueOf(feeMeta.get("versionNo"));
        List<Map<String, Object>> rows = listSummaryRows(versionNo);
        return QuarterlyReportPackBuilder.build(rows, feeMeta);
    }

    public Map<String, Object> feeSlide(int year, String quarterKey) {
        ensureSummaryTable();
        if (year <= 0) {
            year = DEFAULT_YEAR;
        }
        Map<String, Object> ver = resolveVersionNo(year, quarterKey);
        long totalBudget = queryTotalBudgetWan(year);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("year", year);
        out.put("quarter", quarterKey);
        out.put("versionNo", ver.get("versionNo"));
        out.put("snapshotMonth", ver.get("snapshotMonth"));
        out.put("quarterEndMonth", ver.get("quarterEndMonth"));
        out.put("monthRange", ver.get("monthRange"));
        Object snap = ver.get("snapshotMonth");
        int month = snap instanceof Number ? ((Number) snap).intValue() : 12;
        out.put("standardRate", QuarterlyReportVersionLogic.standardRatePercent(month));
        out.put("unit", "万元");
        out.put("yearLabel", year + " 年度预算");
        out.put("totalBudget", totalBudget);
        return out;
    }

    /**
     * 总预算（万元）：SUM(BudgetAmt)/10000，BudgetYear=2026，排除 ProductGroup=相干。
     */
    private long queryTotalBudgetWan(int budgetYear) {
        if (!tableExists("PVA_ProjectBudget")) {
            return 0L;
        }
        BigDecimal wan = jdbcTemplate.queryForObject(
                "SELECT COALESCE(SUM(b.BudgetAmt), 0) / 10000.0 FROM dbo.PVA_ProjectBudget b "
                        + "WHERE b.BudgetYear = ? "
                        + "AND ISNULL(b.ProductGroup, N'') <> ?",
                BigDecimal.class,
                budgetYear,
                EXCLUDE_PRODUCT_GROUP);
        if (wan == null) {
            return 0L;
        }
        return wan.setScale(0, RoundingMode.HALF_UP).longValue();
    }

    public List<Map<String, Object>> listSummaryRows(String versionNo) {
        ensureSummaryTable();
        if (versionNo == null || versionNo.trim().length() != 6) {
            return new ArrayList<>();
        }
        if (!columnExists("PVA_QuarterlyReportSummary", "PageTitle")) {
            return new ArrayList<>();
        }
        boolean hasProject = columnExists("PVA_QuarterlyReportSummary", "ProjectName");
        boolean hasValueAmt = columnExists("PVA_QuarterlyReportSummary", "ValueAmt");
        String cols = hasProject
                ? "VersionNo, PageTitle, Title, ValueText, Reason, ProjectName, ProductGroup, SortNo"
                : "VersionNo, PageTitle, Title, ValueText, Reason, SortNo";
        if (hasValueAmt) {
            cols = cols.replace("SortNo", "ValueAmt, SortNo");
        }
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT " + cols + " FROM dbo.PVA_QuarterlyReportSummary WHERE VersionNo = ? ORDER BY SortNo, Id",
                versionNo.trim());
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("versionNo", row.get("VersionNo"));
            m.put("pageTitle", row.get("PageTitle"));
            m.put("title", row.get("Title"));
            m.put("value", row.get("ValueText"));
            m.put("reason", row.get("Reason"));
            if (hasProject) {
                m.put("projectName", row.get("ProjectName"));
                m.put("productGroup", row.get("ProductGroup"));
            }
            if (hasValueAmt) {
                m.put("valueAmt", row.get("ValueAmt"));
            }
            m.put("sortNo", row.get("SortNo"));
            out.add(m);
        }
        return out;
    }

    /** 按页眉分组返回，便于前端按 Slide 渲染 */
    public Map<String, List<Map<String, Object>>> listSummaryByPage(String versionNo) {
        List<Map<String, Object>> all = listSummaryRows(versionNo);
        Map<String, List<Map<String, Object>>> byPage = new LinkedHashMap<>();
        for (Map<String, Object> row : all) {
            String page = String.valueOf(row.get("pageTitle"));
            byPage.computeIfAbsent(page, k -> new ArrayList<>()).add(row);
        }
        return byPage;
    }

    private boolean tableExists(String tableName) {
        Integer n = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM sys.tables WHERE name = ? AND schema_id = SCHEMA_ID('dbo')",
                Integer.class,
                tableName);
        return n != null && n > 0;
    }

    /**
     * 锁板预览：未传 versionNo 时仍检查各表 MAX 是否一致；传入 YYYYMM 时按所选版本检查各表是否有数据。
     */
    /**
     * 锁板过程可能跑数分钟；显式 statement queryTimeout=0，避免驱动默认超时。
     */
    private List<Map<String, Object>> execBuildFromPvaLockBoard(String month, int year, int monthEnd) {
        return jdbcTemplate.execute(
                (java.sql.Connection con) -> {
                    con.setNetworkTimeout(
                            Executors.newSingleThreadExecutor(), LOCK_BOARD_NETWORK_TIMEOUT_MS);
                    try (PreparedStatement ps =
                            con.prepareStatement(
                                    "EXEC dbo.PVA_QuarterlyReportSummary_BuildFromPva "
                                            + "@VersionNo = ?, @BudgetYear = ?, @MonthEnd = ?, @PriorVersionNo = NULL, @ReplaceExisting = 1")) {
                        ps.setQueryTimeout(LOCK_BOARD_NETWORK_TIMEOUT_MS / 1000);
                        ps.setString(1, month);
                        ps.setInt(2, year);
                        ps.setInt(3, monthEnd);
                        List<Map<String, Object>> out = new ArrayList<>();
                        boolean more = ps.execute();
                        while (more) {
                            try (ResultSet rs = ps.getResultSet()) {
                                if (rs != null) {
                                    ResultSetMetaData md = rs.getMetaData();
                                    int cols = md.getColumnCount();
                                    while (rs.next()) {
                                        Map<String, Object> row = new LinkedHashMap<>();
                                        for (int i = 1; i <= cols; i++) {
                                            row.put(md.getColumnLabel(i), rs.getObject(i));
                                        }
                                        out.add(row);
                                    }
                                }
                            }
                            more = ps.getMoreResults();
                        }
                        return out;
                    }
                });
    }

    public Map<String, Object> lockBoardPreview(String versionNoOpt) {
        Map<String, Object> out;
        if (versionNoOpt != null && !versionNoOpt.isBlank()) {
            out = buildLockBoardCheckForVersion(versionNoOpt.trim());
        } else {
            out = buildLockBoardCheckAuto();
        }
        out.put("eligibleVersions", listLockBoardEligibleVersions());
        return out;
    }

    /**
     * 锁板校验涉及的全部按月表都至少有一行数据的 VersionNo 交集（降序）。
     * 下拉只应展示这些版本；选中其一且预览 canLock 才可锁板。
     */
    public List<String> listLockBoardEligibleVersions() {
        Set<String> intersection = null;
        for (TableSpec spec : lockBoardCheckSpecs()) {
            String tableName = spec.getTableName();
            if (!tableExists(tableName) || !columnExists(tableName, "VersionNo")) {
                return List.of();
            }
            List<String> vers = versionNosWithRows(tableName);
            if (vers.isEmpty()) {
                return List.of();
            }
            if (intersection == null) {
                intersection = new LinkedHashSet<>(vers);
            } else {
                intersection.retainAll(vers);
            }
        }
        if (intersection == null || intersection.isEmpty()) {
            return List.of();
        }
        List<String> sorted = new ArrayList<>(intersection);
        sorted.sort(Comparator.reverseOrder());
        return sorted;
    }

    /** 锁板：按统一 MAX 或所选 YYYYMM 跑 PVA_QuarterlyReportSummary_BuildFromPva。 */
    public Map<String, Object> lockBoardFromPva(String versionNoOpt) {
        ensureSummaryTable();
        Map<String, Object> check =
                versionNoOpt != null && !versionNoOpt.isBlank()
                        ? buildLockBoardCheckForVersion(versionNoOpt.trim())
                        : buildLockBoardCheckAuto();
        if (!Boolean.TRUE.equals(check.get("canLock"))) {
            throw new IllegalArgumentException(String.valueOf(check.get("message")));
        }
        String month = String.valueOf(check.get("unifiedVersion")).trim();
        if (!storedProcExists("PVA_QuarterlyReportSummary_BuildFromPva")) {
            throw new IllegalStateException(
                    "未找到存储过程 dbo.PVA_QuarterlyReportSummary_BuildFromPva，请先在 ProjMTR 执行 BuildProc.sql");
        }
        int year = Integer.parseInt(month.substring(0, 4), 10);
        int monthEnd = Integer.parseInt(month.substring(4, 6), 10);
        List<Map<String, Object>> procRows = execBuildFromPvaLockBoard(month, year, monthEnd);
        Map<String, Object> procMeta = procRows.isEmpty() ? Map.of() : procRows.get(0);
        int inserted = 0;
        Object rowsInsertedObj = procMeta.get("RowsInserted");
        if (rowsInsertedObj instanceof Number) {
            inserted = ((Number) rowsInsertedObj).intValue();
        }
        int rowCnt =
                jdbcTemplate.queryForObject(
                        "SELECT COUNT(1) FROM dbo.PVA_QuarterlyReportSummary WITH (NOLOCK) WHERE VersionNo = ?",
                        Integer.class,
                        month);
        if (rowCnt <= 0) {
            throw new IllegalStateException(
                    "锁板未写入 PVA_QuarterlyReportSummary（VersionNo="
                            + month
                            + "，过程 RowsInserted="
                            + inserted
                            + "）。"
                            + " 源按月表须存在 VersionNo="
                            + month
                            + " 的数据（不用更早月份顶替）；请确认已执行最新 BuildProc.sql。"
                            + (procMeta.isEmpty() ? "" : " InvVersionUsed=" + procMeta.get("InvVersionUsed")));
        }
        /* 原材料/成品&半成品：消耗规则与分类汇总、库存查询一致（enrich + 规则表） */
        stockPageSync.syncRaw(month);
        stockPageSync.syncFg(month);
        Map<String, Object> out = new LinkedHashMap<>(check);
        out.put("summaryRowCount", rowCnt);
        out.put("procRowsInserted", inserted);
        out.put("procResult", procMeta);
        return out;
    }

    private Map<String, Object> buildLockBoardCheckAuto() {
        List<Map<String, Object>> tables = collectLockBoardTableRows(null);
        String unifiedMax = null;
        boolean versionsAgree = true;
        for (Map<String, Object> t : tables) {
            String max = String.valueOf(t.get("maxVersion")).trim();
            if (max.isEmpty()) {
                versionsAgree = false;
                continue;
            }
            if (unifiedMax == null) {
                unifiedMax = max;
            } else if (!unifiedMax.equals(max)) {
                versionsAgree = false;
            }
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("tables", tables);
        out.put("selectedVersion", "");
        out.put("maxVersionsAgree", versionsAgree);

        if (!versionsAgree || unifiedMax == null || normalizeMonthVersionNo(unifiedMax) == null) {
            StringJoiner sj = new StringJoiner("；");
            for (Map<String, Object> t : tables) {
                String label = String.valueOf(t.get("label"));
                String max = String.valueOf(t.get("maxVersion"));
                if (max.isEmpty()) {
                    sj.add(label + "：无版本数据");
                } else {
                    sj.add(label + "：" + max);
                }
            }
            out.put("monthYyyyMm", "");
            out.put("unifiedVersion", unifiedMax == null ? "" : unifiedMax);
            out.put("monthRange", "");
            out.put("canLock", false);
            out.put("hasSnapshot", false);
            out.put(
                    "message",
                    "按月表最新 VersionNo 不一致，请在下拉框选择要锁板的 YYYYMM，或全部上传到同一版本后再锁板。"
                            + sj);
            return out;
        }

        for (Map<String, Object> t : tables) {
            String tableKey = String.valueOf(t.get("tableKey"));
            TableSpec spec = PvaTableRegistry.require(tableKey);
            String tableName = spec.getTableName();
            long rowsAtMonth = countRowsAtVersion(tableName, unifiedMax);
            String max = String.valueOf(t.get("maxVersion")).trim();
            t.put("rowsAtMonth", rowsAtMonth);
            t.put("ok", max.equals(unifiedMax) && rowsAtMonth > 0);
        }

        return finishLockBoardCheck(out, unifiedMax, tables);
    }

    /** 按用户选择的 YYYYMM：各表在该版本有数据即可锁板（不要求 MAX 一致）。 */
    private Map<String, Object> buildLockBoardCheckForVersion(String targetVersion) {
        String month = normalizeMonthVersionNo(targetVersion);
        if (month == null) {
            throw new IllegalArgumentException("无效的 VersionNo：" + targetVersion);
        }
        List<Map<String, Object>> tables = collectLockBoardTableRows(month);
        boolean maxAgree = lockBoardMaxVersionsAgree(tables);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("tables", tables);
        out.put("selectedVersion", month);
        out.put("maxVersionsAgree", maxAgree);

        boolean allHaveRows = tables.stream().allMatch(r -> Boolean.TRUE.equals(r.get("ok")));
        if (!allHaveRows) {
            StringJoiner missing = new StringJoiner("、");
            StringJoiner sj = new StringJoiner("；");
            for (Map<String, Object> t : tables) {
                String label = String.valueOf(t.get("label"));
                String max = String.valueOf(t.get("maxVersion"));
                long rows = ((Number) t.get("rowsAtMonth")).longValue();
                sj.add(
                        label
                                + "：库内最新 "
                                + (max.isEmpty() ? "无" : max)
                                + "，VersionNo="
                                + month
                                + " 行数 "
                                + rows);
                if (!Boolean.TRUE.equals(t.get("ok"))) {
                    missing.add(label);
                }
            }
            out.put("monthYyyyMm", month);
            out.put("unifiedVersion", month);
            int monthEnd = Integer.parseInt(month.substring(4, 6), 10);
            out.put("monthRange", QuarterlyReportVersionLogic.monthRangeLabel(monthEnd));
            out.put("canLock", false);
            out.put("hasSnapshot", false);
            out.put(
                    "message",
                    "报告版本 "
                            + month
                            + " 无法锁板：以下按月表缺少 VersionNo="
                            + month
                            + " 的数据（须与所选月份完全一致，不用更早版顶替）："
                            + missing
                            + "。"
                            + sj);
            return out;
        }

        Map<String, Object> finished = finishLockBoardCheck(out, month, tables);
        if (!maxAgree) {
            finished.put(
                    "message",
                    "各表最新 VersionNo 不一致；已确认均存在 VersionNo="
                            + month
                            + "，可锁板（写入汇总表 VersionNo="
                            + month
                            + "）。");
        }
        return finished;
    }

    private Map<String, Object> finishLockBoardCheck(
            Map<String, Object> out, String month, List<Map<String, Object>> tables) {
        int monthEnd = Integer.parseInt(month.substring(4, 6), 10);
        out.put("monthYyyyMm", month);
        out.put("unifiedVersion", month);
        out.put("monthRange", QuarterlyReportVersionLogic.monthRangeLabel(monthEnd));

        boolean allHaveRows = tables.stream().allMatch(r -> Boolean.TRUE.equals(r.get("ok")));
        if (!allHaveRows) {
            StringJoiner missing = new StringJoiner("、");
            for (Map<String, Object> t : tables) {
                if (!Boolean.TRUE.equals(t.get("ok"))) {
                    missing.add(String.valueOf(t.get("label")));
                }
            }
            out.put("canLock", false);
            out.put("hasSnapshot", false);
            out.put("message", "版本 " + month + " 仍有按月表未上传或行数为 0：" + missing);
            return out;
        }

        out.put("canLock", true);
        out.put("hasSnapshot", true);
        if (!out.containsKey("message") || String.valueOf(out.get("message")).isBlank()) {
            out.put(
                    "message",
                    "各按月表均有 VersionNo=" + month + " 的数据，可锁板（汇总表 VersionNo=" + month + "）。");
        }
        return out;
    }

    private List<TableSpec> lockBoardCheckSpecs() {
        List<TableSpec> specs = new ArrayList<>();
        for (TableSpec spec : PvaTableRegistry.all().values()) {
            if (isVersionPartitionedForUpload(spec) && !isLockBoardVersionCheckExcluded(spec)) {
                specs.add(spec);
            }
        }
        return specs;
    }

    private List<Map<String, Object>> collectLockBoardTableRows(String countAtVersion) {
        List<Map<String, Object>> tables = new ArrayList<>();
        for (TableSpec spec : lockBoardCheckSpecs()) {
            String tableName = spec.getTableName();
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("tableKey", spec.getKey());
            row.put("label", spec.getLabel());
            if (!tableExists(tableName) || !columnExists(tableName, "VersionNo")) {
                row.put("maxVersion", "");
                row.put("resolvedVersion", "");
                row.put("rowsAtMonth", 0L);
                row.put("ok", false);
                tables.add(row);
                continue;
            }
            String maxVer = maxVersionNoInTable(tableName);
            row.put("maxVersion", maxVer == null ? "" : maxVer.trim());
            if (countAtVersion != null) {
                long rowsAtMonth = countRowsAtVersion(tableName, countAtVersion);
                row.put("resolvedVersion", rowsAtMonth > 0 ? countAtVersion : "");
                row.put("rowsAtMonth", rowsAtMonth);
                row.put("ok", rowsAtMonth > 0);
            } else {
                row.put("resolvedVersion", "");
                row.put("rowsAtMonth", 0L);
                row.put("ok", false);
            }
            tables.add(row);
        }
        return tables;
    }

    private static boolean lockBoardMaxVersionsAgree(List<Map<String, Object>> tables) {
        String unifiedMax = null;
        for (Map<String, Object> t : tables) {
            String max = String.valueOf(t.get("maxVersion")).trim();
            if (max.isEmpty()) {
                return false;
            }
            if (unifiedMax == null) {
                unifiedMax = max;
            } else if (!unifiedMax.equals(max)) {
                return false;
            }
        }
        return unifiedMax != null;
    }

    private static boolean isVersionPartitionedForUpload(TableSpec spec) {
        return spec.isUseVersionNo()
                || "bomCatalog".equals(spec.getKey())
                || "evbBom".equals(spec.getKey())
                || "materialMaster".equals(spec.getKey());
    }

    /** 锁板统一版本校验不参与：新研发工单明细。 */
    private static boolean isLockBoardVersionCheckExcluded(TableSpec spec) {
        return "rdWorkOrder".equals(spec.getKey());
    }

    private String maxVersionNoInTable(String tableName) {
        try {
            return jdbcTemplate.queryForObject(
                    "SELECT MAX(LTRIM(RTRIM(CONVERT(varchar(20), VersionNo)))) "
                            + "FROM dbo." + tableName + " WITH (NOLOCK)",
                    String.class);
        } catch (Exception e) {
            return null;
        }
    }

    private long countRowsAtVersion(String tableName, String versionNo) {
        try {
            Long n = jdbcTemplate.queryForObject(
                    "SELECT COUNT(1) FROM dbo." + tableName + " WITH (NOLOCK) WHERE VersionNo = ?",
                    Long.class,
                    versionNo);
            return n == null ? 0L : n;
        } catch (Exception e) {
            return 0L;
        }
    }

    private List<String> versionNosWithRows(String tableName) {
        String sql = "SELECT LTRIM(RTRIM(CONVERT(varchar(20), VersionNo))) AS versionNo "
                + "FROM dbo." + tableName + " WITH (NOLOCK) "
                + "GROUP BY VersionNo HAVING COUNT(1) > 0";
        try {
            return jdbcTemplate.query(
                    sql,
                    ps -> ps.setQueryTimeout(30),
                    (rs, rowNum) -> {
                        String v = rs.getString("versionNo");
                        return v == null ? "" : v.trim();
                    }).stream()
                    .filter(v -> v.length() == 6 && v.chars().allMatch(Character::isDigit))
                    .distinct()
                    .collect(java.util.stream.Collectors.toList());
        } catch (Exception e) {
            return List.of();
        }
    }

    private static String normalizeMonthVersionNo(String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw.trim();
        if (s.length() != 6 || !s.chars().allMatch(Character::isDigit)) {
            return null;
        }
        int m = QuarterlyReportVersionLogic.parseMonthFromVersionNo(s);
        if (m < 1 || m > 12) {
            return null;
        }
        return s;
    }

    private boolean storedProcExists(String procName) {
        Integer n = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM sys.objects WHERE object_id = OBJECT_ID(N'dbo." + procName + "') AND type = N'P'",
                Integer.class);
        return n != null && n > 0;
    }
}
