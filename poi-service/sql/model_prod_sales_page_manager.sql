/* ============================================================
-- 【已废弃】机种产销「管理用户」名单表
-- 现改为门户「角色可见页面」pageKey：
--   modelProdSales         = 产销汇总（普通）
--   modelProdSalesManager  = 产销汇总（管理）
-- 超级管理员不受此限制。
-- 本脚本仅作历史兼容；新环境不必执行。
============================================================ */
IF OBJECT_ID(N'dbo.model_prod_sales_page_manager', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.model_prod_sales_page_manager (
        username NVARCHAR(80) NOT NULL
            CONSTRAINT PK_model_prod_sales_page_manager PRIMARY KEY,
        granted_by NVARCHAR(80) NULL,
        created_at DATETIME2 NOT NULL
            CONSTRAINT DF_mps_page_manager_created_at DEFAULT GETDATE()
    );
END
GO
