-- 角色组：只做归类，不参与页面鉴权
-- SQL Server · 可重复执行

IF NOT EXISTS (SELECT * FROM sys.objects WHERE object_id = OBJECT_ID(N'dbo.portal_role_group') AND type IN (N'U'))
BEGIN
    CREATE TABLE dbo.portal_role_group (
        id BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        group_key NVARCHAR(64) NOT NULL,
        group_name NVARCHAR(128) NOT NULL,
        description NVARCHAR(512) NULL,
        sort_no INT NOT NULL CONSTRAINT DF_portal_role_group_sort DEFAULT (0),
        created_at DATETIME2 NOT NULL CONSTRAINT DF_portal_role_group_created DEFAULT (SYSUTCDATETIME()),
        CONSTRAINT UQ_portal_role_group_key UNIQUE (group_key)
    );
END
GO

IF COL_LENGTH(N'dbo.portal_role', N'group_id') IS NULL
BEGIN
    ALTER TABLE dbo.portal_role ADD group_id BIGINT NULL;
END
GO
