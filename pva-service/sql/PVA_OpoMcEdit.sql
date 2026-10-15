/* OPO MC 维护：黄列落库（与库存明细 Remark / 项目手工 类似） */

IF COL_LENGTH(N'dbo.PVA_Opo', N'CancelFlag') IS NULL
    ALTER TABLE dbo.PVA_Opo ADD CancelFlag NVARCHAR(50) NULL;   -- 是否取消 (MC选序列)

IF COL_LENGTH(N'dbo.PVA_Opo', N'McRemark') IS NULL
    ALTER TABLE dbo.PVA_Opo ADD McRemark NVARCHAR(500) NULL;     -- 备注（MC手动填写备注）

IF COL_LENGTH(N'dbo.PVA_Opo', N'PurchaseReply') IS NULL
    ALTER TABLE dbo.PVA_Opo ADD PurchaseReply NVARCHAR(500) NULL;  -- 采购回复

IF COL_LENGTH(N'dbo.PVA_Opo', N'LastSubmitUser') IS NULL
    ALTER TABLE dbo.PVA_Opo ADD LastSubmitUser NVARCHAR(80) NULL;

IF COL_LENGTH(N'dbo.PVA_Opo', N'LastSubmitTime') IS NULL
    ALTER TABLE dbo.PVA_Opo ADD LastSubmitTime DATETIME NULL;

IF COL_LENGTH(N'dbo.PVA_Opo', N'UpdatedFlag') IS NULL
    ALTER TABLE dbo.PVA_Opo ADD UpdatedFlag NVARCHAR(10) NULL;

GO

IF OBJECT_ID(N'dbo.PVA_OpoExportStamp', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.PVA_OpoExportStamp (
        VersionNo     CHAR(6)       NOT NULL,
        Mc            NVARCHAR(80)  NOT NULL,
        CompanyCode   NVARCHAR(20)  NOT NULL,
        PurchaseOrder NVARCHAR(20)  NOT NULL,
        ItemNo        NVARCHAR(20)  NOT NULL,
        MaterialNo    NVARCHAR(50)  NOT NULL,
        CONSTRAINT PK_PVA_OpoExportStamp PRIMARY KEY (
            VersionNo, Mc, CompanyCode, PurchaseOrder, ItemNo, MaterialNo)
    );
END
GO
