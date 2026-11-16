-- 产销填写 / 项目表（fill）：PIC版本改回纵向合并（与 A–Q 项目信息列一致）
UPDATE dbo.model_prod_sales_header_col
SET row_mode = N'合并'
WHERE scope_key = N'fill'
  AND header_name = N'PIC版本'
  AND (expand_rule IS NULL OR LTRIM(RTRIM(expand_rule)) = N'');
GO
