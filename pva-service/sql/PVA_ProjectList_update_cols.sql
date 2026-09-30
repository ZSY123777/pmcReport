/*==============================================================================
  已有 PVA_ProjectList 时只跑这份 ALTER，不要跑 PVA_ProjectList.sql（会 DROP 重建）。

  Excel「项目清单.xlsx」没有这两列，只给维护页用：
    LastUpdateUser  最后更新人
    UpdatedFlag     已更新（Y）

  请在库中手工执行；服务不会自动 ALTER。
  库：ProjMTR
==============================================================================*/

IF COL_LENGTH(N'dbo.PVA_ProjectList', N'LastUpdateUser') IS NULL
    ALTER TABLE dbo.PVA_ProjectList ADD LastUpdateUser NVARCHAR(80) NULL;

IF COL_LENGTH(N'dbo.PVA_ProjectList', N'UpdatedFlag') IS NULL
    ALTER TABLE dbo.PVA_ProjectList ADD UpdatedFlag NVARCHAR(2) NULL;

IF COL_LENGTH(N'dbo.PVA_ProjectList', N'Pc') IS NULL
    ALTER TABLE dbo.PVA_ProjectList ADD Pc NVARCHAR(80) NULL;
GO
