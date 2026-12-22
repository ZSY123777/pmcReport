package com.pva.mrp;

import org.springframework.jdbc.core.JdbcTemplate;

/** mrp_production_plan 扩列（与 mrp_engine/sql/mrp_schema.sql 同步）。 */
final class MrpProductionPlanSchema {

    /** 列名已是 PascalCase。旧补丁按小写判断会在区分大小写的库上误加一列。 */
    private static final String[] PATCH = {
            "IF COL_LENGTH('dbo.mrp_production_plan', 'source_kind') IS NULL "
                    + "ALTER TABLE dbo.mrp_production_plan ADD source_kind NVARCHAR(30) NULL",
            "IF COL_LENGTH('dbo.mrp_production_plan', 'file_id') IS NULL "
                    + "ALTER TABLE dbo.mrp_production_plan ADD file_id INT NULL",
            "IF COL_LENGTH('dbo.mrp_production_plan', 'period_key') IS NULL "
                    + "ALTER TABLE dbo.mrp_production_plan ADD period_key NVARCHAR(20) NULL",
            "IF COL_LENGTH('dbo.mrp_production_plan', 'metric') IS NULL "
                    + "ALTER TABLE dbo.mrp_production_plan ADD metric NVARCHAR(120) NULL",
            "IF COL_LENGTH('dbo.mrp_production_plan', 'time_label') IS NULL "
                    + "ALTER TABLE dbo.mrp_production_plan ADD time_label NVARCHAR(80) NULL",
            "IF COL_LENGTH('dbo.mrp_production_plan', 'value_raw') IS NULL "
                    + "ALTER TABLE dbo.mrp_production_plan ADD value_raw NVARCHAR(200) NULL",
            "IF COL_LENGTH('dbo.mrp_production_plan', 'sales_forecast_plant') IS NULL "
                    + "ALTER TABLE dbo.mrp_production_plan ADD sales_forecast_plant NVARCHAR(20) NULL",
            "IF COL_LENGTH('dbo.mrp_production_plan', 'dept') IS NULL "
                    + "ALTER TABLE dbo.mrp_production_plan ADD dept NVARCHAR(80) NULL",
            "IF COL_LENGTH('dbo.mrp_production_plan', 'rate') IS NULL "
                    + "ALTER TABLE dbo.mrp_production_plan ADD rate NVARCHAR(50) NULL",
            "IF COL_LENGTH('dbo.mrp_production_plan', 'rd_zh_pc') IS NULL "
                    + "ALTER TABLE dbo.mrp_production_plan ADD rd_zh_pc NVARCHAR(50) NULL",
            "IF COL_LENGTH('dbo.mrp_production_plan', 'sm_mm') IS NULL "
                    + "ALTER TABLE dbo.mrp_production_plan ADD sm_mm NVARCHAR(50) NULL",
            "IF COL_LENGTH('dbo.mrp_production_plan', 'platform') IS NULL "
                    + "ALTER TABLE dbo.mrp_production_plan ADD platform NVARCHAR(50) NULL",
            "IF COL_LENGTH('dbo.mrp_production_plan', 'major_model') IS NULL "
                    + "ALTER TABLE dbo.mrp_production_plan ADD major_model NVARCHAR(50) NULL",
            "IF COL_LENGTH('dbo.mrp_production_plan', 'model_dp_mrp') IS NULL "
                    + "ALTER TABLE dbo.mrp_production_plan ADD model_dp_mrp NVARCHAR(80) NULL",
            "IF COL_LENGTH('dbo.mrp_production_plan', 'customer') IS NULL "
                    + "ALTER TABLE dbo.mrp_production_plan ADD customer NVARCHAR(100) NULL",
            "IF COL_LENGTH('dbo.mrp_production_plan', 'config') IS NULL "
                    + "ALTER TABLE dbo.mrp_production_plan ADD config NVARCHAR(200) NULL",
            "IF COL_LENGTH('dbo.mrp_production_plan', 'last_month_open_wo') IS NULL "
                    + "ALTER TABLE dbo.mrp_production_plan ADD last_month_open_wo NVARCHAR(50) NULL",
            "IF COL_LENGTH('dbo.mrp_production_plan', 'wip_module_output') IS NULL "
                    + "ALTER TABLE dbo.mrp_production_plan ADD wip_module_output NVARCHAR(50) NULL",
            "IF COL_LENGTH('dbo.mrp_production_plan', 'module_stock') IS NULL "
                    + "ALTER TABLE dbo.mrp_production_plan ADD module_stock NVARCHAR(50) NULL",
            "IF COL_LENGTH('dbo.mrp_production_plan', 'vim_stock') IS NULL "
                    + "ALTER TABLE dbo.mrp_production_plan ADD vim_stock NVARCHAR(50) NULL",
            "IF COL_LENGTH('dbo.mrp_production_plan', 'open_sales_po') IS NULL "
                    + "ALTER TABLE dbo.mrp_production_plan ADD open_sales_po NVARCHAR(50) NULL",
            "IF COL_LENGTH('dbo.mrp_production_plan', 'total_yield') IS NULL "
                    + "ALTER TABLE dbo.mrp_production_plan ADD total_yield NVARCHAR(50) NULL",
            "IF COL_LENGTH('dbo.mrp_production_plan', 'total_cycle') IS NULL "
                    + "ALTER TABLE dbo.mrp_production_plan ADD total_cycle DECIMAL(8,2) NULL",
            "IF COL_LENGTH('dbo.mrp_production_plan', 'pic_version') IS NULL "
                    + "ALTER TABLE dbo.mrp_production_plan ADD pic_version NVARCHAR(50) NULL",
            "IF COL_LENGTH('dbo.mrp_production_plan', 'multiplier') IS NULL "
                    + "ALTER TABLE dbo.mrp_production_plan ADD multiplier NVARCHAR(50) NULL",
            "IF COL_LENGTH('dbo.mrp_production_plan', 'excel_row') IS NULL "
                    + "ALTER TABLE dbo.mrp_production_plan ADD excel_row INT NULL",
            "IF COL_LENGTH('dbo.mrp_production_plan', 'suite_seq') IS NULL "
                    + "ALTER TABLE dbo.mrp_production_plan ADD suite_seq INT NULL",
            "IF COL_LENGTH('dbo.mrp_production_plan', 'metric_slot') IS NULL "
                    + "ALTER TABLE dbo.mrp_production_plan ADD metric_slot SMALLINT NULL",
            "IF COL_LENGTH('dbo.mrp_production_plan', 'suite_anchor_excel_row') IS NULL "
                    + "ALTER TABLE dbo.mrp_production_plan ADD suite_anchor_excel_row INT NULL",
            "IF COL_LENGTH('dbo.mrp_production_plan', 'period_col_ord') IS NULL "
                    + "ALTER TABLE dbo.mrp_production_plan ADD period_col_ord INT NULL",
            "IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_mrp_production_plan_file' "
                    + "AND object_id = OBJECT_ID(N'dbo.mrp_production_plan')) "
                    + "CREATE NONCLUSTERED INDEX IX_mrp_production_plan_file "
                    + "ON dbo.mrp_production_plan (file_id, project_code, metric, bucket_start)",
            "IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_mrp_production_plan_metric' "
                    + "AND object_id = OBJECT_ID(N'dbo.mrp_production_plan')) "
                    + "CREATE NONCLUSTERED INDEX IX_mrp_production_plan_metric "
                    + "ON dbo.mrp_production_plan (project_code, metric, bucket_start)"
    };

