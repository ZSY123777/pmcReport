/*==============================================================================
  PVA_Pr  <- PR.xls

  Target database: ProjMTR
  Prefix PVA = Project Value Analysis (项目价值分析)

  Extra columns:
    UploadTime   DATETIME   -- upload datetime, default GETDATE()
    VersionNo    CHAR(6)    -- month batch key YYYYMM from upload time, e.g. 202608
                            -- re-upload replaces only this month, previous months stay

  Notes:
  - Source column "版本" (material version like 1A.0) is mapped to MaterialVersion.
    VersionNo at the end is the upload batch (YYYYMM).
  - Source column "供应商" in the sample is a vendor code (e.g. 100187) -> VendorCode.
==============================================================================*/

IF OBJECT_ID(N'dbo.PVA_Pr', N'U') IS NOT NULL
    DROP TABLE dbo.PVA_Pr;
GO

CREATE TABLE dbo.PVA_Pr
(
    PlantArea           NVARCHAR(50)    NULL,   -- 厂区
    OrderTime           DATE            NULL,   -- 下单时间
    TargetTime          DATE            NULL,   -- TargetTime
    OrderType           NVARCHAR(20)    NULL,   -- 下单类型
    MainMtrCode         NVARCHAR(50)    NULL,   -- mainMtrCode
    MaterialNo          NVARCHAR(50)    NULL,   -- 料号
    MaterialVersion     NVARCHAR(20)    NULL,   -- 版本 (material, e.g. 1A.0)
    Description         NVARCHAR(255)   NULL,   -- 描述
    MtrPhase            NVARCHAR(50)    NULL,   -- MtrPhase
    OrderQty            DECIMAL(18, 3)  NULL,   -- 下单数量
    Pries               NVARCHAR(20)    NULL,   -- PRIES
    Purpose             NVARCHAR(500)   NULL,   -- 使用目的
    ProjectName         NVARCHAR(255)   NULL,   -- 项目名称
    ProjectPhase        NVARCHAR(50)    NULL,   -- 项目阶段
    VendorCode          NVARCHAR(50)    NULL,   -- 供应商 (source is vendor code like 100187)
    Requester           NVARCHAR(100)   NULL,   -- 需求人
    Submitter           NVARCHAR(100)   NULL,   -- 提单人
    PrNo                NVARCHAR(20)    NULL,   -- PR号
    FormName            NVARCHAR(50)    NULL,   -- FormName, e.g. MRN2026081710726
    SapPrFormName       NVARCHAR(50)    NULL,   -- SAPPRFormName, e.g. PR202608184775
    UploadTime          DATETIME        NOT NULL CONSTRAINT DF_PVA_Pr_UploadTime DEFAULT (GETDATE()),
    VersionNo           CHAR(6)         NOT NULL    -- YYYYMM, e.g. 202608
);
GO

CREATE NONCLUSTERED INDEX IX_PVA_Pr_VersionNo ON dbo.PVA_Pr(VersionNo);
GO
