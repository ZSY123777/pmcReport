-- Excel 用户端：历史版本二进制（每次覆盖上传前归档上一版）

IF OBJECT_ID(N'dbo.excel_app_document_version', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.excel_app_document_version (
        id              BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        document_id     BIGINT NOT NULL,
        doc_key         NVARCHAR(120) NOT NULL,
        version_no      INT NOT NULL,
        file_name       NVARCHAR(260) NOT NULL,
        content_type    NVARCHAR(120) NULL,
        file_data       VARBINARY(MAX) NOT NULL,
        file_size       BIGINT NOT NULL DEFAULT 0,
        created_at      DATETIME2 NOT NULL DEFAULT GETDATE(),
        CONSTRAINT fk_excel_app_doc_ver_doc FOREIGN KEY (document_id)
            REFERENCES dbo.excel_app_document (id)
    );
    CREATE UNIQUE INDEX uk_excel_app_doc_ver_key_ver
        ON dbo.excel_app_document_version (doc_key, version_no);
    PRINT '表 excel_app_document_version 创建成功';
END
ELSE
    PRINT '表 excel_app_document_version 已存在';
GO