    private static volatile boolean PATCHED;

    private MrpProductionPlanSchema() {
    }

    static void ensure(JdbcTemplate jdbc) {
        if (PATCHED) {
            return;
        }
        synchronized (MrpProductionPlanSchema.class) {
            if (PATCHED) {
                return;
            }
            runPatch(jdbc);
            PATCHED = true;
        }
    }

    private static void runPatch(JdbcTemplate jdbc) {
        try {
            jdbc.execute("ALTER TABLE dbo.mrp_production_plan ALTER COLUMN ItemType NVARCHAR(50) NOT NULL");
            jdbc.execute("ALTER TABLE dbo.mrp_production_plan ALTER COLUMN PlanQty DECIMAL(18,4) NULL");
            jdbc.execute("ALTER TABLE dbo.mrp_production_plan ALTER COLUMN BucketStart DATE NULL");
            jdbc.execute("ALTER TABLE dbo.mrp_production_plan ALTER COLUMN ValueRaw NVARCHAR(500) NULL");
            jdbc.execute("ALTER TABLE dbo.mrp_production_plan ALTER COLUMN TotalYield NVARCHAR(500) NULL");
            jdbc.execute("ALTER TABLE dbo.mrp_production_plan ALTER COLUMN Config NVARCHAR(500) NULL");
            jdbc.execute("ALTER TABLE dbo.mrp_production_plan ALTER COLUMN Rate NVARCHAR(200) NULL");
        } catch (Exception ignored) {
            // ignore
        }
    }
}