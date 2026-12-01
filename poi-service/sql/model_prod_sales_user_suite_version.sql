-- 项目信息按整份做版本（可重复执行）
IF OBJECT_ID(N'dbo.model_prod_sales_user_suite_ver', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.model_prod_sales_user_suite_ver (
        id BIGINT IDENTITY(1,1) NOT NULL,
        username NVARCHAR(128) NOT NULL,
        version_no INT NOT NULL,
        source_label NVARCHAR(256) NOT NULL,
        source_file_id INT NULL,
        is_current BIT NOT NULL
            CONSTRAINT DF_mps_user_suite_ver_cur DEFAULT (0),
        created_at DATETIME2 NOT NULL
            CONSTRAINT DF_mps_user_suite_ver_created DEFAULT (SYSDATETIME()),
        updated_at DATETIME2 NOT NULL
            CONSTRAINT DF_mps_user_suite_ver_updated DEFAULT (SYSDATETIME()),
        CONSTRAINT PK_mps_user_suite_ver PRIMARY KEY (id)
    );
END
GO

IF OBJECT_ID(N'dbo.model_prod_sales_user_suite_ver', N'U') IS NOT NULL
AND NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'UX_mps_user_suite_ver_no'
      AND object_id = OBJECT_ID(N'dbo.model_prod_sales_user_suite_ver')
)
BEGIN
    CREATE UNIQUE INDEX UX_mps_user_suite_ver_no
        ON dbo.model_prod_sales_user_suite_ver(username, version_no);
END
GO

IF OBJECT_ID(N'dbo.model_prod_sales_user_suite', N'U') IS NOT NULL
AND COL_LENGTH(N'dbo.model_prod_sales_user_suite', N'version_id') IS NULL
BEGIN
    ALTER TABLE dbo.model_prod_sales_user_suite ADD version_id BIGINT NULL;
END
GO

IF OBJECT_ID(N'dbo.model_prod_sales_user_suite', N'U') IS NOT NULL
AND OBJECT_ID(N'dbo.model_prod_sales_user_suite_ver', N'U') IS NOT NULL
BEGIN
    INSERT INTO dbo.model_prod_sales_user_suite_ver
        (username, version_no, source_label, is_current, created_at, updated_at)
    SELECT s.username, 1, N'原有项目信息', 1, MIN(s.updated_at), MAX(s.updated_at)
    FROM dbo.model_prod_sales_user_suite s
    WHERE s.version_id IS NULL
      AND NOT EXISTS (
          SELECT 1 FROM dbo.model_prod_sales_user_suite_ver v WHERE v.username = s.username
      )
    GROUP BY s.username;

    UPDATE s
    SET s.version_id = v.id
    FROM dbo.model_prod_sales_user_suite s
    INNER JOIN dbo.model_prod_sales_user_suite_ver v
        ON v.username = s.username AND v.version_no = 1
    WHERE s.version_id IS NULL;
END
GO

IF OBJECT_ID(N'dbo.model_prod_sales_user_suite', N'U') IS NOT NULL
AND EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'UX_mps_user_suite_user_uid'
      AND object_id = OBJECT_ID(N'dbo.model_prod_sales_user_suite')
)
BEGIN
    DROP INDEX UX_mps_user_suite_user_uid ON dbo.model_prod_sales_user_suite;
END
GO

IF OBJECT_ID(N'dbo.model_prod_sales_user_suite', N'U') IS NOT NULL
AND NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'UX_mps_user_suite_ver_uid'
      AND object_id = OBJECT_ID(N'dbo.model_prod_sales_user_suite')
)
BEGIN
    CREATE UNIQUE INDEX UX_mps_user_suite_ver_uid
        ON dbo.model_prod_sales_user_suite(version_id, suite_uid);
END
GO

IF OBJECT_ID(N'dbo.model_prod_sales_user_suite', N'U') IS NOT NULL
AND NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'IX_mps_user_suite_version_sort'
      AND object_id = OBJECT_ID(N'dbo.model_prod_sales_user_suite')
)
BEGIN
    CREATE INDEX IX_mps_user_suite_version_sort
        ON dbo.model_prod_sales_user_suite(version_id, sort_no);
END
GO
