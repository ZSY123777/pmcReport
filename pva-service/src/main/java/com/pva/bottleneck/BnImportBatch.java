package com.pva.bottleneck;

import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Types;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 导入批次：新数据先 BulkCopy（带 ImportBatchId），成功后切换 BN_ImportActive 指针，
 * 旧批次在后台分批 DELETE，不影响其他 UploadUser。
 */
public final class BnImportBatch {

    private static final String[] DATA_TABLES = {
            "BN_AltGroup", "BN_ProdPlan", "BN_BomList", "BN_MaterialMaster",
            "BN_Inventory", "BN_InventoryBlock", "BN_ArrivalPlan", "BN_LocationOwner", "BN_SheetExtra",
            "BN_ProdPlanFormula"
    };

    private static final ExecutorService PURGE_EXECUTOR = Executors.newSingleThreadExecutor(new ThreadFactory() {
        private final AtomicInteger n = new AtomicInteger();

        @Override
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "bn-import-purge-" + n.incrementAndGet());
            t.setDaemon(true);
            return t;
        }
    });

    private static volatile Boolean enabled;

    private BnImportBatch() {
    }

    public static boolean isEnabled(JdbcTemplate jdbc) {
        if (enabled != null) {
            return enabled;
        }
        synchronized (BnImportBatch.class) {
            if (enabled != null) {
                return enabled;
            }
            try {
                enabled = tableExists(jdbc, "BN_ImportActive")
                        && columnExists(jdbc, "BN_RdDemand", "ImportBatchId");
            } catch (Exception ex) {
                enabled = Boolean.FALSE;
            }
            return enabled;
        }
    }

    public static long newBatchId() {
        return System.currentTimeMillis();
    }

    public static BnBulkInserter bulk(JdbcTemplate jdbc, String table, String[] columns, int[] jdbcTypes,
                                      long batchId) {
        if (!isEnabled(jdbc)) {
            return new BnBulkInserter(jdbc, table, columns, jdbcTypes);
        }
        String[] cols = Arrays.copyOf(columns, columns.length + 1);
        cols[columns.length] = "ImportBatchId";
        int[] types = Arrays.copyOf(jdbcTypes, jdbcTypes.length + 1);
        types[jdbcTypes.length] = Types.BIGINT;
        return new BatchTaggingBulkInserter(jdbc, table, cols, types, batchId);
    }

    public static void activate(JdbcTemplate jdbc, String uploadUser, long batchId) {
        if (!isEnabled(jdbc)) {
            return;
        }
        int n = jdbc.update(
                "UPDATE dbo.BN_ImportActive SET ActiveBatchId=?, UpdatedAt=GETDATE() WHERE UploadUser=?",
                batchId, uploadUser);
        if (n == 0) {
            jdbc.update(
                    "INSERT INTO dbo.BN_ImportActive(UploadUser, ActiveBatchId, UpdatedAt) VALUES (?,?,GETDATE())",
                    uploadUser, batchId);
        }
        jdbc.update("DELETE FROM dbo.BN_PeriodSplitMeta WHERE UploadUser=?", uploadUser);
    }

    public static void purgeStaleAsync(JdbcTemplate jdbc, String uploadUser, long activeBatchId) {
        if (!isEnabled(jdbc)) {
            return;
        }
        PURGE_EXECUTOR.execute(() -> {
            for (String table : DATA_TABLES) {
                if (!tableExists(jdbc, table)) {
                    continue;
                }
                BnUploadUserCleaner.purgeStaleBatches(jdbc, table, uploadUser, activeBatchId);
            }
        });
    }

    public static void discardFailedBatch(JdbcTemplate jdbc, String uploadUser, long batchId) {
        if (!isEnabled(jdbc)) {
            return;
        }
        for (String table : DATA_TABLES) {
            if (!tableExists(jdbc, table)) {
                continue;
            }
            BnUploadUserCleaner.purgeExactBatch(jdbc, table, uploadUser, batchId);
        }
    }

    private static boolean tableExists(JdbcTemplate jdbc, String table) {
        Integer n = jdbc.queryForObject(
                "SELECT COUNT(1) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA='dbo' AND TABLE_NAME=?",
                Integer.class, table);
        return n != null && n > 0;
    }

    private static boolean columnExists(JdbcTemplate jdbc, String table, String column) {
        Integer n = jdbc.queryForObject(
                "SELECT COUNT(1) FROM sys.columns WHERE object_id=OBJECT_ID(?) AND name=?",
                Integer.class, "dbo." + table, column);
        return n != null && n > 0;
    }

    private static final class BatchTaggingBulkInserter extends BnBulkInserter {
        private final long batchId;

        BatchTaggingBulkInserter(JdbcTemplate jdbc, String table, String[] columns, int[] jdbcTypes, long batchId) {
            super(jdbc, table, columns, jdbcTypes);
            this.batchId = batchId;
        }

        @Override
        public void add(Object... row) {
            Object[] tagged = Arrays.copyOf(row, row.length + 1);
            tagged[row.length] = batchId;
            super.add(tagged);
        }
    }
}
