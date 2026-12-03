-- =============================================================================
-- 大替代组维护（RD需求汇总 · T/U 两列的输入源）
--   1) dbo.BN_AltGroupLarge          一料号一行：BOM料号 → 大替代组 + 大替代组优先级
--   2) dbo.BN_AltGroupLarge_Log      维护历史（谁改的、改前改后）
-- 库：ProjMTR
--
-- 口径来源：poi-service BomCalcServiceImpl#calculateFinalAltGroup
--   * 输入 = BOM 里 (BOM机种/组) + (料号) + (临时替代组 AltGroup)
--   * 输出 = q1、q2、q3… 全局连续递增的「大替代组」
--   * 同替代组的料号共享同一个 q 值；空替代组按「空组_料号」独立成组
--   * 同一料号跨 BOM 复用首次分配的 q 值（全局字典）
--   * 大替代组优先级 = q 去掉 q 前缀的数字（q1 → 1）
--
-- 设计要点：
--   * 一料号一行（BomMaterialNo 唯一），便于 RD需求汇总按 BOM料号 VLOOKUP；
--   * 大替代组不存 "q1" 而存 "q1" 原文，优先级单独存 INT，导出时两边都能给；
--   * 手工可覆盖：IsManual=1 的行不被自动计算覆盖。
-- =============================================================================

IF OBJECT_ID(N'dbo.BN_AltGroupLarge', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.BN_AltGroupLarge
    (
        Id                  BIGINT          IDENTITY(1,1) NOT NULL,
        BomMaterialNo       NVARCHAR(80)    NOT NULL,   -- BOM料号（对应 RD需求汇总 I 列）
        AltGroup            NVARCHAR(80)    NULL,       -- 替代组 AlternateGroup（BOM 原值，计算入参）
        AltGroupLarge       NVARCHAR(40)    NULL,       -- 大替代组（q1、q2…；RD需求汇总 U 列）
        AltGroupLargePriority INT           NULL,       -- 大替代组优先级（1、2…；RD需求汇总 T 列）
        ModelName           NVARCHAR(300)   NULL,       -- 机种（BOM 侧，同名料号跨机种时便于核对）
        ProjectCode         NVARCHAR(80)    NULL,       -- 项目代码（BOM 侧）
        SourceType          NVARCHAR(20)    NULL,       -- 来源：AUTO=自动计算 / MANUAL=手工维护
        IsManual            TINYINT         NOT NULL CONSTRAINT DF_BN_AltGroupLarge_IsManual DEFAULT (0),
        Remark              NVARCHAR(500)   NULL,       -- 备注
        RowNo               INT             NOT NULL,
        UploadUser          NVARCHAR(80)    NOT NULL,
        UploadTime          DATETIME        NOT NULL CONSTRAINT DF_BN_AltGroupLarge_UploadTime DEFAULT (GETDATE()),
        CONSTRAINT PK_BN_AltGroupLarge PRIMARY KEY CLUSTERED (Id)
    );
    -- 一料号一行：同一料号只允许一条有效记录
    CREATE UNIQUE NONCLUSTERED INDEX UX_BN_AltGroupLarge_Pn
        ON dbo.BN_AltGroupLarge (BomMaterialNo);
    -- 大替代组反查（看一个组里有几个料号）
    CREATE NONCLUSTERED INDEX IX_BN_AltGroupLarge_Group
        ON dbo.BN_AltGroupLarge (AltGroupLarge) INCLUDE (BomMaterialNo, AltGroupLargePriority);
END
GO

-- 维护历史：每次提交前把旧值写一份，便于追溯（谁把 q1 改成了 q3）
IF OBJECT_ID(N'dbo.BN_AltGroupLarge_Log', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.BN_AltGroupLarge_Log
    (
        Id                  BIGINT          IDENTITY(1,1) NOT NULL,
        BomMaterialNo       NVARCHAR(80)    NULL,
        AltGroup            NVARCHAR(80)    NULL,
        AltGroupLarge       NVARCHAR(40)    NULL,
        AltGroupLargePriority INT           NULL,
        ModelName           NVARCHAR(300)   NULL,
        ProjectCode         NVARCHAR(80)    NULL,
        SourceType          NVARCHAR(20)    NULL,
        IsManual            TINYINT         NULL,
        Remark              NVARCHAR(500)   NULL,
        RowNo               INT             NULL,
        ActionType          NVARCHAR(20)    NULL,       -- INSERT / UPDATE / DELETE / AUTO_CALC
        UploadUser          NVARCHAR(80)    NOT NULL,
        UploadTime          DATETIME        NOT NULL CONSTRAINT DF_BN_AltGroupLarge_Log_UploadTime DEFAULT (GETDATE()),
        CONSTRAINT PK_BN_AltGroupLarge_Log PRIMARY KEY CLUSTERED (Id)
    );
    CREATE NONCLUSTERED INDEX IX_BN_AltGroupLarge_Log_Pn
        ON dbo.BN_AltGroupLarge_Log (BomMaterialNo, UploadTime DESC);
    CREATE NONCLUSTERED INDEX IX_BN_AltGroupLarge_Log_User
        ON dbo.BN_AltGroupLarge_Log (UploadUser, UploadTime DESC);
END
GO