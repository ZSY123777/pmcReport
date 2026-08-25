IF NOT EXISTS (SELECT 1 FROM sys.tables WHERE name = 'work_order_batch_job')
BEGIN
    CREATE TABLE dbo.work_order_batch_job (
        id                BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        job_id             NVARCHAR(64)   NOT NULL,
        page_type          NVARCHAR(32)   NOT NULL,
        status             NVARCHAR(16)   NOT NULL,
        cookies            NVARCHAR(MAX)  NULL,
        order_nos_json     NVARCHAR(MAX)  NOT NULL,
        total_orders       INT            NOT NULL CONSTRAINT DF_wobj_total_orders DEFAULT 0,
        finished_orders    INT            NOT NULL CONSTRAINT DF_wobj_finished_orders DEFAULT 0,
        success_count      INT            NOT NULL CONSTRAINT DF_wobj_success_count DEFAULT 0,
        fail_count         INT            NOT NULL CONSTRAINT DF_wobj_fail_count DEFAULT 0,
        total_batches      INT            NOT NULL CONSTRAINT DF_wobj_total_batches DEFAULT 0,
        finished_batches   INT            NOT NULL CONSTRAINT DF_wobj_finished_batches DEFAULT 0,
        current_batch      INT            NOT NULL CONSTRAINT DF_wobj_current_batch DEFAULT 0,
        current_order_no   NVARCHAR(64)   NULL,
        error_message      NVARCHAR(1000) NULL,
        created_at         DATETIME2      NOT NULL CONSTRAINT DF_wobj_created_at DEFAULT SYSDATETIME(),
        updated_at         DATETIME2      NOT NULL CONSTRAINT DF_wobj_updated_at DEFAULT SYSDATETIME(),
        started_at         DATETIME2      NULL,
        finished_at        DATETIME2      NULL,
        CONSTRAINT UK_work_order_batch_job_job_id UNIQUE (job_id)
    );
    CREATE INDEX IX_work_order_batch_job_page_type_created_at
        ON dbo.work_order_batch_job(page_type, created_at DESC);
    CREATE INDEX IX_work_order_batch_job_status
        ON dbo.work_order_batch_job(status, created_at DESC);
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.tables WHERE name = 'work_order_batch_job_item')
BEGIN
    CREATE TABLE dbo.work_order_batch_job_item (
        id                BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        job_id             NVARCHAR(64)   NOT NULL,
        page_type          NVARCHAR(32)   NOT NULL,
        batch_index        INT            NOT NULL,
        order_no           NVARCHAR(64)   NOT NULL,
        form_id            BIGINT         NULL,
        found              BIT            NOT NULL CONSTRAINT DF_wobji_found DEFAULT 0,
        page_url           NVARCHAR(512)  NULL,
        success            BIT            NOT NULL CONSTRAINT DF_wobji_success DEFAULT 0,
        row_count          INT            NOT NULL CONSTRAINT DF_wobji_row_count DEFAULT 0,
        error_message      NVARCHAR(1000) NULL,
        rows_json          NVARCHAR(MAX)  NULL,
        created_at         DATETIME2      NOT NULL CONSTRAINT DF_wobji_created_at DEFAULT SYSDATETIME(),
        updated_at         DATETIME2      NOT NULL CONSTRAINT DF_wobji_updated_at DEFAULT SYSDATETIME(),
        finished_at        DATETIME2      NULL
    );
    CREATE INDEX IX_work_order_batch_job_item_job_id ON dbo.work_order_batch_job_item(job_id, id);
    CREATE INDEX IX_work_order_batch_job_item_page_type ON dbo.work_order_batch_job_item(page_type, created_at DESC);
END
GO
