-- ============================================================
-- Demand Plan 变更数据修改日志（生产发布 / 幂等 / 不删表）
-- ============================================================
-- 说明：
--   - 创建表 demand_plan_change_data_log
--   - 用于记录 demandPlan「变更数据」每次修改的 period_before / period_after
--   - 不记录用户信息
-- ============================================================

SET NOCOUNT ON;
GO

-- 建表：demand_plan_change_data_log
IF OBJECT_ID(N'dbo.demand_plan_change_data_log', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.demand_plan_change_data_log (
        id BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT PK_demand_plan_change_data_log PRIMARY KEY,
        year INT NOT NULL,
        pc NVARCHAR(120) NULL,
        product_group NVARCHAR(120) NULL,
        pm NVARCHAR(100) NULL,
        project_name NVARCHAR(200) NULL,
        project_code NVARCHAR(120) NULL,
        site NVARCHAR(100) NULL,
        line_type NVARCHAR(100) NULL,
        process NVARCHAR(100) NULL,
        process_cycle NVARCHAR(100) NULL,
        item NVARCHAR(120) NULL,
        operation_id NVARCHAR(64) NULL, -- 同一次提交/删除/恢复动作的批次号
        change_type NVARCHAR(10) NULL, -- INSERT / UPDATE / DELETE
        changed_period_keys NVARCHAR(MAX) NULL, -- JSON array
        period_before NVARCHAR(MAX) NOT NULL,   -- JSON object
        period_after NVARCHAR(MAX) NOT NULL,    -- JSON object
        created_at DATETIME2 NOT NULL DEFAULT GETDATE(),
        is_obsolete BIT NOT NULL CONSTRAINT DF_demand_plan_change_log_is_obsolete DEFAULT 0
    );

    CREATE INDEX idx_demand_plan_change_log_year ON dbo.demand_plan_change_data_log(year);
    CREATE INDEX idx_demand_plan_change_log_operation_id ON dbo.demand_plan_change_data_log(operation_id);
    CREATE INDEX idx_demand_plan_change_log_created_at ON dbo.demand_plan_change_data_log(created_at);
    PRINT '表 demand_plan_change_data_log 创建成功';
END
ELSE
BEGIN
    PRINT '表 demand_plan_change_data_log 已存在';
    IF COL_LENGTH(N'dbo.demand_plan_change_data_log', N'is_obsolete') IS NULL
    BEGIN
        ALTER TABLE dbo.demand_plan_change_data_log
            ADD is_obsolete BIT NOT NULL CONSTRAINT DF_demand_plan_change_log_is_obsolete2 DEFAULT 0;
        PRINT '已补齐列 is_obsolete';
    END
    IF COL_LENGTH(N'dbo.demand_plan_change_data_log', N'operation_id') IS NULL
    BEGIN
        ALTER TABLE dbo.demand_plan_change_data_log
            ADD operation_id NVARCHAR(64) NULL;
        PRINT '已补齐列 operation_id';
    END
END
GO

-- 老数据兜底：没有 operation_id 的历史记录按 id 补一条独立批次
UPDATE dbo.demand_plan_change_data_log
SET operation_id = CONCAT(N'LEGACY-', CAST(id AS NVARCHAR(64)))
WHERE operation_id IS NULL OR LTRIM(RTRIM(operation_id)) = N'';
GO

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE object_id = OBJECT_ID(N'dbo.demand_plan_change_data_log')
      AND name = N'idx_demand_plan_change_log_operation_id'
)
BEGIN
    CREATE INDEX idx_demand_plan_change_log_operation_id
    ON dbo.demand_plan_change_data_log(operation_id);
END
GO

