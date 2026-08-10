PRINT '========== excel_files 结构发布开始 ==========';
GO

-- 基线：用途分类（需求计划导出模板等与其它上传隔离）
IF COL_LENGTH(N'dbo.excel_files', N'file_category') IS NULL
BEGIN
    ALTER TABLE dbo.excel_files ADD file_category NVARCHAR(64) NULL;
    PRINT 'excel_files.file_category 已添加';
END
ELSE
    PRINT 'excel_files.file_category 已存在';
GO

PRINT '========== excel_files 基线完成（以下为增量 PATCH） ==========';
GO

/* ============================================================
-- ===== PATCH 2026-07-20：瓶颈等集成耗时 elapsed_ms =====
   全量：无需单独处理（整文件已含）
   增量：从本 PATCH 起选中执行到文件末尾
============================================================ */
IF OBJECT_ID(N'dbo.excel_files', N'U') IS NOT NULL
    AND COL_LENGTH(N'dbo.excel_files', N'elapsed_ms') IS NULL
BEGIN
    ALTER TABLE dbo.excel_files ADD elapsed_ms INT NULL;
    PRINT 'excel_files.elapsed_ms 已添加';
END
ELSE
    PRINT 'excel_files.elapsed_ms 已存在或表不存在';
GO

/* ============================================================
-- ===== PATCH 2026-07-21：机种产销个人文件上传人归属 =====
   全量：无需单独处理（整文件已含）
   增量：从本 PATCH 起选中执行到文件末尾
============================================================ */
IF OBJECT_ID(N'dbo.excel_files', N'U') IS NOT NULL
    AND COL_LENGTH(N'dbo.excel_files', N'uploader_username') IS NULL
BEGIN
    ALTER TABLE dbo.excel_files ADD uploader_username NVARCHAR(80) NULL;
    PRINT 'excel_files.uploader_username 已添加';
END
ELSE
    PRINT 'excel_files.uploader_username 已存在或表不存在';
GO

/* ============================================================
-- ===== PATCH 2026-07-22：机种产销公共区按 Sheet 覆盖存储 =====
   全量：无需单独处理（整文件已含）
   增量：从本 PATCH 起选中执行到文件末尾
============================================================ */
IF OBJECT_ID(N'dbo.excel_files', N'U') IS NOT NULL
    AND COL_LENGTH(N'dbo.excel_files', N'sheet_name') IS NULL
BEGIN
    ALTER TABLE dbo.excel_files ADD sheet_name NVARCHAR(128) NULL;
    PRINT 'excel_files.sheet_name 已添加';
END
ELSE
    PRINT 'excel_files.sheet_name 已存在或表不存在';
GO

/* ============================================================
-- ===== PATCH 2026-08-07：机种产销「确认表」人+月唯一 =====
   全量：无需单独处理（整文件已含）
   增量：从本 PATCH 起选中执行到文件末尾
   说明：file_category=model_prod_sales_confirmed 时，
         同一 uploader_username + sheet_name(yyyy-MM) 仅允许一条
============================================================ */
IF OBJECT_ID(N'dbo.excel_files', N'U') IS NOT NULL
   AND NOT EXISTS (
        SELECT 1 FROM sys.indexes
        WHERE name = N'UX_mps_confirmed_uploader_period'
          AND object_id = OBJECT_ID(N'dbo.excel_files')
   )
BEGIN
    -- 清理历史重复（保留同人同月最大 id）
    ;WITH d AS (
        SELECT id,
               ROW_NUMBER() OVER (
                   PARTITION BY uploader_username, sheet_name
                   ORDER BY id DESC
               ) AS rn
        FROM dbo.excel_files
        WHERE file_category = N'model_prod_sales_confirmed'
          AND uploader_username IS NOT NULL
          AND sheet_name IS NOT NULL
    )
    DELETE FROM dbo.excel_files
    WHERE id IN (SELECT id FROM d WHERE rn > 1);

    CREATE UNIQUE INDEX UX_mps_confirmed_uploader_period
        ON dbo.excel_files (uploader_username, sheet_name)
        WHERE file_category = N'model_prod_sales_confirmed'
          AND uploader_username IS NOT NULL
          AND sheet_name IS NOT NULL;
    PRINT 'UX_mps_confirmed_uploader_period 已创建';
