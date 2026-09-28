-- 投产计划扩展列（不建新表）：Sheet 名称、备注、项目辅助公式、周期 PCBA/光学 表头行
-- 与数量行同表存储，导入/拆月/导出时一并读写

SET QUOTED_IDENTIFIER ON;
GO

IF OBJECT_ID(N'dbo.BN_ProdPlan', N'U') IS NOT NULL
BEGIN
    IF COL_LENGTH('dbo.BN_ProdPlan', 'SheetTitle') IS NULL
        ALTER TABLE dbo.BN_ProdPlan ADD SheetTitle NVARCHAR(31) NULL;
    IF COL_LENGTH('dbo.BN_ProdPlan', 'Remark') IS NULL
        ALTER TABLE dbo.BN_ProdPlan ADD Remark NVARCHAR(2000) NULL;
    IF COL_LENGTH('dbo.BN_ProdPlan', 'ProjectAux') IS NULL
        ALTER TABLE dbo.BN_ProdPlan ADD ProjectAux NVARCHAR(500) NULL;
    IF COL_LENGTH('dbo.BN_ProdPlan', 'PeriodRow1Caption') IS NULL
        ALTER TABLE dbo.BN_ProdPlan ADD PeriodRow1Caption NVARCHAR(80) NULL;
    IF COL_LENGTH('dbo.BN_ProdPlan', 'PeriodRow2Caption') IS NULL
        ALTER TABLE dbo.BN_ProdPlan ADD PeriodRow2Caption NVARCHAR(80) NULL;
    IF COL_LENGTH('dbo.BN_ProdPlan', 'PeriodRow3Caption') IS NULL
        ALTER TABLE dbo.BN_ProdPlan ADD PeriodRow3Caption NVARCHAR(80) NULL;
END
GO

-- 若曾执行过旧版独立元数据表，可手工 DROP（可选）：
-- DROP TABLE IF EXISTS dbo.BN_ProdPlanPeriodCaption;
-- DROP TABLE IF EXISTS dbo.BN_ProdPlanRowMeta;
-- DROP TABLE IF EXISTS dbo.BN_ProdPlanModelMeta;
