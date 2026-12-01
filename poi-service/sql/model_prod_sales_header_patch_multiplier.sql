-- 机种产销表头：PIC版本后增加「倍数」（可重复执行）
-- 已有库的类别 / 业务分类及后续列整体后移一列

IF OBJECT_ID(N'dbo.model_prod_sales_header_col', N'U') IS NOT NULL
   AND NOT EXISTS (
        SELECT 1 FROM dbo.model_prod_sales_header_col
        WHERE scope_key = N'plant' AND header_name = N'倍数')
BEGIN
    UPDATE dbo.model_prod_sales_header_col
    SET col_index = col_index + 1,
        sort_order = sort_order + 1,
        col_letter = CASE col_index + 1
            WHEN 19 THEN N'T'
            WHEN 20 THEN N'U'
            WHEN 21 THEN N'V'
            ELSE col_letter END,
        updated_at = SYSDATETIME()
    WHERE scope_key = N'plant' AND col_index >= 18;

    UPDATE dbo.model_prod_sales_header_col
    SET sort_order = sort_order + 1,
        updated_at = SYSDATETIME()
    WHERE scope_key = N'plant' AND col_index IS NULL AND sort_order >= 19;

    INSERT INTO dbo.model_prod_sales_header_col
        (scope_key, section_name, sort_order, col_letter, col_index, header_name, row_mode, expand_rule)
    VALUES
        (N'plant', N'厂别表 / 汇总', 19, N'S', 18, N'倍数', N'合并', NULL);
END
GO

IF OBJECT_ID(N'dbo.model_prod_sales_header_col', N'U') IS NOT NULL
   AND NOT EXISTS (
        SELECT 1 FROM dbo.model_prod_sales_header_col
        WHERE scope_key = N'fill' AND header_name = N'倍数')
BEGIN
    UPDATE dbo.model_prod_sales_header_col
    SET col_index = col_index + 1,
        sort_order = sort_order + 1,
        col_letter = CASE col_index + 1
            WHEN 19 THEN N'T'
            WHEN 20 THEN N'U'
            WHEN 21 THEN N'V'
            ELSE col_letter END,
        updated_at = SYSDATETIME()
    WHERE scope_key = N'fill' AND col_index >= 18;

    UPDATE dbo.model_prod_sales_header_col
    SET sort_order = sort_order + 1,
        updated_at = SYSDATETIME()
    WHERE scope_key = N'fill' AND col_index IS NULL AND sort_order >= 19;

    INSERT INTO dbo.model_prod_sales_header_col
        (scope_key, section_name, sort_order, col_letter, col_index, header_name, row_mode, expand_rule)
    VALUES
        (N'fill', N'项目汇总', 19, N'S', 18, N'倍数', N'合并', NULL);
END
GO

IF OBJECT_ID(N'dbo.model_prod_sales_header_col', N'U') IS NOT NULL
   AND NOT EXISTS (
        SELECT 1 FROM dbo.model_prod_sales_header_col
        WHERE scope_key = N'master' AND header_name = N'倍数')
BEGIN
    INSERT INTO dbo.model_prod_sales_header_col
        (scope_key, section_name, sort_order, col_letter, col_index, header_name, row_mode, expand_rule)
    VALUES
        (N'master', NULL, 19, N'S', 18, N'倍数', N'分行', NULL);
END
GO