END
ELSE
    PRINT 'UX_mps_confirmed_uploader_period 已存在或表不存在';
GO

/* ============================================================
-- ===== PATCH 2026-08-10：excel_files 软删标记 delete_status =====
   全量：无需单独处理（整文件已含）
   增量：从本 PATCH 起选中执行到文件末尾
   说明：机种产销等删除时写入 N'被删除'，列表查询排除该值；
         确认表唯一索引同步改为忽略已软删行，避免占坑。
         筛选索引 WHERE 禁止 ISNULL/OR，故用 delete_status IS NULL
         （软删行写 N'被删除'，自然不进索引）。
============================================================ */
IF OBJECT_ID(N'dbo.excel_files', N'U') IS NOT NULL
   AND COL_LENGTH(N'dbo.excel_files', N'delete_status') IS NULL
BEGIN
    ALTER TABLE dbo.excel_files ADD delete_status NVARCHAR(32) NULL;
    PRINT 'excel_files.delete_status 已添加';
END
ELSE
    PRINT 'excel_files.delete_status 已存在或表不存在';
GO

IF OBJECT_ID(N'dbo.excel_files', N'U') IS NOT NULL
   AND EXISTS (
        SELECT 1 FROM sys.indexes
        WHERE name = N'UX_mps_confirmed_uploader_period'
          AND object_id = OBJECT_ID(N'dbo.excel_files')
   )
BEGIN
    DROP INDEX UX_mps_confirmed_uploader_period ON dbo.excel_files;
    PRINT 'UX_mps_confirmed_uploader_period 已删除（待按软删条件重建）';
END
GO

IF OBJECT_ID(N'dbo.excel_files', N'U') IS NOT NULL
   AND COL_LENGTH(N'dbo.excel_files', N'delete_status') IS NOT NULL
   AND NOT EXISTS (
        SELECT 1 FROM sys.indexes
        WHERE name = N'UX_mps_confirmed_uploader_period'
          AND object_id = OBJECT_ID(N'dbo.excel_files')
   )
BEGIN
    CREATE UNIQUE INDEX UX_mps_confirmed_uploader_period
        ON dbo.excel_files (uploader_username, sheet_name)
        WHERE file_category = N'model_prod_sales_confirmed'
          AND uploader_username IS NOT NULL
          AND sheet_name IS NOT NULL
          AND delete_status IS NULL;
    PRINT 'UX_mps_confirmed_uploader_period 已按软删条件重建';
END
ELSE
    PRINT 'UX_mps_confirmed_uploader_period 已存在或前置条件未满足';
GO

/* ============================================================
-- ===== PATCH 2026-08-10-B：修复筛选索引 WHERE（禁止 ISNULL） =====
   全量：无需单独处理（整文件已含）
   增量：若 8-10 主 PATCH 因 10735 失败、索引已删未建，从本段执行到末尾
   说明：SQL Server 筛选索引不能用 ISNULL；改用 delete_status IS NULL
============================================================ */
IF OBJECT_ID(N'dbo.excel_files', N'U') IS NOT NULL
   AND COL_LENGTH(N'dbo.excel_files', N'delete_status') IS NOT NULL
   AND NOT EXISTS (
        SELECT 1 FROM sys.indexes
        WHERE name = N'UX_mps_confirmed_uploader_period'
          AND object_id = OBJECT_ID(N'dbo.excel_files')
   )
BEGIN
    CREATE UNIQUE INDEX UX_mps_confirmed_uploader_period
        ON dbo.excel_files (uploader_username, sheet_name)
        WHERE file_category = N'model_prod_sales_confirmed'
          AND uploader_username IS NOT NULL
          AND sheet_name IS NOT NULL
          AND delete_status IS NULL;
    PRINT 'UX_mps_confirmed_uploader_period 已按 delete_status IS NULL 重建（PATCH B）';
END
ELSE
    PRINT 'UX_mps_confirmed_uploader_period 已存在或前置条件未满足（PATCH B）';
GO

PRINT '========== excel_files 生产发布完成（文件末尾） ==========';
GO
