package com.poi.schema;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.stereotype.Service;
import org.springframework.util.StreamUtils;
import org.springframework.util.StringUtils;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 将 {@code poi-service/sql/*.sql}（打包进 jar 的 {@code db/patches/}）按清单自动执行。
 * <ul>
 *   <li>仅登记「可重复执行」的 DDL/补丁；数据修复类脚本不要加入清单</li>
 *   <li>执行记录写入 {@code schema_patch_log}（成功/失败都记）</li>
 *   <li>启动执行 + 缺表/缺列报错时可再触发（带冷却）</li>
 * </ul>
 */
@Slf4j
@Service
public class SchemaPatchService {

    private static final String[] META_BOOTSTRAP_SQL = {
            "IF OBJECT_ID(N'dbo.schema_patch_log', N'U') IS NULL "
                    + "CREATE TABLE dbo.schema_patch_log ("
                    + "  id BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,"
                    + "  patch_id NVARCHAR(128) NOT NULL,"
                    + "  file_name NVARCHAR(256) NOT NULL,"
                    + "  checksum NVARCHAR(64) NULL,"
                    + "  status NVARCHAR(32) NOT NULL,"
                    + "  message NVARCHAR(2000) NULL,"
                    + "  applied_at DATETIME2(0) NOT NULL CONSTRAINT DF_schema_patch_applied DEFAULT (SYSUTCDATETIME())"
                    + ")",
            "IF OBJECT_ID(N'dbo.sys_exception_log', N'U') IS NULL "
                    + "CREATE TABLE dbo.sys_exception_log ("
                    + "  id BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,"
                    + "  source NVARCHAR(64) NULL,"
                    + "  path NVARCHAR(512) NULL,"
                    + "  exception_class NVARCHAR(256) NULL,"
                    + "  message NVARCHAR(2000) NULL,"
                    + "  stack_trace NVARCHAR(MAX) NULL,"
                    + "  username NVARCHAR(128) NULL,"
                    + "  created_at DATETIME2(0) NOT NULL CONSTRAINT DF_sys_ex_created DEFAULT (SYSUTCDATETIME())"
                    + ")",
            "IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_sys_exception_log_created' "
                    + "  AND object_id = OBJECT_ID(N'dbo.sys_exception_log')) "
                    + "CREATE INDEX IX_sys_exception_log_created ON dbo.sys_exception_log (created_at DESC)"
    };

    /**
     * 安全可自动执行的补丁清单（顺序有依赖时靠排列保证）。
     * 勿加入一次性数据修复脚本。
     */
    private static final List<PatchDef> SAFE_PATCHES = Collections.unmodifiableList(Arrays.asList(
            new PatchDef("feishu_bot_config", "feishu_bot_config.sql"),
            new PatchDef("feishu_notify_patch", "feishu_notify_patch.sql"),
            new PatchDef("feishu_oauth_user", "feishu_oauth_user.sql"),
            new PatchDef("feishu_push_outbox", "feishu_push_outbox.sql"),
            new PatchDef("feishu_push_outbox_result", "feishu_push_outbox_result_patch.sql"),
            new PatchDef("feishu_push_fail_retry", "feishu_push_fail_retry_patch.sql"),
            new PatchDef("portal_page_rbac", "portal_page_rbac.sql"),
            new PatchDef("portal_role_group", "portal_role_group.sql"),
            new PatchDef("file_vault_prod_release", "file_vault_prod_release.sql"),
            new PatchDef("file_vault_token_align", "file_vault_token_align.sql"),
            new PatchDef("file_vault_must_change_password", "file_vault_migration_007_must_change_password.sql"),
            new PatchDef("out_th_prod_release", "out_th_prod_release.sql"),
            new PatchDef("out_th_form_share", "out_th_form_share.sql"),
            new PatchDef("out_th_role_perm_config", "out_th_role_perm_config.sql"),
            new PatchDef("out_th_customs_confirm_status", "out_th_customs_confirm_status.sql"),
            new PatchDef("out_th_form_op_log_detail_max", "out_th_form_op_log_detail_max_patch.sql"),
            new PatchDef("agent_command", "agent_command.sql"),
            new PatchDef("icord_cookie", "icord_cookie.sql"),
            new PatchDef("excel_app_document", "excel_app_document.sql"),
            new PatchDef("excel_app_document_version", "excel_app_document_version.sql"),
            new PatchDef("work_order_batch_job", "work_order_batch_job.sql"),
            new PatchDef("demand_plan_prod_release", "demand_plan_prod_release.sql"),
            new PatchDef("demand_plan_change_data_log", "demand_plan_change_data_log_prod_release.sql"),
            new PatchDef("model_prod_sales_header", "model_prod_sales_header.sql"),
            new PatchDef("model_prod_sales_header_multiplier", "model_prod_sales_header_patch_multiplier.sql"),
            new PatchDef("model_prod_sales_header_fill_biz", "model_prod_sales_header_patch_fill_biz.sql"),
            new PatchDef("model_prod_sales_user_suite", "model_prod_sales_user_suite.sql"),
            new PatchDef("model_prod_sales_user_suite_version", "model_prod_sales_user_suite_version.sql"),
            new PatchDef("model_prod_sales_capacity", "model_prod_sales_capacity.sql"),
            new PatchDef("model_prod_sales_plant_former", "model_prod_sales_plant_former.sql"),
            new PatchDef("model_prod_sales_top_layout", "model_prod_sales_top_layout.sql"),
            new PatchDef("model_prod_sales_year_window", "model_prod_sales_year_window.sql"),
            new PatchDef("model_prod_sales_page_manager", "model_prod_sales_page_manager.sql"),
            new PatchDef("sys_biz_audit_log", "sys_biz_audit_log.sql"),
            new PatchDef("sys_log_query_perf", "sys_log_query_perf_patch.sql"),
            new PatchDef("sys_slow_sql_log", "sys_slow_sql_log.sql"),
            new PatchDef("sys_port_probe", "sys_port_probe.sql"),
            new PatchDef("sys_scheduled_task", "sys_scheduled_task.sql"),
            new PatchDef("sys_scheduled_task_run", "sys_scheduled_task_run.sql"),
            new PatchDef("flux_material_stock", "flux_material_stock.sql"),
            new PatchDef("flux_material_stock_opt", "flux_material_stock_opt.sql"),
            new PatchDef("flux_material_stock_archive", "flux_material_stock_archive.sql"),
            new PatchDef("menu_config", "menu_config.sql"),
            new PatchDef("delivery_rate_version", "delivery_rate_version.sql"),
            new PatchDef("delivery_rate_version_file", "delivery_rate_version_file.sql"),
            new PatchDef("sys_secret", "sys_secret.sql"),
            new PatchDef("excel_file_data", "excel_file_data.sql")
    ));

    @Autowired
    private DataSource dataSource;

    @Autowired
    private SchemaPatchProperties properties;

    private final AtomicLong lastErrorTriggerMs = new AtomicLong(0L);

    private JdbcTemplate jdbc() {
        return new JdbcTemplate(dataSource);
    }

    public void ensureMetaTables() {
        JdbcTemplate jt = jdbc();
        String db = null;
        try {
            db = jt.queryForObject("SELECT DB_NAME()", String.class);
            log.info("schema-patch 目标库 DB_NAME()={}", db);
        } catch (Exception e) {
            log.warn("schema-patch 读取 DB_NAME 失败: {}", e.getMessage());
        }
        for (String sql : META_BOOTSTRAP_SQL) {
            jt.execute(sql);
        }
    }

    /** 启动时调用：执行所有尚未成功（或校验和变更）的安全补丁。 */
    public Map<String, Object> applyPendingOnStartup() {
        if (properties == null || !properties.isEnabled()) {
            log.info("schema-patch 已关闭（schema-patch.enabled=false），跳过启动补丁");
            return summary(0, 0, 0, "disabled");
        }
        return applyPending("startup");
    }

    /**
     * 运行期缺表/缺列时触发（带冷却）。
     * @return true=本次确实跑过一轮补丁
     */
    public boolean tryApplyOnSchemaError(String hint) {
        if (properties == null || !properties.isEnabled() || !properties.isOnErrorRetry()) {
            return false;
        }
        long cooldownMs = Math.max(5L, properties.getOnErrorCooldownSeconds()) * 1000L;
        long now = System.currentTimeMillis();
        long prev = lastErrorTriggerMs.get();
        if (now - prev < cooldownMs) {
            return false;
        }
        if (!lastErrorTriggerMs.compareAndSet(prev, now)) {
            return false;
        }
        log.warn("检测到疑似缺表/缺列，尝试自动执行 schema 补丁 hint={}", hint);
        applyPending("on_error");
        return true;
    }

    public Map<String, Object> applyPending(String trigger) {
        int ok = 0;
        int skip = 0;
        int fail = 0;
        List<String> details = new ArrayList<>();
        JdbcTemplate jt = jdbc();
        try {
            ensureMetaTables();
        } catch (Exception e) {
            log.error("创建 schema_patch_log / sys_exception_log 失败: {}", e.getMessage(), e);
            return summary(0, 0, 1, "meta_failed: " + e.getMessage());
        }
        for (PatchDef patch : SAFE_PATCHES) {
            try {
                ApplyOutcome out = applyOne(jt, patch, trigger);
                if ("applied".equals(out.status)) {
                    ok++;
                } else if ("skipped".equals(out.status)) {
                    skip++;
                } else {
                    fail++;
                }
                details.add(patch.id + ":" + out.status);
            } catch (Exception e) {
                fail++;
                details.add(patch.id + ":error");
                log.error("执行补丁失败 patch={} file={}: {}", patch.id, patch.fileName, e.getMessage(), e);
                recordLog(jt, patch, null, "failed", trim(e.getMessage(), 2000));
            }
        }
        log.info("schema-patch 完成 trigger={} applied={} skipped={} failed={}", trigger, ok, skip, fail);
        Map<String, Object> out = summary(ok, skip, fail, trigger);
        out.put("details", details);
        return out;
    }

    private ApplyOutcome applyOne(JdbcTemplate jt, PatchDef patch, String trigger) throws Exception {
        ClassPathResource resource = new ClassPathResource("db/patches/" + patch.fileName);
        if (!resource.exists()) {
            log.warn("补丁文件不在 classpath（未打包？） patch={} file={}", patch.id, patch.fileName);
            recordLog(jt, patch, null, "missing", "classpath 无文件 db/patches/" + patch.fileName);
            return ApplyOutcome.fail("missing");
        }
        String checksum = sha256(resource);
        if (alreadyApplied(jt, patch.id, checksum)) {
            return ApplyOutcome.skip();
        }
        // 启动时：同校验和曾失败则跳过，避免每次启动反复打失败脚本；报错触发仍可再试
        if ("startup".equals(trigger) && alreadyFailed(jt, patch.id, checksum)) {
            return ApplyOutcome.skip();
        }
        try (java.sql.Connection conn = dataSource.getConnection()) {
            ScriptUtils.executeSqlScript(
                    conn,
                    new EncodedResource(resource, StandardCharsets.UTF_8),
                    false,
                    false,
                    ScriptUtils.DEFAULT_COMMENT_PREFIX,
                    "GO",
                    ScriptUtils.DEFAULT_BLOCK_COMMENT_START_DELIMITER,
                    ScriptUtils.DEFAULT_BLOCK_COMMENT_END_DELIMITER);
        }
        recordLog(jt, patch, checksum, "applied", "trigger=" + trigger);
        log.info("schema-patch 已应用 patch={} file={} trigger={}", patch.id, patch.fileName, trigger);
        return ApplyOutcome.applied();
    }

    private boolean alreadyApplied(JdbcTemplate jt, String patchId, String checksum) {
        try {
            Integer n = jt.queryForObject(
                    "SELECT COUNT(1) FROM dbo.schema_patch_log WHERE patch_id = ? AND checksum = ? AND status = N'applied'",
                    Integer.class, patchId, checksum);
            return n != null && n > 0;
        } catch (Exception e) {
            return false;
        }
    }

    private boolean alreadyFailed(JdbcTemplate jt, String patchId, String checksum) {
        try {
            Integer n = jt.queryForObject(
                    "SELECT COUNT(1) FROM dbo.schema_patch_log WHERE patch_id = ? AND checksum = ? AND status = N'failed'",
                    Integer.class, patchId, checksum);
            return n != null && n > 0;
        } catch (Exception e) {
            return false;
        }
    }

    private void recordLog(JdbcTemplate jt, PatchDef patch, String checksum, String status, String message) {
        try {
            jt.update(
                    "INSERT INTO dbo.schema_patch_log (patch_id, file_name, checksum, status, message) VALUES (?,?,?,?,?)",
                    patch.id, patch.fileName, checksum, status, message);
        } catch (Exception e) {
            log.warn("写入 schema_patch_log 失败 patch={}: {}", patch.id, e.getMessage());
        }
    }

    private static String sha256(ClassPathResource resource) throws Exception {
        byte[] bytes = StreamUtils.copyToByteArray(resource.getInputStream());
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] dig = md.digest(bytes);
        StringBuilder sb = new StringBuilder(dig.length * 2);
        for (byte b : dig) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }

    public static boolean looksLikeSchemaError(Throwable e) {
        String msg = deepestMessage(e);
        if (!StringUtils.hasText(msg)) return false;
        return (msg.contains("对象名") && msg.contains("无效"))
                || (msg.contains("列名") && msg.contains("无效"))
                || msg.contains("Invalid object name")
                || msg.contains("Invalid column name")
                || msg.contains("找不到存储过程")
                || msg.contains("Could not find stored procedure");
    }

    private static String deepestMessage(Throwable e) {
        Throwable cur = e;
        String last = null;
        while (cur != null) {
            if (StringUtils.hasText(cur.getMessage())) {
                last = cur.getMessage();
            }
            cur = cur.getCause();
        }
        return last;
    }

    private static String trim(String v, int max) {
        if (v == null) return null;
        String t = v.trim();
        return t.length() <= max ? t : t.substring(0, max);
    }

    private static Map<String, Object> summary(int ok, int skip, int fail, String trigger) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("applied", ok);
        m.put("skipped", skip);
        m.put("failed", fail);
        m.put("trigger", trigger);
        return m;
    }

    private static final class PatchDef {
        final String id;
        final String fileName;

        PatchDef(String id, String fileName) {
            this.id = id;
            this.fileName = fileName;
        }
    }

    private static final class ApplyOutcome {
        final String status;

        private ApplyOutcome(String status) {
            this.status = status;
        }

        static ApplyOutcome applied() {
            return new ApplyOutcome("applied");
        }

        static ApplyOutcome skip() {
            return new ApplyOutcome("skipped");
        }

        static ApplyOutcome fail(String status) {
            return new ApplyOutcome(status);
        }
    }
}
