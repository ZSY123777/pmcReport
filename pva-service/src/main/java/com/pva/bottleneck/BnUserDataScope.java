package com.pva.bottleneck;

import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Map;

/** 瓶颈明细读路径：仅返回当前 UploadUser 的 ActiveBatchId 批次。 */
public final class BnUserDataScope {

    private static final String ACTIVE_BATCH_FILTER =
            " AND ImportBatchId = COALESCE((SELECT ActiveBatchId FROM dbo.BN_ImportActive WHERE UploadUser=?), 0)";

    private BnUserDataScope() {
    }

    public static String userWhere(JdbcTemplate jdbc) {
        if (!BnImportBatch.isEnabled(jdbc)) {
            return "UploadUser=?";
        }
        return "UploadUser=?" + ACTIVE_BATCH_FILTER;
    }

    public static Object[] bindUser(JdbcTemplate jdbc, String uploadUser) {
        if (!BnImportBatch.isEnabled(jdbc)) {
            return new Object[]{uploadUser};
        }
        return new Object[]{uploadUser, uploadUser};
    }

    public static List<Map<String, Object>> queryForList(JdbcTemplate jdbc, String sql, String uploadUser) {
        return jdbc.queryForList(applyUserFilter(jdbc, sql), bindUser(jdbc, uploadUser));
    }

    /** 将 {@code WHERE UploadUser=?} 扩展为仅读当前激活批次。 */
    public static String applyUserFilter(JdbcTemplate jdbc, String sql) {
        if (!BnImportBatch.isEnabled(jdbc)) {
            return sql;
        }
        return sql.replace("WHERE UploadUser=?", "WHERE UploadUser=?" + ACTIVE_BATCH_FILTER);
    }

    /** viewAll 时按各行 UploadUser 取各自激活批次。 */
    public static String activeBatchForViewAll(String tableAlias) {
        return tableAlias + ".ImportBatchId = COALESCE((SELECT a.ActiveBatchId FROM dbo.BN_ImportActive a "
                + "WHERE a.UploadUser=" + tableAlias + ".UploadUser), 0)";
    }

    /** 单用户查询时追加激活批次条件（需再绑定一次 uploadUser）。 */
    public static String activeBatchFilterAliased(JdbcTemplate jdbc, String tableAlias) {
        if (!BnImportBatch.isEnabled(jdbc)) {
            return "";
        }
        return " AND " + tableAlias + ".ImportBatchId = COALESCE((SELECT ActiveBatchId FROM dbo.BN_ImportActive "
                + "WHERE UploadUser=?), 0)";
    }
}
