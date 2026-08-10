-- ============================================================
-- Demand Plan 生产发布脚本（SQL Server / 幂等 / 不删表）
-- 作用：
--   1) 创建/补齐 demand_plan_data
--   2) 创建/补齐 demand_plan_yield
--   3) 创建/补齐 demand_plan_beta_ramp
--   4) 为 excel_files 增加 file_category（需求计划导出模板隔离）
-- 说明：
--   - 本脚本不会 DROP 任何现有表
--   - 可重复执行（IF NOT EXISTS 防重）
-- ============================================================

SET NOCOUNT ON;
PRINT '========== Demand Plan 生产发布开始 ==========';
GO

-- 建议执行前手工选择目标库：
-- USE ProjMTR;
-- GO

-- ============================================================
-- 0) excel_files 增量字段：file_category
-- ============================================================
IF OBJECT_ID(N'dbo.excel_files', N'U') IS NULL
BEGIN
    PRINT '警告：表 dbo.excel_files 不存在，跳过 file_category 字段补齐';
END
ELSE
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM sys.columns
        WHERE object_id = OBJECT_ID(N'dbo.excel_files') AND name = N'file_category'
    )
    BEGIN
        ALTER TABLE dbo.excel_files ADD file_category NVARCHAR(64) NULL;
        PRINT '已添加字段 dbo.excel_files.file_category';
    END
    ELSE
        PRINT '字段 dbo.excel_files.file_category 已存在';
END
GO

