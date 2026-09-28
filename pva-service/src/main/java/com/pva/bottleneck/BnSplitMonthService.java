package com.pva.bottleneck;

import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.concurrent.Executor;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;

/** 拆月成周：调用库内存储过程 {@code BN_SplitMonthForUser}，按 UploadUser 隔离。 */
public final class BnSplitMonthService {

    private static final Executor NET_TIMEOUT_EXEC = Runnable::run;
    private static final int NETWORK_TIMEOUT_MS = 600_000;

    private static final String[] QTY_TABLES = {"BN_ProdPlan", "BN_RdDemand", "BN_ArrivalPlan"};
    /** 拆月按钮只拆这些表（投产计划须 Excel 内已手工拆周并上传） */
    private static final String[] SPLIT_TARGET_TABLES = {"BN_RdDemand", "BN_ArrivalPlan"};
    /** 拆月含 DemandSummary 大表更新；此前 180 秒会 Read timed out，成功路径用 900。 */
    private static final int QUERY_TIMEOUT_SEC = 900;
    private static final String SPLIT_PROC =
            "{call dbo.BN_SplitMonthForUser(?, ?, ?, ?, ?, ?)}";

    private final JdbcTemplate jdbc;

    public BnSplitMonthService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<String> listMonthColumns(boolean viewAll, String uploadUser) {
        LinkedHashSet<String> seen = new LinkedHashSet<>();
        List<String> out = new ArrayList<>();
        for (String table : QTY_TABLES) {
            if (!tableExists(table)) {
                continue;
            }
            for (String label : loadDistinctPeriods(table, viewAll, uploadUser)) {
                if (BnPeriodUtil.isMonthLabel(label) && seen.add(label)) {
                    out.add(label);
                }
            }
        }
        if (tableExists("BN_DemandSummary_Column")) {
            for (String label : loadDistinctDemandColumns()) {
                if (BnPeriodUtil.isMonthLabel(label) && seen.add(label)) {
                    out.add(label);
                }
            }
        }
        return out;
    }

    public String earliestMonth(boolean viewAll, String uploadUser) {
        List<String> months = listMonthColumns(viewAll, uploadUser);
        return months.isEmpty() ? "" : months.get(0);
    }

    /** 拆月前校验（同步调用，须在提交后台任务前执行以便接口直接返回错误）。 */
    public void assertReadyToSplitMonth(String uploadUser, String monthLabel) {
        String month = resolveMonthLabel(monthLabel);
        List<String> weeks = BnMonthWeekSplitter.weekLabelsForMonth(month);
        BnPeriodUtil.requireWeekRangeLabels(weeks);
        validatePreSplitSources(uploadUser, month, weeks);
        if (!hasMonthPendingSplit(uploadUser, month)) {
            throw new IllegalArgumentException(
                    "RD总需求与到料计划中未找到月份列「" + month + "」，无需拆月或请先上传含该月的源表。");
        }
    }

    /** 仅对当前 UploadUser 调用存储过程（库内自带事务，勿再包 Spring 长事务）。 */
    public Map<String, Object> splitMonth(String uploadUser, String monthLabel) {
        String month = resolveMonthLabel(monthLabel);
        List<String> weeks = BnMonthWeekSplitter.weekLabelsForMonth(month);
        BnPeriodUtil.requireWeekRangeLabels(weeks);
        validatePreSplitSources(uploadUser, month, weeks);
        if (!hasMonthPendingSplit(uploadUser, month)) {
            throw new IllegalArgumentException(
                    "RD总需求与到料计划中未找到月份列「" + month + "」，无需拆月或请先上传含该月的源表。");
        }
        try {
            invokeSplitProcedure(uploadUser, month, weeks);
        } catch (IllegalStateException ex) {
            if (isLikelyJdbcDrainTimeout(ex) && isSplitAppliedInDb(uploadUser, month, weeks)) {
                return buildMeta(month, weeks);
            }
            throw ex;
        }
        return buildMeta(month, weeks);
    }

