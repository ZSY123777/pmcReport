-- 机种产销表头：增加隐藏字段（可重复执行）
-- BudgetDB / ProjMTR

IF COL_LENGTH('dbo.model_prod_sales_header_col', 'is_hidden') IS NULL
BEGIN
    ALTER TABLE dbo.model_prod_sales_header_col
        ADD is_hidden BIT NOT NULL
            CONSTRAINT DF_mps_hdr_col_hidden DEFAULT 0;
END
GO

-- 填写模板：历史周默认隐藏（展开后进组合折叠）
UPDATE dbo.model_prod_sales_header_col
SET is_hidden = 1, updated_at = SYSDATETIME()
WHERE scope_key = N'fill' AND expand_rule = N'fill_history_weeks';
GO
