package com.pva.service;

import com.pva.excel.PvaTableRegistry;
import com.pva.excel.TableSpec;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.StringJoiner;

/**
 * Y26 季度报告：汇总表 + 项目预算总预算。
 */
@Service
public class QuarterlyReportService {

    private static final int DEFAULT_YEAR = 2026;
    private static final String EXCLUDE_PRODUCT_GROUP = "相干";

    private final JdbcTemplate jdbcTemplate;

    public QuarterlyReportService(@Qualifier("jdbcTemplate") JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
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
     * 锁板预览：自动取各按月表 MAX(VersionNo)，须全部一致且该版本均有数据（与「本月版本」无关）。
     */
    public Map<String, Object> lockBoardPreview() {
        return buildLockBoardCheckAuto();
    }

    /** 锁板：版本统一后，按该统一 YYYYMM 跑 PVA_QuarterlyReportSummary_BuildFromPva。 */
    public Map<String, Object> lockBoardFromPva() {
        ensureSummaryTable();
        Map<String, Object> check = buildLockBoardCheckAuto();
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
        jdbcTemplate.update(
                "EXEC dbo.PVA_QuarterlyReportSummary_BuildFromPva "
                        + "@VersionNo = ?, @BudgetYear = ?, @MonthEnd = ?, @PriorVersionNo = NULL, @ReplaceExisting = 1",
                month,
                year,
                monthEnd);
        int rowCnt = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM dbo.PVA_QuarterlyReportSummary WITH (NOLOCK) WHERE VersionNo = ?",
                Integer.class,
                month);
        Map<String, Object> out = new LinkedHashMap<>(check);
        out.put("summaryRowCount", rowCnt);
        return out;
    }

    private Map<String, Object> buildLockBoardCheckAuto() {
        List<Map<String, Object>> tables = new ArrayList<>();
        for (TableSpec spec : PvaTableRegistry.all().values()) {
            if (!isVersionPartitionedForUpload(spec) || isLockBoardVersionCheckExcluded(spec)) {
                continue;
            }
            String tableName = spec.getTableName();
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("tableKey", spec.getKey());
            row.put("label", spec.getLabel());
            if (!tableExists(tableName) || !columnExists(tableName, "VersionNo")) {
                row.put("maxVersion", "");
                row.put("rowsAtMonth", 0L);
                row.put("ok", false);
                tables.add(row);
                continue;
            }
            String maxVer = maxVersionNoInTable(tableName);
            row.put("maxVersion", maxVer == null ? "" : maxVer.trim());
            row.put("rowsAtMonth", 0L);
            row.put("ok", false);
            tables.add(row);
        }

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
            out.put("message", "按月表最新 VersionNo 不一致，请全部上传到同一版本后再锁板。" + sj);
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

        int monthEnd = Integer.parseInt(unifiedMax.substring(4, 6), 10);
        out.put("monthYyyyMm", unifiedMax);
        out.put("unifiedVersion", unifiedMax);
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
            out.put("message", "版本 " + unifiedMax + " 仍有按月表未上传或行数为 0：" + missing);
            return out;
        }

        out.put("canLock", true);
        out.put("hasSnapshot", true);
        out.put("message", "各按月表已统一到 " + unifiedMax + "，可执行锁板。");
        return out;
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
