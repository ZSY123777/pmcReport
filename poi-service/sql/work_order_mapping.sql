IF NOT EXISTS (SELECT 1 FROM sys.tables WHERE name = 'work_order_mapping')
BEGIN
    CREATE TABLE dbo.work_order_mapping (
        id          BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        order_no    NVARCHAR(64)  NOT NULL,
        form_id     BIGINT        NOT NULL,
        created_at  DATETIME2     NOT NULL CONSTRAINT DF_work_order_mapping_created DEFAULT SYSDATETIME(),
        updated_at  DATETIME2     NOT NULL CONSTRAINT DF_work_order_mapping_updated DEFAULT SYSDATETIME(),
        CONSTRAINT UK_work_order_mapping_order_no UNIQUE (order_no)
    );
    CREATE INDEX IX_work_order_mapping_form_id ON dbo.work_order_mapping(form_id);
END
GO
