SET NOCOUNT ON;
PRINT '========== OutTH 生产发布开始 ==========';
GO

/*
  约定（重要）：
  1) 整文件必须可全量执行（新库 / 重复跑：从头到尾一次跑完）
  2) 上半段 = 历史基线；下半段 = 增量 PATCH，只允许追加在最底部
  3) 已上线库若只跑本次变更：从最新「-- ===== PATCH ...」选到文件末尾
*/

/* ===================== 基线：建表（历史） ===================== */

IF OBJECT_ID(N'dbo.out_th_detail', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.out_th_detail (
        id INT IDENTITY(1,1) NOT NULL CONSTRAINT PK_out_th_detail PRIMARY KEY,
        month_key NVARCHAR(7) NOT NULL,
        out_send_time NVARCHAR(20) NULL,
        factory_area NVARCHAR(100) NULL,
        urgency_level NVARCHAR(100) NULL,
        warehouse_type NVARCHAR(100) NULL,
        demand_arrive_time NVARCHAR(20) NULL,
        model NVARCHAR(120) NULL,
        version NVARCHAR(100) NULL,
        description NVARCHAR(500) NULL,
        quantity NVARCHAR(100) NULL,
        requester NVARCHAR(100) NULL,
        project NVARCHAR(200) NULL,
        po_sample NVARCHAR(120) NULL,
        assigned_rack_batch NVARCHAR(200) NULL,
        specified_barcode_batch NVARCHAR(200) NULL,
        remark NVARCHAR(500) NULL,
        customs_info NVARCHAR(200) NULL,
        urgent_flag NVARCHAR(100) NULL,
        quantity_band NVARCHAR(60) NULL,
        status NVARCHAR(30) NULL CONSTRAINT DF_out_th_detail_status DEFAULT N'待处理',
        created_by NVARCHAR(80) NULL,
        updated_by NVARCHAR(80) NULL,
        created_at DATETIME2 NULL CONSTRAINT DF_out_th_detail_created_at DEFAULT GETDATE(),
        updated_at DATETIME2 NULL CONSTRAINT DF_out_th_detail_updated_at DEFAULT GETDATE()
    );
END
GO

IF OBJECT_ID(N'dbo.out_th_detail', N'U') IS NOT NULL
BEGIN
    IF COL_LENGTH('dbo.out_th_detail', 'out_send_time') IS NULL ALTER TABLE dbo.out_th_detail ADD out_send_time NVARCHAR(20) NULL;
    IF COL_LENGTH('dbo.out_th_detail', 'demand_arrive_time') IS NULL ALTER TABLE dbo.out_th_detail ADD demand_arrive_time NVARCHAR(20) NULL;
    IF COL_LENGTH('dbo.out_th_detail', 'po_sample') IS NULL ALTER TABLE dbo.out_th_detail ADD po_sample NVARCHAR(120) NULL;
    IF COL_LENGTH('dbo.out_th_detail', 'specified_barcode_batch') IS NULL ALTER TABLE dbo.out_th_detail ADD specified_barcode_batch NVARCHAR(200) NULL;
    IF COL_LENGTH('dbo.out_th_detail', 'remark') IS NULL ALTER TABLE dbo.out_th_detail ADD remark NVARCHAR(500) NULL;
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_out_th_detail_month' AND object_id = OBJECT_ID(N'dbo.out_th_detail'))
    CREATE INDEX idx_out_th_detail_month ON dbo.out_th_detail (month_key);
GO

IF OBJECT_ID(N'dbo.out_th_todo', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.out_th_todo (
        id INT IDENTITY(1,1) NOT NULL CONSTRAINT PK_out_th_todo PRIMARY KEY,
        month_key NVARCHAR(7) NOT NULL,
        factory_area NVARCHAR(100) NULL,
        warehouse_type NVARCHAR(100) NULL,
        urgent_flag NVARCHAR(100) NULL,
        demand_type NVARCHAR(100) NULL,
        project NVARCHAR(200) NULL,
        po_sample NVARCHAR(120) NULL,
        actual_suzhou_date NVARCHAR(50) NULL,
        arrive_thailand_date NVARCHAR(50) NULL,
        pickup_order NVARCHAR(120) NULL,
        waybill_no NVARCHAR(120) NULL,
        box_count NVARCHAR(50) NULL,
        pieces_per_box NVARCHAR(50) NULL,
        quantity_pc NVARCHAR(50) NULL,
        received_boxes NVARCHAR(50) NULL,
        receiver NVARCHAR(100) NULL,
        outsource_staff NVARCHAR(100) NULL,
        oa_no NVARCHAR(100) NULL,
        close_notice_mc NVARCHAR(200) NULL,
        remark NVARCHAR(500) NULL,
        status NVARCHAR(30) NULL CONSTRAINT DF_out_th_todo_status DEFAULT N'待处理',
        created_by NVARCHAR(80) NULL,
        updated_by NVARCHAR(80) NULL,
        created_at DATETIME2 NULL CONSTRAINT DF_out_th_todo_created_at DEFAULT GETDATE(),
        updated_at DATETIME2 NULL CONSTRAINT DF_out_th_todo_updated_at DEFAULT GETDATE()
    );
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_out_th_todo_month' AND object_id = OBJECT_ID(N'dbo.out_th_todo'))
    CREATE INDEX idx_out_th_todo_month ON dbo.out_th_todo (month_key);
GO

IF OBJECT_ID(N'dbo.out_th_todo', N'U') IS NOT NULL
BEGIN
    IF COL_LENGTH('dbo.out_th_todo', 'status') IS NULL ALTER TABLE dbo.out_th_todo ADD status NVARCHAR(30) NULL CONSTRAINT DF_out_th_todo_status DEFAULT N'待处理';
    IF COL_LENGTH('dbo.out_th_todo', 'created_by') IS NULL ALTER TABLE dbo.out_th_todo ADD created_by NVARCHAR(80) NULL;
    IF COL_LENGTH('dbo.out_th_todo', 'updated_by') IS NULL ALTER TABLE dbo.out_th_todo ADD updated_by NVARCHAR(80) NULL;
END
GO

IF OBJECT_ID(N'dbo.out_th_detail', N'U') IS NOT NULL
BEGIN
    IF COL_LENGTH('dbo.out_th_detail', 'status') IS NULL ALTER TABLE dbo.out_th_detail ADD status NVARCHAR(30) NULL CONSTRAINT DF_out_th_detail_status DEFAULT N'待处理';
    IF COL_LENGTH('dbo.out_th_detail', 'created_by') IS NULL ALTER TABLE dbo.out_th_detail ADD created_by NVARCHAR(80) NULL;
    IF COL_LENGTH('dbo.out_th_detail', 'updated_by') IS NULL ALTER TABLE dbo.out_th_detail ADD updated_by NVARCHAR(80) NULL;
END
GO

IF OBJECT_ID(N'dbo.out_th_remark', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.out_th_remark (
        id INT IDENTITY(1,1) NOT NULL CONSTRAINT PK_out_th_remark PRIMARY KEY,
        tab_name NVARCHAR(40) NOT NULL,
        start_month NVARCHAR(7) NULL,
        end_month NVARCHAR(7) NULL,
        remark NVARCHAR(MAX) NULL,
        created_at DATETIME2 NULL CONSTRAINT DF_out_th_remark_created_at DEFAULT GETDATE(),
        updated_at DATETIME2 NULL CONSTRAINT DF_out_th_remark_updated_at DEFAULT GETDATE()
    );
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_out_th_remark_scope' AND object_id = OBJECT_ID(N'dbo.out_th_remark'))
    CREATE INDEX idx_out_th_remark_scope ON dbo.out_th_remark (tab_name, start_month, end_month, updated_at DESC);
GO

IF OBJECT_ID(N'dbo.out_th_status_change_log', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.out_th_status_change_log (
        id INT IDENTITY(1,1) NOT NULL CONSTRAINT PK_out_th_status_change_log PRIMARY KEY,
        tab_name NVARCHAR(20) NOT NULL,
        record_id INT NOT NULL,
        from_status NVARCHAR(30) NULL,
        to_status NVARCHAR(30) NOT NULL,
        reason NVARCHAR(500) NOT NULL,
        username NVARCHAR(80) NULL,
        created_at DATETIME2 NULL CONSTRAINT DF_out_th_status_change_log_created_at DEFAULT GETDATE()
    );
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_out_th_status_log_record' AND object_id = OBJECT_ID(N'dbo.out_th_status_change_log'))
    CREATE INDEX idx_out_th_status_log_record ON dbo.out_th_status_change_log (tab_name, record_id, id DESC);
GO

IF OBJECT_ID(N'dbo.out_th_page_admin', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.out_th_page_admin (
        id INT IDENTITY(1,1) NOT NULL CONSTRAINT PK_out_th_page_admin PRIMARY KEY,
        username NVARCHAR(80) NOT NULL,
        granted_by NVARCHAR(80) NULL,
        created_at DATETIME2 NULL CONSTRAINT DF_out_th_page_admin_created_at DEFAULT GETDATE(),
        CONSTRAINT UQ_out_th_page_admin_username UNIQUE (username)
    );
END
GO

IF OBJECT_ID(N'dbo.out_th_todo', N'U') IS NOT NULL AND COL_LENGTH('dbo.out_th_todo', 'source_detail_id') IS NULL
    ALTER TABLE dbo.out_th_todo ADD source_detail_id INT NULL;
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_out_th_todo_source_detail' AND object_id = OBJECT_ID(N'dbo.out_th_todo'))
    CREATE UNIQUE INDEX idx_out_th_todo_source_detail ON dbo.out_th_todo (source_detail_id) WHERE source_detail_id IS NOT NULL;
GO

PRINT '========== OutTH 基线完成（以下为增量 PATCH，请从需要的 PATCH 起执行） ==========';
GO

/* ============================================================
-- ===== PATCH 2026-07-14：urgent_flag 扩到 100 =====
   说明：仅当本库尚未执行过此 PATCH 时需要跑
============================================================ */
IF OBJECT_ID(N'dbo.out_th_todo', N'U') IS NOT NULL AND COL_LENGTH('dbo.out_th_todo', 'urgent_flag') IS NOT NULL AND COL_LENGTH('dbo.out_th_todo', 'urgent_flag') < 200
    ALTER TABLE dbo.out_th_todo ALTER COLUMN urgent_flag NVARCHAR(100) NULL;
GO
IF OBJECT_ID(N'dbo.out_th_detail', N'U') IS NOT NULL AND COL_LENGTH('dbo.out_th_detail', 'urgent_flag') IS NOT NULL AND COL_LENGTH('dbo.out_th_detail', 'urgent_flag') < 200
    ALTER TABLE dbo.out_th_detail ALTER COLUMN urgent_flag NVARCHAR(100) NULL;
GO

/* ============================================================
-- ===== PATCH 2026-07-15-A：统一业务列 + 暂时无法出口表 =====
   手动升级已上线库：从本 PATCH 起选中执行到文件末尾
============================================================ */
IF OBJECT_ID(N'dbo.out_th_detail', N'U') IS NOT NULL AND COL_LENGTH('dbo.out_th_detail', 'actual_suzhou_date') IS NULL ALTER TABLE dbo.out_th_detail ADD actual_suzhou_date NVARCHAR(MAX) NULL;
IF OBJECT_ID(N'dbo.out_th_detail', N'U') IS NOT NULL AND COL_LENGTH('dbo.out_th_detail', 'arrive_thailand_date') IS NULL ALTER TABLE dbo.out_th_detail ADD arrive_thailand_date NVARCHAR(MAX) NULL;
IF OBJECT_ID(N'dbo.out_th_detail', N'U') IS NOT NULL AND COL_LENGTH('dbo.out_th_detail', 'project_no') IS NULL ALTER TABLE dbo.out_th_detail ADD project_no NVARCHAR(MAX) NULL;
IF OBJECT_ID(N'dbo.out_th_detail', N'U') IS NOT NULL AND COL_LENGTH('dbo.out_th_detail', 'product_group') IS NULL ALTER TABLE dbo.out_th_detail ADD product_group NVARCHAR(MAX) NULL;
IF OBJECT_ID(N'dbo.out_th_detail', N'U') IS NOT NULL AND COL_LENGTH('dbo.out_th_detail', 'box_count') IS NULL ALTER TABLE dbo.out_th_detail ADD box_count NVARCHAR(MAX) NULL;
IF OBJECT_ID(N'dbo.out_th_detail', N'U') IS NOT NULL AND COL_LENGTH('dbo.out_th_detail', 'pieces_per_box') IS NULL ALTER TABLE dbo.out_th_detail ADD pieces_per_box NVARCHAR(MAX) NULL;
IF OBJECT_ID(N'dbo.out_th_detail', N'U') IS NOT NULL AND COL_LENGTH('dbo.out_th_detail', 'quantity_pc') IS NULL ALTER TABLE dbo.out_th_detail ADD quantity_pc NVARCHAR(MAX) NULL;
IF OBJECT_ID(N'dbo.out_th_detail', N'U') IS NOT NULL AND COL_LENGTH('dbo.out_th_detail', 'received_boxes') IS NULL ALTER TABLE dbo.out_th_detail ADD received_boxes NVARCHAR(MAX) NULL;
IF OBJECT_ID(N'dbo.out_th_detail', N'U') IS NOT NULL AND COL_LENGTH('dbo.out_th_detail', 'receiver') IS NULL ALTER TABLE dbo.out_th_detail ADD receiver NVARCHAR(MAX) NULL;
IF OBJECT_ID(N'dbo.out_th_detail', N'U') IS NOT NULL AND COL_LENGTH('dbo.out_th_detail', 'pmc') IS NULL ALTER TABLE dbo.out_th_detail ADD pmc NVARCHAR(MAX) NULL;
IF OBJECT_ID(N'dbo.out_th_detail', N'U') IS NOT NULL AND COL_LENGTH('dbo.out_th_detail', 'outsource_staff') IS NULL ALTER TABLE dbo.out_th_detail ADD outsource_staff NVARCHAR(MAX) NULL;
IF OBJECT_ID(N'dbo.out_th_detail', N'U') IS NOT NULL AND COL_LENGTH('dbo.out_th_detail', 'handler') IS NULL ALTER TABLE dbo.out_th_detail ADD handler NVARCHAR(MAX) NULL;
IF OBJECT_ID(N'dbo.out_th_detail', N'U') IS NOT NULL AND COL_LENGTH('dbo.out_th_detail', 'type_name') IS NULL ALTER TABLE dbo.out_th_detail ADD type_name NVARCHAR(MAX) NULL;
IF OBJECT_ID(N'dbo.out_th_detail', N'U') IS NOT NULL AND COL_LENGTH('dbo.out_th_detail', 'quarter') IS NULL ALTER TABLE dbo.out_th_detail ADD quarter NVARCHAR(MAX) NULL;
GO

IF OBJECT_ID(N'dbo.out_th_todo', N'U') IS NOT NULL AND COL_LENGTH('dbo.out_th_todo', 'customs_info') IS NULL ALTER TABLE dbo.out_th_todo ADD customs_info NVARCHAR(MAX) NULL;
IF OBJECT_ID(N'dbo.out_th_todo', N'U') IS NOT NULL AND COL_LENGTH('dbo.out_th_todo', 'project_no') IS NULL ALTER TABLE dbo.out_th_todo ADD project_no NVARCHAR(MAX) NULL;
IF OBJECT_ID(N'dbo.out_th_todo', N'U') IS NOT NULL AND COL_LENGTH('dbo.out_th_todo', 'product_group') IS NULL ALTER TABLE dbo.out_th_todo ADD product_group NVARCHAR(MAX) NULL;
IF OBJECT_ID(N'dbo.out_th_todo', N'U') IS NOT NULL AND COL_LENGTH('dbo.out_th_todo', 'model') IS NULL ALTER TABLE dbo.out_th_todo ADD model NVARCHAR(MAX) NULL;
IF OBJECT_ID(N'dbo.out_th_todo', N'U') IS NOT NULL AND COL_LENGTH('dbo.out_th_todo', 'version') IS NULL ALTER TABLE dbo.out_th_todo ADD version NVARCHAR(MAX) NULL;
IF OBJECT_ID(N'dbo.out_th_todo', N'U') IS NOT NULL AND COL_LENGTH('dbo.out_th_todo', 'description') IS NULL ALTER TABLE dbo.out_th_todo ADD description NVARCHAR(MAX) NULL;
IF OBJECT_ID(N'dbo.out_th_todo', N'U') IS NOT NULL AND COL_LENGTH('dbo.out_th_todo', 'pmc') IS NULL ALTER TABLE dbo.out_th_todo ADD pmc NVARCHAR(MAX) NULL;
IF OBJECT_ID(N'dbo.out_th_todo', N'U') IS NOT NULL AND COL_LENGTH('dbo.out_th_todo', 'handler') IS NULL ALTER TABLE dbo.out_th_todo ADD handler NVARCHAR(MAX) NULL;
IF OBJECT_ID(N'dbo.out_th_todo', N'U') IS NOT NULL AND COL_LENGTH('dbo.out_th_todo', 'type_name') IS NULL ALTER TABLE dbo.out_th_todo ADD type_name NVARCHAR(MAX) NULL;
IF OBJECT_ID(N'dbo.out_th_todo', N'U') IS NOT NULL AND COL_LENGTH('dbo.out_th_todo', 'quarter') IS NULL ALTER TABLE dbo.out_th_todo ADD quarter NVARCHAR(MAX) NULL;
IF OBJECT_ID(N'dbo.out_th_todo', N'U') IS NOT NULL AND COL_LENGTH('dbo.out_th_todo', 'urgency_level') IS NULL ALTER TABLE dbo.out_th_todo ADD urgency_level NVARCHAR(MAX) NULL;
GO

IF OBJECT_ID(N'dbo.out_th_blocked_model', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.out_th_blocked_model (
        id INT IDENTITY(1,1) NOT NULL CONSTRAINT PK_out_th_blocked_model PRIMARY KEY,
        model NVARCHAR(MAX) NOT NULL,
        remark NVARCHAR(MAX) NULL,
        created_by NVARCHAR(80) NULL,
        updated_by NVARCHAR(80) NULL,
        created_at DATETIME2 NULL CONSTRAINT DF_out_th_blocked_model_created_at DEFAULT GETDATE(),
        updated_at DATETIME2 NULL CONSTRAINT DF_out_th_blocked_model_updated_at DEFAULT GETDATE()
    );
END
GO

/* ============================================================
-- ===== PATCH 2026-07-15-B：业务字段一律放宽 NVARCHAR(MAX) =====
   手动升级：若已跑过 A，可只从本 PATCH 执行到文件末尾
============================================================ */
IF OBJECT_ID(N'dbo.out_th_detail', N'U') IS NOT NULL
BEGIN
    IF COL_LENGTH('dbo.out_th_detail', 'project') IS NOT NULL ALTER TABLE dbo.out_th_detail ALTER COLUMN project NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_detail', 'description') IS NOT NULL ALTER TABLE dbo.out_th_detail ALTER COLUMN description NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_detail', 'model') IS NOT NULL ALTER TABLE dbo.out_th_detail ALTER COLUMN model NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_detail', 'version') IS NOT NULL ALTER TABLE dbo.out_th_detail ALTER COLUMN version NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_detail', 'product_group') IS NOT NULL ALTER TABLE dbo.out_th_detail ALTER COLUMN product_group NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_detail', 'project_no') IS NOT NULL ALTER TABLE dbo.out_th_detail ALTER COLUMN project_no NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_detail', 'received_boxes') IS NOT NULL ALTER TABLE dbo.out_th_detail ALTER COLUMN received_boxes NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_detail', 'receiver') IS NOT NULL ALTER TABLE dbo.out_th_detail ALTER COLUMN receiver NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_detail', 'po_sample') IS NOT NULL ALTER TABLE dbo.out_th_detail ALTER COLUMN po_sample NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_detail', 'remark') IS NOT NULL ALTER TABLE dbo.out_th_detail ALTER COLUMN remark NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_detail', 'box_count') IS NOT NULL ALTER TABLE dbo.out_th_detail ALTER COLUMN box_count NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_detail', 'pieces_per_box') IS NOT NULL ALTER TABLE dbo.out_th_detail ALTER COLUMN pieces_per_box NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_detail', 'quantity_pc') IS NOT NULL ALTER TABLE dbo.out_th_detail ALTER COLUMN quantity_pc NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_detail', 'pmc') IS NOT NULL ALTER TABLE dbo.out_th_detail ALTER COLUMN pmc NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_detail', 'outsource_staff') IS NOT NULL ALTER TABLE dbo.out_th_detail ALTER COLUMN outsource_staff NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_detail', 'handler') IS NOT NULL ALTER TABLE dbo.out_th_detail ALTER COLUMN handler NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_detail', 'type_name') IS NOT NULL ALTER TABLE dbo.out_th_detail ALTER COLUMN type_name NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_detail', 'quarter') IS NOT NULL ALTER TABLE dbo.out_th_detail ALTER COLUMN quarter NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_detail', 'customs_info') IS NOT NULL ALTER TABLE dbo.out_th_detail ALTER COLUMN customs_info NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_detail', 'urgency_level') IS NOT NULL ALTER TABLE dbo.out_th_detail ALTER COLUMN urgency_level NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_detail', 'urgent_flag') IS NOT NULL ALTER TABLE dbo.out_th_detail ALTER COLUMN urgent_flag NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_detail', 'actual_suzhou_date') IS NOT NULL ALTER TABLE dbo.out_th_detail ALTER COLUMN actual_suzhou_date NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_detail', 'arrive_thailand_date') IS NOT NULL ALTER TABLE dbo.out_th_detail ALTER COLUMN arrive_thailand_date NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_detail', 'out_send_time') IS NOT NULL ALTER TABLE dbo.out_th_detail ALTER COLUMN out_send_time NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_detail', 'demand_arrive_time') IS NOT NULL ALTER TABLE dbo.out_th_detail ALTER COLUMN demand_arrive_time NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_detail', 'quantity') IS NOT NULL ALTER TABLE dbo.out_th_detail ALTER COLUMN quantity NVARCHAR(MAX) NULL;
