package com.pva.bottleneck;

import org.springframework.jdbc.core.JdbcTemplate;

/** 按 UploadUser 清理瓶颈明细表（分批 DELETE，或按 ImportBatchId 清旧批次）。 */
public final class BnUploadUserCleaner {

    private static final int BATCH = 10000;

    private BnUploadUserCleaner() {
    }

    /** 未启用批次导入时的全量替换：删该用户全部行。 */
    public static void deleteByUploadUser(JdbcTemplate jdbc, String table, String uploadUser) {
        String sql = "DELETE TOP (" + BATCH + ") FROM dbo." + table + " WHERE UploadUser = ?";
        int deleted;
        do {
            deleted = jdbc.update(sql, uploadUser);
        } while (deleted >= BATCH);
    }

    /** 批次导入成功后：后台删该用户旧批次（不影响当前 ActiveBatchId）。 */
    public static void purgeStaleBatches(JdbcTemplate jdbc, String table, String uploadUser, long activeBatchId) {
        String sql = "DELETE TOP (" + BATCH + ") FROM dbo." + table
                + " WHERE UploadUser = ? AND ImportBatchId <> ?";
        int deleted;
        do {
            deleted = jdbc.update(sql, uploadUser, activeBatchId);
        } while (deleted >= BATCH);
    }

    /** 导入失败：丢弃未激活的新批次。 */
    public static void purgeExactBatch(JdbcTemplate jdbc, String table, String uploadUser, long batchId) {
        String sql = "DELETE TOP (" + BATCH + ") FROM dbo." + table
                + " WHERE UploadUser = ? AND ImportBatchId = ?";
        int deleted;
        do {
            deleted = jdbc.update(sql, uploadUser, batchId);
        } while (deleted >= BATCH);
    }
}
