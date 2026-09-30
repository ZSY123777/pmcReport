-- 库存明细：可对全表维护、Excel 提交、网页「提交全部」
-- 孙静、赵永晓 与 PVA 看全部 并存；服务启动时会 MERGE 种子账号
IF OBJECT_ID(N'dbo.PVA_InventoryFullSubmitUser', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.PVA_InventoryFullSubmitUser (
        Username NVARCHAR(80) NOT NULL CONSTRAINT PK_PVA_InventoryFullSubmitUser PRIMARY KEY,
        GrantedBy NVARCHAR(80) NULL,
        CreatedAt DATETIME NOT NULL CONSTRAINT DF_PVA_InvFullSubmit_CreatedAt DEFAULT (GETDATE())
    );
END;

INSERT INTO dbo.PVA_InventoryFullSubmitUser (Username, GrantedBy)
SELECT v.Username, N'seed'
FROM (VALUES (N'孙静'), (N'赵永晓'), (N'admin')) AS v(Username)
WHERE NOT EXISTS (
    SELECT 1 FROM dbo.PVA_InventoryFullSubmitUser u
    WHERE LOWER(LTRIM(RTRIM(u.Username))) = LOWER(LTRIM(RTRIM(v.Username)))
);
