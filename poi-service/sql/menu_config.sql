-- 管理中心侧边菜单配置：仅存「重命名 + 排序」覆盖项，结构/功能字段（pageKey、path、type 等）以前端代码为准
-- SQL Server · 可重复执行
IF NOT EXISTS (SELECT * FROM sys.objects WHERE object_id = OBJECT_ID(N'dbo.menu_config') AND type IN (N'U'))
BEGIN
    CREATE TABLE dbo.menu_config (
        id BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        config_key NVARCHAR(64) NOT NULL,
        config_json NVARCHAR(MAX) NULL,
        updated_by NVARCHAR(80) NULL,
        created_at DATETIME2 NOT NULL CONSTRAINT DF_menu_config_created DEFAULT (SYSUTCDATETIME()),
        updated_at DATETIME2 NOT NULL CONSTRAINT DF_menu_config_updated DEFAULT (SYSUTCDATETIME()),
        CONSTRAINT UQ_menu_config_key UNIQUE (config_key)
    );
END
GO