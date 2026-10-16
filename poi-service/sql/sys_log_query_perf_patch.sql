-- =============================================================================
-- 日志查询性能：覆盖索引（列表不扫大字段、支持 id 倒序分页）
-- 可重复执行；表不存在则跳过；目标列表查询 < 3 秒
-- =============================================================================

IF OBJECT_ID(N'dbo.sys_biz_audit_log', N'U') IS NOT NULL
AND NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'IX_sys_biz_audit_mod_id' AND object_id = OBJECT_ID(N'dbo.sys_biz_audit_log')
)
BEGIN
    CREATE INDEX IX_sys_biz_audit_mod_id
        ON dbo.sys_biz_audit_log (module_key, id DESC)
        INCLUDE (action_key, actor, target_type, target_id, summary, success, error_message, created_at);
END
GO

IF OBJECT_ID(N'dbo.sys_biz_audit_log', N'U') IS NOT NULL
AND NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'IX_sys_biz_audit_id_desc' AND object_id = OBJECT_ID(N'dbo.sys_biz_audit_log')
)
BEGIN
    CREATE INDEX IX_sys_biz_audit_id_desc
        ON dbo.sys_biz_audit_log (id DESC)
        INCLUDE (module_key, action_key, actor, target_type, target_id, summary, success, error_message, created_at);
END
GO

IF OBJECT_ID(N'dbo.sys_biz_audit_log', N'U') IS NOT NULL
AND NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'IX_sys_biz_audit_actor_id' AND object_id = OBJECT_ID(N'dbo.sys_biz_audit_log')
)
BEGIN
    CREATE INDEX IX_sys_biz_audit_actor_id
        ON dbo.sys_biz_audit_log (actor, id DESC)
        INCLUDE (module_key, action_key, summary, success, created_at);
END
GO

IF OBJECT_ID(N'dbo.sys_exception_log', N'U') IS NOT NULL
AND NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'IX_sys_exception_id_desc' AND object_id = OBJECT_ID(N'dbo.sys_exception_log')
)
BEGIN
    CREATE INDEX IX_sys_exception_id_desc
        ON dbo.sys_exception_log (id DESC)
        INCLUDE (source, path, exception_class, message, username, created_at);
END
GO

IF OBJECT_ID(N'dbo.schema_patch_log', N'U') IS NOT NULL
AND NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'IX_schema_patch_id_desc' AND object_id = OBJECT_ID(N'dbo.schema_patch_log')
)
BEGIN
    CREATE INDEX IX_schema_patch_id_desc
        ON dbo.schema_patch_log (id DESC)
        INCLUDE (patch_id, file_name, status, message, applied_at, checksum);
END
GO

IF OBJECT_ID(N'dbo.feishu_push_outbox', N'U') IS NOT NULL
AND NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'IX_feishu_outbox_ch_st_id' AND object_id = OBJECT_ID(N'dbo.feishu_push_outbox')
)
BEGIN
    CREATE INDEX IX_feishu_outbox_ch_st_id
        ON dbo.feishu_push_outbox (channel, status, id DESC)
        INCLUDE (event_key, form_no, recipients, result_detail, last_error, created_at, sent_at, creator_username);
END
GO

IF OBJECT_ID(N'dbo.feishu_push_outbox', N'U') IS NOT NULL
AND NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'IX_feishu_outbox_form_id' AND object_id = OBJECT_ID(N'dbo.feishu_push_outbox')
)
BEGIN
    CREATE INDEX IX_feishu_outbox_form_id
        ON dbo.feishu_push_outbox (form_no, id DESC)
        INCLUDE (channel, status, event_key, created_at);
END
GO
