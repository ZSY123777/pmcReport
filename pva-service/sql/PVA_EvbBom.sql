/*==============================================================================
  EVB BOM（EVBBOM.xlsx · 单 Sheet）— 仅 dbo.PVA_EvbBom 一张表（在已有表上 ADD/改列）

  【固定列】每行都带（与 Excel 一致）：
    项目号、PCBA、PCBA 版本、Top PN、Parent PN、Innolight P/N、Rev.、Owner、
    Part Type、Description、Qty、报废率、Suppier、Remark、AlternateGroup、
    Priority、Material Phase、需求用量

  【月份列竖着存】表头每月会变（今月 9月..4月，下月可能 10月..5月），
    导入时按 Excel 从左到右编号，同一物料行拆成多行 DB 记录，例如：
      SourceRowNo=100, MonthSort=1, MonthLabel=N'9月',  MonthQty=40
      SourceRowNo=100, MonthSort=2, MonthLabel=N'10月', MonthQty=0  …
    固定列 + Total 在同一 SourceRowNo 下重复（便于按料号/项目查询）。

  【Total】SixMonthDemand — 六个月总需求，同一 SourceRowNo 各行相同。

  【项目】UploadProjectName / UploadMc = 文件原值；
          ProjectName / Mc = 按 ProjectNo 从 PVA_ProjectList 带出。

  保留：MaterialNo（= Innolight P/N）、DemandQty（= 需求用量）、VersionNo、UploadTime

  若曾加过 Month01..Month12 或 MonthDemandJson，本脚本末尾 DROP（可选段）。
==============================================================================*/

