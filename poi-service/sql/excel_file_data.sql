-- excel_files 只做主表（文件名、分类、上传人）。文件字节放到 excel_file_data，按 file_id 点查。
-- 可重复执行。历史字节由启动后的后台任务按主键搬过去，再把主表 file_data 收成 0x。

IF OBJECT_ID(N'dbo.excel_files', N'U') IS NOT NULL
AND OBJECT_ID(N'dbo.excel_file_data', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.excel_file_data (
        file_id INT NOT NULL,
        file_data VARBINARY(MAX) NOT NULL,
        CONSTRAINT PK_excel_file_data PRIMARY KEY (file_id),
        CONSTRAINT FK_excel_file_data_file FOREIGN KEY (file_id)
            REFERENCES dbo.excel_files (id) ON DELETE CASCADE
    );
END
GO

IF OBJECT_ID(N'dbo.excel_files', N'U') IS NOT NULL
AND NOT EXISTS (
    SELECT 1
    FROM sys.default_constraints
    WHERE parent_object_id = OBJECT_ID(N'dbo.excel_files')
      AND name = N'DF_excel_files_file_data'
)
BEGIN
    ALTER TABLE dbo.excel_files
        ADD CONSTRAINT DF_excel_files_file_data DEFAULT (0x) FOR file_data;
END
GO

IF OBJECT_ID(N'dbo.excel_files', N'U') IS NOT NULL
AND NOT EXISTS (
    SELECT 1
    FROM sys.indexes
    WHERE name = N'IX_excel_files_category_upload'
      AND object_id = OBJECT_ID(N'dbo.excel_files')
)
BEGIN
    CREATE NONCLUSTERED INDEX IX_excel_files_category_upload
        ON dbo.excel_files (file_category, upload_time DESC, id DESC)
        INCLUDE (file_name, content_type, elapsed_ms, uploader_username, sheet_name, delete_status);
END
GO
