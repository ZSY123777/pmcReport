IF OBJECT_ID(N'dbo.PVA_MaterialCategory', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.PVA_MaterialCategory
    (
        MaterialField NVARCHAR(20) NULL,
        MaterialNo NVARCHAR(100) NULL,
        Description NVARCHAR(500) NULL,
        MaterialCategory NVARCHAR(50) NULL,
        MaterialCategoryDesc NVARCHAR(100) NULL,
        MaterialGroupCode NVARCHAR(100) NULL,
        MaterialGroupDesc NVARCHAR(255) NULL,
        UploadTime DATETIME NOT NULL
            CONSTRAINT DF_PVA_MaterialCategory_UploadTime DEFAULT (GETDATE())
    );
END
GO

IF COL_LENGTH(N'dbo.PVA_MaterialCategory', N'MaterialField') IS NULL
    ALTER TABLE dbo.PVA_MaterialCategory ADD MaterialField NVARCHAR(20) NULL;
IF COL_LENGTH(N'dbo.PVA_MaterialCategory', N'Description') IS NULL
    ALTER TABLE dbo.PVA_MaterialCategory ADD Description NVARCHAR(500) NULL;
IF COL_LENGTH(N'dbo.PVA_MaterialCategory', N'MaterialCategoryDesc') IS NULL
    ALTER TABLE dbo.PVA_MaterialCategory ADD MaterialCategoryDesc NVARCHAR(100) NULL;
IF COL_LENGTH(N'dbo.PVA_MaterialCategory', N'MaterialGroupCode') IS NULL
    ALTER TABLE dbo.PVA_MaterialCategory ADD MaterialGroupCode NVARCHAR(100) NULL;
IF COL_LENGTH(N'dbo.PVA_MaterialCategory', N'MaterialGroupDesc') IS NULL
    ALTER TABLE dbo.PVA_MaterialCategory ADD MaterialGroupDesc NVARCHAR(255) NULL;
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes
               WHERE name = N'IX_PVA_MaterialCategory_Material'
                 AND object_id = OBJECT_ID(N'dbo.PVA_MaterialCategory'))
    CREATE NONCLUSTERED INDEX IX_PVA_MaterialCategory_Material
        ON dbo.PVA_MaterialCategory(MaterialNo);
GO
