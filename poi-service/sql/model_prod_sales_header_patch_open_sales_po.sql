-- 表头更正：未清销售PC → 未清销售PO（BudgetDB / ProjMTR 均需执行）
UPDATE dbo.model_prod_sales_header_col
SET header_name = N'未清销售PO'
WHERE header_name = N'未清销售PC';
GO
