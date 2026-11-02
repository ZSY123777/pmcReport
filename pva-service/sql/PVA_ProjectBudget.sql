/*==============================================================================
  PVA_ProjectBudget  <- 项目预算.xlsx
  表头：年份、产品组、项目、预算

  Extra column:
    UploadTime   DATETIME
  No VersionNo. Re-upload replaces the whole table.

  Target database: ProjMTR
==============================================================================*/

IF OBJECT_ID(N'dbo.PVA_ProjectBudget', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.PVA_ProjectBudget
    (
        BudgetYear              INT             NULL,   -- 年份, e.g. 2026
        ProductGroup            NVARCHAR(100)   NULL,   -- 产品组
        ProjectName             NVARCHAR(255)   NULL,   -- 项目
        BudgetAmt               DECIMAL(18, 4)  NULL,   -- 预算
        UploadTime              DATETIME        NOT NULL CONSTRAINT DF_PVA_ProjectBudget_UploadTime DEFAULT (GETDATE())
    );
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_PVA_ProjectBudget_Year_Project'
               AND object_id = OBJECT_ID(N'dbo.PVA_ProjectBudget'))
    CREATE NONCLUSTERED INDEX IX_PVA_ProjectBudget_Year_Project
        ON dbo.PVA_ProjectBudget(BudgetYear, ProjectName);
GO
