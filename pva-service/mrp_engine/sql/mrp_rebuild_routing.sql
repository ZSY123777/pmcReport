-- =============================================================================
-- 一次性：清空并重建 dbo.mrp_routing（一行 = 项目组 × 制程 × 周次）
-- 会删除该表全部数据；在 ProjMTR 执行后请重新导入制程参数。
-- 幂等：可重复执行（DROP + CREATE）。
-- =============================================================================

IF OBJECT_ID(N'dbo.mrp_routing', N'U') IS NOT NULL
    DROP TABLE dbo.mrp_routing;
;

CREATE TABLE dbo.mrp_routing
(
    id                  UNIQUEIDENTIFIER NOT NULL CONSTRAINT DF_mrp_routing_id DEFAULT (NEWID()),

    -- 固定列（与 Excel 一致，按组重复）
    machine_model       NVARCHAR(200)    NULL,
    project_name        NVARCHAR(300)    NULL,
    project_code        NVARCHAR(50)     NOT NULL,
    pc                  NVARCHAR(80)     NULL,
    prev_process        NVARCHAR(50)     NULL,
    main_process        NVARCHAR(50)     NULL,
    process_end_part    NVARCHAR(200)    NULL,
    process_plant       NVARCHAR(20)     NULL,
    cycle_weeks         DECIMAL(4,1)     NULL,
    row_ord             INT              NULL,   -- 组内行序（0 起），与 Excel 行序一致

    -- 周次列（横向展开）
    time_label          NVARCHAR(80)     NULL,   -- 如 26/12/15
    bucket_start        DATE             NULL,   -- 周起始日
    yield_rate          DECIMAL(9,6)     NULL,   -- 该周良率（0~1，1=100%）

    upload_batch        NVARCHAR(30)     NULL,
    source_file         NVARCHAR(200)    NULL,
    updated_by          NVARCHAR(80)     NULL,
    updated_at          DATETIME         NULL,

    CONSTRAINT PK_mrp_routing PRIMARY KEY CLUSTERED (id)
);
;

CREATE NONCLUSTERED INDEX IX_mrp_routing_project
    ON dbo.mrp_routing (project_code, row_ord, bucket_start)
    INCLUDE (machine_model, project_name, prev_process, main_process, process_end_part, process_plant, cycle_weeks, yield_rate);
;

CREATE NONCLUSTERED INDEX IX_mrp_routing_batch
    ON dbo.mrp_routing (upload_batch, project_code);
;
