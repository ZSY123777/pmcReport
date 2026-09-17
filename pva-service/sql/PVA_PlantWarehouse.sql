-- 库存「归属」按 Plant + StorageLocation 联合匹配，不按工厂单独兜底。
IF OBJECT_ID(N'dbo.PVA_PlantWarehouse', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.PVA_PlantWarehouse
    (
        Plant            NVARCHAR(20)  NOT NULL,
        StorageLocation  NVARCHAR(20)  NOT NULL,
        Description      NVARCHAR(100) NULL,
        Ownership        NVARCHAR(50)  NULL,
        UploadTime       DATETIME      NOT NULL
            CONSTRAINT DF_PVA_PlantWarehouse_UploadTime DEFAULT (GETDATE()),
        CONSTRAINT PK_PVA_PlantWarehouse PRIMARY KEY (Plant, StorageLocation)
    );
END
GO
