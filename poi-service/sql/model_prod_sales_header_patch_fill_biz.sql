-- 项目表（fill）「业务分类」改称「类别」。只改这一套，分厂和公共坑位不动。可重复执行。

IF OBJECT_ID(N'dbo.model_prod_sales_header_col', N'U') IS NOT NULL
BEGIN
    UPDATE dbo.model_prod_sales_header_col
    SET header_name = N'类别',
        former_names = CASE
            WHEN former_names IS NULL OR LTRIM(RTRIM(former_names)) = N'' THEN N'业务分类'
            WHEN CHARINDEX(N'业务分类', former_names) > 0 THEN former_names
            ELSE former_names + CHAR(10) + N'业务分类'
        END,
        updated_at = SYSDATETIME()
    WHERE scope_key = N'fill'
      AND header_name = N'业务分类';
END
GO
