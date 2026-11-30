-- 修复排序映射种子乱码。
-- 上次 sqlcmd 没指定 UTF-8，把「量产 / 低速率 / 智禾」按错误代码页写进了 NVARCHAR。
-- 只重写 updated_by = seed 的行。用户后来保存过的行不动。
-- 必须用 sqlcmd -f 65001 执行。

IF OBJECT_ID(N'dbo.model_prod_sales_sort_map', N'U') IS NOT NULL
   AND EXISTS (
        SELECT 1
        FROM dbo.model_prod_sales_sort_map
        WHERE updated_by = N'seed'
          AND dept <> N'量产'
          AND dept <> N'RD'
          AND dept <> N'智禾'
   )
BEGIN
    DELETE FROM dbo.model_prod_sales_sort_map WHERE updated_by = N'seed';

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

SET NOCOUNT ON;
SELECT sort_no,
       UNICODE(LEFT(dept, 1)) AS dept1,
       UNICODE(LEFT(speed, 1)) AS speed1,
       CASE WHEN dept IN (N'量产', N'RD', N'智禾') THEN 1 ELSE 0 END AS dept_ok,
       CASE WHEN speed IN (N'低速率', N'200G', N'400G', N'800G', N'1.6T', N'3.2T', N'6.4T', N'7.2T', N'12.8T') THEN 1 ELSE 0 END AS speed_ok
FROM dbo.model_prod_sales_sort_map
ORDER BY sort_no, id;
GO