END
GO

IF OBJECT_ID(N'dbo.out_th_todo', N'U') IS NOT NULL
BEGIN
    IF COL_LENGTH('dbo.out_th_todo', 'project') IS NOT NULL ALTER TABLE dbo.out_th_todo ALTER COLUMN project NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_todo', 'description') IS NOT NULL ALTER TABLE dbo.out_th_todo ALTER COLUMN description NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_todo', 'model') IS NOT NULL ALTER TABLE dbo.out_th_todo ALTER COLUMN model NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_todo', 'version') IS NOT NULL ALTER TABLE dbo.out_th_todo ALTER COLUMN version NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_todo', 'product_group') IS NOT NULL ALTER TABLE dbo.out_th_todo ALTER COLUMN product_group NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_todo', 'project_no') IS NOT NULL ALTER TABLE dbo.out_th_todo ALTER COLUMN project_no NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_todo', 'received_boxes') IS NOT NULL ALTER TABLE dbo.out_th_todo ALTER COLUMN received_boxes NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_todo', 'receiver') IS NOT NULL ALTER TABLE dbo.out_th_todo ALTER COLUMN receiver NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_todo', 'po_sample') IS NOT NULL ALTER TABLE dbo.out_th_todo ALTER COLUMN po_sample NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_todo', 'remark') IS NOT NULL ALTER TABLE dbo.out_th_todo ALTER COLUMN remark NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_todo', 'box_count') IS NOT NULL ALTER TABLE dbo.out_th_todo ALTER COLUMN box_count NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_todo', 'pieces_per_box') IS NOT NULL ALTER TABLE dbo.out_th_todo ALTER COLUMN pieces_per_box NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_todo', 'quantity_pc') IS NOT NULL ALTER TABLE dbo.out_th_todo ALTER COLUMN quantity_pc NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_todo', 'pmc') IS NOT NULL ALTER TABLE dbo.out_th_todo ALTER COLUMN pmc NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_todo', 'outsource_staff') IS NOT NULL ALTER TABLE dbo.out_th_todo ALTER COLUMN outsource_staff NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_todo', 'handler') IS NOT NULL ALTER TABLE dbo.out_th_todo ALTER COLUMN handler NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_todo', 'type_name') IS NOT NULL ALTER TABLE dbo.out_th_todo ALTER COLUMN type_name NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_todo', 'quarter') IS NOT NULL ALTER TABLE dbo.out_th_todo ALTER COLUMN quarter NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_todo', 'customs_info') IS NOT NULL ALTER TABLE dbo.out_th_todo ALTER COLUMN customs_info NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_todo', 'urgency_level') IS NOT NULL ALTER TABLE dbo.out_th_todo ALTER COLUMN urgency_level NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_todo', 'urgent_flag') IS NOT NULL ALTER TABLE dbo.out_th_todo ALTER COLUMN urgent_flag NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_todo', 'demand_type') IS NOT NULL ALTER TABLE dbo.out_th_todo ALTER COLUMN demand_type NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_todo', 'actual_suzhou_date') IS NOT NULL ALTER TABLE dbo.out_th_todo ALTER COLUMN actual_suzhou_date NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_todo', 'arrive_thailand_date') IS NOT NULL ALTER TABLE dbo.out_th_todo ALTER COLUMN arrive_thailand_date NVARCHAR(MAX) NULL;
