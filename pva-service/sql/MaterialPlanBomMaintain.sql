-- =============================================================================
-- 物料计划 · 缺料管理：两个独立在线表格（个人填写，按 UploadUser 隔离）
--   1) BOM维护        dbo.BN_BomMaintain      （版本号 + BOM 固定列）
--   2) 光学投产汇总   dbo.BN_DemandMaintain   （版本号 + 7 固定列 + 动态周区间列）
-- 库：ProjMTR
--
-- 设计要点（与 BN_ProdPlan / BN_DemandSummary 一致）：
--   * 一行 = 一个业务行(RowNo) 的一个期间列(PeriodLabel)，即「列项存储」宽表变竖表；
--   * 期间列元数据不单独建表：从 BN_DemandMaintain 按列号/年份/区间 GROUP BY 还原横向表头；
--   * 固定列在每一行上重复存储，便于单表查询；
--   * 提交人 UploadUser / 提交时间 UploadTime 每次提交写入。
-- =============================================================================

-- ---------------------------------------------------------------------------
-- 表1：BOM 维护
-- ---------------------------------------------------------------------------
IF OBJECT_ID(N'dbo.BN_BomMaintain', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.BN_BomMaintain
    (
        Id              BIGINT          IDENTITY(1,1) NOT NULL,
        VersionNo       NVARCHAR(80)    NULL,   -- 版本号
        ProjectGroup    NVARCHAR(80)    NULL,   -- 项目组
        MaterialType    NVARCHAR(80)    NULL,   -- 物料类型
        ModelName       NVARCHAR(300)   NULL,   -- 机种
        ProjectCode     NVARCHAR(80)    NULL,   -- 项目代码
        ProcessOrPcba   NVARCHAR(120)   NULL,   -- 制程端/PCBA料号
        PcbaEvbVer      NVARCHAR(80)    NULL,   -- PCBA/EVB版本
        TopPn           NVARCHAR(80)    NULL,   -- Top PN
        ParentPn        NVARCHAR(80)    NULL,   -- Parent PN
        BomMaterialNo   NVARCHAR(80)    NULL,   -- BOM料号
        VersionRev      NVARCHAR(40)    NULL,   -- 版本version
        OwnerName       NVARCHAR(80)    NULL,   -- Owner
        PartType        NVARCHAR(120)   NULL,   -- Part Type
        Description     NVARCHAR(500)   NULL,   -- 描述 Description
        QtyBom          NVARCHAR(40)    NULL,   -- Qty-BOM（原样文本入库，同 BN_DemandSummary）
        ScrapRate       NVARCHAR(500)   NULL,   -- 报废率
        Supplier        NVARCHAR(500)   NULL,   -- Suppier
        Remark          NVARCHAR(500)   NULL,   -- Remark
        AltGroup        NVARCHAR(80)    NULL,   -- 替代组 AlternateGroup
        Priority        NVARCHAR(40)    NULL,   -- 优先级 Priority
        MaterialPhase   NVARCHAR(80)    NULL,   -- 材料阶段 Material Phase
        RowNo           INT             NOT NULL,
        UploadUser      NVARCHAR(80)    NOT NULL,
        UploadTime      DATETIME        NOT NULL CONSTRAINT DF_BN_BomMaintain_UploadTime DEFAULT (GETDATE()),
        CONSTRAINT PK_BN_BomMaintain PRIMARY KEY CLUSTERED (Id)
    );
    CREATE NONCLUSTERED INDEX IX_BN_BomMaintain_User
        ON dbo.BN_BomMaintain (UploadUser) INCLUDE (VersionNo, UploadTime);
    CREATE NONCLUSTERED INDEX IX_BN_BomMaintain_User_Pn
        ON dbo.BN_BomMaintain (UploadUser, BomMaterialNo, VersionNo);
END
GO

-- ---------------------------------------------------------------------------
-- 表2：光学投产汇总（固定列 7 个 + 动态周区间列；MC 列 = 归属人）
-- ---------------------------------------------------------------------------
IF OBJECT_ID(N'dbo.BN_DemandMaintain', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.BN_DemandMaintain
    (
        Id              BIGINT          IDENTITY(1,1) NOT NULL,
        VersionNo       NVARCHAR(80)    NULL,   -- 版本号
        ModelName       NVARCHAR(300)   NULL,   -- 机种
        ProjectCode     NVARCHAR(80)    NULL,   -- 项目号
        Pm              NVARCHAR(80)    NULL,   -- PM
        Mc              NVARCHAR(80)    NULL,   -- MC
        Factory         NVARCHAR(80)    NULL,   -- 工厂
        Pic             NVARCHAR(80)    NULL,   -- PIC
        MaterialType    NVARCHAR(80)    NULL,   -- 类型
        PeriodYear      INT             NULL,   -- 期间所在年份（横向第 1 行）
        PeriodLabel     NVARCHAR(80)    NULL,   -- 期间区间，如 11/15`11/21（` 分隔）
        PeriodColNo     INT             NULL,   -- 期间列序号，从 1 开始
        QtyValue        DECIMAL(18, 4)  NULL,   -- 值
        RowNo           INT             NOT NULL,
        UploadUser      NVARCHAR(80)    NOT NULL,
        UploadTime      DATETIME        NOT NULL CONSTRAINT DF_BN_DemandMaintain_UploadTime DEFAULT (GETDATE()),
        CONSTRAINT PK_BN_DemandMaintain PRIMARY KEY CLUSTERED (Id)
    );
    CREATE NONCLUSTERED INDEX IX_BN_DemandMaintain_User
        ON dbo.BN_DemandMaintain (UploadUser) INCLUDE (VersionNo, PeriodColNo, PeriodLabel);
    CREATE NONCLUSTERED INDEX IX_BN_DemandMaintain_User_Row
        ON dbo.BN_DemandMaintain (UploadUser, RowNo, PeriodColNo);
    CREATE NONCLUSTERED INDEX IX_BN_DemandMaintain_User_Model
        ON dbo.BN_DemandMaintain (UploadUser, ModelName, VersionNo);
END
GO