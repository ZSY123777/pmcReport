/*==============================================================================
  已有库增量：项目清单增加 PC 列

  库：ProjMTR（与 PVA 其它表相同）
  说明：
    - Excel「项目清单」在 MC 后新增 PC 列；ProjectNo（项目号）仍在库中，行主键仍为 项目号 + MC。
    - SAP库存值明细里的 PC 为查询时从本表带出，不在 PVA_RdInventory 增列。
    - 勿跑 PVA_ProjectList.sql（会 DROP 重建）；新环境建表见 PVA_ProjectList.sql / PVA_原始表.sql。

  表结构变更只在库中手工执行，服务不会自动 ALTER。
==============================================================================*/

IF COL_LENGTH(N'dbo.PVA_ProjectList', N'Pc') IS NULL
    ALTER TABLE dbo.PVA_ProjectList ADD Pc NVARCHAR(80) NULL;
GO
