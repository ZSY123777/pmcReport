package com.pva.bottleneck;

import org.springframework.jdbc.core.JdbcTemplate;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 读取 {@code BN_PeriodSplitMeta}，供导出高亮拆月四周列?*/
public final class BnSplitMonthMeta {

    private BnSplitMonthMeta() {
    }

    public static Set<String> weekLabels(JdbcTemplate jdbc, boolean viewAll, String uploadUser) {
        if (jdbc == null) {
            return Set.of();
        }
        if (!tableExists(jdbc)) {
            return Set.of();
        }
        if (viewAll) {
            Set<String> out = new LinkedHashSet<>();
            List<String> users = jdbc.queryForList(
                    "SELECT DISTINCT UploadUser FROM dbo.BN_PeriodSplitMeta", String.class);
            for (String user : users) {
                out.addAll(weekLabelsForUser(jdbc, user));
            }
            return out;
        }
        return weekLabelsForUser(jdbc, uploadUser);
    }

    public static Set<String> weekLabels(JdbcTemplate jdbc, String uploadUser) {
        return weekLabels(jdbc, false, uploadUser);
    }

    private static Set<String> weekLabelsForUser(JdbcTemplate jdbc, String uploadUser) {
        if (uploadUser == null || uploadUser.isEmpty()) {
            return Set.of();
        }
        // BN_PeriodSplitMeta 无 ImportBatchId，勿走 BnUserDataScope 批次过滤
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT Week1Label, Week2Label, Week3Label, Week4Label "
                        + "FROM dbo.BN_PeriodSplitMeta WHERE UploadUser=?",
                uploadUser);
        if (rows.isEmpty()) {
            return Set.of();
        }
        Map<String, Object> row = rows.get(0);
        Set<String> out = new LinkedHashSet<>();
        addLabel(out, row.get("Week1Label"));
        addLabel(out, row.get("Week2Label"));
        addLabel(out, row.get("Week3Label"));
        addLabel(out, row.get("Week4Label"));
        return out;
    }

    public static void save(JdbcTemplate jdbc, String uploadUser, String sourceMonth, List<String> weekLabels) {
        if (weekLabels == null || weekLabels.size() < BnMonthWeekSplitter.WEEKS_PER_MONTH) {
            throw new IllegalArgumentException("需?4 个周标签");
        }
        jdbc.update("DELETE FROM dbo.BN_PeriodSplitMeta WHERE UploadUser=?", uploadUser);
        jdbc.update(
                "INSERT INTO dbo.BN_PeriodSplitMeta(UploadUser, SourceMonth, Week1Label, Week2Label, Week3Label, Week4Label) "
                        + "VALUES (?,?,?,?,?,?)",
                uploadUser, sourceMonth, weekLabels.get(0), weekLabels.get(1), weekLabels.get(2), weekLabels.get(3));
    }

    public static void clear(JdbcTemplate jdbc, String uploadUser) {
        if (tableExists(jdbc)) {
            jdbc.update("DELETE FROM dbo.BN_PeriodSplitMeta WHERE UploadUser=?", uploadUser);
        }
    }

    private static void addLabel(Set<String> out, Object raw) {
        if (raw == null) {
            return;
        }
        String label = BnPeriodUtil.canonicalPeriodLabel(String.valueOf(raw));
        if (!label.isEmpty()) {
            out.add(label);
            out.add(BnPeriodUtil.rangeMatchKey(label));
        }
    }

    private static boolean tableExists(JdbcTemplate jdbc) {
        Integer n = jdbc.queryForObject(
                "SELECT COUNT(1) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA='dbo' AND TABLE_NAME='BN_PeriodSplitMeta'",
                Integer.class);
        return n != null && n > 0;
    }
}
