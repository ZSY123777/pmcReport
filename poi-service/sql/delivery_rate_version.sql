-- SMT / PCB 交付达成率：每个版本存一份表头 + 行数据（简单表，第一张工作表）

IF OBJECT_ID(N'dbo.delivery_rate_version', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.delivery_rate_version (
        id            BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        kind          NVARCHAR(16) NOT NULL,
        version_no    INT NOT NULL,
        file_name     NVARCHAR(260) NULL,
        headers_json  NVARCHAR(MAX) NOT NULL,
        rows_json     NVARCHAR(MAX) NOT NULL,
        row_count     INT NOT NULL DEFAULT 0,
        remark        NVARCHAR(500) NULL,
        created_by    NVARCHAR(120) NULL,
        created_at    DATETIME2 NOT NULL DEFAULT GETDATE(),
        file_bytes    VARBINARY(MAX) NULL,
        file_size     INT NULL
    );
    CREATE UNIQUE INDEX uk_delivery_rate_kind_ver
        ON dbo.delivery_rate_version (kind, version_no);
    CREATE INDEX idx_delivery_rate_kind_created
        ON dbo.delivery_rate_version (kind, created_at DESC);
    PRINT '表 delivery_rate_version 创建成功';
END
ELSE
    PRINT '表 delivery_rate_version 已存在';
GO
