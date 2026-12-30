-- =============================================================================
-- ICORD 机种对应落库
-- 主表 icord_proj_sap_model / 扩展表 icord_proj_sap_model_ext
-- 归档表 *_his
-- 业务字段一律 NVARCHAR 原样存放；主键列限长以便建唯一约束
-- 可重复执行
-- =============================================================================

IF OBJECT_ID(N'dbo.icord_proj_sap_model', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.icord_proj_sap_model (
        project_code         NVARCHAR(40)   NOT NULL,  -- 项目代码
        sap_project_name     NVARCHAR(MAX)  NULL,      -- 项目名称-SAP
        icord_project_name   NVARCHAR(MAX)  NULL,      -- 项目名称-Icord
        phase                NVARCHAR(MAX)  NULL,      -- 阶段
        pc                   NVARCHAR(MAX)  NULL,      -- PC
        pm                   NVARCHAR(MAX)  NULL,      -- PM
        remark               NVARCHAR(MAX)  NULL,      -- 说明
        updated_at           DATETIME2(0)   NOT NULL CONSTRAINT DF_icord_proj_sap_model_updated DEFAULT (SYSDATETIME()),
        CONSTRAINT PK_icord_proj_sap_model PRIMARY KEY (project_code)
    );
END
GO

IF OBJECT_ID(N'dbo.icord_proj_sap_model_ext', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.icord_proj_sap_model_ext (
        project_code    NVARCHAR(40)   NOT NULL,
        name            NVARCHAR(100)  NOT NULL,
        value           NVARCHAR(MAX)  NULL,
        CONSTRAINT PK_icord_proj_sap_model_ext PRIMARY KEY (project_code, name)
    );
END
GO

IF OBJECT_ID(N'dbo.icord_proj_sap_model_his', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.icord_proj_sap_model_his (
        batch_id             NVARCHAR(40)   NOT NULL,
        archived_at          DATETIME2(0)   NOT NULL CONSTRAINT DF_icord_proj_sap_model_his_archived DEFAULT (SYSDATETIME()),
        project_code         NVARCHAR(40)   NOT NULL,
        sap_project_name     NVARCHAR(MAX)  NULL,
        icord_project_name   NVARCHAR(MAX)  NULL,
        phase                NVARCHAR(MAX)  NULL,
        pc                   NVARCHAR(MAX)  NULL,
        pm                   NVARCHAR(MAX)  NULL,
        remark               NVARCHAR(MAX)  NULL,
        updated_at           DATETIME2(0)   NULL,
        CONSTRAINT PK_icord_proj_sap_model_his PRIMARY KEY (batch_id, project_code)
    );
END
GO

IF OBJECT_ID(N'dbo.icord_proj_sap_model_ext_his', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.icord_proj_sap_model_ext_his (
        batch_id        NVARCHAR(40)   NOT NULL,
        archived_at     DATETIME2(0)   NOT NULL CONSTRAINT DF_icord_proj_sap_ext_his_archived DEFAULT (SYSDATETIME()),
        project_code    NVARCHAR(40)   NOT NULL,
        name            NVARCHAR(100)  NOT NULL,
        value           NVARCHAR(MAX)  NULL,
        CONSTRAINT PK_icord_proj_sap_model_ext_his PRIMARY KEY (batch_id, project_code, name)
    );
END
GO
