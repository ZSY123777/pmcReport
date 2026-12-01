-- 机种产销表头：PIC版本前增加「总生产周期」（可重复执行）
-- 分行/合并与同一 scope 的 PIC版本相同。已有列从 PIC版本起整体后移一列。

IF OBJECT_ID(N'dbo.model_prod_sales_header_col', N'U') IS NULL
    RETURN;
GO

DECLARE @scopes TABLE (scope_key NVARCHAR(32) NOT NULL);
INSERT INTO @scopes (scope_key) VALUES (N'plant'), (N'fill'), (N'master');

DECLARE @scope NVARCHAR(32);
DECLARE @pic_index INT;
DECLARE @pic_sort INT;
DECLARE @pic_mode NVARCHAR(16);
DECLARE @pic_section NVARCHAR(64);
DECLARE scope_cursor CURSOR LOCAL FAST_FORWARD FOR SELECT scope_key FROM @scopes;
OPEN scope_cursor;
FETCH NEXT FROM scope_cursor INTO @scope;
WHILE @@FETCH_STATUS = 0
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM dbo.model_prod_sales_header_col
        WHERE scope_key = @scope AND header_name = N'总生产周期')
       AND EXISTS (
        SELECT 1 FROM dbo.model_prod_sales_header_col
        WHERE scope_key = @scope AND header_name = N'PIC版本' AND col_index IS NOT NULL)
    BEGIN
        SELECT TOP 1
            @pic_index = col_index,
            @pic_sort = sort_order,
            @pic_mode = row_mode,
            @pic_section = section_name
        FROM dbo.model_prod_sales_header_col
        WHERE scope_key = @scope AND header_name = N'PIC版本' AND col_index IS NOT NULL
        ORDER BY sort_order;

        UPDATE dbo.model_prod_sales_header_col
        SET col_index = col_index + 1,
            sort_order = sort_order + 1,
            updated_at = SYSDATETIME()
        WHERE scope_key = @scope AND col_index >= @pic_index;

        UPDATE dbo.model_prod_sales_header_col
        SET sort_order = sort_order + 1,
            updated_at = SYSDATETIME()
        WHERE scope_key = @scope AND col_index IS NULL AND sort_order >= @pic_sort;

        INSERT INTO dbo.model_prod_sales_header_col
            (scope_key, section_name, sort_order, col_index, header_name, row_mode, expand_rule, is_hidden, enabled)
        VALUES
            (@scope, @pic_section, @pic_sort, @pic_index, N'总生产周期', @pic_mode, NULL, 0, 1);

        UPDATE dbo.model_prod_sales_header_col
        SET col_letter = CASE
                WHEN col_index < 26 THEN CHAR(65 + col_index)
                ELSE CHAR(64 + (col_index / 26)) + CHAR(65 + (col_index % 26))
            END,
            updated_at = SYSDATETIME()
        WHERE scope_key = @scope AND col_index IS NOT NULL;
    END
    FETCH NEXT FROM scope_cursor INTO @scope;
END
CLOSE scope_cursor;
DEALLOCATE scope_cursor;
GO

UPDATE dbo.model_prod_sales_header_step
SET note = N'项目信息上传模板 A–S（含总生产周期、PIC版本）；均为分行（一行一个项目）。',
    updated_at = SYSDATETIME()
WHERE step_key = N'master';

UPDATE dbo.model_prod_sales_header_step
SET note = N'产销表：A–S 项目信息为合并，T 类别及月/Total/备注/周为分行；动态列仅今年+明年。',
    updated_at = SYSDATETIME()
WHERE step_key = N'export';
GO