END
GO

IF EXISTS (SELECT 1 FROM sys.key_constraints WHERE name = N'UQ_out_th_blocked_model' AND parent_object_id = OBJECT_ID(N'dbo.out_th_blocked_model'))
    ALTER TABLE dbo.out_th_blocked_model DROP CONSTRAINT UQ_out_th_blocked_model;
GO
IF OBJECT_ID(N'dbo.out_th_blocked_model', N'U') IS NOT NULL AND COL_LENGTH('dbo.out_th_blocked_model', 'model') IS NOT NULL
    ALTER TABLE dbo.out_th_blocked_model ALTER COLUMN model NVARCHAR(MAX) NOT NULL;
GO

/* ============================================================
-- ===== PATCH 2026-07-15-C：暂时无法出口增加备注 =====
   全量：整文件已含；增量：从此处执行到文件末尾
============================================================ */
IF OBJECT_ID(N'dbo.out_th_blocked_model', N'U') IS NOT NULL
    AND COL_LENGTH('dbo.out_th_blocked_model', 'remark') IS NULL
    ALTER TABLE dbo.out_th_blocked_model ADD remark NVARCHAR(MAX) NULL;
GO

/* ============================================================
-- ===== PATCH 2026-07-15-D：管理员文件记录表（源文件原样存取） =====
   全量：整文件已含；增量：从此处执行到文件末尾
============================================================ */
IF OBJECT_ID(N'dbo.out_th_file_record', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.out_th_file_record (
        id INT IDENTITY(1,1) NOT NULL CONSTRAINT PK_out_th_file_record PRIMARY KEY,
        file_name NVARCHAR(500) NOT NULL,
        content_type NVARCHAR(200) NULL,
        file_size BIGINT NULL,
        file_data VARBINARY(MAX) NOT NULL,
        uploaded_by NVARCHAR(80) NULL,
        uploaded_at DATETIME2 NULL CONSTRAINT DF_out_th_file_record_uploaded_at DEFAULT GETDATE(),
        remark NVARCHAR(MAX) NULL
    );
END
GO

/* ============================================================
-- ===== PATCH 2026-07-20-A：报关资料料号表 + 状态三档迁移 =====
   全量：整文件已含；增量：从此处执行到文件末尾
   说明：状态 待办/已办/结办；报关资料由料号清单自动关联（有/无）
============================================================ */
IF OBJECT_ID(N'dbo.out_th_customs_model', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.out_th_customs_model (
        id INT IDENTITY(1,1) NOT NULL CONSTRAINT PK_out_th_customs_model PRIMARY KEY,
        model NVARCHAR(MAX) NOT NULL,
        created_by NVARCHAR(80) NULL,
        updated_by NVARCHAR(80) NULL,
        created_at DATETIME2 NULL CONSTRAINT DF_out_th_customs_model_created_at DEFAULT GETDATE(),
        updated_at DATETIME2 NULL CONSTRAINT DF_out_th_customs_model_updated_at DEFAULT GETDATE()
    );
END
GO

-- 旧四档 → 新三档（幂等：已是新值则不变）
IF OBJECT_ID(N'dbo.out_th_detail', N'U') IS NOT NULL
BEGIN
    UPDATE dbo.out_th_detail SET status = N'待办'
     WHERE status IS NULL OR LTRIM(RTRIM(status)) = N'' OR status IN (N'待处理');
    UPDATE dbo.out_th_detail SET status = N'已办'
     WHERE status IN (N'处理中', N'报关反馈', N'进行中');
    UPDATE dbo.out_th_detail SET status = N'结办'
     WHERE status IN (N'结案', N'已完成', N'已关闭');
END
GO

IF OBJECT_ID(N'dbo.out_th_todo', N'U') IS NOT NULL
BEGIN
    UPDATE dbo.out_th_todo SET status = N'待办'
     WHERE status IS NULL OR LTRIM(RTRIM(status)) = N'' OR status IN (N'待处理');
    UPDATE dbo.out_th_todo SET status = N'已办'
     WHERE status IN (N'处理中', N'报关反馈', N'进行中');
    UPDATE dbo.out_th_todo SET status = N'结办'
     WHERE status IN (N'结案', N'已完成', N'已关闭');
END
GO

IF OBJECT_ID(N'dbo.out_th_status_change_log', N'U') IS NOT NULL
BEGIN
    UPDATE dbo.out_th_status_change_log SET from_status = N'待办'
     WHERE from_status IN (N'待处理') OR from_status IS NULL OR LTRIM(RTRIM(from_status)) = N'';
    UPDATE dbo.out_th_status_change_log SET from_status = N'已办'
     WHERE from_status IN (N'处理中', N'报关反馈', N'进行中');
    UPDATE dbo.out_th_status_change_log SET from_status = N'结办'
     WHERE from_status IN (N'结案', N'已完成', N'已关闭');
    UPDATE dbo.out_th_status_change_log SET to_status = N'待办'
     WHERE to_status IN (N'待处理');
    UPDATE dbo.out_th_status_change_log SET to_status = N'已办'
     WHERE to_status IN (N'处理中', N'报关反馈', N'进行中');
    UPDATE dbo.out_th_status_change_log SET to_status = N'结办'
     WHERE to_status IN (N'结案', N'已完成', N'已关闭');
END
GO

/* ============================================================
-- ===== PATCH 2026-07-20-B：单据头/明细/状态日志/拆合日志 =====
   全量：整文件已含；增量：从此处执行到文件末尾
   注意：若用 Navicat，请将分隔符设为 GO（不要按分号 ; 拆）
============================================================ */
IF OBJECT_ID(N'dbo.out_th_form', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.out_th_form (
        id INT IDENTITY(1,1) NOT NULL CONSTRAINT PK_out_th_form PRIMARY KEY,
        form_no NVARCHAR(40) NOT NULL,
        status NVARCHAR(30) NULL CONSTRAINT DF_out_th_form_status DEFAULT N'待办',
        month_key NVARCHAR(7) NOT NULL,
        actual_suzhou_date NVARCHAR(MAX) NULL,
        arrive_thailand_date NVARCHAR(MAX) NULL,
        remark NVARCHAR(MAX) NULL,
        created_by NVARCHAR(80) NULL,
        updated_by NVARCHAR(80) NULL,
        created_at DATETIME2 NULL CONSTRAINT DF_out_th_form_created_at DEFAULT GETDATE(),
        updated_at DATETIME2 NULL CONSTRAINT DF_out_th_form_updated_at DEFAULT GETDATE(),
        CONSTRAINT UQ_out_th_form_no UNIQUE (form_no)
    )
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_out_th_form_month' AND object_id = OBJECT_ID(N'dbo.out_th_form'))
BEGIN
    CREATE INDEX idx_out_th_form_month ON dbo.out_th_form (month_key)
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_out_th_form_status' AND object_id = OBJECT_ID(N'dbo.out_th_form'))
BEGIN
    CREATE INDEX idx_out_th_form_status ON dbo.out_th_form (status)
END
GO

IF OBJECT_ID(N'dbo.out_th_form_line', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.out_th_form_line (
        id INT IDENTITY(1,1) NOT NULL CONSTRAINT PK_out_th_form_line PRIMARY KEY,
        form_id INT NOT NULL,
        line_no INT NOT NULL CONSTRAINT DF_out_th_form_line_line_no DEFAULT 1,
        project NVARCHAR(MAX) NULL,
        project_no NVARCHAR(MAX) NULL,
        product_group NVARCHAR(MAX) NULL,
        po_sample NVARCHAR(MAX) NULL,
        model NVARCHAR(MAX) NULL,
        version NVARCHAR(MAX) NULL,
        description NVARCHAR(MAX) NULL,
        box_count NVARCHAR(MAX) NULL,
        quantity_pc NVARCHAR(MAX) NULL,
        receiver NVARCHAR(MAX) NULL,
        pmc NVARCHAR(MAX) NULL,
        outsource_staff NVARCHAR(MAX) NULL,
        customs_info NVARCHAR(MAX) NULL,
        urgency_level NVARCHAR(MAX) NULL,
        type_name NVARCHAR(MAX) NULL,
        quarter NVARCHAR(MAX) NULL,
        legacy_detail_id INT NULL,
        created_at DATETIME2 NULL CONSTRAINT DF_out_th_form_line_created_at DEFAULT GETDATE(),
        updated_at DATETIME2 NULL CONSTRAINT DF_out_th_form_line_updated_at DEFAULT GETDATE()
    )
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_out_th_form_line_form' AND object_id = OBJECT_ID(N'dbo.out_th_form_line'))
BEGIN
    CREATE INDEX idx_out_th_form_line_form ON dbo.out_th_form_line (form_id, line_no)
END
GO

IF OBJECT_ID(N'dbo.out_th_form_status_log', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.out_th_form_status_log (
        id INT IDENTITY(1,1) NOT NULL CONSTRAINT PK_out_th_form_status_log PRIMARY KEY,
        form_id INT NOT NULL,
        from_status NVARCHAR(30) NULL,
        to_status NVARCHAR(30) NOT NULL,
        reason NVARCHAR(500) NOT NULL,
        username NVARCHAR(80) NULL,
        created_at DATETIME2 NULL CONSTRAINT DF_out_th_form_status_log_created_at DEFAULT GETDATE()
    )
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_out_th_form_status_log_form' AND object_id = OBJECT_ID(N'dbo.out_th_form_status_log'))
BEGIN
    CREATE INDEX idx_out_th_form_status_log_form ON dbo.out_th_form_status_log (form_id, id DESC)
END
GO

IF OBJECT_ID(N'dbo.out_th_form_merge_split_log', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.out_th_form_merge_split_log (
        id INT IDENTITY(1,1) NOT NULL CONSTRAINT PK_out_th_form_merge_split_log PRIMARY KEY,
        op_type NVARCHAR(20) NOT NULL,
        source_form_ids NVARCHAR(MAX) NULL,
        target_form_ids NVARCHAR(MAX) NULL,
        reason NVARCHAR(500) NULL,
        username NVARCHAR(80) NULL,
        created_at DATETIME2 NULL CONSTRAINT DF_out_th_form_merge_split_log_created_at DEFAULT GETDATE()
    )
END
GO

IF OBJECT_ID(N'dbo.out_th_form_todo', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.out_th_form_todo (
        id INT IDENTITY(1,1) NOT NULL CONSTRAINT PK_out_th_form_todo PRIMARY KEY,
        form_id INT NOT NULL,
        created_by NVARCHAR(80) NULL,
        created_at DATETIME2 NULL CONSTRAINT DF_out_th_form_todo_created_at DEFAULT GETDATE(),
        CONSTRAINT UQ_out_th_form_todo_form UNIQUE (form_id)
    )
END
GO

/* ============================================================
-- ===== PATCH 2026-07-20-C：旧 detail 迁移为单据（1 行 1 单） =====
   全量：整文件已含；增量：从此处执行到文件末尾
   说明：仅迁移尚未关联 legacy_detail_id 的 detail 行（集合写法，避免游标）
============================================================ */
IF OBJECT_ID(N'dbo.out_th_detail', N'U') IS NOT NULL
   AND OBJECT_ID(N'dbo.out_th_form', N'U') IS NOT NULL
   AND OBJECT_ID(N'dbo.out_th_form_line', N'U') IS NOT NULL
BEGIN
    INSERT INTO dbo.out_th_form (
        form_no, status, month_key, actual_suzhou_date, arrive_thailand_date, remark,
        created_by, updated_by, created_at, updated_at
    )
    SELECT
        N'OTH-MIG-' + RIGHT(N'000000' + CAST(d.id AS NVARCHAR(20)), 6),
        CASE
            WHEN d.status IN (N'待办', N'已办', N'结办') THEN d.status
            WHEN d.status IN (N'待处理') OR d.status IS NULL OR LTRIM(RTRIM(d.status)) = N'' THEN N'待办'
            WHEN d.status IN (N'处理中', N'报关反馈', N'进行中') THEN N'已办'
            ELSE N'结办'
        END,
        d.month_key,
        ISNULL(NULLIF(LTRIM(RTRIM(d.actual_suzhou_date)), N''), d.out_send_time),
        ISNULL(NULLIF(LTRIM(RTRIM(d.arrive_thailand_date)), N''), d.demand_arrive_time),
        d.remark,
        d.created_by, d.updated_by, d.created_at, d.updated_at
    FROM dbo.out_th_detail d
    WHERE NOT EXISTS (
        SELECT 1 FROM dbo.out_th_form_line fl WHERE fl.legacy_detail_id = d.id
    )
      AND NOT EXISTS (
        SELECT 1 FROM dbo.out_th_form f
        WHERE f.form_no = N'OTH-MIG-' + RIGHT(N'000000' + CAST(d.id AS NVARCHAR(20)), 6)
      )

    INSERT INTO dbo.out_th_form_line (
        form_id, line_no, project, project_no, product_group, po_sample, model, version, description,
        box_count, quantity_pc, receiver, pmc, outsource_staff, customs_info, urgency_level, type_name, quarter,
        legacy_detail_id, created_at, updated_at
    )
    SELECT
        f.id, 1,
        d.project, d.project_no, d.product_group, d.po_sample, d.model, d.version, d.description,
        d.box_count, ISNULL(NULLIF(LTRIM(RTRIM(d.quantity_pc)), N''), d.quantity),
        d.receiver, d.pmc, d.outsource_staff, d.customs_info, d.urgency_level, d.type_name, d.quarter,
        d.id, d.created_at, d.updated_at
    FROM dbo.out_th_detail d
    INNER JOIN dbo.out_th_form f
        ON f.form_no = N'OTH-MIG-' + RIGHT(N'000000' + CAST(d.id AS NVARCHAR(20)), 6)
    WHERE NOT EXISTS (
        SELECT 1 FROM dbo.out_th_form_line fl WHERE fl.legacy_detail_id = d.id
    )
END
GO

/* ============================================================
-- ===== PATCH 2026-07-21-D：表单操作日志 + 迁移单号统一为 YYMMDD+三位 =====
   全量：整文件已含；增量：从此处执行到文件末尾
============================================================ */
IF OBJECT_ID(N'dbo.out_th_form_op_log', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.out_th_form_op_log (
        id INT IDENTITY(1,1) NOT NULL CONSTRAINT PK_out_th_form_op_log PRIMARY KEY,
        form_id INT NULL,
        form_no NVARCHAR(40) NULL,
        op_type NVARCHAR(40) NOT NULL,
        detail NVARCHAR(1000) NULL,
        username NVARCHAR(80) NULL,
        created_at DATETIME2 NULL CONSTRAINT DF_out_th_form_op_log_created_at DEFAULT GETDATE()
    )
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_out_th_form_op_log_form' AND object_id = OBJECT_ID(N'dbo.out_th_form_op_log'))
BEGIN
    CREATE INDEX idx_out_th_form_op_log_form ON dbo.out_th_form_op_log (form_id, id DESC)
END
GO

/* 将 OTH-MIG-###### 统一为 YYMMDD+三位（按创建日分组序号，避开已有正式号冲突）
   注意：不用 ;WITH（部分客户端按分号拆批会把 IF BEGIN 拆断，报「BEGIN 附近有语法错误」） */
IF OBJECT_ID(N'dbo.out_th_form', N'U') IS NOT NULL
BEGIN
    UPDATE f
    SET form_no = m.day_key + RIGHT(N'000' + CAST(ISNULL(d.max_seq, 0) + m.rn AS NVARCHAR(10)), 3)
    FROM dbo.out_th_form f
    INNER JOIN (
        SELECT
            x.id,
            CONVERT(char(6), ISNULL(x.created_at, GETDATE()), 12) AS day_key,
            ROW_NUMBER() OVER (
                PARTITION BY CONVERT(date, ISNULL(x.created_at, GETDATE()))
                ORDER BY x.id
            ) AS rn
        FROM dbo.out_th_form x
        WHERE x.form_no LIKE N'OTH-MIG-%'
    ) m ON m.id = f.id
    LEFT JOIN (
        SELECT
            LEFT(form_no, 6) AS day_key,
            MAX(TRY_CAST(RIGHT(form_no, 3) AS INT)) AS max_seq
        FROM dbo.out_th_form
        WHERE LEN(form_no) = 9
          AND form_no NOT LIKE N'%[_]%'
          AND form_no LIKE N'[0-9][0-9][0-9][0-9][0-9][0-9][0-9][0-9][0-9]'
        GROUP BY LEFT(form_no, 6)
    ) d ON d.day_key = m.day_key
    WHERE NOT EXISTS (
        SELECT 1 FROM dbo.out_th_form z
        WHERE z.id <> f.id
          AND z.form_no = m.day_key + RIGHT(N'000' + CAST(ISNULL(d.max_seq, 0) + m.rn AS NVARCHAR(10)), 3)
    )
END
GO

/* ============================================================
-- ===== PATCH 2026-07-21-E：扩展录入窗口补充运单/OA/MC同步字段 =====
   全量：整文件已含；增量：从本 PATCH 起选中执行到文件末尾
============================================================ */
IF OBJECT_ID(N'dbo.out_th_detail', N'U') IS NOT NULL
BEGIN
    IF COL_LENGTH('dbo.out_th_detail', 'waybill_no') IS NULL
        ALTER TABLE dbo.out_th_detail ADD waybill_no NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_detail', 'oa_no') IS NULL
        ALTER TABLE dbo.out_th_detail ADD oa_no NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_detail', 'mc_sync_notice') IS NULL
        ALTER TABLE dbo.out_th_detail ADD mc_sync_notice NVARCHAR(MAX) NULL;
END
GO

IF OBJECT_ID(N'dbo.out_th_form_line', N'U') IS NOT NULL
BEGIN
    IF COL_LENGTH('dbo.out_th_form_line', 'waybill_no') IS NULL
        ALTER TABLE dbo.out_th_form_line ADD waybill_no NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_form_line', 'oa_no') IS NULL
        ALTER TABLE dbo.out_th_form_line ADD oa_no NVARCHAR(MAX) NULL;
    IF COL_LENGTH('dbo.out_th_form_line', 'mc_sync_notice') IS NULL
        ALTER TABLE dbo.out_th_form_line ADD mc_sync_notice NVARCHAR(MAX) NULL;
END
GO

/* ============================================================
-- ===== PATCH 2026-07-22-A：报关资料清单增加品名 =====
   全量：整文件已含；增量：从本 PATCH 起选中执行到文件末尾
============================================================ */
IF OBJECT_ID(N'dbo.out_th_customs_model', N'U') IS NOT NULL
BEGIN
    IF COL_LENGTH('dbo.out_th_customs_model', 'product_name') IS NULL
        ALTER TABLE dbo.out_th_customs_model ADD product_name NVARCHAR(MAX) NULL;
END
GO

/* ============================================================
-- ===== PATCH 2026-08-04-A：OutTH 权限角色增加 PMC / 物料管理员 =====
   全量：整文件已含；增量：从本 PATCH 起选中执行到文件末尾
   说明：ALTER 与 UPDATE 必须分批（GO），否则同批编译会报「列名 role_code 无效」
============================================================ */
IF OBJECT_ID(N'dbo.out_th_page_admin', N'U') IS NOT NULL
   AND COL_LENGTH('dbo.out_th_page_admin', 'role_code') IS NULL
    ALTER TABLE dbo.out_th_page_admin ADD role_code NVARCHAR(50) NULL;
GO

IF OBJECT_ID(N'dbo.out_th_page_admin', N'U') IS NOT NULL
   AND COL_LENGTH('dbo.out_th_page_admin', 'role_code') IS NOT NULL
BEGIN
    UPDATE dbo.out_th_page_admin
       SET role_code = N'material_admin'
     WHERE ISNULL(LTRIM(RTRIM(role_code)), N'') = N'';
END
GO

/* ============================================================
-- ===== PATCH 2026-08-14-A：研发调拨仓仓位清单 =====
   全量：整文件已含；增量：从本 PATCH 起选中执行到文件末尾
============================================================ */
IF OBJECT_ID(N'dbo.out_th_warehouse_location', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.out_th_warehouse_location (
        id INT IDENTITY(1,1) NOT NULL CONSTRAINT PK_out_th_warehouse_location PRIMARY KEY,
        factory_code NVARCHAR(20) NOT NULL,
        warehouse_name NVARCHAR(200) NOT NULL,
        sap_location NVARCHAR(20) NOT NULL,
        warehouse_status NVARCHAR(50) NOT NULL CONSTRAINT DF_out_th_wh_loc_status DEFAULT N'仓库启用',
        created_by NVARCHAR(80) NULL,
        updated_by NVARCHAR(80) NULL,
        created_at DATETIME2 NULL CONSTRAINT DF_out_th_wh_loc_created_at DEFAULT GETDATE(),
        updated_at DATETIME2 NULL CONSTRAINT DF_out_th_wh_loc_updated_at DEFAULT GETDATE()
    );
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'UQ_out_th_wh_loc_factory_sap' AND object_id = OBJECT_ID(N'dbo.out_th_warehouse_location'))
    CREATE UNIQUE INDEX UQ_out_th_wh_loc_factory_sap ON dbo.out_th_warehouse_location (factory_code, sap_location);
GO

IF OBJECT_ID(N'dbo.out_th_warehouse_location', N'U') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM dbo.out_th_warehouse_location)
BEGIN
    INSERT INTO dbo.out_th_warehouse_location (factory_code, warehouse_name, sap_location, warehouse_status, created_by, updated_by)
    VALUES
        (N'1000', N'RD原料仓', N'9030', N'仓库启用', N'system', N'system'),
        (N'1000', N'RD成品仓', N'9031', N'仓库启用', N'system', N'system'),
        (N'1000', N'RD策略仓', N'9039', N'仓库启用', N'system', N'system'),
        (N'1000', N'研发二供仓', N'9034', N'仓库启用', N'system', N'system'),
        (N'1000', N'研发待确认仓', N'9035', N'仓库启用', N'system', N'system'),
        (N'1000', N'RD中转仓', N'9036', N'仓库启用', N'system', N'system'),
        (N'1000', N'RD RMA维修仓', N'9037', N'仓库启用', N'system', N'system'),
        (N'1000', N'研发二供调拨仓', N'903A', N'仓库启用', N'system', N'system'),
        (N'1000', N'研发验证调拨仓', N'903B', N'仓库启用', N'system', N'system'),
        (N'1000', N'研发待确认调拨仓', N'903C', N'仓库启用', N'system', N'system'),
        (N'1000', N'非美产保税RD原材料仓', N'930N', N'仓库启用', N'system', N'system'),
        (N'1000', N'非美产保税RD成品仓', N'931N', N'仓库启用', N'system', N'system'),
        (N'1000', N'美产保税RD成品仓', N'931U', N'仓库启用', N'system', N'system'),
        (N'1000', N'非美产保税RD调拨仓', N'936N', N'仓库启用', N'system', N'system'),
        (N'1000', N'美产保税RD调拨仓', N'936U', N'仓库启用', N'system', N'system'),
        (N'1000', N'非美产保税RD RMA维修仓', N'937N', N'仓库启用', N'system', N'system'),
        (N'1000', N'美产保税RD RMA维修仓', N'937U', N'仓库启用', N'system', N'system'),
        (N'1000', N'非美产保税RD策略仓', N'939N', N'仓库启用', N'system', N'system'),
        (N'1000', N'美产保税RD策略仓', N'939U', N'仓库启用', N'system', N'system');
END
GO

/* ============================================================
-- ===== PATCH 2026-08-21-A：补图示 8 条调拨仓（表已有数据时也可执行）=====
============================================================ */
IF OBJECT_ID(N'dbo.out_th_warehouse_location', N'U') IS NOT NULL
BEGIN
    MERGE dbo.out_th_warehouse_location AS t
    USING (VALUES
        (N'1000', N'RD中转仓', N'9036', N'仓库启用'),
        (N'1000', N'RD RMA维修仓', N'9037', N'仓库启用'),
        (N'1000', N'研发验证调拨仓', N'903B', N'仓库启用'),
        (N'1000', N'研发待确认调拨仓', N'903C', N'仓库启用'),
        (N'1000', N'非美产保税RD调拨仓', N'936N', N'仓库启用'),
        (N'1000', N'美产保税RD调拨仓', N'936U', N'仓库启用'),
        (N'1000', N'非美产保税RD RMA维修仓', N'937N', N'仓库启用'),
        (N'1000', N'美产保税RD RMA维修仓', N'937U', N'仓库启用')
    ) AS s(factory_code, warehouse_name, sap_location, warehouse_status)
        ON t.factory_code = s.factory_code AND t.sap_location = s.sap_location
    WHEN MATCHED THEN
        UPDATE SET
            t.warehouse_name = s.warehouse_name,
            t.warehouse_status = s.warehouse_status,
            t.updated_by = N'system',
            t.updated_at = GETDATE()
    WHEN NOT MATCHED THEN
        INSERT (factory_code, warehouse_name, sap_location, warehouse_status, created_by, updated_by)
        VALUES (s.factory_code, s.warehouse_name, s.sap_location, s.warehouse_status, N'system', N'system');
END
GO

/* ============================================================
-- ===== PATCH 2026-09-11-A：OutTH 角色权限矩阵配置 =====
============================================================ */
IF OBJECT_ID(N'dbo.out_th_role_perm_config', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.out_th_role_perm_config (
        id INT NOT NULL CONSTRAINT PK_out_th_role_perm_config PRIMARY KEY,
        matrix_json NVARCHAR(MAX) NOT NULL,
        updated_by NVARCHAR(80) NULL,
        updated_at DATETIME2 NULL CONSTRAINT DF_out_th_role_perm_config_updated_at DEFAULT GETDATE()
    );
END
GO

IF OBJECT_ID(N'dbo.out_th_role_perm_config', N'U') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM dbo.out_th_role_perm_config WHERE id = 1)
BEGIN
    INSERT INTO dbo.out_th_role_perm_config (id, matrix_json, updated_by, updated_at)
    VALUES (
        1,
        N'{
  "pmc": {
    "createMaterial": true,
    "createFormFromMaterials": true,
    "formEdit": true,
    "editUrgency": true,
    "delete": true,
    "changeStatus": false,
    "splitMerge": false,
    "extendedEntry": false,
    "accessTodo": false,
    "viewBlocked": true,
    "editBlocked": true,
    "viewCustoms": true,
    "editCustoms": false,
    "viewWarehouse": true,
    "editWarehouse": true,
    "accessFiles": false,
    "export": true
  },
  "material_admin": {
    "createMaterial": false,
    "createFormFromMaterials": true,
    "formEdit": true,
    "editUrgency": false,
    "delete": false,
    "changeStatus": true,
    "splitMerge": true,
    "extendedEntry": true,
    "accessTodo": true,
    "viewBlocked": true,
    "editBlocked": true,
    "viewCustoms": true,
    "editCustoms": true,
    "viewWarehouse": true,
    "editWarehouse": true,
    "accessFiles": true,
    "export": true
  },
  "viewer": {
    "createMaterial": false,
    "createFormFromMaterials": false,
    "formEdit": false,
    "editUrgency": false,
    "delete": false,
    "changeStatus": false,
    "splitMerge": false,
    "extendedEntry": false,
    "accessTodo": false,
    "viewBlocked": false,
    "editBlocked": false,
    "viewCustoms": false,
    "editCustoms": false,
    "viewWarehouse": false,
    "editWarehouse": false,
    "accessFiles": false,
    "export": false
  }
}',
        N'system',
        GETDATE()
    );
END
GO

/* ============================================================
-- ===== PATCH 2026-09-11-B：OutTH 表单按单分享 =====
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

/* ============================================================
-- ===== PATCH 2026-09-11-C：报关资料确认状态 =====
============================================================ */
IF OBJECT_ID(N'dbo.out_th_customs_model', N'U') IS NOT NULL
BEGIN
    IF COL_LENGTH('dbo.out_th_customs_model', 'confirm_status') IS NULL
    BEGIN
        ALTER TABLE dbo.out_th_customs_model
            ADD confirm_status NVARCHAR(20) NOT NULL
                CONSTRAINT DF_out_th_customs_model_confirm_status DEFAULT N'已确认';
    END
END
GO

IF OBJECT_ID(N'dbo.out_th_customs_model', N'U') IS NOT NULL
   AND COL_LENGTH('dbo.out_th_customs_model', 'confirm_status') IS NOT NULL
BEGIN
    UPDATE dbo.out_th_customs_model
    SET confirm_status = N'已确认'
    WHERE confirm_status IS NULL
       OR LTRIM(RTRIM(confirm_status)) = N'';
END
GO

PRINT '========== OutTH 生产发布完成（文件末尾） ==========';
GO