IF OBJECT_ID(N'dbo.PVA_EvbBom', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.PVA_EvbBom (
        MaterialNo      NVARCHAR(50)    NULL,
        DemandQty       DECIMAL(18, 4)  NULL,
        UploadTime      DATETIME        NOT NULL CONSTRAINT DF_PVA_EvbBom_UploadTime DEFAULT (GETDATE()),
        VersionNo       CHAR(6)         NOT NULL
    );
END
GO

IF COL_LENGTH(N'dbo.PVA_EvbBom', N'SourceRowNo') IS NULL
    ALTER TABLE dbo.PVA_EvbBom ADD SourceRowNo INT NULL;

IF COL_LENGTH(N'dbo.PVA_EvbBom', N'ProjectNo') IS NULL
    ALTER TABLE dbo.PVA_EvbBom ADD ProjectNo NVARCHAR(50) NULL;
IF COL_LENGTH(N'dbo.PVA_EvbBom', N'Pcba') IS NULL
    ALTER TABLE dbo.PVA_EvbBom ADD Pcba NVARCHAR(80) NULL;
IF COL_LENGTH(N'dbo.PVA_EvbBom', N'PcbaVersion') IS NULL
    ALTER TABLE dbo.PVA_EvbBom ADD PcbaVersion NVARCHAR(50) NULL;
IF COL_LENGTH(N'dbo.PVA_EvbBom', N'TopPn') IS NULL
    ALTER TABLE dbo.PVA_EvbBom ADD TopPn NVARCHAR(50) NULL;
IF COL_LENGTH(N'dbo.PVA_EvbBom', N'ParentPn') IS NULL
    ALTER TABLE dbo.PVA_EvbBom ADD ParentPn NVARCHAR(50) NULL;
IF COL_LENGTH(N'dbo.PVA_EvbBom', N'Rev') IS NULL
    ALTER TABLE dbo.PVA_EvbBom ADD Rev NVARCHAR(50) NULL;
IF COL_LENGTH(N'dbo.PVA_EvbBom', N'OwnerName') IS NULL
    ALTER TABLE dbo.PVA_EvbBom ADD OwnerName NVARCHAR(100) NULL;
IF COL_LENGTH(N'dbo.PVA_EvbBom', N'PartType') IS NULL
    ALTER TABLE dbo.PVA_EvbBom ADD PartType NVARCHAR(200) NULL;
IF COL_LENGTH(N'dbo.PVA_EvbBom', N'Description') IS NULL
    ALTER TABLE dbo.PVA_EvbBom ADD Description NVARCHAR(500) NULL;
IF COL_LENGTH(N'dbo.PVA_EvbBom', N'QtyBom') IS NULL
    ALTER TABLE dbo.PVA_EvbBom ADD QtyBom DECIMAL(18, 6) NULL;
IF COL_LENGTH(N'dbo.PVA_EvbBom', N'ScrapRate') IS NULL
    ALTER TABLE dbo.PVA_EvbBom ADD ScrapRate DECIMAL(18, 6) NULL;
IF COL_LENGTH(N'dbo.PVA_EvbBom', N'Supplier') IS NULL
    ALTER TABLE dbo.PVA_EvbBom ADD Supplier NVARCHAR(2000) NULL;
IF COL_LENGTH(N'dbo.PVA_EvbBom', N'Remark') IS NULL
    ALTER TABLE dbo.PVA_EvbBom ADD Remark NVARCHAR(500) NULL;
IF COL_LENGTH(N'dbo.PVA_EvbBom', N'AlternateGroup') IS NULL
    ALTER TABLE dbo.PVA_EvbBom ADD AlternateGroup NVARCHAR(50) NULL;
IF COL_LENGTH(N'dbo.PVA_EvbBom', N'Priority') IS NULL
    ALTER TABLE dbo.PVA_EvbBom ADD Priority NVARCHAR(20) NULL;
IF COL_LENGTH(N'dbo.PVA_EvbBom', N'MaterialPhase') IS NULL
    ALTER TABLE dbo.PVA_EvbBom ADD MaterialPhase NVARCHAR(50) NULL;

/* 竖存：导入排序 + 月份表头原文 + 该月数量 */
IF COL_LENGTH(N'dbo.PVA_EvbBom', N'MonthSort') IS NULL
    ALTER TABLE dbo.PVA_EvbBom ADD MonthSort INT NULL;
IF COL_LENGTH(N'dbo.PVA_EvbBom', N'MonthLabel') IS NULL
    ALTER TABLE dbo.PVA_EvbBom ADD MonthLabel NVARCHAR(20) NULL;
IF COL_LENGTH(N'dbo.PVA_EvbBom', N'MonthQty') IS NULL
    ALTER TABLE dbo.PVA_EvbBom ADD MonthQty DECIMAL(18, 4) NULL;

IF COL_LENGTH(N'dbo.PVA_EvbBom', N'SixMonthDemand') IS NULL
    ALTER TABLE dbo.PVA_EvbBom ADD SixMonthDemand DECIMAL(18, 4) NULL;

IF COL_LENGTH(N'dbo.PVA_EvbBom', N'UploadProjectName') IS NULL
    ALTER TABLE dbo.PVA_EvbBom ADD UploadProjectName NVARCHAR(200) NULL;
IF COL_LENGTH(N'dbo.PVA_EvbBom', N'UploadMc') IS NULL
    ALTER TABLE dbo.PVA_EvbBom ADD UploadMc NVARCHAR(50) NULL;
IF COL_LENGTH(N'dbo.PVA_EvbBom', N'ProjectName') IS NULL
    ALTER TABLE dbo.PVA_EvbBom ADD ProjectName NVARCHAR(200) NULL;
IF COL_LENGTH(N'dbo.PVA_EvbBom', N'Mc') IS NULL
    ALTER TABLE dbo.PVA_EvbBom ADD Mc NVARCHAR(50) NULL;
GO

/* ---- 去掉误加的宽表月份列 / JSON（若不存在则跳过） ---- */
DECLARE @drop NVARCHAR(MAX) = N'';
SELECT @drop = @drop + N'ALTER TABLE dbo.PVA_EvbBom DROP COLUMN ' + QUOTENAME(c.name) + N';'
FROM sys.columns c
WHERE c.object_id = OBJECT_ID(N'dbo.PVA_EvbBom')
  AND (c.name LIKE N'Month__Sort' OR c.name LIKE N'Month__Label' OR c.name LIKE N'Month__Qty'
       OR c.name = N'MonthDemandJson');
IF LEN(@drop) > 0 EXEC sp_executesql @drop;
GO

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'IX_PVA_EvbBom_VersionNo' AND object_id = OBJECT_ID(N'dbo.PVA_EvbBom')
)
    CREATE NONCLUSTERED INDEX IX_PVA_EvbBom_VersionNo ON dbo.PVA_EvbBom (VersionNo);
GO

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'IX_PVA_EvbBom_Ver_Source_Month' AND object_id = OBJECT_ID(N'dbo.PVA_EvbBom')
)
    CREATE NONCLUSTERED INDEX IX_PVA_EvbBom_Ver_Source_Month
        ON dbo.PVA_EvbBom (VersionNo, SourceRowNo, MonthSort);
GO

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'IX_PVA_EvbBom_Version_Material' AND object_id = OBJECT_ID(N'dbo.PVA_EvbBom')
)
    CREATE NONCLUSTERED INDEX IX_PVA_EvbBom_Version_Material ON dbo.PVA_EvbBom (VersionNo, MaterialNo);
GO

UPDATE dbo.PVA_EvbBom
SET SixMonthDemand = DemandQty
WHERE SixMonthDemand IS NULL AND DemandQty IS NOT NULL AND MonthSort IS NULL;
GO
