-- 机种产销：排序映射（部门 + 速率，行序即优先级）
-- 开发库 BudgetDB / 生产库 ProjMTR，在目标库执行一次
-- 只在建表时写入截图里的默认顺序。表已存在时不补种子，避免把用户清空的映射又填回去。
-- 执行必须带 sqlcmd -f 65001。不带时中文会按系统代码页写坏。

IF OBJECT_ID(N'dbo.model_prod_sales_sort_map', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.model_prod_sales_sort_map (
        id          BIGINT IDENTITY(1,1) NOT NULL,
        dept        NVARCHAR(64) NOT NULL,
        speed       NVARCHAR(64) NOT NULL,
        sort_no     INT          NOT NULL,
        updated_by  NVARCHAR(64) NULL,
        updated_at  DATETIME2    NOT NULL CONSTRAINT DF_mps_sort_map_updated DEFAULT SYSDATETIME(),
        CONSTRAINT PK_model_prod_sales_sort_map PRIMARY KEY (id)
    );
    CREATE INDEX IX_mps_sort_map_order ON dbo.model_prod_sales_sort_map(sort_no, id);

    INSERT INTO dbo.model_prod_sales_sort_map (dept, speed, sort_no, updated_by) VALUES
        (N'量产', N'低速率', 1,  N'seed'),
        (N'量产', N'200G',   2,  N'seed'),
        (N'量产', N'400G',   3,  N'seed'),
        (N'量产', N'800G',   4,  N'seed'),
        (N'量产', N'1.6T',   5,  N'seed'),
        (N'RD',   N'低速率', 6,  N'seed'),
        (N'RD',   N'400G',   7,  N'seed'),
        (N'RD',   N'800G',   8,  N'seed'),
        (N'RD',   N'1.6T',   9,  N'seed'),
        (N'RD',   N'3.2T',   10, N'seed'),
        (N'RD',   N'6.4T',   11, N'seed'),
        (N'RD',   N'7.2T',   12, N'seed'),
        (N'RD',   N'12.8T',  13, N'seed'),
        (N'智禾', N'低速率', 14, N'seed'),
        (N'智禾', N'200G',   15, N'seed'),
        (N'智禾', N'400G',   16, N'seed'),
        (N'智禾', N'800G',   17, N'seed'),
        (N'智禾', N'1.6T',   18, N'seed');
END
GO
