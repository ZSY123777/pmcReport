-- 鐡堕鏄庣粏鍘熷琛紙鎸?UploadUser 鎵归噺鏇挎崲锛沘dmin 鍙湅鍏ㄩ儴锛?
-- 鎵ц涓€娆″嵆鍙紱搴旂敤鍚姩鏃朵篃浼?ensure銆?

IF OBJECT_ID(N'dbo.BN_UploadLog', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.BN_UploadLog
    (
        Id           BIGINT        IDENTITY(1,1) NOT NULL,
        UploadUser   NVARCHAR(80)  NOT NULL,
        SheetName    NVARCHAR(50)  NOT NULL,
        ImportedRows INT           NOT NULL,
        UploadTime   DATETIME      NOT NULL CONSTRAINT DF_BN_UploadLog_UploadTime DEFAULT (GETDATE()),
        CONSTRAINT PK_BN_UploadLog PRIMARY KEY CLUSTERED (Id)
    );
    CREATE NONCLUSTERED INDEX IX_BN_UploadLog_User_Time
        ON dbo.BN_UploadLog (UploadUser, UploadTime DESC);
END
GO

IF OBJECT_ID(N'dbo.BN_AltGroup', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.BN_AltGroup
    (
        Id             BIGINT         IDENTITY(1,1) NOT NULL,
        BomMaterialNo  NVARCHAR(80)   NULL,
        Category       NVARCHAR(100)  NULL,
        Supplier       NVARCHAR(500)  NULL,
        AltGroup       NVARCHAR(80)   NULL,
        Remark         NVARCHAR(500)  NULL,
        UploadUser     NVARCHAR(80)   NOT NULL,
        UploadTime     DATETIME       NOT NULL CONSTRAINT DF_BN_AltGroup_UploadTime DEFAULT (GETDATE()),
        CONSTRAINT PK_BN_AltGroup PRIMARY KEY CLUSTERED (Id)
    );
    CREATE NONCLUSTERED INDEX IX_BN_AltGroup_User
        ON dbo.BN_AltGroup (UploadUser) INCLUDE (UploadTime);
END
GO

IF OBJECT_ID(N'dbo.BN_ProdPlan', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.BN_ProdPlan
    (
        Id            BIGINT          IDENTITY(1,1) NOT NULL,
        Factory       NVARCHAR(50)    NULL,
        ModelName     NVARCHAR(300)   NULL,
        ProcessStage  NVARCHAR(100)   NULL,
        PeriodLabel   NVARCHAR(80)    NULL,
        PeriodColNo   INT             NULL,
        QtyValue      DECIMAL(18, 4)  NULL,
        RowNo         INT             NOT NULL,
        UploadUser    NVARCHAR(80)    NOT NULL,
        UploadTime    DATETIME        NOT NULL CONSTRAINT DF_BN_ProdPlan_UploadTime DEFAULT (GETDATE()),
        CONSTRAINT PK_BN_ProdPlan PRIMARY KEY CLUSTERED (Id)
    );
    CREATE NONCLUSTERED INDEX IX_BN_ProdPlan_User
        ON dbo.BN_ProdPlan (UploadUser) INCLUDE (PeriodColNo, PeriodLabel);
    CREATE NONCLUSTERED INDEX IX_BN_ProdPlan_User_Model
        ON dbo.BN_ProdPlan (UploadUser, ModelName, ProcessStage, PeriodColNo);
END
GO

IF OBJECT_ID(N'dbo.BN_BomList', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.BN_BomList
    (
        Id              BIGINT          IDENTITY(1,1) NOT NULL,
        ModelName       NVARCHAR(300)   NULL,
        ProjectCode     NVARCHAR(80)    NULL,
        ProcessOrPcba   NVARCHAR(120)   NULL,
        PcbaEvbVer      NVARCHAR(80)    NULL,
        TopPn           NVARCHAR(80)    NULL,
        ParentPn        NVARCHAR(80)    NULL,
        MaterialNo      NVARCHAR(80)    NULL,
        MaterialRev     NVARCHAR(40)    NULL,
        OwnerName       NVARCHAR(80)    NULL,
        PartType        NVARCHAR(120)   NULL,
        Description     NVARCHAR(500)   NULL,
        Qty             DECIMAL(18, 6)  NULL,
        ScrapRate       NVARCHAR(500)   NULL,
        Supplier        NVARCHAR(500)   NULL,
        Remark          NVARCHAR(500)   NULL,
        AlternateGroup  NVARCHAR(80)    NULL,
        Priority        NVARCHAR(40)    NULL,
        MaterialPhase   NVARCHAR(80)    NULL,
        CocItem         NVARCHAR(80)    NULL,
        BmType          NVARCHAR(80)    NULL,
        IsDo            NVARCHAR(20)    NULL,
        GroupNo         NVARCHAR(40)    NULL,
        UploadUser      NVARCHAR(80)    NOT NULL,
        UploadTime      DATETIME        NOT NULL CONSTRAINT DF_BN_BomList_UploadTime DEFAULT (GETDATE()),
        CONSTRAINT PK_BN_BomList PRIMARY KEY CLUSTERED (Id)
    );
    CREATE NONCLUSTERED INDEX IX_BN_BomList_User
        ON dbo.BN_BomList (UploadUser);
    CREATE NONCLUSTERED INDEX IX_BN_BomList_User_Material
        ON dbo.BN_BomList (UploadUser, MaterialNo);
END
GO

IF OBJECT_ID(N'dbo.BN_MaterialMaster', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.BN_MaterialMaster
    (
        Id                  BIGINT          IDENTITY(1,1) NOT NULL,
        CreateDate          NVARCHAR(40)    NULL,
        MaterialNo          NVARCHAR(80)    NULL,
        MaterialRev         NVARCHAR(40)    NULL,
        MaterialDesc        NVARCHAR(500)   NULL,
        PurchaseGroupDesc   NVARCHAR(80)    NULL,
        MrpControllerName   NVARCHAR(80)    NULL,
        Manufacturer        NVARCHAR(120)   NULL,
        BaseUnit            NVARCHAR(20)    NULL,
        EvalScope           NVARCHAR(40)    NULL,
        MinOrderQty         DECIMAL(18, 4)  NULL,
        MinPackQty          DECIMAL(18, 4)  NULL,
        DeliveryDays        INT             NULL,
        ReceiptProcessDays  INT             NULL,
        MaterialGroup       NVARCHAR(40)    NULL,
        CategoryL1          NVARCHAR(80)    NULL,
        CategoryL2          NVARCHAR(80)    NULL,
        CategoryL3          NVARCHAR(80)    NULL,
        MaterialAttrDesc    NVARCHAR(120)   NULL,
        AssemblyScrapRate   DECIMAL(18, 6)  NULL,
        InHouseMake         NVARCHAR(20)    NULL,
        PlantStatus         NVARCHAR(40)    NULL,
        PriceControl        NVARCHAR(20)    NULL,
        LeadTimeDays        INT             NULL,
        UploadUser          NVARCHAR(80)    NOT NULL,
        UploadTime          DATETIME        NOT NULL CONSTRAINT DF_BN_MaterialMaster_UploadTime DEFAULT (GETDATE()),
        CONSTRAINT PK_BN_MaterialMaster PRIMARY KEY CLUSTERED (Id)
    );
    CREATE NONCLUSTERED INDEX IX_BN_MaterialMaster_User
        ON dbo.BN_MaterialMaster (UploadUser);
    CREATE NONCLUSTERED INDEX IX_BN_MaterialMaster_User_Material
        ON dbo.BN_MaterialMaster (UploadUser, MaterialNo);
END
GO

IF OBJECT_ID(N'dbo.BN_RdDemand', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.BN_RdDemand
    (
        Id              BIGINT          IDENTITY(1,1) NOT NULL,
        ModelName       NVARCHAR(300)   NULL,
        ProjectCode     NVARCHAR(80)    NULL,
        ProcessOrPcba   NVARCHAR(120)   NULL,
        PcbaEvbVer      NVARCHAR(80)    NULL,
        TopPn           NVARCHAR(80)    NULL,
        ParentPn        NVARCHAR(80)    NULL,
        BomMaterialNo   NVARCHAR(80)    NULL,
        VersionRev      NVARCHAR(40)    NULL,
        OwnerName       NVARCHAR(80)    NULL,
        PartType        NVARCHAR(120)   NULL,
        Description     NVARCHAR(500)   NULL,
        QtyBom          DECIMAL(18, 6)  NULL,
        ScrapRate       NVARCHAR(500)   NULL,
        Supplier        NVARCHAR(500)   NULL,
        Remark          NVARCHAR(500)   NULL,
        AltGroup        NVARCHAR(80)    NULL,
        Priority        NVARCHAR(40)    NULL,
        MaterialPhase   NVARCHAR(80)    NULL,
        AltGroupLarge   NVARCHAR(80)    NULL,
        PeriodLabel     NVARCHAR(80)    NULL,
        PeriodColNo     INT             NULL,
        QtyValue        DECIMAL(18, 4)  NULL,
        RowNo           INT             NOT NULL,
        UploadUser      NVARCHAR(80)    NOT NULL,
        UploadTime      DATETIME        NOT NULL CONSTRAINT DF_BN_RdDemand_UploadTime DEFAULT (GETDATE()),
        CONSTRAINT PK_BN_RdDemand PRIMARY KEY CLUSTERED (Id)
    );
    CREATE NONCLUSTERED INDEX IX_BN_RdDemand_User
        ON dbo.BN_RdDemand (UploadUser);
    CREATE NONCLUSTERED INDEX IX_BN_RdDemand_User_Bom
        ON dbo.BN_RdDemand (UploadUser, BomMaterialNo, PeriodColNo);
END
GO

IF OBJECT_ID(N'dbo.BN_Inventory', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.BN_Inventory
    (
        Id               BIGINT          IDENTITY(1,1) NOT NULL,
        Plant            NVARCHAR(20)    NULL,
        MaterialNo       NVARCHAR(80)    NULL,
        MaterialRev      NVARCHAR(40)    NULL,
        MaterialDesc     NVARCHAR(500)   NULL,
        ModelName        NVARCHAR(300)   NULL,
        StorageLocation  NVARCHAR(40)    NULL,
        StorageDesc      NVARCHAR(200)   NULL,
        MesQcStock       DECIMAL(18, 4)  NULL,
        StockQty         DECIMAL(18, 4)  NULL,
        ReservedQty      DECIMAL(18, 4)  NULL,
        StockTotal       DECIMAL(18, 4)  NULL,
        ExternalOrder    DECIMAL(18, 4)  NULL,
        PrPoInReview     DECIMAL(18, 4)  NULL,
        RdOpr            DECIMAL(18, 4)  NULL,
        PoInExecution    DECIMAL(18, 4)  NULL,
        UnitPrice        DECIMAL(18, 6)  NULL,
        ShippedQty       DECIMAL(18, 4)  NULL,
        InTransitQty     DECIMAL(18, 4)  NULL,
        SoOpen           DECIMAL(18, 4)  NULL,
        LineSide         NVARCHAR(40)    NULL,
        Site             NVARCHAR(80)    NULL,
        OpoTotal         DECIMAL(18, 4)  NULL,
        AuxKey           NVARCHAR(80)    NULL,
        UploadUser       NVARCHAR(80)    NOT NULL,
        UploadTime       DATETIME        NOT NULL CONSTRAINT DF_BN_Inventory_UploadTime DEFAULT (GETDATE()),
        CONSTRAINT PK_BN_Inventory PRIMARY KEY CLUSTERED (Id)
    );
    CREATE NONCLUSTERED INDEX IX_BN_Inventory_User
        ON dbo.BN_Inventory (UploadUser);
    CREATE NONCLUSTERED INDEX IX_BN_Inventory_User_Material
        ON dbo.BN_Inventory (UploadUser, MaterialNo, StorageLocation);
END
GO

IF OBJECT_ID(N'dbo.BN_InventoryBlock', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.BN_InventoryBlock
    (
        Id                   BIGINT          IDENTITY(1,1) NOT NULL,
        Plant                NVARCHAR(20)    NULL,
        StockInTime          NVARCHAR(40)    NULL,
        MaterialNo           NVARCHAR(80)    NULL,
        MaterialRev          NVARCHAR(40)    NULL,
        Barcode              NVARCHAR(80)    NULL,
        StorageLocation      NVARCHAR(40)    NULL,
        ShortDesc            NVARCHAR(200)   NULL,
        Qty                  DECIMAL(18, 4)  NULL,
        VendorCode           NVARCHAR(40)    NULL,
        VendorName           NVARCHAR(200)   NULL,
        BatchNo              NVARCHAR(80)    NULL,
        IncomingDate         NVARCHAR(40)    NULL,
        StrLocation          NVARCHAR(40)    NULL,
        ValidityDate         NVARCHAR(40)    NULL,
        OriginalFactory      NVARCHAR(80)    NULL,
        OriginalFactoryName  NVARCHAR(200)   NULL,
        MfrPn                NVARCHAR(80)    NULL,
        MaterialMpn          NVARCHAR(80)    NULL,
        IsBlocked            NVARCHAR(10)    NULL,
        UploadUser           NVARCHAR(80)    NOT NULL,
        UploadTime           DATETIME        NOT NULL CONSTRAINT DF_BN_InventoryBlock_UploadTime DEFAULT (GETDATE()),
        CONSTRAINT PK_BN_InventoryBlock PRIMARY KEY CLUSTERED (Id)
    );
    CREATE NONCLUSTERED INDEX IX_BN_InventoryBlock_User
        ON dbo.BN_InventoryBlock (UploadUser);
    CREATE NONCLUSTERED INDEX IX_BN_InventoryBlock_User_Material
        ON dbo.BN_InventoryBlock (UploadUser, MaterialNo);
END
GO

IF OBJECT_ID(N'dbo.BN_ArrivalPlan', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.BN_ArrivalPlan
    (
        Id            BIGINT          IDENTITY(1,1) NOT NULL,
        MaterialNo    NVARCHAR(80)    NULL,
        PeriodLabel   NVARCHAR(80)    NULL,
        PeriodColNo   INT             NULL,
        QtyValue      DECIMAL(18, 4)  NULL,
        RowNo         INT             NOT NULL,
        UploadUser    NVARCHAR(80)    NOT NULL,
        UploadTime    DATETIME        NOT NULL CONSTRAINT DF_BN_ArrivalPlan_UploadTime DEFAULT (GETDATE()),
        CONSTRAINT PK_BN_ArrivalPlan PRIMARY KEY CLUSTERED (Id)
    );
    CREATE NONCLUSTERED INDEX IX_BN_ArrivalPlan_User
        ON dbo.BN_ArrivalPlan (UploadUser);
    CREATE NONCLUSTERED INDEX IX_BN_ArrivalPlan_User_Material
        ON dbo.BN_ArrivalPlan (UploadUser, MaterialNo, PeriodColNo);
END
GO

IF OBJECT_ID(N'dbo.BN_LocationOwner', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.BN_LocationOwner
    (
        Id              BIGINT         IDENTITY(1,1) NOT NULL,
        Plant           NVARCHAR(20)   NULL,
        StorageLocation NVARCHAR(40)   NULL,
        StorageDesc     NVARCHAR(200)  NULL,
        AuxKey          NVARCHAR(80)   NULL,
        Department      NVARCHAR(80)   NULL,
        CampusOwnership NVARCHAR(80)   NULL,
        UploadUser      NVARCHAR(80)   NOT NULL,
        UploadTime      DATETIME       NOT NULL CONSTRAINT DF_BN_LocationOwner_UploadTime DEFAULT (GETDATE()),
        CONSTRAINT PK_BN_LocationOwner PRIMARY KEY CLUSTERED (Id)
    );
    CREATE NONCLUSTERED INDEX IX_BN_LocationOwner_User
        ON dbo.BN_LocationOwner (UploadUser);
    CREATE NONCLUSTERED INDEX IX_BN_LocationOwner_User_Plant
        ON dbo.BN_LocationOwner (UploadUser, Plant, StorageLocation);
END
GO

-- PATCH: 已有库迁移为文本时间列 + PeriodColNo 排序
IF COL_LENGTH('dbo.BN_ProdPlan', 'PeriodColNo') IS NULL
    ALTER TABLE dbo.BN_ProdPlan ADD PeriodColNo INT NULL;
IF COL_LENGTH('dbo.BN_ProdPlan', 'SheetTitle') IS NULL
    ALTER TABLE dbo.BN_ProdPlan ADD SheetTitle NVARCHAR(31) NULL;
IF COL_LENGTH('dbo.BN_ProdPlan', 'Remark') IS NULL
    ALTER TABLE dbo.BN_ProdPlan ADD Remark NVARCHAR(2000) NULL;
IF COL_LENGTH('dbo.BN_ProdPlan', 'ProjectAux') IS NULL
    ALTER TABLE dbo.BN_ProdPlan ADD ProjectAux NVARCHAR(500) NULL;
IF COL_LENGTH('dbo.BN_ProdPlan', 'PeriodRow1Caption') IS NULL
    ALTER TABLE dbo.BN_ProdPlan ADD PeriodRow1Caption NVARCHAR(80) NULL;
IF COL_LENGTH('dbo.BN_ProdPlan', 'PeriodRow2Caption') IS NULL
    ALTER TABLE dbo.BN_ProdPlan ADD PeriodRow2Caption NVARCHAR(80) NULL;
IF COL_LENGTH('dbo.BN_ProdPlan', 'PeriodRow3Caption') IS NULL
    ALTER TABLE dbo.BN_ProdPlan ADD PeriodRow3Caption NVARCHAR(80) NULL;
IF COL_LENGTH('dbo.BN_RdDemand', 'PeriodColNo') IS NULL
    ALTER TABLE dbo.BN_RdDemand ADD PeriodColNo INT NULL;
IF COL_LENGTH('dbo.BN_ArrivalPlan', 'PeriodColNo') IS NULL
    ALTER TABLE dbo.BN_ArrivalPlan ADD PeriodColNo INT NULL;
GO

IF COL_LENGTH('dbo.BN_ProdPlan', 'PeriodLabel') IS NOT NULL
    ALTER TABLE dbo.BN_ProdPlan ALTER COLUMN PeriodLabel NVARCHAR(80) NULL;
IF COL_LENGTH('dbo.BN_RdDemand', 'PeriodLabel') IS NOT NULL
    ALTER TABLE dbo.BN_RdDemand ALTER COLUMN PeriodLabel NVARCHAR(80) NULL;
IF COL_LENGTH('dbo.BN_ArrivalPlan', 'PeriodLabel') IS NOT NULL
    ALTER TABLE dbo.BN_ArrivalPlan ALTER COLUMN PeriodLabel NVARCHAR(80) NULL;
GO

IF EXISTS (SELECT 1 FROM sys.columns WHERE object_id = OBJECT_ID(N'dbo.BN_MaterialMaster') AND name = N'CreateDate' AND system_type_id IN (40, 61))
    ALTER TABLE dbo.BN_MaterialMaster ALTER COLUMN CreateDate NVARCHAR(40) NULL;
IF EXISTS (SELECT 1 FROM sys.columns WHERE object_id = OBJECT_ID(N'dbo.BN_InventoryBlock') AND name = N'StockInTime' AND system_type_id IN (40, 61))
    ALTER TABLE dbo.BN_InventoryBlock ALTER COLUMN StockInTime NVARCHAR(40) NULL;
IF EXISTS (SELECT 1 FROM sys.columns WHERE object_id = OBJECT_ID(N'dbo.BN_InventoryBlock') AND name = N'IncomingDate' AND system_type_id IN (40, 61))
    ALTER TABLE dbo.BN_InventoryBlock ALTER COLUMN IncomingDate NVARCHAR(40) NULL;
IF EXISTS (SELECT 1 FROM sys.columns WHERE object_id = OBJECT_ID(N'dbo.BN_InventoryBlock') AND name = N'ValidityDate' AND system_type_id IN (40, 61))
    ALTER TABLE dbo.BN_InventoryBlock ALTER COLUMN ValidityDate NVARCHAR(40) NULL;
GO

-- 旧索引可能 INCLUDE/KEY 了 PeriodStart 等日期列，先删再重建
IF EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_BN_ProdPlan_User' AND object_id = OBJECT_ID(N'dbo.BN_ProdPlan'))
    DROP INDEX IX_BN_ProdPlan_User ON dbo.BN_ProdPlan;
IF EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_BN_ProdPlan_User_Model' AND object_id = OBJECT_ID(N'dbo.BN_ProdPlan'))
    DROP INDEX IX_BN_ProdPlan_User_Model ON dbo.BN_ProdPlan;
IF EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_BN_RdDemand_User' AND object_id = OBJECT_ID(N'dbo.BN_RdDemand'))
    DROP INDEX IX_BN_RdDemand_User ON dbo.BN_RdDemand;
IF EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_BN_RdDemand_User_Bom' AND object_id = OBJECT_ID(N'dbo.BN_RdDemand'))
    DROP INDEX IX_BN_RdDemand_User_Bom ON dbo.BN_RdDemand;
IF EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_BN_ArrivalPlan_User' AND object_id = OBJECT_ID(N'dbo.BN_ArrivalPlan'))
    DROP INDEX IX_BN_ArrivalPlan_User ON dbo.BN_ArrivalPlan;
IF EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_BN_ArrivalPlan_User_Material' AND object_id = OBJECT_ID(N'dbo.BN_ArrivalPlan'))
    DROP INDEX IX_BN_ArrivalPlan_User_Material ON dbo.BN_ArrivalPlan;
GO

IF COL_LENGTH('dbo.BN_ProdPlan', 'PeriodStart') IS NOT NULL
    ALTER TABLE dbo.BN_ProdPlan DROP COLUMN PeriodStart;
IF COL_LENGTH('dbo.BN_ProdPlan', 'PeriodEnd') IS NOT NULL
    ALTER TABLE dbo.BN_ProdPlan DROP COLUMN PeriodEnd;
IF COL_LENGTH('dbo.BN_ProdPlan', 'PeriodKind') IS NOT NULL
    ALTER TABLE dbo.BN_ProdPlan DROP COLUMN PeriodKind;
IF COL_LENGTH('dbo.BN_RdDemand', 'PeriodStart') IS NOT NULL
    ALTER TABLE dbo.BN_RdDemand DROP COLUMN PeriodStart;
IF COL_LENGTH('dbo.BN_RdDemand', 'PeriodEnd') IS NOT NULL
    ALTER TABLE dbo.BN_RdDemand DROP COLUMN PeriodEnd;
IF COL_LENGTH('dbo.BN_RdDemand', 'PeriodKind') IS NOT NULL
    ALTER TABLE dbo.BN_RdDemand DROP COLUMN PeriodKind;
IF COL_LENGTH('dbo.BN_ArrivalPlan', 'PeriodStart') IS NOT NULL
    ALTER TABLE dbo.BN_ArrivalPlan DROP COLUMN PeriodStart;
IF COL_LENGTH('dbo.BN_ArrivalPlan', 'PeriodEnd') IS NOT NULL
    ALTER TABLE dbo.BN_ArrivalPlan DROP COLUMN PeriodEnd;
IF COL_LENGTH('dbo.BN_ArrivalPlan', 'PeriodKind') IS NOT NULL
    ALTER TABLE dbo.BN_ArrivalPlan DROP COLUMN PeriodKind;
GO

IF OBJECT_ID(N'dbo.BN_ProdPlan', N'U') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_BN_ProdPlan_User' AND object_id = OBJECT_ID(N'dbo.BN_ProdPlan'))
    CREATE NONCLUSTERED INDEX IX_BN_ProdPlan_User
        ON dbo.BN_ProdPlan (UploadUser) INCLUDE (PeriodColNo, PeriodLabel);
IF OBJECT_ID(N'dbo.BN_ProdPlan', N'U') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_BN_ProdPlan_User_Model' AND object_id = OBJECT_ID(N'dbo.BN_ProdPlan'))
    CREATE NONCLUSTERED INDEX IX_BN_ProdPlan_User_Model
        ON dbo.BN_ProdPlan (UploadUser, ModelName, ProcessStage, PeriodColNo);
IF OBJECT_ID(N'dbo.BN_RdDemand', N'U') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_BN_RdDemand_User' AND object_id = OBJECT_ID(N'dbo.BN_RdDemand'))
    CREATE NONCLUSTERED INDEX IX_BN_RdDemand_User
        ON dbo.BN_RdDemand (UploadUser);
IF OBJECT_ID(N'dbo.BN_RdDemand', N'U') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_BN_RdDemand_User_Bom' AND object_id = OBJECT_ID(N'dbo.BN_RdDemand'))
    CREATE NONCLUSTERED INDEX IX_BN_RdDemand_User_Bom
        ON dbo.BN_RdDemand (UploadUser, BomMaterialNo, PeriodColNo);
IF OBJECT_ID(N'dbo.BN_ArrivalPlan', N'U') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_BN_ArrivalPlan_User' AND object_id = OBJECT_ID(N'dbo.BN_ArrivalPlan'))
    CREATE NONCLUSTERED INDEX IX_BN_ArrivalPlan_User
        ON dbo.BN_ArrivalPlan (UploadUser);
IF OBJECT_ID(N'dbo.BN_ArrivalPlan', N'U') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_BN_ArrivalPlan_User_Material' AND object_id = OBJECT_ID(N'dbo.BN_ArrivalPlan'))
    CREATE NONCLUSTERED INDEX IX_BN_ArrivalPlan_User_Material
        ON dbo.BN_ArrivalPlan (UploadUser, MaterialNo, PeriodColNo);
GO

-- 报废率列：Excel 中偶有长文本（如替代料号列表），放宽至 500
IF COL_LENGTH('dbo.BN_BomList', 'ScrapRate') IS NOT NULL
   AND COL_LENGTH('dbo.BN_BomList', 'ScrapRate') < 1000
    ALTER TABLE dbo.BN_BomList ALTER COLUMN ScrapRate NVARCHAR(500) NULL;
IF COL_LENGTH('dbo.BN_RdDemand', 'ScrapRate') IS NOT NULL
   AND COL_LENGTH('dbo.BN_RdDemand', 'ScrapRate') < 1000
    ALTER TABLE dbo.BN_RdDemand ALTER COLUMN ScrapRate NVARCHAR(500) NULL;
GO

-- 机种 Sheet 备注/折叠：请手动执行 sql/BN_SheetExtra.sql
GO

-- 导出/列表按 UploadUser + RowNo 排序（投产计划、RD 需求）
IF OBJECT_ID(N'dbo.BN_ProdPlan', N'U') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_BN_ProdPlan_User_RowNo' AND object_id = OBJECT_ID(N'dbo.BN_ProdPlan'))
    CREATE NONCLUSTERED INDEX IX_BN_ProdPlan_User_RowNo
        ON dbo.BN_ProdPlan (UploadUser, RowNo) INCLUDE (Factory, ModelName, ProcessStage, PeriodLabel, QtyValue);
IF OBJECT_ID(N'dbo.BN_RdDemand', N'U') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_BN_RdDemand_User_RowNo' AND object_id = OBJECT_ID(N'dbo.BN_RdDemand'))
    CREATE NONCLUSTERED INDEX IX_BN_RdDemand_User_RowNo
        ON dbo.BN_RdDemand (UploadUser, RowNo) INCLUDE (PeriodLabel, QtyValue);
GO

-- 周期列索引（拆月 / 按月份查删）：详见 sql/BN_PeriodColumn_indexes.sql，也可单独执行该脚本
IF OBJECT_ID(N'dbo.BN_ProdPlan', N'U') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_BN_ProdPlan_User_PeriodLabel' AND object_id = OBJECT_ID(N'dbo.BN_ProdPlan'))
    CREATE NONCLUSTERED INDEX IX_BN_ProdPlan_User_PeriodLabel
        ON dbo.BN_ProdPlan (UploadUser, PeriodLabel) INCLUDE (RowNo, PeriodColNo, QtyValue);
IF OBJECT_ID(N'dbo.BN_ProdPlan', N'U') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_BN_ProdPlan_User_PeriodColNo' AND object_id = OBJECT_ID(N'dbo.BN_ProdPlan'))
    CREATE NONCLUSTERED INDEX IX_BN_ProdPlan_User_PeriodColNo
        ON dbo.BN_ProdPlan (UploadUser, PeriodColNo) INCLUDE (PeriodLabel, RowNo, QtyValue);
IF OBJECT_ID(N'dbo.BN_RdDemand', N'U') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_BN_RdDemand_User_PeriodLabel' AND object_id = OBJECT_ID(N'dbo.BN_RdDemand'))
    CREATE NONCLUSTERED INDEX IX_BN_RdDemand_User_PeriodLabel
        ON dbo.BN_RdDemand (UploadUser, PeriodLabel) INCLUDE (RowNo, PeriodColNo, QtyValue);
IF OBJECT_ID(N'dbo.BN_RdDemand', N'U') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_BN_RdDemand_User_PeriodColNo' AND object_id = OBJECT_ID(N'dbo.BN_RdDemand'))
    CREATE NONCLUSTERED INDEX IX_BN_RdDemand_User_PeriodColNo
        ON dbo.BN_RdDemand (UploadUser, PeriodColNo) INCLUDE (PeriodLabel, RowNo, QtyValue);
IF OBJECT_ID(N'dbo.BN_ArrivalPlan', N'U') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_BN_ArrivalPlan_User_PeriodLabel' AND object_id = OBJECT_ID(N'dbo.BN_ArrivalPlan'))
    CREATE NONCLUSTERED INDEX IX_BN_ArrivalPlan_User_PeriodLabel
        ON dbo.BN_ArrivalPlan (UploadUser, PeriodLabel) INCLUDE (RowNo, PeriodColNo, QtyValue);
IF OBJECT_ID(N'dbo.BN_ArrivalPlan', N'U') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_BN_ArrivalPlan_User_PeriodColNo' AND object_id = OBJECT_ID(N'dbo.BN_ArrivalPlan'))
    CREATE NONCLUSTERED INDEX IX_BN_ArrivalPlan_User_PeriodColNo
        ON dbo.BN_ArrivalPlan (UploadUser, PeriodColNo) INCLUDE (PeriodLabel, RowNo, QtyValue);
GO

