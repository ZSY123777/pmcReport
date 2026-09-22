-- 产销填写（fill）：PIC版本改为分行（不纵向合并）
UPDATE dbo.model_prod_sales_header_col
SET row_mode = N'分行'
WHERE scope_key = N'fill'
  AND header_name = N'PIC版本'
  AND (expand_rule IS NULL OR LTRIM(RTRIM(expand_rule)) = N'');
GO
