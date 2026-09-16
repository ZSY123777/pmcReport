-- 品类表：列顺序与 Excel / SSMS 粘贴一致（共 6 列业务字段）
-- 物料字段 | 物料分类 | 物料分类描述 | 物料组编号 | 物料组描述 | 品类

IF OBJECT_ID(N'dbo.PVA_MaterialCategory', N'U') IS NOT NULL
    DROP TABLE dbo.PVA_MaterialCategory;
GO

CREATE TABLE dbo.PVA_MaterialCategory
(
    MaterialField        NVARCHAR(20)  NULL,   -- 物料字段（如 100）
    MaterialCategory     NVARCHAR(50)  NULL,   -- 物料分类（如 3000）
    MaterialCategoryDesc NVARCHAR(100) NULL,   -- 物料分类描述（如 原材料）
    MaterialGroupCode    NVARCHAR(100) NULL,   -- 物料组编号
    MaterialGroupDesc    NVARCHAR(255) NULL,   -- 物料组描述
    CategoryName         NVARCHAR(50)  NULL,   -- 品类（如 电子）
    UploadTime           DATETIME      NOT NULL
        CONSTRAINT DF_PVA_MaterialCategory_UploadTime DEFAULT (GETDATE())
);
GO

CREATE NONCLUSTERED INDEX IX_PVA_MaterialCategory_Field
    ON dbo.PVA_MaterialCategory(MaterialField);
GO

CREATE NONCLUSTERED INDEX IX_PVA_MaterialCategory_FieldCat
    ON dbo.PVA_MaterialCategory(MaterialField, MaterialCategory);
GO
