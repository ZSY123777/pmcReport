-- ============================================================
-- 材料库存导出 (materialStockExport) 建表脚本
-- FLUX 系统「材料库存查询(新-PMC)」导出文件解析落库
-- 按导入日期分区：data_date = 解析开始日（整批固定，防跨午夜拆批），同日重复导入先清空再插入
-- ============================================================
-- USE BudgetDB;   -- 开发/测试
-- USE ProjMTR;    -- 生产（按需取消注释其一）
GO

PRINT '========== 材料库存导出 建表脚本开始 ==========';
GO

-- ============================================================
-- 材料库存明细表 (flux_material_stock)
-- 列顺序与 FLUX 导出文件的 35 列表头一一对应
-- ============================================================
IF NOT EXISTS (SELECT * FROM sys.objects WHERE object_id = OBJECT_ID(N'dbo.flux_material_stock') AND type IN (N'U'))
BEGIN
    CREATE TABLE dbo.flux_material_stock (
        id BIGINT IDENTITY(1,1) PRIMARY KEY,
        -- 导入日期分区（解析开始日，整批同一值）
        data_date DATE NOT NULL,
        -- A 收料厂区
        receiving_plant NVARCHAR(100) NULL,
        -- B 当前厂区
        current_plant NVARCHAR(100) NULL,
        -- C 区域
        area NVARCHAR(200) NULL,
        -- D PO
        po NVARCHAR(100) NULL,
        -- E 料号
        material_no NVARCHAR(200) NULL,
        -- F SN
        sn NVARCHAR(300) NULL,
        -- G 母SN
        parent_sn NVARCHAR(300) NULL,
        -- H 储位
        location NVARCHAR(200) NULL,
        -- I 容器号
        container_no NVARCHAR(200) NULL,
        -- J 供应商
        supplier NVARCHAR(200) NULL,
        -- K 供应商描述
        supplier_desc NVARCHAR(1000) NULL,
        -- L 版本
        version NVARCHAR(100) NULL,
        -- M 品名
        product_name NVARCHAR(500) NULL,
        -- N 规格
        spec NVARCHAR(2000) NULL,
        -- O 品类
        category NVARCHAR(200) NULL,
        -- P LineNum
        line_num NVARCHAR(100) NULL,
        -- Q 原始接收数量
        orig_qty DECIMAL(18,4) NULL,
        -- R 数量
        qty DECIMAL(18,4) NULL,
        -- S 供应商批次
        supplier_batch NVARCHAR(200) NULL,
        -- T 质量状态
        quality_status NVARCHAR(100) NULL,
        -- U DateCode
        date_code NVARCHAR(200) NULL,
        -- V 有效期
        valid_date NVARCHAR(200) NULL,
        -- W 收料时间
        receive_time NVARCHAR(100) NULL,
        -- X 来料日期
        incoming_date NVARCHAR(100) NULL,
        -- Y 收料人
        receiver NVARCHAR(200) NULL,
        -- Z 仓别
        warehouse NVARCHAR(100) NULL,
        -- AA 包装方式
        package_type NVARCHAR(200) NULL,
        -- AB 重检次数
        recheck_count NVARCHAR(100) NULL,
        -- AC 原物料条码
        raw_barcode NVARCHAR(300) NULL,
        -- AD SAP批次
        sap_batch NVARCHAR(200) NULL,
        -- AE 禁用
        disabled NVARCHAR(50) NULL,
        -- AF HOLD原因
        hold_reason NVARCHAR(2000) NULL,
        -- AG HOLD类型
        hold_type NVARCHAR(200) NULL,
        -- AH HOLD人
        hold_person NVARCHAR(200) NULL,
        -- AI HOLD时间
        hold_time NVARCHAR(200) NULL,
        imported_at DATETIME2 NOT NULL DEFAULT GETDATE()
    );

    CREATE INDEX idx_flux_stock_date_id ON dbo.flux_material_stock(data_date, id DESC);
    CREATE INDEX idx_flux_stock_date_material ON dbo.flux_material_stock(data_date, material_no);
    CREATE INDEX idx_flux_stock_date_po ON dbo.flux_material_stock(data_date, po);
    CREATE INDEX idx_flux_stock_date_sn ON dbo.flux_material_stock(data_date, sn);
    CREATE INDEX idx_flux_stock_date_quality ON dbo.flux_material_stock(data_date, quality_status);
    CREATE INDEX idx_flux_stock_supplier ON dbo.flux_material_stock(supplier);
    CREATE INDEX idx_flux_stock_plant ON dbo.flux_material_stock(current_plant, receiving_plant);
    PRINT '表 flux_material_stock 创建成功';
END
ELSE
    PRINT '表 flux_material_stock 已存在';
GO

-- 日汇总（新库一并创建；存量由 flux_material_stock_opt.sql 补齐）
IF OBJECT_ID(N'dbo.flux_material_stock_day', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.flux_material_stock_day (
        data_date     DATE NOT NULL CONSTRAINT PK_flux_material_stock_day PRIMARY KEY,
        row_count     BIGINT NOT NULL CONSTRAINT DF_flux_msd_row_count DEFAULT (0),
        source_file   NVARCHAR(500) NULL,
        file_size     BIGINT NULL,
        imported_at   DATETIME2 NOT NULL CONSTRAINT DF_flux_msd_imported DEFAULT (SYSUTCDATETIME()),
        updated_at    DATETIME2 NOT NULL CONSTRAINT DF_flux_msd_updated DEFAULT (SYSUTCDATETIME())
    );
    PRINT '表 flux_material_stock_day 创建成功';
END
GO

PRINT '========== 材料库存导出 建表脚本结束 ==========';
GO