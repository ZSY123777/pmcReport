USE ProjMTR;
GO

/* VersionNo 是当月批次键（YYYYMM），一张表一个月有多行，不能做成单列主键。
   建索引方便按月替换：DELETE WHERE VersionNo = '202608' 不会扫全表。 */

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_PVA_DoWip_VersionNo' AND object_id = OBJECT_ID(N'dbo.PVA_DoWip'))
    CREATE NONCLUSTERED INDEX IX_PVA_DoWip_VersionNo ON dbo.PVA_DoWip(VersionNo);
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_PVA_Opo_VersionNo' AND object_id = OBJECT_ID(N'dbo.PVA_Opo'))
    CREATE NONCLUSTERED INDEX IX_PVA_Opo_VersionNo ON dbo.PVA_Opo(VersionNo);
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_PVA_RdInventory_VersionNo' AND object_id = OBJECT_ID(N'dbo.PVA_RdInventory'))
    CREATE NONCLUSTERED INDEX IX_PVA_RdInventory_VersionNo ON dbo.PVA_RdInventory(VersionNo);
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_PVA_Wip_VersionNo' AND object_id = OBJECT_ID(N'dbo.PVA_Wip'))
    CREATE NONCLUSTERED INDEX IX_PVA_Wip_VersionNo ON dbo.PVA_Wip(VersionNo);
GO

/* 汇总分析使用的复合索引：先按批次过滤，再按分组字段聚合。 */
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_PVA_RdInventory_Version_Category_Location' AND object_id = OBJECT_ID(N'dbo.PVA_RdInventory'))
    CREATE NONCLUSTERED INDEX IX_PVA_RdInventory_Version_Category_Location
        ON dbo.PVA_RdInventory(VersionNo, MaterialCategory, StorageLocation)
        INCLUDE (StockQty, GroupTotalAmt, Qty0To30Days, Qty31To60Days, QtyOver541Days, MaterialCategoryDesc);
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_PVA_Opo_Version_Company_Date_Currency' AND object_id = OBJECT_ID(N'dbo.PVA_Opo'))
    CREATE NONCLUSTERED INDEX IX_PVA_Opo_Version_Company_Date_Currency
        ON dbo.PVA_Opo(VersionNo, CompanyCode, [Year], [Month], Currency)
        INCLUDE (LocalCurrencyTotalAmt, UsdTotalAmt, OpenQty);
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_PVA_Wip_Version_Project' AND object_id = OBJECT_ID(N'dbo.PVA_Wip'))
    CREATE NONCLUSTERED INDEX IX_PVA_Wip_Version_Project
        ON dbo.PVA_Wip(VersionNo, ProjectCode)
        INCLUDE (ProjectName, WipQty, WipTotalAmt);
GO

/* PR 不按 VersionNo 查询，导出和页面默认按下单时间倒序。 */
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_PVA_Pr_OrderTime' AND object_id = OBJECT_ID(N'dbo.PVA_Pr'))
    CREATE NONCLUSTERED INDEX IX_PVA_Pr_OrderTime
        ON dbo.PVA_Pr(OrderTime DESC, MaterialNo ASC);
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_PVA_RdConsume_VersionNo' AND object_id = OBJECT_ID(N'dbo.PVA_RdConsume'))
    CREATE NONCLUSTERED INDEX IX_PVA_RdConsume_VersionNo ON dbo.PVA_RdConsume(VersionNo);
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_PVA_DoWipProject_MaterialGroup1' AND object_id = OBJECT_ID(N'dbo.PVA_DoWipProject'))
    CREATE NONCLUSTERED INDEX IX_PVA_DoWipProject_MaterialGroup1
        ON dbo.PVA_DoWipProject(MaterialGroup1);
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_PVA_ProjectList_ProjectCode' AND object_id = OBJECT_ID(N'dbo.PVA_ProjectList'))
    CREATE NONCLUSTERED INDEX IX_PVA_ProjectList_ProjectCode
        ON dbo.PVA_ProjectList(ProjectCode);
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_PVA_ProjectList_ProjectNo' AND object_id = OBJECT_ID(N'dbo.PVA_ProjectList'))
    CREATE NONCLUSTERED INDEX IX_PVA_ProjectList_ProjectNo
        ON dbo.PVA_ProjectList(ProjectNo);
GO
