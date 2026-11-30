-- 厂别改名后仍能认出旧页签（可重复执行）

IF OBJECT_ID(N'dbo.model_prod_sales_plant', N'U') IS NOT NULL
   AND COL_LENGTH(N'dbo.model_prod_sales_plant', N'former_codes') IS NULL
BEGIN
    ALTER TABLE dbo.model_prod_sales_plant ADD former_codes NVARCHAR(500) NULL;
END
GO
