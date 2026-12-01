-- 三套表头（项目 / 分厂 / 集团汇总）之间的关联键。同一 link_key 是同一列，名字可以不同。
IF COL_LENGTH(N'dbo.model_prod_sales_header_col', N'link_key') IS NULL
BEGIN
    ALTER TABLE dbo.model_prod_sales_header_col ADD link_key NVARCHAR(64) NULL;
END
GO
