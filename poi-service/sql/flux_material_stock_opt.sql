-- ============================================================
-- 材料库存导出：日汇总表 + 查询索引优化
-- 目标：日期列表秒开；按天分页初次查询 < 2s
-- ============================================================
GO

PRINT '========== flux_material_stock_opt 开始 ==========';
GO

-- 日汇总：避免对明细表 DISTINCT / COUNT(*) 扫全表
IF OBJECT_ID(N'dbo.flux_material_stock_day', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.flux_material_stock_day (
        data_date     DATE NOT NULL CONSTRAINT PK_flux_material_stock_day PRIMARY KEY,
        row_count     BIGINT NOT NULL CONSTRAINT DF_flux_msd_row_count DEFAULT (0),
        source_file   NVARCHAR(500) NULL,
        file_size     BIGINT NULL,
        imported_at   DATETIME2 NOT NULL CONSTRAINT DF_flux_msd_imported DEFAULT (SYSUTCDATETIME()),
        updated_at    DATETIME2 NOT NULL CONSTRAINT DF_flux_msd_updated DEFAULT (SYSUTCDATETIME())
    );
    PRINT '表 flux_material_stock_day 创建成功';
END
ELSE
    PRINT '表 flux_material_stock_day 已存在';
GO

-- 从已有明细回填日汇总（仅补缺失日期）
IF OBJECT_ID(N'dbo.flux_material_stock', N'U') IS NOT NULL
   AND OBJECT_ID(N'dbo.flux_material_stock_day', N'U') IS NOT NULL
BEGIN
    INSERT INTO dbo.flux_material_stock_day (data_date, row_count, imported_at, updated_at)
    SELECT s.data_date, COUNT_BIG(1), MAX(s.imported_at), SYSUTCDATETIME()
    FROM dbo.flux_material_stock s
    WHERE NOT EXISTS (
        SELECT 1 FROM dbo.flux_material_stock_day d WHERE d.data_date = s.data_date
    )
    GROUP BY s.data_date;
    PRINT '日汇总回填完成';
END
GO

-- 分页主路径：data_date + id
IF OBJECT_ID(N'dbo.flux_material_stock', N'U') IS NOT NULL
   AND NOT EXISTS (
       SELECT 1 FROM sys.indexes
       WHERE name = N'idx_flux_stock_date_id'
         AND object_id = OBJECT_ID(N'dbo.flux_material_stock')
   )
BEGIN
    CREATE INDEX idx_flux_stock_date_id
        ON dbo.flux_material_stock (data_date, id DESC);
    PRINT '索引 idx_flux_stock_date_id 已创建';
END
GO

-- 常用筛选：带 data_date 前缀，避免跨天扫
IF OBJECT_ID(N'dbo.flux_material_stock', N'U') IS NOT NULL
   AND NOT EXISTS (
       SELECT 1 FROM sys.indexes
       WHERE name = N'idx_flux_stock_date_material'
         AND object_id = OBJECT_ID(N'dbo.flux_material_stock')
   )
BEGIN
    CREATE INDEX idx_flux_stock_date_material
        ON dbo.flux_material_stock (data_date, material_no);
    PRINT '索引 idx_flux_stock_date_material 已创建';
END
GO

IF OBJECT_ID(N'dbo.flux_material_stock', N'U') IS NOT NULL
   AND NOT EXISTS (
       SELECT 1 FROM sys.indexes
       WHERE name = N'idx_flux_stock_date_po'
         AND object_id = OBJECT_ID(N'dbo.flux_material_stock')
   )
BEGIN
    CREATE INDEX idx_flux_stock_date_po
        ON dbo.flux_material_stock (data_date, po);
    PRINT '索引 idx_flux_stock_date_po 已创建';
END
GO

IF OBJECT_ID(N'dbo.flux_material_stock', N'U') IS NOT NULL
   AND NOT EXISTS (
       SELECT 1 FROM sys.indexes
       WHERE name = N'idx_flux_stock_date_sn'
         AND object_id = OBJECT_ID(N'dbo.flux_material_stock')
   )
BEGIN
    CREATE INDEX idx_flux_stock_date_sn
        ON dbo.flux_material_stock (data_date, sn);
    PRINT '索引 idx_flux_stock_date_sn 已创建';
END
GO

IF OBJECT_ID(N'dbo.flux_material_stock', N'U') IS NOT NULL
   AND NOT EXISTS (
       SELECT 1 FROM sys.indexes
       WHERE name = N'idx_flux_stock_date_quality'
         AND object_id = OBJECT_ID(N'dbo.flux_material_stock')
   )
BEGIN
    CREATE INDEX idx_flux_stock_date_quality
        ON dbo.flux_material_stock (data_date, quality_status);
    PRINT '索引 idx_flux_stock_date_quality 已创建';
END
GO

PRINT '========== flux_material_stock_opt 结束 ==========';
GO
