package com.pva.mrp;

import org.springframework.jdbc.core.JdbcTemplate;

/** mrp_mps_plan_period（机种产销时间列轴）。 */
final class MrpMpsPlanPeriodSchema {

    private static volatile boolean READY;

    private MrpMpsPlanPeriodSchema() {
    }

    static void ensure(JdbcTemplate jdbc) {
        if (READY) {
            return;
        }
        synchronized (MrpMpsPlanPeriodSchema.class) {
            if (READY) {
                return;
            }
            try {
                jdbc.execute(
                        "IF OBJECT_ID(N'dbo.mrp_mps_plan_period', N'U') IS NULL "
                                + "CREATE TABLE dbo.mrp_mps_plan_period ("
                                + "id UNIQUEIDENTIFIER NOT NULL CONSTRAINT DF_mrp_mps_plan_period_id2 DEFAULT (NEWID()), "
                                + "file_id INT NOT NULL, upload_batch NVARCHAR(30) NULL, col_ord INT NOT NULL, "
                                + "time_label NVARCHAR(80) NULL, bucket_start DATE NOT NULL, bucket_end DATE NULL, "
                                + "month_key NVARCHAR(10) NULL, upload_time DATETIME NULL, "
                                + "CONSTRAINT PK_mrp_mps_plan_period2 PRIMARY KEY CLUSTERED (id))");
            } catch (Exception ignored) {
                // full DDL via /mrp/schema/init
            }
            READY = true;
        }
    }
}