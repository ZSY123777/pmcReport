/* Add ProductGroup to existing PVA_ProjectBudget (ProjMTR) */
IF OBJECT_ID(N'dbo.PVA_ProjectBudget', N'U') IS NOT NULL
   AND COL_LENGTH(N'dbo.PVA_ProjectBudget', N'ProductGroup') IS NULL
BEGIN
    ALTER TABLE dbo.PVA_ProjectBudget ADD ProductGroup NVARCHAR(100) NULL;
END
GO
