-- =============================================================================
-- ICORD 临时料号库存落库
-- 主表 icord_temp_part_stock / 扩展表 icord_temp_part_stock_ext
-- 业务字段一律 NVARCHAR 原样存放；主键列限长以便建唯一约束
-- 每日快照：snapshot_date 为落库附加水位
-- 可重复执行
-- =============================================================================

IF OBJECT_ID(N'dbo.icord_temp_part_stock', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.icord_temp_part_stock (
        snapshot_date       NVARCHAR(20)   NOT NULL,  -- 快照日期（落库附加）
        lot_no              NVARCHAR(80)   NOT NULL,  -- 物料批号
        warehouse           NVARCHAR(40)   NOT NULL,  -- 仓库
        location            NVARCHAR(40)   NOT NULL CONSTRAINT DF_icord_temp_part_stock_loc DEFAULT (N''),  -- 储位
        material_no         NVARCHAR(MAX)  NULL,      -- 料号
        version             NVARCHAR(MAX)  NULL,      -- 版本
        qty                 NVARCHAR(MAX)  NULL,      -- 数量
        stock_status        NVARCHAR(MAX)  NULL,      -- 库存状态
        area                NVARCHAR(MAX)  NULL,      -- 区域
        parent_lot_no       NVARCHAR(MAX)  NULL,      -- 父批号
        orig_lot_no         NVARCHAR(MAX)  NULL,      -- 原始批号
        created_date        NVARCHAR(MAX)  NULL,      -- 创建日期
        operator_name       NVARCHAR(MAX)  NULL,      -- 操作人员
        work_order          NVARCHAR(MAX)  NULL,      -- 工单
        issue_work_order    NVARCHAR(MAX)  NULL,      -- 发料工单
        inout_doc           NVARCHAR(MAX)  NULL,      -- 出/入库单据
        job_category        NVARCHAR(MAX)  NULL,      -- 作业类别
        wh_doc_date         NVARCHAR(MAX)  NULL,      -- 仓库单据日期
        demand_no           NVARCHAR(MAX)  NULL,      -- 物料需求单
        demand_user         NVARCHAR(MAX)  NULL,      -- 物料需求人
        supplier_code       NVARCHAR(MAX)  NULL,      -- 供应商代码
        supplier_name       NVARCHAR(MAX)  NULL,      -- 供应商名称
        supplier_batch      NVARCHAR(MAX)  NULL,      -- 供应商批次
        date_code           NVARCHAR(MAX)  NULL,      -- DateCode
        sap_batch           NVARCHAR(MAX)  NULL,      -- SAP批次
        purchase_order      NVARCHAR(MAX)  NULL,      -- 采购订单
        oa_form_no          NVARCHAR(MAX)  NULL,      -- OA表单号
        wms_doc             NVARCHAR(MAX)  NULL,      -- WMS单据
        wms_remark          NVARCHAR(MAX)  NULL,      -- WMS备注
        wms_creator         NVARCHAR(MAX)  NULL,      -- WMS制单人
        wms_doc_date        NVARCHAR(MAX)  NULL,      -- WMS单据日期
        manufacturer        NVARCHAR(MAX)  NULL,      -- 制造商
        mfr_pn              NVARCHAR(MAX)  NULL,      -- 制造商PN
        expiry_date         NVARCHAR(MAX)  NULL,      -- 有效期
        receive_date        NVARCHAR(MAX)  NULL,      -- 收料日期
        updated_at          DATETIME2(0)   NOT NULL CONSTRAINT DF_icord_temp_part_stock_updated DEFAULT (SYSDATETIME()),
        CONSTRAINT PK_icord_temp_part_stock PRIMARY KEY (snapshot_date, lot_no, warehouse, location)
    );
END
GO

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'IX_icord_temp_part_stock_material'
      AND object_id = OBJECT_ID(N'dbo.icord_temp_part_stock')
)
BEGIN
    CREATE INDEX IX_icord_temp_part_stock_material
        ON dbo.icord_temp_part_stock (snapshot_date, lot_no);
END
GO

IF OBJECT_ID(N'dbo.icord_temp_part_stock_ext', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.icord_temp_part_stock_ext (
        snapshot_date   NVARCHAR(20)   NOT NULL,
        lot_no          NVARCHAR(80)   NOT NULL,
        warehouse       NVARCHAR(40)   NOT NULL,
        location        NVARCHAR(40)   NOT NULL CONSTRAINT DF_icord_temp_part_stock_ext_loc DEFAULT (N''),
        name            NVARCHAR(100)  NOT NULL,
        value           NVARCHAR(MAX)  NULL,
        CONSTRAINT PK_icord_temp_part_stock_ext PRIMARY KEY (snapshot_date, lot_no, warehouse, location, name)
    );
END
GO
