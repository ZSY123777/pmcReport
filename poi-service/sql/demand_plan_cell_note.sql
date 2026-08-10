-- ============================================================
-- Demand Plan 单元格备注（生产发布 / 幂等 / 不删表）
-- ============================================================
SET NOCOUNT ON;
GO

IF OBJECT_ID(N'dbo.demand_plan_cell_note', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.demand_plan_cell_note (
        id BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT PK_demand_plan_cell_note PRIMARY KEY,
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
        column_key NVARCHAR(100) NOT NULL,
        note_content NVARCHAR(1000) NOT NULL,
        created_at DATETIME2 NOT NULL DEFAULT GETDATE()
    );

    CREATE INDEX idx_demand_plan_cell_note_lookup
        ON dbo.demand_plan_cell_note(year, project_name, project_code, item, column_key, created_at);
    PRINT '表 demand_plan_cell_note 创建成功';
END
ELSE
BEGIN
    PRINT '表 demand_plan_cell_note 已存在';
END
GO