    private void invokeSplitProcedure(String uploadUser, String month, List<String> weeks) {
        DataSource ds = jdbc.getDataSource();
        if (ds == null) {
            throw new IllegalStateException("拆月成周失败：无 DataSource");
        }
        try (Connection conn = ds.getConnection()) {
            if (!conn.getAutoCommit()) {
                throw new IllegalStateException("拆月存储过程不能在 Spring 事务连接上执行");
            }
            conn.setNetworkTimeout(NET_TIMEOUT_EXEC, NETWORK_TIMEOUT_MS);
            try (CallableStatement cs = conn.prepareCall(SPLIT_PROC)) {
                cs.setQueryTimeout(QUERY_TIMEOUT_SEC);
                cs.setString(1, uploadUser);
                cs.setString(2, month);
                cs.setString(3, weeks.get(0));
                cs.setString(4, weeks.get(1));
                cs.setString(5, weeks.get(2));
                cs.setString(6, weeks.get(3));
                boolean hasResults = cs.execute();
                drainSqlServerResults(cs, hasResults);
            }
        } catch (SQLException ex) {
            String msg = ex.getMessage();
            if (msg != null && msg.contains("未找到月份列")) {
                throw new IllegalArgumentException(msg, ex);
            }
            throw new IllegalStateException("拆月成周失败（用户 " + uploadUser + "）：" + msg, ex);
        } catch (DataAccessException ex) {
            String msg = ex.getMostSpecificCause() != null
                    ? ex.getMostSpecificCause().getMessage()
                    : ex.getMessage();
            if (msg != null && msg.contains("未找到月份列")) {
                throw new IllegalArgumentException(msg, ex);
            }
            throw new IllegalStateException("拆月成周失败（用户 " + uploadUser + "）：" + msg, ex);
        }
    }

    private static boolean isLikelyJdbcDrainTimeout(Throwable ex) {
        for (Throwable cur = ex; cur != null; cur = cur.getCause()) {
            String msg = cur.getMessage();
            if (msg != null && (msg.contains("Read timed out") || msg.contains("该连接已关闭"))) {
                return true;
            }
        }
        return false;
    }

    /** SP 已提交但 JDBC 关连接时报错时：月份列已消失且第 4 周列存在则视为成功。 */
    private boolean isSplitAppliedInDb(String uploadUser, String month, List<String> weeks) {
        if (weeks == null || weeks.size() < 4) {
            return false;
        }
        String week4 = weeks.get(3);
        String table = "BN_RdDemand";
        if (!tableExists(table)) {
            return false;
        }
        String alias = "t";
        Integer monthRows = jdbc.queryForObject(
                "SELECT COUNT(1) FROM dbo." + table + " " + alias
                        + " WHERE " + alias + ".UploadUser=?"
                        + BnUserDataScope.activeBatchFilterAliased(jdbc, alias)
                        + " AND " + alias + ".PeriodLabel=?",
                Integer.class,
                BnImportBatch.isEnabled(jdbc)
                        ? new Object[]{uploadUser, uploadUser, month}
                        : new Object[]{uploadUser, month});
        Integer week4Rows = jdbc.queryForObject(
                "SELECT COUNT(1) FROM dbo." + table + " " + alias
                        + " WHERE " + alias + ".UploadUser=?"
                        + BnUserDataScope.activeBatchFilterAliased(jdbc, alias)
                        + " AND " + alias + ".PeriodLabel=?",
                Integer.class,
                BnImportBatch.isEnabled(jdbc)
                        ? new Object[]{uploadUser, uploadUser, week4}
                        : new Object[]{uploadUser, week4});
        return monthRows != null && monthRows == 0 && week4Rows != null && week4Rows > 0;
    }

    /** SQL Server 存储过程可能返回多个结果集；不读完就关连接会报 Read timed out。 */
    private static void drainSqlServerResults(Statement stmt, boolean hasResults) throws SQLException {
        while (hasResults || stmt.getUpdateCount() != -1) {
            if (hasResults) {
                try (ResultSet rs = stmt.getResultSet()) {
                    while (rs != null && rs.next()) {
                        // discard
                    }
                }
            }
            hasResults = stmt.getMoreResults();
        }
    }

    private static Map<String, Object> buildMeta(String month, List<String> weeks) {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("sourceMonth", month);
        meta.put("displayMonth", BnMonthWeekSplitter.displayMonth(month));
        meta.put("weekLabels", weeks);
        meta.put("summary", month + " → " + String.join("、", weeks));
        return meta;
    }

    /**
     * 拆月前：投产计划、需求汇总须已在 Excel 中拆成周并上传；本接口只拆 RD/到料等仍带月列的表。
     */
    private static final String ERR_PROD_PLAN =
            "未拆分投产计划 禁止拆月！ 请重新上传拆好的投产计划。";
    private static final String ERR_PROD_PLAN_WEEKS =
            "未拆分投产计划 禁止拆月！ 请确认投产计划已含该月对应的四周列后再试。";
    private static final String ERR_DEMAND_SUMMARY =
            "未拆分 RD需求汇总 禁止拆月！ 请重新上传拆好的 RD需求汇总。";
    private static final String ERR_DEMAND_SUMMARY_WEEKS =
            "未拆分 RD需求汇总 禁止拆月！ 请确认 RD需求汇总 已含该月对应的四周列后再试。";

    private void validatePreSplitSources(String uploadUser, String month, List<String> weeks) {
        requirePreSplitProdPlan(uploadUser, month, weeks);
        requirePreSplitDemandSummary(uploadUser, month, weeks);
    }

