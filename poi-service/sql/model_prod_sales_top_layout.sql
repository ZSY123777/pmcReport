-- 上部 Total：集团勾选的类别，以及后面各块的部门名称（可重复执行）
IF OBJECT_ID(N'dbo.model_prod_sales_top_layout', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.model_prod_sales_top_layout (
        id         BIGINT IDENTITY(1,1) NOT NULL,
        kind       NVARCHAR(16)  NOT NULL,
        label      NVARCHAR(64)  NOT NULL,
        sort_no    INT           NOT NULL CONSTRAINT DF_mps_top_layout_sort DEFAULT 0,
        updated_by NVARCHAR(64)  NULL,
        updated_at DATETIME2     NOT NULL CONSTRAINT DF_mps_top_layout_updated DEFAULT SYSDATETIME(),
        CONSTRAINT PK_model_prod_sales_top_layout PRIMARY KEY (id)
    );
    CREATE INDEX IX_mps_top_layout_kind ON dbo.model_prod_sales_top_layout(kind, sort_no, id);
END
GO
