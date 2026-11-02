package com.pva.service;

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

    /** 季度末月 → 版本号 YYYYMM（Q3 → 202609） */
    public static String versionNoForQuarter(int year, String quarterKey) {
        int month = quarterEndMonth(quarterKey);
        return String.format(Locale.ROOT, "%04d%02d", year, month);
    }

    private static int quarterEndMonth(String quarterKey) {
        if (quarterKey == null) {
            return 12;
        }
        switch (quarterKey.toLowerCase(Locale.ROOT)) {
            case "q1":
                return 3;
            case "q2":
                return 6;
            case "q3":
                return 9;
            case "q4":
            default:
                return 12;
        }
    }

    public Map<String, Object> feeSlide(int year, String quarterKey) {
        ensureSummaryTable();
        if (year <= 0) {
            year = DEFAULT_YEAR;
        }
        String versionNo = versionNoForQuarter(year, quarterKey);
        long totalBudget = queryTotalBudgetWan(year);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("year", year);
        out.put("quarter", quarterKey);
        out.put("versionNo", versionNo);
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
        String cols = hasProject
                ? "VersionNo, PageTitle, Title, ValueText, Reason, ProjectName, ProductGroup, SortNo"
                : "VersionNo, PageTitle, Title, ValueText, Reason, SortNo";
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
}
