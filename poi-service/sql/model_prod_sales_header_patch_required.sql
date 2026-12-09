-- 机种产销表头：增加必填标记（可重复执行）
-- BudgetDB / ProjMTR
-- 项目信息在线填写时，必填列从表头配置 is_required 读取，不再写死列名

IF COL_LENGTH('dbo.model_prod_sales_header_col', 'is_required') IS NULL
BEGIN
    ALTER TABLE dbo.model_prod_sales_header_col
        ADD is_required BIT NOT NULL
            CONSTRAINT DF_mps_hdr_col_required DEFAULT 0;
END
GO

-- 首次：项目信息（master）尚未勾过必填时，按现名种上原先那 8 列
IF COL_LENGTH('dbo.model_prod_sales_header_col', 'is_required') IS NOT NULL
   AND NOT EXISTS (
       SELECT 1 FROM dbo.model_prod_sales_header_col
       WHERE scope_key = N'master' AND is_required = 1 AND enabled = 1
   )
BEGIN
    UPDATE dbo.model_prod_sales_header_col
    SET is_required = 1, updated_at = SYSDATETIME()
    WHERE scope_key = N'master'
      AND enabled = 1
      AND (expand_rule IS NULL OR LTRIM(RTRIM(expand_rule)) = N'')
      AND header_name IN (
          N'部门', N'速率', N'项目号', N'RD/智禾 PC',
          N'大机种', N'机种-DP/MRP', N'客户', N'配置'
      );
END
GO