-- ============================================================
-- 1) demand_plan_data
-- ============================================================
IF OBJECT_ID(N'dbo.demand_plan_data', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.demand_plan_data (
        id INT IDENTITY(1,1) NOT NULL CONSTRAINT PK_demand_plan_data PRIMARY KEY,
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
        project_sort_order INT NULL,
        period_data NVARCHAR(MAX) NULL,
        created_at DATETIME2 NULL CONSTRAINT DF_demand_plan_data_created_at DEFAULT GETDATE(),
        updated_at DATETIME2 NULL CONSTRAINT DF_demand_plan_data_updated_at DEFAULT GETDATE()
    );
    PRINT '已创建表 dbo.demand_plan_data';
END
ELSE
    PRINT '表 dbo.demand_plan_data 已存在，执行字段补齐';
GO

IF OBJECT_ID(N'dbo.demand_plan_data', N'U') IS NOT NULL
BEGIN
    IF COL_LENGTH('dbo.demand_plan_data', 'year') IS NULL ALTER TABLE dbo.demand_plan_data ADD year INT NOT NULL CONSTRAINT DF_demand_plan_data_year DEFAULT 0;
    IF COL_LENGTH('dbo.demand_plan_data', 'pc') IS NULL ALTER TABLE dbo.demand_plan_data ADD pc NVARCHAR(120) NULL;
    IF COL_LENGTH('dbo.demand_plan_data', 'product_group') IS NULL ALTER TABLE dbo.demand_plan_data ADD product_group NVARCHAR(120) NULL;
    IF COL_LENGTH('dbo.demand_plan_data', 'pm') IS NULL ALTER TABLE dbo.demand_plan_data ADD pm NVARCHAR(100) NULL;
    IF COL_LENGTH('dbo.demand_plan_data', 'project_name') IS NULL ALTER TABLE dbo.demand_plan_data ADD project_name NVARCHAR(200) NULL;
    IF COL_LENGTH('dbo.demand_plan_data', 'project_code') IS NULL ALTER TABLE dbo.demand_plan_data ADD project_code NVARCHAR(120) NULL;
    IF COL_LENGTH('dbo.demand_plan_data', 'site') IS NULL ALTER TABLE dbo.demand_plan_data ADD site NVARCHAR(100) NULL;
    IF COL_LENGTH('dbo.demand_plan_data', 'line_type') IS NULL ALTER TABLE dbo.demand_plan_data ADD line_type NVARCHAR(100) NULL;
    IF COL_LENGTH('dbo.demand_plan_data', 'process') IS NULL ALTER TABLE dbo.demand_plan_data ADD process NVARCHAR(100) NULL;
    IF COL_LENGTH('dbo.demand_plan_data', 'process_cycle') IS NULL ALTER TABLE dbo.demand_plan_data ADD process_cycle NVARCHAR(100) NULL;
    IF COL_LENGTH('dbo.demand_plan_data', 'item') IS NULL ALTER TABLE dbo.demand_plan_data ADD item NVARCHAR(120) NULL;
    IF COL_LENGTH('dbo.demand_plan_data', 'project_sort_order') IS NULL ALTER TABLE dbo.demand_plan_data ADD project_sort_order INT NULL;
    IF COL_LENGTH('dbo.demand_plan_data', 'period_data') IS NULL ALTER TABLE dbo.demand_plan_data ADD period_data NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.demand_plan_data', 'created_at') IS NULL ALTER TABLE dbo.demand_plan_data ADD created_at DATETIME2 NULL CONSTRAINT DF_demand_plan_data_created_at2 DEFAULT GETDATE();
    IF COL_LENGTH('dbo.demand_plan_data', 'updated_at') IS NULL ALTER TABLE dbo.demand_plan_data ADD updated_at DATETIME2 NULL CONSTRAINT DF_demand_plan_data_updated_at2 DEFAULT GETDATE();
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_demand_plan_data_uk' AND object_id = OBJECT_ID(N'dbo.demand_plan_data'))
BEGIN
    CREATE UNIQUE INDEX idx_demand_plan_data_uk
    ON dbo.demand_plan_data (year, pc, product_group, pm, project_name, project_code, site, line_type, process, item);
    PRINT '已创建索引 idx_demand_plan_data_uk';
END
ELSE
    PRINT '索引 idx_demand_plan_data_uk 已存在';
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_demand_plan_data_year' AND object_id = OBJECT_ID(N'dbo.demand_plan_data'))
    CREATE INDEX idx_demand_plan_data_year ON dbo.demand_plan_data (year);
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_demand_plan_data_project' AND object_id = OBJECT_ID(N'dbo.demand_plan_data'))
    CREATE INDEX idx_demand_plan_data_project ON dbo.demand_plan_data (project_name, project_code);
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_demand_plan_data_year_sort' AND object_id = OBJECT_ID(N'dbo.demand_plan_data'))
    CREATE INDEX idx_demand_plan_data_year_sort ON dbo.demand_plan_data (year, project_sort_order);
GO

;WITH project_seed AS (
    SELECT
        year,
        ISNULL(pc,'') AS pc_n,
        ISNULL(product_group,'') AS pg_n,
        ISNULL(pm,'') AS pm_n,
        ISNULL(project_name,'') AS pn_n,
        ISNULL(project_code,'') AS pcod_n,
        ISNULL(site,'') AS site_n,
        ISNULL(line_type,'') AS lt_n,
        ISNULL(process,'') AS proc_n,
        MIN(id) AS min_id
    FROM dbo.demand_plan_data
    GROUP BY
        year, ISNULL(pc,''), ISNULL(product_group,''), ISNULL(pm,''), ISNULL(project_name,''),
        ISNULL(project_code,''), ISNULL(site,''), ISNULL(line_type,''), ISNULL(process,'')
),
project_rank AS (
    SELECT
        year, pc_n, pg_n, pm_n, pn_n, pcod_n, site_n, lt_n, proc_n,
        DENSE_RANK() OVER (PARTITION BY year ORDER BY min_id ASC) AS sort_no
    FROM project_seed
)
UPDATE t
SET t.project_sort_order = r.sort_no
FROM dbo.demand_plan_data t
INNER JOIN project_rank r
    ON t.year = r.year
    AND ISNULL(t.pc,'') = r.pc_n
    AND ISNULL(t.product_group,'') = r.pg_n
    AND ISNULL(t.pm,'') = r.pm_n
    AND ISNULL(t.project_name,'') = r.pn_n
    AND ISNULL(t.project_code,'') = r.pcod_n
    AND ISNULL(t.site,'') = r.site_n
    AND ISNULL(t.line_type,'') = r.lt_n
    AND ISNULL(t.process,'') = r.proc_n
WHERE t.project_sort_order IS NULL;
GO

-- ============================================================
-- 2) demand_plan_yield
-- ============================================================
IF OBJECT_ID(N'dbo.demand_plan_yield', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.demand_plan_yield (
        id INT IDENTITY(1,1) NOT NULL CONSTRAINT PK_demand_plan_yield PRIMARY KEY,
        year INT NOT NULL,
        aux_col NVARCHAR(200) NULL,
        aux_item NVARCHAR(200) NULL,
        module_output_aux NVARCHAR(200) NULL,
        monthly_aux NVARCHAR(200) NULL,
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
        avg_val NVARCHAR(100) NULL,
        period_data NVARCHAR(MAX) NULL,
        created_at DATETIME2 NULL CONSTRAINT DF_demand_plan_yield_created_at DEFAULT GETDATE(),
        updated_at DATETIME2 NULL CONSTRAINT DF_demand_plan_yield_updated_at DEFAULT GETDATE()
    );
    PRINT '已创建表 dbo.demand_plan_yield';
END
ELSE
    PRINT '表 dbo.demand_plan_yield 已存在，执行字段补齐';
GO

IF OBJECT_ID(N'dbo.demand_plan_yield', N'U') IS NOT NULL
BEGIN
    IF COL_LENGTH('dbo.demand_plan_yield', 'year') IS NULL ALTER TABLE dbo.demand_plan_yield ADD year INT NOT NULL CONSTRAINT DF_demand_plan_yield_year DEFAULT 0;
    IF COL_LENGTH('dbo.demand_plan_yield', 'aux_col') IS NULL ALTER TABLE dbo.demand_plan_yield ADD aux_col NVARCHAR(200) NULL;
    IF COL_LENGTH('dbo.demand_plan_yield', 'aux_item') IS NULL ALTER TABLE dbo.demand_plan_yield ADD aux_item NVARCHAR(200) NULL;
    IF COL_LENGTH('dbo.demand_plan_yield', 'module_output_aux') IS NULL ALTER TABLE dbo.demand_plan_yield ADD module_output_aux NVARCHAR(200) NULL;
    IF COL_LENGTH('dbo.demand_plan_yield', 'monthly_aux') IS NULL ALTER TABLE dbo.demand_plan_yield ADD monthly_aux NVARCHAR(200) NULL;
    IF COL_LENGTH('dbo.demand_plan_yield', 'pc') IS NULL ALTER TABLE dbo.demand_plan_yield ADD pc NVARCHAR(120) NULL;
    IF COL_LENGTH('dbo.demand_plan_yield', 'product_group') IS NULL ALTER TABLE dbo.demand_plan_yield ADD product_group NVARCHAR(120) NULL;
    IF COL_LENGTH('dbo.demand_plan_yield', 'pm') IS NULL ALTER TABLE dbo.demand_plan_yield ADD pm NVARCHAR(100) NULL;
    IF COL_LENGTH('dbo.demand_plan_yield', 'project_name') IS NULL ALTER TABLE dbo.demand_plan_yield ADD project_name NVARCHAR(200) NULL;
    IF COL_LENGTH('dbo.demand_plan_yield', 'project_code') IS NULL ALTER TABLE dbo.demand_plan_yield ADD project_code NVARCHAR(120) NULL;
    IF COL_LENGTH('dbo.demand_plan_yield', 'site') IS NULL ALTER TABLE dbo.demand_plan_yield ADD site NVARCHAR(100) NULL;
    IF COL_LENGTH('dbo.demand_plan_yield', 'line_type') IS NULL ALTER TABLE dbo.demand_plan_yield ADD line_type NVARCHAR(100) NULL;
    IF COL_LENGTH('dbo.demand_plan_yield', 'process') IS NULL ALTER TABLE dbo.demand_plan_yield ADD process NVARCHAR(100) NULL;
    IF COL_LENGTH('dbo.demand_plan_yield', 'process_cycle') IS NULL ALTER TABLE dbo.demand_plan_yield ADD process_cycle NVARCHAR(100) NULL;
    IF COL_LENGTH('dbo.demand_plan_yield', 'item') IS NULL ALTER TABLE dbo.demand_plan_yield ADD item NVARCHAR(120) NULL;
    IF COL_LENGTH('dbo.demand_plan_yield', 'avg_val') IS NULL ALTER TABLE dbo.demand_plan_yield ADD avg_val NVARCHAR(100) NULL;
    IF COL_LENGTH('dbo.demand_plan_yield', 'period_data') IS NULL ALTER TABLE dbo.demand_plan_yield ADD period_data NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.demand_plan_yield', 'created_at') IS NULL ALTER TABLE dbo.demand_plan_yield ADD created_at DATETIME2 NULL CONSTRAINT DF_demand_plan_yield_created_at2 DEFAULT GETDATE();
    IF COL_LENGTH('dbo.demand_plan_yield', 'updated_at') IS NULL ALTER TABLE dbo.demand_plan_yield ADD updated_at DATETIME2 NULL CONSTRAINT DF_demand_plan_yield_updated_at2 DEFAULT GETDATE();
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_demand_plan_yield_year' AND object_id = OBJECT_ID(N'dbo.demand_plan_yield'))
    CREATE INDEX idx_demand_plan_yield_year ON dbo.demand_plan_yield (year);
GO

-- ============================================================
-- 3) demand_plan_beta_ramp
-- ============================================================
IF OBJECT_ID(N'dbo.demand_plan_beta_ramp', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.demand_plan_beta_ramp (
        id INT IDENTITY(1,1) NOT NULL CONSTRAINT PK_demand_plan_beta_ramp PRIMARY KEY,
        year INT NOT NULL,
        pc NVARCHAR(120) NULL,
        product_group NVARCHAR(120) NULL,
        pm NVARCHAR(100) NULL,
        project_name NVARCHAR(200) NULL,
        project_code NVARCHAR(120) NULL,
        site NVARCHAR(100) NULL,
        line_type NVARCHAR(100) NULL,
        process NVARCHAR(100) NULL,
        created_at DATETIME2 NULL CONSTRAINT DF_demand_plan_beta_ramp_created_at DEFAULT GETDATE()
    );
    PRINT '已创建表 dbo.demand_plan_beta_ramp';
END
ELSE
    PRINT '表 dbo.demand_plan_beta_ramp 已存在，执行字段补齐';
GO

IF OBJECT_ID(N'dbo.demand_plan_beta_ramp', N'U') IS NOT NULL
BEGIN
    IF COL_LENGTH('dbo.demand_plan_beta_ramp', 'year') IS NULL ALTER TABLE dbo.demand_plan_beta_ramp ADD year INT NOT NULL CONSTRAINT DF_demand_plan_beta_ramp_year DEFAULT 0;
    IF COL_LENGTH('dbo.demand_plan_beta_ramp', 'pc') IS NULL ALTER TABLE dbo.demand_plan_beta_ramp ADD pc NVARCHAR(120) NULL;
    IF COL_LENGTH('dbo.demand_plan_beta_ramp', 'product_group') IS NULL ALTER TABLE dbo.demand_plan_beta_ramp ADD product_group NVARCHAR(120) NULL;
    IF COL_LENGTH('dbo.demand_plan_beta_ramp', 'pm') IS NULL ALTER TABLE dbo.demand_plan_beta_ramp ADD pm NVARCHAR(100) NULL;
    IF COL_LENGTH('dbo.demand_plan_beta_ramp', 'project_name') IS NULL ALTER TABLE dbo.demand_plan_beta_ramp ADD project_name NVARCHAR(200) NULL;
    IF COL_LENGTH('dbo.demand_plan_beta_ramp', 'project_code') IS NULL ALTER TABLE dbo.demand_plan_beta_ramp ADD project_code NVARCHAR(120) NULL;
    IF COL_LENGTH('dbo.demand_plan_beta_ramp', 'site') IS NULL ALTER TABLE dbo.demand_plan_beta_ramp ADD site NVARCHAR(100) NULL;
    IF COL_LENGTH('dbo.demand_plan_beta_ramp', 'line_type') IS NULL ALTER TABLE dbo.demand_plan_beta_ramp ADD line_type NVARCHAR(100) NULL;
    IF COL_LENGTH('dbo.demand_plan_beta_ramp', 'process') IS NULL ALTER TABLE dbo.demand_plan_beta_ramp ADD process NVARCHAR(100) NULL;
    IF COL_LENGTH('dbo.demand_plan_beta_ramp', 'created_at') IS NULL ALTER TABLE dbo.demand_plan_beta_ramp ADD created_at DATETIME2 NULL CONSTRAINT DF_demand_plan_beta_ramp_created_at2 DEFAULT GETDATE();
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_demand_plan_beta_ramp_uk' AND object_id = OBJECT_ID(N'dbo.demand_plan_beta_ramp'))
BEGIN
    CREATE UNIQUE INDEX idx_demand_plan_beta_ramp_uk
    ON dbo.demand_plan_beta_ramp (year, pc, product_group, pm, project_name, project_code, site, line_type, process);
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_demand_plan_beta_ramp_year' AND object_id = OBJECT_ID(N'dbo.demand_plan_beta_ramp'))
    CREATE INDEX idx_demand_plan_beta_ramp_year ON dbo.demand_plan_beta_ramp (year);
GO

PRINT '========== Demand Plan 生产发布完成 ==========';
GO

