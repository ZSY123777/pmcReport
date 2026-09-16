/* ============================================================
-- OutTH 表单按单分享
-- 可单独执行；亦已并入 out_th_prod_release.sql 末尾 PATCH
============================================================ */
IF OBJECT_ID(N'dbo.out_th_form_share', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.out_th_form_share (
        id BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT PK_out_th_form_share PRIMARY KEY,
        form_id BIGINT NOT NULL,
        shared_to NVARCHAR(80) NOT NULL,
        granted_by NVARCHAR(80) NULL,
        created_at DATETIME2 NULL CONSTRAINT DF_out_th_form_share_created_at DEFAULT GETDATE()
    );

    CREATE UNIQUE INDEX UX_out_th_form_share_form_user
        ON dbo.out_th_form_share (form_id, shared_to);

    CREATE INDEX IX_out_th_form_share_shared_to
        ON dbo.out_th_form_share (shared_to);
END
GO
