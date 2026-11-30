-- 机种产销：可配置厂别代码（产销配置弹窗）
-- 开发库 BudgetDB / 生产库 ProjMTR，在目标库执行一次
-- 5001 公共坑位不入库；运行时以本表 enabled=1 且按 sort_no 排序为唯一厂别源

IF OBJECT_ID(N'dbo.model_prod_sales_plant', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.model_prod_sales_plant (
        id            BIGINT IDENTITY(1,1) NOT NULL,
        plant_code    NVARCHAR(32)  NOT NULL,
        sort_no       INT           NOT NULL CONSTRAINT DF_mps_plant_sort DEFAULT 0,
        enabled       BIT           NOT NULL CONSTRAINT DF_mps_plant_enabled DEFAULT 1,
        former_codes  NVARCHAR(500) NULL,
        updated_by    NVARCHAR(64)  NULL,
        updated_at    DATETIME2     NOT NULL CONSTRAINT DF_mps_plant_updated DEFAULT SYSDATETIME(),
        CONSTRAINT PK_model_prod_sales_plant PRIMARY KEY (id),
        CONSTRAINT UQ_model_prod_sales_plant_code UNIQUE (plant_code)
    );
    CREATE INDEX IX_mps_plant_enabled_sort ON dbo.model_prod_sales_plant(enabled, sort_no, id);
END
GO

-- 种子：与代码默认 SALES_FORECAST_PLANT_IDS 一致（已有数据不覆盖）
IF NOT EXISTS (SELECT 1 FROM dbo.model_prod_sales_plant)
BEGIN
    INSERT INTO dbo.model_prod_sales_plant (plant_code, sort_no, enabled, updated_by)
    VALUES
        (N'1000', 1, 1, N'seed'),
        (N'2000', 2, 1, N'seed'),
        (N'5000', 3, 1, N'seed'),
        (N'6000', 4, 1, N'seed'),
        (N'7000', 5, 1, N'seed'),
        (N'8000', 6, 1, N'seed');
END
GO
