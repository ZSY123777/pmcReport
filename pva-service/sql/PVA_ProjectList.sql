/*==============================================================================
  PVA_ProjectList  <- 项目清单.xlsx

  Target database: ProjMTR
  Prefix PVA = Project Value Analysis (项目价值分析)

  Extra columns (not in Excel 项目清单.xlsx):
    UploadTime        DATETIME      -- 导入时间
    LastUpdateUser    NVARCHAR(80)  -- 维护页最后更新人
    UpdatedFlag       NVARCHAR(2)   -- 维护页已更新标记 Y
  No VersionNo. Re-upload replaces the whole table.

  Notes:
  - First Excel column has no header and is empty; not imported.
  - CreateTime is NVARCHAR because source may contain invalid dates (e.g. 2025-08-34).
==============================================================================*/

IF OBJECT_ID(N'dbo.PVA_ProjectList', N'U') IS NOT NULL
    DROP TABLE dbo.PVA_ProjectList;
GO

CREATE TABLE dbo.PVA_ProjectList
(
    ProjectCode             NVARCHAR(50)    NULL,   -- 代码
    ProjectName             NVARCHAR(255)   NULL,   -- 名称
    Phase                   NVARCHAR(50)    NULL,   -- 阶段
    Remark                  NVARCHAR(500)   NULL,   -- 说明
    Pm                      NVARCHAR(50)    NULL,   -- PM
    Tl                      NVARCHAR(50)    NULL,   -- TL
    Pdm                     NVARCHAR(50)    NULL,   -- PDM
    Plm                     NVARCHAR(50)    NULL,   -- PLM
    Status                  NVARCHAR(50)    NULL,   -- 状态
    ReportDuty              INT             NULL,   -- 述职
    ProjectType             NVARCHAR(50)    NULL,   -- 类型
    ProductGroup            NVARCHAR(100)   NULL,   -- 产品组
    ProductionWoType        NVARCHAR(100)   NULL,   -- 生产工单类型
    ProjectRowMark          NVARCHAR(50)    NULL,   -- 项目行标
    CreateTime              NVARCHAR(20)    NULL,   -- 创建时间
    ProjectShortCode        NVARCHAR(50)    NULL,   -- 项目简码
    Platform                NVARCHAR(50)    NULL,   -- 平台
    ProjectAlias            NVARCHAR(50)    NULL,   -- 项目代号
    MfgProjectName          NVARCHAR(255)   NULL,   -- 制造部项目名称
    ProjectGroupShortName   NVARCHAR(50)    NULL,   -- 项目组简称
    SecurityLevel           NVARCHAR(20)    NULL,   -- 项目保密等级
    ProjectTeam             NVARCHAR(100)   NULL,   -- 项目团队
    Gen                     NVARCHAR(50)    NULL,   -- Gen
    Mc                      NVARCHAR(50)    NULL,   -- MC
    Pc                      NVARCHAR(80)    NULL,   -- PC（Excel 项目清单/库存明细展示）
    Pdm2                    NVARCHAR(50)    NULL,   -- PDM2
    Pm2                     NVARCHAR(50)    NULL,   -- PM2
    TransferStatus          NVARCHAR(50)    NULL,   -- 转产状态
    Status2                 NVARCHAR(50)    NULL,   -- 状态2
    ListInOut               NVARCHAR(20)    NULL,   -- 清单内/外
    ProjectNo               NVARCHAR(50)    NULL,   -- 项目号
    ProductGroup4           NVARCHAR(255)   NULL,   -- 产品组4
    ProjectNameMerged       NVARCHAR(255)   NULL,   -- 项目名称合并
    UploadTime              DATETIME        NOT NULL CONSTRAINT DF_PVA_ProjectList_UploadTime DEFAULT (GETDATE()),
    LastUpdateUser          NVARCHAR(80)    NULL,   -- 维护页：最后更新人（Excel 原表没有）
    UpdatedFlag             NVARCHAR(2)     NULL    -- 维护页：已更新 Y（Excel 原表没有）
);
GO
