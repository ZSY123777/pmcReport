-- 瓶颈明细：分机种 Sheet 用户填写内容（备注按 Sheet 名 + 料号 + 块内行 1~5 回写）
-- LayoutRow=0 存 SheetOutline(JSON)；LayoutRow 1~5 为料号块内行号（非 Excel 绝对行）。
-- 全新建表请执行 BN_SheetExtra_建表.sql

IF OBJECT_ID(N'dbo.BN_SheetExtra', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.BN_SheetExtra
    (
        Id              BIGINT         IDENTITY(1,1) NOT NULL,
        UploadUser      NVARCHAR(80)   NOT NULL,
        SheetName       NVARCHAR(300)  NOT NULL,
        LayoutRow       INT            NOT NULL,
        MaterialNo      NVARCHAR(80)   NULL,
        Remark          NVARCHAR(2000) NULL,
        SupplierRemark  NVARCHAR(2000) NULL,
        SheetOutline    NVARCHAR(MAX)  NULL,
        UploadTime      DATETIME       NOT NULL CONSTRAINT DF_BN_SheetExtra_UploadTime DEFAULT (GETDATE()),
        CONSTRAINT PK_BN_SheetExtra PRIMARY KEY CLUSTERED (Id)
    );
    CREATE UNIQUE NONCLUSTERED INDEX UX_BN_SheetExtra_User_Sheet_Row
        ON dbo.BN_SheetExtra (UploadUser, SheetName, LayoutRow);
    CREATE NONCLUSTERED INDEX IX_BN_SheetExtra_User_Sheet
        ON dbo.BN_SheetExtra (UploadUser, SheetName);
END
GO

IF COL_LENGTH('dbo.BN_SheetExtra', 'MaterialNo') IS NULL
    ALTER TABLE dbo.BN_SheetExtra ADD MaterialNo NVARCHAR(80) NULL;
GO

IF OBJECT_ID(N'dbo.BN_SheetExtra', N'U') IS NOT NULL
   AND COL_LENGTH('dbo.BN_SheetExtra', 'MaterialNo') IS NOT NULL
   AND NOT EXISTS (
       SELECT 1 FROM sys.indexes
       WHERE name = N'IX_BN_SheetExtra_User_Sheet_Pn'
         AND object_id = OBJECT_ID(N'dbo.BN_SheetExtra'))
    CREATE NONCLUSTERED INDEX IX_BN_SheetExtra_User_Sheet_Pn
        ON dbo.BN_SheetExtra (UploadUser, SheetName, MaterialNo)
        WHERE MaterialNo IS NOT NULL;
GO

IF OBJECT_ID(N'dbo.BN_SheetExtra', N'U') IS NOT NULL
   AND EXISTS (
       SELECT 1 FROM sys.indexes
       WHERE name = N'UX_BN_SheetExtra_User_Sheet_Row'
         AND object_id = OBJECT_ID(N'dbo.BN_SheetExtra'))
    DROP INDEX UX_BN_SheetExtra_User_Sheet_Row ON dbo.BN_SheetExtra;
GO

IF OBJECT_ID(N'dbo.BN_SheetExtra', N'U') IS NOT NULL
   AND NOT EXISTS (
       SELECT 1 FROM sys.indexes
       WHERE name = N'UX_BN_SheetExtra_User_Sheet_Pn_Line'
         AND object_id = OBJECT_ID(N'dbo.BN_SheetExtra'))
BEGIN
    -- 筛选索引谓词不能用 BETWEEN，须写 >= / <=
    CREATE UNIQUE NONCLUSTERED INDEX UX_BN_SheetExtra_User_Sheet_Pn_Line
        ON dbo.BN_SheetExtra (UploadUser, SheetName, MaterialNo, LayoutRow)
        WHERE LayoutRow >= 1 AND LayoutRow <= 5 AND MaterialNo IS NOT NULL;
END
GO
