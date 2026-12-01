-- 机种产销：每人一套项目信息（可重复执行）
IF OBJECT_ID(N'dbo.model_prod_sales_user_suite', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.model_prod_sales_user_suite (
        id BIGINT IDENTITY(1,1) NOT NULL,
        username NVARCHAR(128) NOT NULL,
        suite_uid NVARCHAR(64) NOT NULL,
        sort_no INT NOT NULL,
        delete_mark BIT NOT NULL
            CONSTRAINT DF_mps_user_suite_del DEFAULT (0),
        fields_json NVARCHAR(MAX) NOT NULL,
        origin_json NVARCHAR(MAX) NULL,
        updated_at DATETIME2 NOT NULL
            CONSTRAINT DF_mps_user_suite_at DEFAULT (SYSDATETIME()),
        CONSTRAINT PK_mps_user_suite PRIMARY KEY (id)
    );
END
GO

IF OBJECT_ID(N'dbo.model_prod_sales_user_suite', N'U') IS NOT NULL
AND NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'UX_mps_user_suite_user_uid'
      AND object_id = OBJECT_ID(N'dbo.model_prod_sales_user_suite')
)
BEGIN
    CREATE UNIQUE INDEX UX_mps_user_suite_user_uid
        ON dbo.model_prod_sales_user_suite(username, suite_uid);
END
GO

IF OBJECT_ID(N'dbo.model_prod_sales_user_suite', N'U') IS NOT NULL
AND NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'IX_mps_user_suite_user_sort'
      AND object_id = OBJECT_ID(N'dbo.model_prod_sales_user_suite')
)
BEGIN
    CREATE INDEX IX_mps_user_suite_user_sort
        ON dbo.model_prod_sales_user_suite(username, sort_no);
END
GO
