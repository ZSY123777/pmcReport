-- BOM清册：完整列见 sql/PVA_BomCatalog.sql（RD需求汇总 / 物料需求 RD）

IF OBJECT_ID(N'dbo.PVA_BomCatalog', N'U') IS NULL
CREATE TABLE dbo.PVA_BomCatalog (
    Model                   NVARCHAR(100)   NULL,
    ProjectCode             NVARCHAR(50)    NULL,
    ProcessPcbaPn           NVARCHAR(80)    NULL,
    PcbaEvbVersion          NVARCHAR(50)    NULL,
    TopPn                   NVARCHAR(50)    NULL,
    ParentPn                NVARCHAR(50)    NULL,
    MaterialNo              NVARCHAR(50)    NULL,
    BomVersion              NVARCHAR(50)    NULL,
    OwnerName               NVARCHAR(100)   NULL,
    PartType                NVARCHAR(200)   NULL,
    Description             NVARCHAR(500)   NULL,
    QtyBom                  DECIMAL(18, 6)  NULL,
    ScrapRate               DECIMAL(18, 6)  NULL,
    Supplier                NVARCHAR(2000)  NULL,
    Remark                  NVARCHAR(500)   NULL,
    AlternateGroup          NVARCHAR(50)    NULL,
    Priority                NVARCHAR(20)    NULL,
    MaterialPhase           NVARCHAR(50)    NULL,
    MainAlternateGroup      NVARCHAR(50)    NULL,
    DemandQty               DECIMAL(18, 4)  NULL,
    SixMonthDemand          DECIMAL(18, 4)  NULL,
    VersionNo               CHAR(6)         NULL,
    UploadTime DATETIME NOT NULL CONSTRAINT DF_PVA_BomCatalog_UploadTime DEFAULT (GETDATE())
);

IF OBJECT_ID(N'dbo.PVA_EvbBom', N'U') IS NULL
CREATE TABLE dbo.PVA_EvbBom (
    MaterialNo NVARCHAR(50) NULL,
    DemandQty  DECIMAL(18,4) NULL,
    UploadTime DATETIME NOT NULL CONSTRAINT DF_PVA_EvbBom_UploadTime DEFAULT (GETDATE()),
    VersionNo  CHAR(6) NOT NULL
);
-- 扩列见 sql/PVA_EvbBom.sql（单表 ALTER，含 MonthDemandJson / SixMonthDemand）

IF OBJECT_ID(N'dbo.PVA_InventoryRule', N'U') IS NULL
CREATE TABLE dbo.PVA_InventoryRule (
    VersionNo       CHAR(6) NOT NULL,
    MaterialNo      NVARCHAR(50) NOT NULL,
    MaterialBelong  NVARCHAR(20) NULL,
    Advice          NVARCHAR(50) NULL,
    ConsumeRule     NVARCHAR(50) NULL,
    CONSTRAINT PK_PVA_InventoryRule PRIMARY KEY (VersionNo, MaterialNo)
);
