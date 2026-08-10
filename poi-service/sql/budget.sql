-- ============================================================
-- 预算页面 (budget) 完整建表脚本
-- 包含：excel_files、budget_import_master、budget_year、budget_detail
-- ============================================================

-- USE BudgetDB;   -- 开发/测试
-- USE ProjMTR;    -- 生产（按需取消注释其一）
GO

PRINT '========== Budget 建表脚本开始 ==========';
GO

-- ============================================================
-- 1. Excel 文件存储表 (excel_files) — 被 budget_import_master 引用
-- ============================================================
IF NOT EXISTS (SELECT * FROM sys.objects WHERE object_id = OBJECT_ID(N'dbo.excel_files') AND type IN (N'U'))
BEGIN
    CREATE TABLE dbo.excel_files (
        id INT IDENTITY(1,1) NOT NULL,
        file_name NVARCHAR(255) COLLATE Chinese_PRC_CI_AS NOT NULL,
        content_type NVARCHAR(100) COLLATE Chinese_PRC_CI_AS NOT NULL,
        file_data VARBINARY(MAX) NOT NULL,
        upload_time DATETIME DEFAULT GETDATE() NOT NULL,
        CONSTRAINT PK_excel_files PRIMARY KEY (id)
    );
    CREATE INDEX idx_excel_files_upload_time ON dbo.excel_files(upload_time);
    PRINT '表 excel_files 创建成功';
END
ELSE
    PRINT '表 excel_files 已存在';
GO

-- ============================================================
-- 2. 预算导入主表 (budget_import_master)
-- ============================================================
IF NOT EXISTS (SELECT * FROM sys.objects WHERE object_id = OBJECT_ID(N'dbo.budget_import_master') AND type IN (N'U'))
BEGIN
    CREATE TABLE dbo.budget_import_master (
        import_id INT IDENTITY(1,1) NOT NULL,
        [year] INT NULL,
        version NVARCHAR(50) COLLATE Chinese_PRC_CI_AS NOT NULL,
        remarks NVARCHAR(500) COLLATE Chinese_PRC_CI_AS NULL,
        file_id INT NULL,
        created_at DATETIME DEFAULT GETDATE() NULL,
        CONSTRAINT PK_budget_import_master PRIMARY KEY (import_id)
    );
    CREATE INDEX idx_budget_import_year ON dbo.budget_import_master([year]);
    CREATE INDEX idx_budget_import_file_id ON dbo.budget_import_master(file_id);
    PRINT '表 budget_import_master 创建成功';
END
ELSE
BEGIN
    -- 增量升级：添加 year 字段（若不存在）
    IF NOT EXISTS (SELECT * FROM sys.columns WHERE object_id = OBJECT_ID('dbo.budget_import_master') AND name = 'year')
    BEGIN
        ALTER TABLE dbo.budget_import_master ADD [year] INT NULL;
        CREATE INDEX idx_budget_import_year ON dbo.budget_import_master([year]);
        PRINT 'budget_import_master 已添加 year 字段';
    END
    -- 增量升级：添加 file_id 字段（若不存在）
    IF NOT EXISTS (SELECT * FROM sys.columns WHERE object_id = OBJECT_ID('dbo.budget_import_master') AND name = 'file_id')
    BEGIN
        ALTER TABLE dbo.budget_import_master ADD file_id INT NULL;
        CREATE INDEX idx_budget_import_file_id ON dbo.budget_import_master(file_id);
        PRINT 'budget_import_master 已添加 file_id 字段';
    END
    PRINT '表 budget_import_master 已存在';
END
GO

-- ============================================================
-- 3. 年度预算表 (budget_year)
-- ============================================================
IF OBJECT_ID('dbo.budget_year', 'U') IS NOT NULL
    DROP TABLE dbo.budget_year;
GO

CREATE TABLE dbo.budget_year (
    id INT IDENTITY(1,1) NOT NULL,
    [year] INT NOT NULL,
    main_category NVARCHAR(100) COLLATE Chinese_PRC_CI_AS NOT NULL,
    sub_category NVARCHAR(100) COLLATE Chinese_PRC_CI_AS NOT NULL,
    sub_total_usd DECIMAL(18,2) NOT NULL,
    sub_total_rmb DECIMAL(18,2) NOT NULL,
    exchange_rate DECIMAL(18,4) NOT NULL,
    status NVARCHAR(50) COLLATE Chinese_PRC_CI_AS NULL,
    created_at DATETIME DEFAULT GETDATE() NULL,
    created_by NVARCHAR(100) COLLATE Chinese_PRC_CI_AS NULL,
    version NVARCHAR(50) COLLATE Chinese_PRC_CI_AS NULL,
    CONSTRAINT PK_budget_year PRIMARY KEY (id)
);
GO

CREATE INDEX idx_budget_year_year ON dbo.budget_year([year]);
CREATE INDEX idx_budget_year_version ON dbo.budget_year(version);
CREATE INDEX idx_budget_year_category ON dbo.budget_year(main_category, sub_category);
GO

PRINT '表 budget_year 创建成功';
GO

-- ============================================================
-- 4. 预算详情表 (budget_detail)
-- ============================================================
IF OBJECT_ID('dbo.budget_detail', 'U') IS NOT NULL
    DROP TABLE dbo.budget_detail;
GO

CREATE TABLE dbo.budget_detail (
    id INT IDENTITY(1,1) NOT NULL,
    [year] INT NOT NULL,
    version NVARCHAR(50) COLLATE Chinese_PRC_CI_AS NOT NULL,
    detail_data NVARCHAR(MAX) COLLATE Chinese_PRC_CI_AS NOT NULL,
    extend_json NVARCHAR(MAX) COLLATE Chinese_PRC_CI_AS NULL,
    created_at DATETIME DEFAULT GETDATE() NULL,
    CONSTRAINT PK_budget_detail PRIMARY KEY (id)
);
GO

CREATE INDEX idx_budget_detail_year ON dbo.budget_detail([year]);
CREATE INDEX idx_budget_detail_version ON dbo.budget_detail(version);
GO

PRINT '表 budget_detail 创建成功';
GO

PRINT '========== Budget 建表脚本结束 ==========';
GO
