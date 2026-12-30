-- 投产计划数量列：QtyValue 继续存值，QtyFormula 存公式。
-- 导入是值就只写值；是公式就值+公式一起存。其他列仍按原逻辑。

SET QUOTED_IDENTIFIER ON;
GO

IF OBJECT_ID(N'dbo.BN_ProdPlan', N'U') IS NOT NULL
BEGIN
    IF COL_LENGTH('dbo.BN_ProdPlan', 'QtyFormula') IS NULL
        ALTER TABLE dbo.BN_ProdPlan ADD QtyFormula NVARCHAR(MAX) NULL;
END
GO
