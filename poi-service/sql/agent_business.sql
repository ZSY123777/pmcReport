-- Agent 业务目录（测试 Agent 页面展示 + 下发的业务清单，落库可维护）
-- 用途：把「测试页面菜单 → 测试 Agent」页里的业务清单从前端硬编码迁到数据库，
--       页面按库内清单展示与下发；desktop-agent 仍按 business_type 路由执行。
-- 开发/测试库：BudgetDB（application-dev.yml）
-- 生产库：ProjMTR（application-prod.yml）
-- 请在目标库执行本脚本一次（幂等）。空表首次启动后端时由 AgentBusinessService 自动灌入初始业务。

IF NOT EXISTS (SELECT 1 FROM sys.tables WHERE name = 'agent_business')
BEGIN
    CREATE TABLE dbo.agent_business (
        id                BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        business_type     NVARCHAR(64)  NOT NULL,
        command_code      NVARCHAR(64)  NOT NULL,
        name              NVARCHAR(128) NOT NULL,
        type              NVARCHAR(32)  NOT NULL,          -- scheduled / manual
        runtime           NVARCHAR(32)  NOT NULL,          -- web / desktop
        icon              NVARCHAR(16)  NULL,
        needs_params      BIT           NOT NULL CONSTRAINT DF_agent_business_needs_params DEFAULT 0,
        param_label       NVARCHAR(64)  NULL,
        default_param     NVARCHAR(128) NULL,
        command_id        NVARCHAR(64)  NULL,
        ready             BIT           NOT NULL CONSTRAINT DF_agent_business_ready DEFAULT 0,
        cycle             NVARCHAR(128) NULL,
        next_run          NVARCHAR(128) NULL,
        flow_chain_json   NVARCHAR(MAX) NULL,
        detail_steps_json NVARCHAR(MAX) NULL,
        runtime_note      NVARCHAR(1000) NULL,
        short_desc        NVARCHAR(500) NULL,
        description       NVARCHAR(MAX) NULL,
        sort_order        INT           NOT NULL CONSTRAINT DF_agent_business_sort DEFAULT 0,
        enabled           BIT           NOT NULL CONSTRAINT DF_agent_business_enabled DEFAULT 1,
        created_at        DATETIME2     NOT NULL CONSTRAINT DF_agent_business_created DEFAULT SYSDATETIME(),
        updated_at        DATETIME2     NOT NULL CONSTRAINT DF_agent_business_updated DEFAULT SYSDATETIME(),
        CONSTRAINT UK_agent_business_business_type UNIQUE (business_type)
    );

    CREATE INDEX IX_agent_business_enabled_sort
        ON dbo.agent_business(enabled, sort_order);
END
GO