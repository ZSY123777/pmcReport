-- Agent 指令下发与执行反馈（飞书妙搭 → desktop-agent）
-- 开发/测试库：BudgetDB（application-dev.yml）
-- 生产库：ProjMTR（application-prod.yml）
-- 请在目标库执行本脚本一次

IF NOT EXISTS (SELECT 1 FROM sys.tables WHERE name = 'agent_command')
BEGIN
    CREATE TABLE dbo.agent_command (
        id                            BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        command_id                    NVARCHAR(64)   NOT NULL,
        business_type                 NVARCHAR(32)   NOT NULL,
        instruction                   NVARCHAR(MAX)  NOT NULL,
        status                        NVARCHAR(32)   NOT NULL,
        source                        NVARCHAR(64)   NULL,
        external_ref                  NVARCHAR(128)  NULL,
        params_json                   NVARCHAR(MAX)  NULL,
        plan_summary                  NVARCHAR(500)  NULL,
        progress_current              INT            NOT NULL CONSTRAINT DF_agent_command_progress_current DEFAULT 0,
        progress_total                INT            NOT NULL CONSTRAINT DF_agent_command_progress_total DEFAULT 0,
        progress_current_description  NVARCHAR(500)  NULL,
        progress_steps_json           NVARCHAR(MAX)  NULL,
        file_path                     NVARCHAR(1000) NULL,
        staged_path                   NVARCHAR(1000) NULL,
        error                         NVARCHAR(1000) NULL,
        reason                        NVARCHAR(1000) NULL,
        snapshot_json                 NVARCHAR(MAX)  NULL,
        created_at                    DATETIME2      NOT NULL CONSTRAINT DF_agent_command_created_at DEFAULT SYSDATETIME(),
        updated_at                    DATETIME2      NOT NULL CONSTRAINT DF_agent_command_updated_at DEFAULT SYSDATETIME(),
        CONSTRAINT UK_agent_command_command_id UNIQUE (command_id)
    );

    CREATE INDEX IX_agent_command_business_type_created_at
        ON dbo.agent_command(business_type, created_at DESC);

    CREATE INDEX IX_agent_command_status_created_at
        ON dbo.agent_command(status, created_at DESC);

    CREATE INDEX IX_agent_command_external_ref
        ON dbo.agent_command(external_ref)
        WHERE external_ref IS NOT NULL;
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.tables WHERE name = 'agent_command_event')
BEGIN
    CREATE TABLE dbo.agent_command_event (
        id            BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        command_id    NVARCHAR(64)   NOT NULL,
        event_time    DATETIME2      NOT NULL CONSTRAINT DF_agent_command_event_event_time DEFAULT SYSDATETIME(),
        event_type    NVARCHAR(64)   NOT NULL,
        payload_json  NVARCHAR(MAX)  NOT NULL
    );

    CREATE INDEX IX_agent_command_event_command_id
        ON dbo.agent_command_event(command_id, id DESC);
END
GO
