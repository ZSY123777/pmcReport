-- 表头改名后保留旧名字，读旧表时对照到当前表头。可重复执行。

IF OBJECT_ID(N'dbo.model_prod_sales_header_col', N'U') IS NOT NULL
   AND COL_LENGTH(N'dbo.model_prod_sales_header_col', N'former_names') IS NULL
BEGIN
    ALTER TABLE dbo.model_prod_sales_header_col ADD former_names NVARCHAR(500) NULL;
END
GO

IF COL_LENGTH(N'dbo.model_prod_sales_header_col', N'former_names') IS NOT NULL
BEGIN
    UPDATE dbo.model_prod_sales_header_col
    SET former_names = N'厂区-DP' + CHAR(10) + N'厂区DP',
        updated_at = SYSDATETIME()
    WHERE header_name = N'量产PC'
      AND (former_names IS NULL OR LTRIM(RTRIM(former_names)) = N'');

    UPDATE dbo.model_prod_sales_header_col
    SET former_names = N'未清销售PC',
        updated_at = SYSDATETIME()
    WHERE header_name = N'未清销售PO'
      AND (former_names IS NULL OR LTRIM(RTRIM(former_names)) = N'');

    UPDATE dbo.model_prod_sales_header_col
    SET former_names = N'PIC 版本',
        updated_at = SYSDATETIME()
    WHERE header_name = N'PIC版本'
      AND (former_names IS NULL OR LTRIM(RTRIM(former_names)) = N'');

    UPDATE dbo.model_prod_sales_header_col
    SET former_names = N'项目代码',
        updated_at = SYSDATETIME()
    WHERE header_name = N'项目号'
      AND (former_names IS NULL OR LTRIM(RTRIM(former_names)) = N'');

    UPDATE dbo.model_prod_sales_header_col
    SET former_names = N'机种',
        updated_at = SYSDATETIME()
    WHERE header_name = N'机种-DP/MRP'
      AND scope_key IN (N'master', N'plant', N'fill')
      AND (former_names IS NULL OR LTRIM(RTRIM(former_names)) = N'');
END
GO
