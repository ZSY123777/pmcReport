-- =============================================================================
-- ICORD 制造商信息落库
-- 主表 icord_pn_manufacturer / 扩展表 icord_pn_manufacturer_ext
-- 归档表 *_his
-- 业务字段一律 NVARCHAR 原样存放；主键列限长以便建唯一约束
-- 可重复执行
-- =============================================================================

IF OBJECT_ID(N'dbo.icord_pn_manufacturer', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.icord_pn_manufacturer (
        plant_no              NVARCHAR(20)   NOT NULL,  -- 工厂编号
        material_no           NVARCHAR(80)   NOT NULL,  -- 物料号
        revision              NVARCHAR(20)   NOT NULL,  -- 版次
        mfr_code              NVARCHAR(40)   NOT NULL,  -- 制造商编码
        supplier_code         NVARCHAR(40)   NOT NULL CONSTRAINT DF_icord_pn_mfr_supplier DEFAULT (N''),  -- 供应商编码
        plant_name            NVARCHAR(MAX)  NULL,      -- 工厂名称
        material_desc         NVARCHAR(MAX)  NULL,      -- 物料描述
        mfr_name              NVARCHAR(MAX)  NULL,      -- 制造商名称
        supplier_name         NVARCHAR(MAX)  NULL,      -- 供应商名称
        apl_status            NVARCHAR(MAX)  NULL,      -- APL状态
        supplier_avl_status   NVARCHAR(MAX)  NULL,      -- 供应商AVL状态
        category3_code        NVARCHAR(MAX)  NULL,      -- 品类三编码
        updated_at            DATETIME2(0)   NOT NULL CONSTRAINT DF_icord_pn_mfr_updated DEFAULT (SYSDATETIME()),
        CONSTRAINT PK_icord_pn_manufacturer PRIMARY KEY (plant_no, material_no, revision, mfr_code, supplier_code)
    );
END
GO

IF OBJECT_ID(N'dbo.icord_pn_manufacturer_ext', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.icord_pn_manufacturer_ext (
        plant_no        NVARCHAR(20)   NOT NULL,
        material_no     NVARCHAR(80)   NOT NULL,
        revision        NVARCHAR(20)   NOT NULL,
        mfr_code        NVARCHAR(40)   NOT NULL,
        supplier_code   NVARCHAR(40)   NOT NULL CONSTRAINT DF_icord_pn_mfr_ext_supplier DEFAULT (N''),
        name            NVARCHAR(100)  NOT NULL,
        value           NVARCHAR(MAX)  NULL,
        CONSTRAINT PK_icord_pn_manufacturer_ext PRIMARY KEY (plant_no, material_no, revision, mfr_code, supplier_code, name)
    );
END
GO

IF OBJECT_ID(N'dbo.icord_pn_manufacturer_his', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.icord_pn_manufacturer_his (
        batch_id              NVARCHAR(40)   NOT NULL,
        archived_at           DATETIME2(0)   NOT NULL CONSTRAINT DF_icord_pn_mfr_his_archived DEFAULT (SYSDATETIME()),
        plant_no              NVARCHAR(20)   NOT NULL,
        material_no           NVARCHAR(80)   NOT NULL,
        revision              NVARCHAR(20)   NOT NULL,
        mfr_code              NVARCHAR(40)   NOT NULL,
        supplier_code         NVARCHAR(40)   NOT NULL,
        plant_name            NVARCHAR(MAX)  NULL,
        material_desc         NVARCHAR(MAX)  NULL,
        mfr_name              NVARCHAR(MAX)  NULL,
        supplier_name         NVARCHAR(MAX)  NULL,
        apl_status            NVARCHAR(MAX)  NULL,
        supplier_avl_status   NVARCHAR(MAX)  NULL,
        category3_code        NVARCHAR(MAX)  NULL,
        updated_at            DATETIME2(0)   NULL,
        CONSTRAINT PK_icord_pn_manufacturer_his PRIMARY KEY (batch_id, plant_no, material_no, revision, mfr_code, supplier_code)
    );
END
GO

IF OBJECT_ID(N'dbo.icord_pn_manufacturer_ext_his', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.icord_pn_manufacturer_ext_his (
        batch_id        NVARCHAR(40)   NOT NULL,
        archived_at     DATETIME2(0)   NOT NULL CONSTRAINT DF_icord_pn_mfr_ext_his_archived DEFAULT (SYSDATETIME()),
        plant_no        NVARCHAR(20)   NOT NULL,
        material_no     NVARCHAR(80)   NOT NULL,
        revision        NVARCHAR(20)   NOT NULL,
        mfr_code        NVARCHAR(40)   NOT NULL,
        supplier_code   NVARCHAR(40)   NOT NULL,
        name            NVARCHAR(100)  NOT NULL,
        value           NVARCHAR(MAX)  NULL,
        CONSTRAINT PK_icord_pn_manufacturer_ext_his PRIMARY KEY (batch_id, plant_no, material_no, revision, mfr_code, supplier_code, name)
    );
END
GO
