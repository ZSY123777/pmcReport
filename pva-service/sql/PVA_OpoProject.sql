/*==============================================================================
  OPO 物料号 → 项目维护表
  库：ProjMTR

  Excel 三列（可多 Sheet，整表替换）：
    物料号 | 项目 | 项目号

  匹配顺序（空白且未手改才补，已填项目/项目号不覆盖）：
    ① 辅助列 B（公司代码+物料号）对上月
    ② 仍 NA：辅助列 C（物料号）对 PR
    ③ 仍 NA：物料号对 PR
    ④ 仍 NA：物料号对本表 PVA_OpoProject
==============================================================================*/

IF OBJECT_ID(N'dbo.PVA_OpoProject', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.PVA_OpoProject
    (
        MaterialNo  NVARCHAR(100) NULL,   -- 物料号
        ProjectName NVARCHAR(255) NULL,   -- 项目
        ProjectNo   NVARCHAR(50)  NULL,   -- 项目号
        UploadTime  DATETIME NOT NULL CONSTRAINT DF_PVA_OpoProject_UploadTime DEFAULT (GETDATE())
    );
END
GO

IF COL_LENGTH(N'dbo.PVA_OpoProject', N'ProjectName') IS NULL
    ALTER TABLE dbo.PVA_OpoProject ADD ProjectName NVARCHAR(255) NULL;
GO

IF COL_LENGTH(N'dbo.PVA_OpoProject', N'ProjectNo') IS NULL
    ALTER TABLE dbo.PVA_OpoProject ADD ProjectNo NVARCHAR(50) NULL;
GO

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'IX_PVA_OpoProject_Material'
      AND object_id = OBJECT_ID(N'dbo.PVA_OpoProject')
)
    CREATE NONCLUSTERED INDEX IX_PVA_OpoProject_Material
        ON dbo.PVA_OpoProject(MaterialNo);
GO
