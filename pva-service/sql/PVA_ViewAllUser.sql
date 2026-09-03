IF OBJECT_ID(N'dbo.PVA_ViewAllUser', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.PVA_ViewAllUser
    (
        Username NVARCHAR(80) NOT NULL CONSTRAINT PK_PVA_ViewAllUser PRIMARY KEY,
        GrantedBy NVARCHAR(80) NULL,
        CreatedAt DATETIME NOT NULL CONSTRAINT DF_PVA_ViewAllUser_CreatedAt DEFAULT (GETDATE())
    );
    INSERT INTO dbo.PVA_ViewAllUser(Username, GrantedBy)
    VALUES (N'李敏', N'seed'), (N'刘贺西', N'seed'), (N'孙静', N'seed'), (N'赵永晓', N'seed'), (N'admin', N'seed');
END
GO