    private void requirePreSplitProdPlan(String uploadUser, String month, List<String> weeks) {
        if (!tableExists("BN_ProdPlan")) {
            throw new IllegalArgumentException(ERR_PROD_PLAN);
        }
        List<String> prodPeriods = loadProdPlanDistinctPeriodLabels(uploadUser);
        String stillMonth = findMatchingMonthColumn(prodPeriods, month);
        if (stillMonth != null) {
            throw new IllegalArgumentException(ERR_PROD_PLAN
                    + "（库内仍含月份列「" + stillMonth + "」，请先点「上传并替换我的数据」写入 Excel 拆周结果。）");
        }
        List<String> missingWeeks = missingWeekLabels(prodPeriods, weeks);
        if (!missingWeeks.isEmpty()) {
            throw new IllegalArgumentException(ERR_PROD_PLAN_WEEKS
                    + "（缺少周列：" + String.join("、", missingWeeks) + "。）");
        }
    }

    /** 与页面「投产计划」预览同一 SQL：PeriodColNo&gt;0 的 DISTINCT 周期列。 */
    private List<String> loadProdPlanDistinctPeriodLabels(String uploadUser) {
        String alias = "t";
        String sql = "SELECT DISTINCT " + alias + ".PeriodLabel, " + alias + ".PeriodColNo FROM dbo.BN_ProdPlan "
                + alias + " WHERE " + alias + ".UploadUser=?"
                + " AND " + alias + ".PeriodLabel IS NOT NULL AND LTRIM(RTRIM(" + alias + ".PeriodLabel))<>''"
                + " AND " + alias + ".PeriodColNo IS NOT NULL AND " + alias + ".PeriodColNo > 0"
                + BnUserDataScope.activeBatchFilterAliased(jdbc, alias)
                + " ORDER BY " + alias + ".PeriodColNo, " + alias + ".PeriodLabel";
        List<Map<String, Object>> rows = BnImportBatch.isEnabled(jdbc)
                ? jdbc.queryForList(sql, uploadUser, uploadUser)
                : jdbc.queryForList(sql, uploadUser);
        List<String> out = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            out.add(BnPeriodUtil.canonicalPeriodLabel(String.valueOf(row.get("PeriodLabel"))));
        }
        return out;
    }

    private static String findMatchingMonthColumn(List<String> distinctPeriods, String month) {
        LocalDate targetMonth = BnPeriodUtil.parseStoredMonthLabel(month);
        for (String label : distinctPeriods) {
            if (!BnPeriodUtil.isMonthLabel(label)) {
                continue;
            }
            if (sameMonthLabel(month, label)) {
                return label;
            }
            if (targetMonth != null) {
                LocalDate stored = BnPeriodUtil.parseStoredMonthLabel(label);
                if (targetMonth.equals(stored)) {
                    return label;
                }
            }
        }
        return null;
    }

    private static List<String> missingWeekLabels(List<String> distinctPeriods, List<String> weeks) {
        Set<String> distinct = new HashSet<>(distinctPeriods);
        List<String> missing = new ArrayList<>();
        for (String week : weeks) {
            boolean found = distinct.contains(BnPeriodUtil.canonicalPeriodLabel(week));
            if (!found) {
                for (String label : distinctPeriods) {
                    if (BnPeriodUtil.rangeLabelsMatch(label, week)) {
                        found = true;
                        break;
                    }
                }
            }
            if (!found) {
                missing.add(week);
            }
        }
        return missing;
    }

    private static boolean sameMonthLabel(String a, String b) {
        return BnPeriodUtil.canonicalPeriodLabel(a).equals(BnPeriodUtil.canonicalPeriodLabel(b));
    }

    private static String resolveMonthLabel(String monthLabel) {
        String month = BnPeriodUtil.canonicalPeriodLabel(monthLabel);
        if (!BnPeriodUtil.isMonthLabel(month)) {
            throw new IllegalArgumentException("请选择月份列：" + monthLabel);
        }
        return month;
    }

    /** 需求汇总在「需求汇总」页单独上传；拆月前该月须已在 Excel 中拆成四周。 */
    private void requirePreSplitDemandSummary(String uploadUser, String month, List<String> weeks) {
        boolean hasColumnMeta = tableExists("BN_DemandSummary_Column");
        boolean hasRows = tableExists("BN_DemandSummary");
        if (!hasColumnMeta && !hasRows) {
            throw new IllegalArgumentException(ERR_DEMAND_SUMMARY);
        }
        if (hasColumnMeta && countGlobalPeriodLabel("BN_DemandSummary_Column", month) > 0) {
            throw new IllegalArgumentException(ERR_DEMAND_SUMMARY);
        }
        if (hasRows && countUserPeriodLabel(uploadUser, "BN_DemandSummary", month) > 0) {
            throw new IllegalArgumentException(ERR_DEMAND_SUMMARY);
        }
        if (hasColumnMeta && !hasAllGlobalPeriodLabels(weeks)) {
            throw new IllegalArgumentException(ERR_DEMAND_SUMMARY_WEEKS);
        }
    }

    private boolean hasMonthPendingSplit(String uploadUser, String month) {
        for (String table : SPLIT_TARGET_TABLES) {
            if (countUserPeriodLabel(uploadUser, table, month) > 0) {
                return true;
            }
        }
        return false;
    }

    private int countUserPeriodLabel(String uploadUser, String table, String periodLabel) {
        if (!tableExists(table)) {
            return 0;
        }
        String alias = "t";
        String batch = table.equals("BN_DemandSummary")
                ? ""
                : BnUserDataScope.activeBatchFilterAliased(jdbc, alias);
        String sql = "SELECT COUNT(1) FROM dbo." + table + " " + alias
                + " WHERE " + alias + ".UploadUser=?" + batch
                + " AND " + alias + ".PeriodLabel=?";
        Object[] args = BnImportBatch.isEnabled(jdbc) && !table.equals("BN_DemandSummary")
                ? new Object[]{uploadUser, uploadUser, periodLabel}
                : new Object[]{uploadUser, periodLabel};
        Integer n = jdbc.queryForObject(sql, Integer.class, args);
        return n == null ? 0 : n;
    }

    private int countGlobalPeriodLabel(String table, String periodLabel) {
        Integer n = jdbc.queryForObject(
                "SELECT COUNT(1) FROM dbo." + table + " WHERE PeriodLabel=?",
                Integer.class, periodLabel);
        return n == null ? 0 : n;
    }

    private boolean hasAllPeriodLabels(String uploadUser, String table, List<String> labels) {
        for (String label : labels) {
            if (countUserPeriodLabel(uploadUser, table, label) <= 0) {
                return false;
            }
        }
        return true;
    }

    private boolean hasAllGlobalPeriodLabels(List<String> labels) {
        for (String label : labels) {
            if (countGlobalPeriodLabel("BN_DemandSummary_Column", label) <= 0) {
                return false;
            }
        }
        return true;
    }

    private List<String> loadDistinctPeriods(String table, boolean viewAll, String uploadUser) {
        String alias = "t";
        String sql = "SELECT " + alias + ".PeriodLabel, MIN(" + alias + ".PeriodColNo) AS MinColNo FROM dbo." + table
                + " " + alias + " WHERE " + alias + ".PeriodLabel IS NOT NULL AND LTRIM(RTRIM(" + alias
                + ".PeriodLabel))<>'' AND " + alias + ".PeriodColNo IS NOT NULL"
                + (viewAll ? "" : " AND " + alias + ".UploadUser=?")
                + (viewAll && BnImportBatch.isEnabled(jdbc)
                ? " AND " + BnUserDataScope.activeBatchForViewAll(alias) : "")
                + (!viewAll ? BnUserDataScope.activeBatchFilterAliased(jdbc, alias) : "")
                + " GROUP BY " + alias + ".PeriodLabel ORDER BY MIN(" + alias + ".PeriodColNo), " + alias
                + ".PeriodLabel";
        List<Map<String, Object>> rows;
        if (viewAll) {
            rows = jdbc.queryForList(sql);
        } else if (BnImportBatch.isEnabled(jdbc)) {
            rows = jdbc.queryForList(sql, uploadUser, uploadUser);
        } else {
            rows = jdbc.queryForList(sql, uploadUser);
        }
        List<String> out = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            out.add(BnPeriodUtil.canonicalPeriodLabel(String.valueOf(row.get("PeriodLabel"))));
        }
        return out;
    }

    private List<String> loadDistinctDemandColumns() {
        String sql = "SELECT PeriodLabel, MIN(PeriodColNo) AS MinColNo FROM dbo.BN_DemandSummary_Column"
                + " WHERE PeriodLabel IS NOT NULL AND LTRIM(RTRIM(PeriodLabel))<>'' "
                + "AND PeriodColNo IS NOT NULL"
                + " GROUP BY PeriodLabel ORDER BY MIN(PeriodColNo), PeriodLabel";
        List<Map<String, Object>> rows = jdbc.queryForList(sql);
        List<String> out = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            out.add(BnPeriodUtil.canonicalPeriodLabel(String.valueOf(row.get("PeriodLabel"))));
        }
        return out;
    }

    private boolean tableExists(String table) {
        Integer n = jdbc.queryForObject(
                "SELECT COUNT(1) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA='dbo' AND TABLE_NAME=?",
                Integer.class, table);
        return n != null && n > 0;
    }
}
