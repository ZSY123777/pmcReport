-- 库存 MC 导出提交白名单：仅允许 UPDATE 本次导出行，禁止通过提交新增/越权改行
IF OBJECT_ID(N'dbo.PVA_InventoryExportStamp', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.PVA_InventoryExportStamp (
        VersionNo             NVARCHAR(20)  NOT NULL,
        Mc                    NVARCHAR(80)  NOT NULL,
        Plant                 NVARCHAR(20)  NOT NULL,
        MaterialNo            NVARCHAR(50)  NOT NULL,
        StorageLocation       NVARCHAR(20)  NOT NULL,
        SpecialStock          NVARCHAR(20)  NOT NULL CONSTRAINT DF_PVA_InvExportStamp_SpecialStock DEFAULT (N''),
        SpecialStockIndicator NVARCHAR(10)  NOT NULL CONSTRAINT DF_PVA_InvExportStamp_SpecialStockInd DEFAULT (N''),
        ExportTime            DATETIME      NOT NULL CONSTRAINT DF_PVA_InvExportStamp_ExportTime DEFAULT (GETDATE()),
        CONSTRAINT PK_PVA_InventoryExportStamp PRIMARY KEY (
            VersionNo, Mc, Plant, MaterialNo, StorageLocation, SpecialStock, SpecialStockIndicator
        )
    );
END;
