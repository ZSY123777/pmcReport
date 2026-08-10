-- ============================================================
-- 物耗页面 (materialCost) 完整建表脚本
-- 包含：material_cost_import_master
-- 注意：report_column_settings 共用表已在 lplan.sql 中创建
-- ============================================================

-- USE BudgetDB;   -- 开发/测试
-- USE ProjMTR;    -- 生产（按需取消注释其一）
GO

PRINT '========== Material Cost 建表脚本开始 ==========';
GO

-- ============================================================
-- 1. 物耗导入主表 (material_cost_import_master)
-- ============================================================
IF NOT EXISTS (SELECT * FROM sys.objects WHERE object_id = OBJECT_ID(N'dbo.material_cost_import_master') AND type IN (N'U'))
BEGIN
    CREATE TABLE dbo.material_cost_import_master (
        import_id INT IDENTITY(1,1) PRIMARY KEY,
        year INT NOT NULL,
        month INT NOT NULL,
        version NVARCHAR(50) NOT NULL,
        remarks NVARCHAR(500) NULL,
        file_id INT NULL,
        html_file_path NVARCHAR(500) NULL,
        data_json NVARCHAR(MAX) NULL,
        created_at DATETIME2 DEFAULT GETDATE()
    );
    CREATE INDEX idx_material_cost_import_year_month ON dbo.material_cost_import_master(year, month);
    CREATE INDEX idx_material_cost_import_version ON dbo.material_cost_import_master(version);
    CREATE INDEX idx_material_cost_import_created_at ON dbo.material_cost_import_master(created_at DESC);
    PRINT '表 material_cost_import_master 创建成功';
END
ELSE
    PRINT '表 material_cost_import_master 已存在';
GO

-- ============================================================
-- 2. 报表列设置表 (report_column_settings) — 若未由 lplan.sql 创建
-- ============================================================
IF NOT EXISTS (SELECT * FROM sys.objects WHERE object_id = OBJECT_ID(N'dbo.report_column_settings') AND type IN (N'U'))
BEGIN
    CREATE TABLE dbo.report_column_settings (
        id INT IDENTITY(1,1) PRIMARY KEY,
        report_type NVARCHAR(50) NOT NULL,
        user_id NVARCHAR(100) NULL,
        selected_columns NVARCHAR(MAX) NULL,
        column_groups NVARCHAR(MAX) NULL,
        current_group_id NVARCHAR(100) NULL,
        created_at DATETIME2 DEFAULT GETDATE(),
        updated_at DATETIME2 DEFAULT GETDATE()
    );
    CREATE INDEX idx_report_column_settings_report_type ON dbo.report_column_settings(report_type);
    CREATE INDEX idx_report_column_settings_user_id ON dbo.report_column_settings(user_id);
    CREATE UNIQUE INDEX idx_report_column_settings_unique ON dbo.report_column_settings(report_type, user_id);
    PRINT '表 report_column_settings 创建成功';
END
ELSE
    PRINT '表 report_column_settings 已存在';
GO

-- ============================================================
-- 3. 增量：表头样式字段（已有库执行）
-- ============================================================
IF NOT EXISTS (
    SELECT 1 FROM sys.columns
    WHERE object_id = OBJECT_ID(N'dbo.material_cost_import_master')
      AND name = 'header_style_json'
)
BEGIN
    ALTER TABLE dbo.material_cost_import_master
        ADD header_style_json NVARCHAR(MAX) NULL;
    PRINT '列 material_cost_import_master.header_style_json 添加成功';
END
ELSE
    PRINT '列 material_cost_import_master.header_style_json 已存在';
GO

PRINT '========== Material Cost 建表脚本结束 ==========';
GO
