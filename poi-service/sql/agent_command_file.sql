-- Agent 导出文件入库（执行记录 → 可下载）
-- 诉求：文件落 staging 后解压（zip 取内部 xlsx）再入库存 byte[]，执行记录里可下载。
-- 开发/测试库：BudgetDB；生产库：ProjMTR。请在目标库执行本脚本一次（幂等）。

IF NOT EXISTS (SELECT 1 FROM sys.tables WHERE name = 'agent_command_file')
BEGIN
    CREATE TABLE dbo.agent_command_file (
        id            BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        command_id    NVARCHAR(64)   NOT NULL,
        file_name     NVARCHAR(500)  NOT NULL,
        file_ext      NVARCHAR(16)   NULL,
        content_type  NVARCHAR(128)  NULL,
        file_size     BIGINT         NOT NULL CONSTRAINT DF_agent_command_file_size DEFAULT 0,
        file_data     VARBINARY(MAX) NOT NULL,
        created_at    DATETIME2      NOT NULL CONSTRAINT DF_agent_command_file_created_at DEFAULT SYSDATETIME(),
        CONSTRAINT FK_agent_command_file_command
            FOREIGN KEY (command_id) REFERENCES dbo.agent_command(command_id) ON DELETE CASCADE
    );

    CREATE INDEX IX_agent_command_file_command_id
        ON dbo.agent_command_file(command_id, id DESC);
END
GO