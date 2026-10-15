-- ============================================================
-- 材料库存：保留上传原文件路径（全量导出用原文件）
-- ============================================================
GO

PRINT '========== flux_material_stock_archive 开始 ==========';
GO

IF OBJECT_ID(N'dbo.flux_material_stock_day', N'U') IS NOT NULL
   AND COL_LENGTH(N'dbo.flux_material_stock_day', N'stored_path') IS NULL
BEGIN
    ALTER TABLE dbo.flux_material_stock_day ADD stored_path NVARCHAR(1000) NULL;
    PRINT '列 flux_material_stock_day.stored_path 已添加';
END
ELSE
    PRINT '列 stored_path 已存在或日汇总表不存在';
GO

PRINT '========== flux_material_stock_archive 结束 ==========';
GO
