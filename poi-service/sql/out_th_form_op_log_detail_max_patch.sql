-- 外发泰国操作日志：detail 扩为 NVARCHAR(MAX)，便于完整记录字段级修改明细
-- 增量执行即可；表不存在时跳过

IF OBJECT_ID(N'dbo.out_th_form_op_log', N'U') IS NOT NULL
BEGIN
    IF EXISTS (
        SELECT 1
        FROM sys.columns
        WHERE object_id = OBJECT_ID(N'dbo.out_th_form_op_log')
          AND name = N'detail'
          AND max_length <> -1
    )
    BEGIN
        ALTER TABLE dbo.out_th_form_op_log ALTER COLUMN detail NVARCHAR(MAX) NULL;
    END
END
GO
