-- ============================================================
-- RD需求汇总（共享目录 xlsx）建表脚本
-- 页面 rdDemandShare
-- 按导入日期分区：data_date = 解析开始日
-- 同一文件每次大小变化或新文件名都新增一条，不覆盖历史
-- 原 xlsx 存在 file_bytes；每个 sheet 的表头和数据行存 JSON
-- 本地 BudgetDB 与生产 ProjMTR 都要有这套表（服务首次写入时也会自行补齐）
-- ============================================================
-- USE BudgetDB;
-- USE ProjMTR;
GO

IF OBJECT_ID(N'dbo.rd_demand_import', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.rd_demand_import (
        id               BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        data_date        DATE NOT NULL,
        file_name        NVARCHAR(500) NOT NULL,
        file_size        BIGINT NOT NULL,
        file_bytes       VARBINARY(MAX) NOT NULL,
        sheet_count      INT NOT NULL,
        row_count        INT NOT NULL,
        source           NVARCHAR(40) NULL,
        imported_at      DATETIME2 NOT NULL,
        prod_copied      BIT NOT NULL CONSTRAINT DF_rd_demand_prod_copied DEFAULT (0),
        prod_copy_error  NVARCHAR(1000) NULL,
        local_import_id  BIGINT NULL
    );
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_rd_demand_import_date' AND object_id = OBJECT_ID(N'dbo.rd_demand_import'))
    CREATE INDEX idx_rd_demand_import_date ON dbo.rd_demand_import(data_date, imported_at DESC, id DESC);
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_rd_demand_import_name' AND object_id = OBJECT_ID(N'dbo.rd_demand_import'))
    CREATE INDEX idx_rd_demand_import_name ON dbo.rd_demand_import(file_name, imported_at DESC, id DESC);
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'ux_rd_demand_import_local_id' AND object_id = OBJECT_ID(N'dbo.rd_demand_import'))
    CREATE UNIQUE INDEX ux_rd_demand_import_local_id ON dbo.rd_demand_import(local_import_id) WHERE local_import_id IS NOT NULL;
GO

IF OBJECT_ID(N'dbo.rd_demand_sheet', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.rd_demand_sheet (
        id            BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        import_id     BIGINT NOT NULL,
        data_date     DATE NOT NULL,
        sheet_index   INT NOT NULL,
        sheet_name    NVARCHAR(200) NOT NULL,
        header_row    INT NOT NULL,
        columns_json  NVARCHAR(MAX) NOT NULL,
        rows_json     NVARCHAR(MAX) NOT NULL,
        row_count     INT NOT NULL
    );
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_rd_demand_sheet_import' AND object_id = OBJECT_ID(N'dbo.rd_demand_sheet'))
    CREATE INDEX idx_rd_demand_sheet_import ON dbo.rd_demand_sheet(import_id, sheet_index);
GO

-- 监视程序扫描日志。只在本地 BudgetDB 使用，不复制到生产库。
IF OBJECT_ID(N'dbo.rd_demand_watch_log', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.rd_demand_watch_log (
        id          BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        logged_at   DATETIME2 NOT NULL,
        event_kind  NVARCHAR(20) NOT NULL,
        message     NVARCHAR(2000) NOT NULL,
        msg_hash    CHAR(64) NOT NULL
    );
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'ux_rd_demand_watch_log_hash' AND object_id = OBJECT_ID(N'dbo.rd_demand_watch_log'))
    CREATE UNIQUE INDEX ux_rd_demand_watch_log_hash ON dbo.rd_demand_watch_log(msg_hash);
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_rd_demand_watch_log_time' AND object_id = OBJECT_ID(N'dbo.rd_demand_watch_log'))
    CREATE INDEX idx_rd_demand_watch_log_time ON dbo.rd_demand_watch_log(logged_at DESC, id DESC);
GO
