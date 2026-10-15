-- SAP 物料主数据（export*.XLSX，Sheet1 共 29 列）
-- 版本 VersionNo = YYYYMM，按月整版替换

IF OBJECT_ID(N'dbo.SAP_MAINMATERIAL', N'U') IS NULL
CREATE TABLE dbo.SAP_MAINMATERIAL
(
    CreateDate              DATE            NULL,   -- 创建日期
    MaterialNo              NVARCHAR(50)    NULL,   -- 物料号
    MaterialRevision        NVARCHAR(20)    NULL,   -- 版次
    MaterialDesc            NVARCHAR(500)   NULL,   -- 物料描述（长文本）
    PurchaseGroupDesc       NVARCHAR(100)   NULL,   -- 采购组描述
    MrpControllerName       NVARCHAR(100)   NULL,   -- MRP控制者名称
    Manufacturer            NVARCHAR(200)   NULL,   -- 制造商
    BaseUnit                NVARCHAR(20)    NULL,   -- 基本单位
    ValuationArea           NVARCHAR(20)    NULL,   -- 评估范围
    MinOrderQty             DECIMAL(18, 3)  NULL,   -- 最小起订量
    MinPackQty              DECIMAL(18, 3)  NULL,   -- 最小包装量
    DeliveryLeadTime        INT             NULL,   -- 交货时间
    GrProcessingTime        INT             NULL,   -- 收货处理时间
    CategoryL1              NVARCHAR(50)    NULL,   -- 一级品类
    CategoryL2              NVARCHAR(50)    NULL,   -- 二级品类
    CategoryL3              NVARCHAR(100)   NULL,   -- 三级品类（OPO 物料组描述）
    MaterialAttrDesc        NVARCHAR(100)   NULL,   -- 物料属性描述
    AssemblyScrapRate       DECIMAL(18, 4)  NULL,   -- 装配报废率
    InHouseProd             NVARCHAR(20)    NULL,   -- 厂内自制
    InHouseTime             DECIMAL(18, 4)  NULL,   -- 自制时间
    PriceControl            NVARCHAR(20)    NULL,   -- 价格控制
    MaterialType            NVARCHAR(20)    NULL,   -- 物料类型
    ProcessName             NVARCHAR(50)    NULL,   -- 制程
    PurchaseGroup           NVARCHAR(20)    NULL,   -- 采购组
    PlanningType            NVARCHAR(20)    NULL,   -- 计划类型
    LastChangeTime          DATE            NULL,   -- 最后更改时间
    PlantStatus             NVARCHAR(50)    NULL,   -- 工厂状态
    MaterialGroup1          NVARCHAR(50)    NULL,   -- 物料组1
    ModelName               NVARCHAR(100)   NULL,   -- 机种
    VersionNo               CHAR(6)         NOT NULL,
    UploadTime              DATETIME        NOT NULL
        CONSTRAINT DF_SAP_MAINMATERIAL_UploadTime DEFAULT (GETDATE())
);
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_SAP_MAINMATERIAL_Ver_Mat'
               AND object_id = OBJECT_ID(N'dbo.SAP_MAINMATERIAL'))
    CREATE NONCLUSTERED INDEX IX_SAP_MAINMATERIAL_Ver_Mat
        ON dbo.SAP_MAINMATERIAL (VersionNo, MaterialNo);
GO

-- 仅使用 dbo.SAP_MAINMATERIAL；误表 SAP_MAINNATERIAL 请手工 DROP，数据请重新上传 export*.XLSX。
