-- 瓶颈明细：分机种 Sheet 备注/折叠（按 Sheet 名 + 行号 + 料号回写）
-- LayoutRow=0 存 SheetOutline(JSON)；其余行存 Remark / SupplierRemark / MaterialNo

SET QUOTED_IDENTIFIER ON;
GO

IF OBJECT_ID(N'dbo.BN_SheetExtra', N'U') IS NOT NULL
    DROP TABLE dbo.BN_SheetExtra;
GO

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
GO

CREATE UNIQUE NONCLUSTERED INDEX UX_BN_SheetExtra_User_Sheet_Row
    ON dbo.BN_SheetExtra (UploadUser, SheetName, LayoutRow);
GO

CREATE NONCLUSTERED INDEX IX_BN_SheetExtra_User_Sheet
    ON dbo.BN_SheetExtra (UploadUser, SheetName);
GO

CREATE NONCLUSTERED INDEX IX_BN_SheetExtra_User_Sheet_Pn
    ON dbo.BN_SheetExtra (UploadUser, SheetName, MaterialNo)
    WHERE MaterialNo IS NOT NULL;
GO
