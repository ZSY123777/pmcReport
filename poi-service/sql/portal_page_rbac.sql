-- 门户页面可见性 RBAC（类似 GitHub：角色持有页面权限，用户挂角色）
-- SQL Server · 可重复执行

IF NOT EXISTS (SELECT * FROM sys.objects WHERE object_id = OBJECT_ID(N'dbo.portal_role') AND type IN (N'U'))
BEGIN
    CREATE TABLE dbo.portal_role (
        id BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        role_key NVARCHAR(64) NOT NULL,
        role_name NVARCHAR(128) NOT NULL,
        description NVARCHAR(512) NULL,
        is_system BIT NOT NULL CONSTRAINT DF_portal_role_is_system DEFAULT (0),
        created_at DATETIME2 NOT NULL CONSTRAINT DF_portal_role_created DEFAULT (SYSUTCDATETIME()),
        CONSTRAINT UQ_portal_role_key UNIQUE (role_key)
    );
END
GO

IF NOT EXISTS (SELECT * FROM sys.objects WHERE object_id = OBJECT_ID(N'dbo.portal_role_page') AND type IN (N'U'))
BEGIN
    CREATE TABLE dbo.portal_role_page (
        id BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        role_id BIGINT NOT NULL,
        page_key NVARCHAR(64) NOT NULL,
        can_view BIT NOT NULL CONSTRAINT DF_portal_role_page_view DEFAULT (1),
        CONSTRAINT UQ_portal_role_page UNIQUE (role_id, page_key)
    );
    CREATE INDEX idx_portal_role_page_role ON dbo.portal_role_page(role_id);
END
GO

IF NOT EXISTS (SELECT * FROM sys.objects WHERE object_id = OBJECT_ID(N'dbo.portal_user_role') AND type IN (N'U'))
BEGIN
    CREATE TABLE dbo.portal_user_role (
        id BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        username NVARCHAR(80) NOT NULL,
        role_id BIGINT NOT NULL,
        granted_by NVARCHAR(80) NULL,
        created_at DATETIME2 NOT NULL CONSTRAINT DF_portal_user_role_created DEFAULT (SYSUTCDATETIME()),
        CONSTRAINT UQ_portal_user_role UNIQUE (username, role_id)
    );
    CREATE INDEX idx_portal_user_role_user ON dbo.portal_user_role(username);
END
GO

-- 系统角色：全员默认（含全部业务页，避免上线后无人可见）
IF NOT EXISTS (SELECT 1 FROM dbo.portal_role WHERE role_key = N'default')
BEGIN
    INSERT INTO dbo.portal_role(role_key, role_name, description, is_system)
    VALUES (N'default', N'全员默认', N'未单独配置时的默认可见页面集合（可改）', 1);
END
GO

IF NOT EXISTS (SELECT 1 FROM dbo.portal_role WHERE role_key = N'readonly')
BEGIN
    INSERT INTO dbo.portal_role(role_key, role_name, description, is_system)
    VALUES (N'readonly', N'只读访客', N'示例角色：可按需勾选少量页面', 1);
END
GO

IF NOT EXISTS (SELECT 1 FROM dbo.portal_role WHERE role_key = N'pva')
BEGIN
    INSERT INTO dbo.portal_role(role_key, role_name, description, is_system)
    VALUES (N'pva', N'项目价值分析', N'原始表上传、数据查询、看板、项目清单；可挂到指定用户', 1);
END
GO
