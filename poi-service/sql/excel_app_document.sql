-- Excel 用户端：整本工作簿二进制存储（公式、样式、合并、边框、宏等均保留）
-- 与 demand_plan_data / excel_files 等业务表隔离

IF OBJECT_ID(N'dbo.excel_app_document', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.excel_app_document (
        id              BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        doc_key         NVARCHAR(120) NOT NULL,
        file_name       NVARCHAR(260) NOT NULL,
        content_type    NVARCHAR(120) NULL,
        file_data       VARBINARY(MAX) NOT NULL,
        file_size       BIGINT NOT NULL DEFAULT 0,
        version_no      INT NOT NULL DEFAULT 1,
        remark          NVARCHAR(500) NULL,
        created_by      NVARCHAR(120) NULL,
        is_deleted      BIT NOT NULL DEFAULT 0,
        created_at      DATETIME2 NOT NULL DEFAULT GETDATE(),
        updated_at      DATETIME2 NOT NULL DEFAULT GETDATE()
    );
    CREATE UNIQUE INDEX uk_excel_app_document_key
        ON dbo.excel_app_document (doc_key) WHERE is_deleted = 0;
    CREATE INDEX idx_excel_app_document_updated ON dbo.excel_app_document (updated_at DESC);
    PRINT '表 excel_app_document 创建成功';
END
ELSE
    PRINT '表 excel_app_document 已存在';
GO

-- 历史版本表见 excel_app_document_version.sql（按说明列 vN 下载需先执行）
