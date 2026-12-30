-- 产销年度窗口：生效起始月、分厂年、项目年（可重复执行）
IF OBJECT_ID(N'dbo.model_prod_sales_year_window', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.model_prod_sales_year_window (
        id              BIGINT IDENTITY(1,1) NOT NULL,
        effective_from  NVARCHAR(7)   NOT NULL,
        plant_years     NVARCHAR(64)  NOT NULL,
        project_years   NVARCHAR(64)  NOT NULL,
        updated_by      NVARCHAR(64)  NULL,
        updated_at      DATETIME2     NOT NULL CONSTRAINT DF_mps_year_window_updated DEFAULT SYSDATETIME(),
        CONSTRAINT PK_model_prod_sales_year_window PRIMARY KEY (id)
    );
END
GO

IF NOT EXISTS (SELECT 1 FROM dbo.model_prod_sales_year_window)
BEGIN
    INSERT INTO dbo.model_prod_sales_year_window (effective_from, plant_years, project_years, updated_by)
    VALUES (N'2027-01', N'2027', N'2027,2028', N'seed');
END
GO
