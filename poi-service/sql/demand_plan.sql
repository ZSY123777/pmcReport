-- ============================================================
-- 需求计划页面 (demandPlan) 完整建表脚本
-- 包含：demand_plan_data、demand_plan_yield
-- ============================================================

-- USE BudgetDB;   -- 开发/测试
-- USE ProjMTR;    -- 生产（按需取消注释其一）
GO

-- ============================================================
-- 1. 需求计划主表 (demand_plan_data)
-- ============================================================
IF EXISTS (
    SELECT * FROM sys.objects
    WHERE object_id = OBJECT_ID(N'dbo.demand_plan_data') AND type IN (N'U')
) BEGIN
    DROP TABLE dbo.demand_plan_data;
    PRINT '表已存在，已删除旧表 demand_plan_data';
END
GO

CREATE TABLE dbo.demand_plan_data (
    id INT IDENTITY(1,1) PRIMARY KEY,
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
    created_at DATETIME2 DEFAULT GETDATE(),
    updated_at DATETIME2 DEFAULT GETDATE()
);
GO

CREATE UNIQUE INDEX idx_demand_plan_data_uk
ON dbo.demand_plan_data (year, pc, product_group, pm, project_name, project_code, site, line_type, process, item);
GO

CREATE INDEX idx_demand_plan_data_year ON dbo.demand_plan_data (year);
CREATE INDEX idx_demand_plan_data_project ON dbo.demand_plan_data (project_name, project_code);
CREATE INDEX idx_demand_plan_data_year_sort ON dbo.demand_plan_data (year, project_sort_order);
GO

EXEC sp_addextendedproperty @name = N'MS_Description', @value = N'需求计划主表',
    @level0type = N'SCHEMA', @level0name = N'dbo',
    @level1type = N'TABLE', @level1name = N'demand_plan_data';
GO

PRINT '需求计划表 demand_plan_data 创建成功';
GO

-- ============================================================
-- 2. 需求计划良率表 (demand_plan_yield)
-- ============================================================
IF EXISTS (
    SELECT * FROM sys.objects
    WHERE object_id = OBJECT_ID(N'dbo.demand_plan_yield') AND type IN (N'U')
) BEGIN
    DROP TABLE dbo.demand_plan_yield;
    PRINT '表已存在，已删除旧表 demand_plan_yield';
END
GO

CREATE TABLE dbo.demand_plan_yield (
    id INT IDENTITY(1,1) PRIMARY KEY,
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
    created_at DATETIME2 DEFAULT GETDATE(),
    updated_at DATETIME2 DEFAULT GETDATE()
);
GO

CREATE INDEX idx_demand_plan_yield_year ON dbo.demand_plan_yield (year);
GO

EXEC sp_addextendedproperty @name = N'MS_Description', @value = N'需求计划良率表',
    @level0type = N'SCHEMA', @level0name = N'dbo',
    @level1type = N'TABLE', @level1name = N'demand_plan_yield';
GO

PRINT '需求计划良率表 demand_plan_yield 创建成功';
GO

-- ============================================================
-- 3. Beta~Ramp 项目标记表 (demand_plan_beta_ramp)
-- 按项目级8列复合键标记哪些项目属于 Beta~Ramp
-- ============================================================
IF NOT EXISTS (SELECT * FROM sys.objects WHERE object_id = OBJECT_ID(N'dbo.demand_plan_beta_ramp') AND type IN (N'U'))
BEGIN
    CREATE TABLE dbo.demand_plan_beta_ramp (
        id INT IDENTITY(1,1) PRIMARY KEY,
        year INT NOT NULL,
        pc NVARCHAR(120) NULL,
        product_group NVARCHAR(120) NULL,
        pm NVARCHAR(100) NULL,
        project_name NVARCHAR(200) NULL,
        project_code NVARCHAR(120) NULL,
        site NVARCHAR(100) NULL,
        line_type NVARCHAR(100) NULL,
        process NVARCHAR(100) NULL,
        created_at DATETIME2 DEFAULT GETDATE()
    );
    CREATE UNIQUE INDEX idx_demand_plan_beta_ramp_uk
    ON dbo.demand_plan_beta_ramp (year, pc, product_group, pm, project_name, project_code, site, line_type, process);
    CREATE INDEX idx_demand_plan_beta_ramp_year ON dbo.demand_plan_beta_ramp (year);
    PRINT 'Beta~Ramp 项目标记表 demand_plan_beta_ramp 创建成功';
END
ELSE
    PRINT '表 demand_plan_beta_ramp 已存在';
GO
