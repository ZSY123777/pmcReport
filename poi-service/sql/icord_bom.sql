-- =============================================================================
-- ICORD BOM 清单落库
-- 主表 icord_bom_head / 副表 icord_bom_line
-- 扩展表 *_ext；归档表 *_his
-- 业务字段一律 NVARCHAR 原样存放；主键列限长以便建唯一约束
-- 可重复执行
-- =============================================================================

-- ----- 主表：父阶 -----
IF OBJECT_ID(N'dbo.icord_bom_head', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.icord_bom_head (
        material_no     NVARCHAR(80)   NOT NULL,  -- 物料
        plant           NVARCHAR(20)   NOT NULL,  -- 工厂
        bom_usage       NVARCHAR(20)   NOT NULL,  -- BOM用途
        valid_date      NVARCHAR(40)   NOT NULL,  -- 有效日期 (BTCI)
        base_qty        NVARCHAR(MAX)  NULL,      -- 基准数量(BTCI)
        updated_at      DATETIME2(0)   NOT NULL CONSTRAINT DF_icord_bom_head_updated DEFAULT (SYSDATETIME()),
        CONSTRAINT PK_icord_bom_head PRIMARY KEY (material_no, plant, bom_usage, valid_date)
    );
END
GO

-- ----- 副表：BOM 组件行 -----
IF OBJECT_ID(N'dbo.icord_bom_line', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.icord_bom_line (
        id                  BIGINT IDENTITY(1,1) NOT NULL,
        material_no         NVARCHAR(80)   NOT NULL,  -- 物料
        plant               NVARCHAR(20)   NOT NULL,  -- 工厂
        bom_usage           NVARCHAR(20)   NOT NULL,  -- BOM用途
        valid_date          NVARCHAR(40)   NOT NULL,  -- 有效日期 (BTCI)
        seq_no              NVARCHAR(40)   NOT NULL,  -- 序号
        component_no        NVARCHAR(MAX)  NULL,      -- BOM组件
        component_qty       NVARCHAR(MAX)  NULL,      -- 组件数量 (BTCI)
        item_long_text      NVARCHAR(MAX)  NULL,      -- 行项目长描述
        item_category       NVARCHAR(MAX)  NULL,      -- 行项目类型
        costing_relevant    NVARCHAR(MAX)  NULL,      -- 成本核算标识相关
        prod_storage_loc    NVARCHAR(MAX)  NULL,      -- 生产仓储库存地点
        alt_group           NVARCHAR(MAX)  NULL,      -- 替代项目：组
        alt_strategy        NVARCHAR(MAX)  NULL,      -- 替代项目：策略
        alt_priority        NVARCHAR(MAX)  NULL,      -- 替代项目：优先级
        alt_usage_prob      NVARCHAR(MAX)  NULL,      -- 替代项目：使用可能性
        alt_comp_remark     NVARCHAR(MAX)  NULL,      -- 替代项目：BOM组件备注信息
        mfr_pn_info         NVARCHAR(MAX)  NULL,      -- 制造商PN信息
        price               NVARCHAR(MAX)  NULL,      -- Price
        updated_at          DATETIME2(0)   NOT NULL CONSTRAINT DF_icord_bom_line_updated DEFAULT (SYSDATETIME()),
        CONSTRAINT PK_icord_bom_line PRIMARY KEY (id),
        CONSTRAINT UK_icord_bom_line UNIQUE (material_no, plant, bom_usage, valid_date, seq_no)
    );
END
GO

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'IX_icord_bom_line_head'
      AND object_id = OBJECT_ID(N'dbo.icord_bom_line')
)
BEGIN
    CREATE INDEX IX_icord_bom_line_head
        ON dbo.icord_bom_line (material_no, plant, bom_usage, valid_date);
END
GO

-- ----- 主表扩展 -----
IF OBJECT_ID(N'dbo.icord_bom_head_ext', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.icord_bom_head_ext (
        material_no     NVARCHAR(80)   NOT NULL,
        plant           NVARCHAR(20)   NOT NULL,
        bom_usage       NVARCHAR(20)   NOT NULL,
        valid_date      NVARCHAR(40)   NOT NULL,
        name            NVARCHAR(200)  NOT NULL,
        value           NVARCHAR(MAX)  NULL,
        CONSTRAINT PK_icord_bom_head_ext PRIMARY KEY (material_no, plant, bom_usage, valid_date, name)
    );
END
GO

-- ----- 副表扩展 -----
IF OBJECT_ID(N'dbo.icord_bom_line_ext', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.icord_bom_line_ext (
        material_no     NVARCHAR(80)   NOT NULL,
        plant           NVARCHAR(20)   NOT NULL,
        bom_usage       NVARCHAR(20)   NOT NULL,
        valid_date      NVARCHAR(40)   NOT NULL,
        seq_no          NVARCHAR(40)   NOT NULL,
        name            NVARCHAR(200)  NOT NULL,
        value           NVARCHAR(MAX)  NULL,
        CONSTRAINT PK_icord_bom_line_ext PRIMARY KEY (material_no, plant, bom_usage, valid_date, seq_no, name)
    );
END
GO

-- ----- 主表历史 -----
IF OBJECT_ID(N'dbo.icord_bom_head_his', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.icord_bom_head_his (
        batch_id        NVARCHAR(40)   NOT NULL,
        archived_at     DATETIME2(0)   NOT NULL CONSTRAINT DF_icord_bom_head_his_archived DEFAULT (SYSDATETIME()),
        material_no     NVARCHAR(80)   NOT NULL,
        plant           NVARCHAR(20)   NOT NULL,
        bom_usage       NVARCHAR(20)   NOT NULL,
        valid_date      NVARCHAR(40)   NOT NULL,
        base_qty        NVARCHAR(MAX)  NULL,
        updated_at      DATETIME2(0)   NULL,
        CONSTRAINT PK_icord_bom_head_his PRIMARY KEY (batch_id, material_no, plant, bom_usage, valid_date)
    );
END
GO

-- ----- 副表历史 -----
IF OBJECT_ID(N'dbo.icord_bom_line_his', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.icord_bom_line_his (
        batch_id            NVARCHAR(40)   NOT NULL,
        archived_at         DATETIME2(0)   NOT NULL CONSTRAINT DF_icord_bom_line_his_archived DEFAULT (SYSDATETIME()),
        material_no         NVARCHAR(80)   NOT NULL,
        plant               NVARCHAR(20)   NOT NULL,
        bom_usage           NVARCHAR(20)   NOT NULL,
        valid_date          NVARCHAR(40)   NOT NULL,
        seq_no              NVARCHAR(40)   NOT NULL,
        component_no        NVARCHAR(MAX)  NULL,
        component_qty       NVARCHAR(MAX)  NULL,
        item_long_text      NVARCHAR(MAX)  NULL,
        item_category       NVARCHAR(MAX)  NULL,
        costing_relevant    NVARCHAR(MAX)  NULL,
        prod_storage_loc    NVARCHAR(MAX)  NULL,
        alt_group           NVARCHAR(MAX)  NULL,
        alt_strategy        NVARCHAR(MAX)  NULL,
        alt_priority        NVARCHAR(MAX)  NULL,
        alt_usage_prob      NVARCHAR(MAX)  NULL,
        alt_comp_remark     NVARCHAR(MAX)  NULL,
        mfr_pn_info         NVARCHAR(MAX)  NULL,
        price               NVARCHAR(MAX)  NULL,
        updated_at          DATETIME2(0)   NULL,
        CONSTRAINT PK_icord_bom_line_his PRIMARY KEY (batch_id, material_no, plant, bom_usage, valid_date, seq_no)
    );
END
GO

-- ----- 主表扩展历史 -----
IF OBJECT_ID(N'dbo.icord_bom_head_ext_his', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.icord_bom_head_ext_his (
        batch_id        NVARCHAR(40)   NOT NULL,
        archived_at     DATETIME2(0)   NOT NULL CONSTRAINT DF_icord_bom_head_ext_his_archived DEFAULT (SYSDATETIME()),
        material_no     NVARCHAR(80)   NOT NULL,
        plant           NVARCHAR(20)   NOT NULL,
        bom_usage       NVARCHAR(20)   NOT NULL,
        valid_date      NVARCHAR(40)   NOT NULL,
        name            NVARCHAR(200)  NOT NULL,
        value           NVARCHAR(MAX)  NULL,
        CONSTRAINT PK_icord_bom_head_ext_his PRIMARY KEY (batch_id, material_no, plant, bom_usage, valid_date, name)
    );
END
GO

-- ----- 副表扩展历史 -----
IF OBJECT_ID(N'dbo.icord_bom_line_ext_his', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.icord_bom_line_ext_his (
        batch_id        NVARCHAR(40)   NOT NULL,
        archived_at     DATETIME2(0)   NOT NULL CONSTRAINT DF_icord_bom_line_ext_his_archived DEFAULT (SYSDATETIME()),
        material_no     NVARCHAR(80)   NOT NULL,
        plant           NVARCHAR(20)   NOT NULL,
        bom_usage       NVARCHAR(20)   NOT NULL,
        valid_date      NVARCHAR(40)   NOT NULL,
        seq_no          NVARCHAR(40)   NOT NULL,
        name            NVARCHAR(200)  NOT NULL,
        value           NVARCHAR(MAX)  NULL,
        CONSTRAINT PK_icord_bom_line_ext_his PRIMARY KEY (batch_id, material_no, plant, bom_usage, valid_date, seq_no, name)
    );
END
GO
