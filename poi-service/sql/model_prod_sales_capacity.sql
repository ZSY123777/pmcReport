-- 产能版本：分厂套的瓶颈投产-产能、模块-产能（可重复执行）
IF OBJECT_ID(N'dbo.model_prod_sales_capacity_ver', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.model_prod_sales_capacity_ver (
        id BIGINT IDENTITY(1,1) NOT NULL,
        version_no INT NOT NULL,
        source_label NVARCHAR(256) NOT NULL,
        created_by NVARCHAR(128) NULL,
        is_current BIT NOT NULL
            CONSTRAINT DF_mps_capacity_ver_cur DEFAULT (0),
        created_at DATETIME2 NOT NULL
            CONSTRAINT DF_mps_capacity_ver_created DEFAULT (SYSDATETIME()),
        updated_at DATETIME2 NOT NULL
            CONSTRAINT DF_mps_capacity_ver_updated DEFAULT (SYSDATETIME()),
        CONSTRAINT PK_mps_capacity_ver PRIMARY KEY (id)
    );
END
GO

IF OBJECT_ID(N'dbo.model_prod_sales_capacity_ver', N'U') IS NOT NULL
AND NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'UX_mps_capacity_ver_no'
      AND object_id = OBJECT_ID(N'dbo.model_prod_sales_capacity_ver')
)
BEGIN
    CREATE UNIQUE INDEX UX_mps_capacity_ver_no
        ON dbo.model_prod_sales_capacity_ver(version_no);
END
GO

IF OBJECT_ID(N'dbo.model_prod_sales_capacity_row', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.model_prod_sales_capacity_row (
        id BIGINT IDENTITY(1,1) NOT NULL,
        version_id BIGINT NOT NULL,
        sort_no INT NOT NULL,
        plant_name NVARCHAR(64) NOT NULL,
        project_no NVARCHAR(128) NOT NULL,
        major_model NVARCHAR(256) NOT NULL,
        model_name NVARCHAR(256) NOT NULL,
        customer_name NVARCHAR(256) NOT NULL,
        config_text NVARCHAR(256) NOT NULL,
        category NVARCHAR(64) NOT NULL,
        months_json NVARCHAR(MAX) NULL,
        weeks_json NVARCHAR(MAX) NULL,
        CONSTRAINT PK_mps_capacity_row PRIMARY KEY (id)
    );
END
GO

IF OBJECT_ID(N'dbo.model_prod_sales_capacity_row', N'U') IS NOT NULL
AND NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'IX_mps_capacity_row_ver'
      AND object_id = OBJECT_ID(N'dbo.model_prod_sales_capacity_row')
)
BEGIN
    CREATE INDEX IX_mps_capacity_row_ver
        ON dbo.model_prod_sales_capacity_row(version_id, sort_no);
END
GO
