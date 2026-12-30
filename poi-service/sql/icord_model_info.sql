-- =============================================================================
-- ICORD 项目信息落库
-- 主表 icord_model_info / 扩展表 icord_model_info_ext
-- 归档表 *_his
-- 业务字段一律 NVARCHAR 原样存放；主键列限长以便建唯一约束
-- 可重复执行
-- =============================================================================

IF OBJECT_ID(N'dbo.icord_model_info', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.icord_model_info (
        project_code              NVARCHAR(40)   NOT NULL,  -- 代码
        project_name              NVARCHAR(MAX)  NULL,      -- 名称
        phase                     NVARCHAR(MAX)  NULL,      -- 阶段
        remark                    NVARCHAR(MAX)  NULL,      -- 说明
        pm                        NVARCHAR(MAX)  NULL,      -- PM
        tl                        NVARCHAR(MAX)  NULL,      -- TL
        pdm                       NVARCHAR(MAX)  NULL,      -- PDM
        plm                       NVARCHAR(MAX)  NULL,      -- PLM
        status                    NVARCHAR(MAX)  NULL,      -- 状态
        report_duty               NVARCHAR(MAX)  NULL,      -- 述职
        project_type              NVARCHAR(MAX)  NULL,      -- 类型
        product_group             NVARCHAR(MAX)  NULL,      -- 产品组
        production_wo_type        NVARCHAR(MAX)  NULL,      -- 生产工单类型
        project_row_mark          NVARCHAR(MAX)  NULL,      -- 项目行标
        create_time               NVARCHAR(MAX)  NULL,      -- 创建时间
        project_short_code        NVARCHAR(MAX)  NULL,      -- 项目简码
        platform                  NVARCHAR(MAX)  NULL,      -- 平台
        project_alias             NVARCHAR(MAX)  NULL,      -- 项目代号
        mfg_project_name          NVARCHAR(MAX)  NULL,      -- 制造部项目名称
        project_group_short_name  NVARCHAR(MAX)  NULL,      -- 项目组简称
        security_level            NVARCHAR(MAX)  NULL,      -- 项目保密等级
        project_team              NVARCHAR(MAX)  NULL,      -- 项目团队
        gen                       NVARCHAR(MAX)  NULL,      -- Gen
        updated_at                DATETIME2(0)   NOT NULL CONSTRAINT DF_icord_model_info_updated DEFAULT (SYSDATETIME()),
        CONSTRAINT PK_icord_model_info PRIMARY KEY (project_code)
    );
END
GO

IF OBJECT_ID(N'dbo.icord_model_info_ext', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.icord_model_info_ext (
        project_code    NVARCHAR(40)   NOT NULL,
        name            NVARCHAR(100)  NOT NULL,
        value           NVARCHAR(MAX)  NULL,
        CONSTRAINT PK_icord_model_info_ext PRIMARY KEY (project_code, name)
    );
END
GO

IF OBJECT_ID(N'dbo.icord_model_info_his', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.icord_model_info_his (
        batch_id                  NVARCHAR(40)   NOT NULL,
        archived_at               DATETIME2(0)   NOT NULL CONSTRAINT DF_icord_model_info_his_archived DEFAULT (SYSDATETIME()),
        project_code              NVARCHAR(40)   NOT NULL,
        project_name              NVARCHAR(MAX)  NULL,
        phase                     NVARCHAR(MAX)  NULL,
        remark                    NVARCHAR(MAX)  NULL,
        pm                        NVARCHAR(MAX)  NULL,
        tl                        NVARCHAR(MAX)  NULL,
        pdm                       NVARCHAR(MAX)  NULL,
        plm                       NVARCHAR(MAX)  NULL,
        status                    NVARCHAR(MAX)  NULL,
        report_duty               NVARCHAR(MAX)  NULL,
        project_type              NVARCHAR(MAX)  NULL,
        product_group             NVARCHAR(MAX)  NULL,
        production_wo_type        NVARCHAR(MAX)  NULL,
        project_row_mark          NVARCHAR(MAX)  NULL,
        create_time               NVARCHAR(MAX)  NULL,
        project_short_code        NVARCHAR(MAX)  NULL,
        platform                  NVARCHAR(MAX)  NULL,
        project_alias             NVARCHAR(MAX)  NULL,
        mfg_project_name          NVARCHAR(MAX)  NULL,
        project_group_short_name  NVARCHAR(MAX)  NULL,
        security_level            NVARCHAR(MAX)  NULL,
        project_team              NVARCHAR(MAX)  NULL,
        gen                       NVARCHAR(MAX)  NULL,
        updated_at                DATETIME2(0)   NULL,
        CONSTRAINT PK_icord_model_info_his PRIMARY KEY (batch_id, project_code)
    );
END
GO

IF OBJECT_ID(N'dbo.icord_model_info_ext_his', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.icord_model_info_ext_his (
        batch_id        NVARCHAR(40)   NOT NULL,
        archived_at     DATETIME2(0)   NOT NULL CONSTRAINT DF_icord_model_info_ext_his_archived DEFAULT (SYSDATETIME()),
        project_code    NVARCHAR(40)   NOT NULL,
        name            NVARCHAR(100)  NOT NULL,
        value           NVARCHAR(MAX)  NULL,
        CONSTRAINT PK_icord_model_info_ext_his PRIMARY KEY (batch_id, project_code, name)
    );
END
GO
