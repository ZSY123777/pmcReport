/*==============================================================================
  PVA_DoWipProject  <- DO工单对应项目.xlsx

  Target database: ProjMTR
  Prefix PVA = Project Value Analysis (项目价值分析)

  Extra column:
    UploadTime   DATETIME
  No VersionNo. Re-upload replaces the whole table.
==============================================================================*/

IF OBJECT_ID(N'dbo.PVA_DoWipProject', N'U') IS NOT NULL
    DROP TABLE dbo.PVA_DoWipProject;
GO

CREATE TABLE dbo.PVA_DoWipProject
(
    MaterialGroup1      NVARCHAR(20)    NULL,   -- 物料组1
    Description         NVARCHAR(255)   NULL,   -- 描述
    ProjectName         NVARCHAR(255)   NULL,   -- 项目
    UploadTime          DATETIME        NOT NULL CONSTRAINT DF_PVA_DoWipProject_UploadTime DEFAULT (GETDATE())
);
GO
