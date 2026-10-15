package com.poi.schema;

import com.alibaba.fastjson.JSON;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import javax.sql.DataSource;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;

/**
 * 统一业务审计：异步落库，失败只打日志，绝不影响主业务。
 */
@Slf4j
@Service
public class SysBizAuditService {

    public static final String MOD_PORTAL_RBAC = "portal_rbac";
    public static final String MOD_MODEL_PROD_SALES = "modelProdSales";
    public static final String MOD_LPLAN = "lplan";
    public static final String MOD_MATERIAL_COST = "materialCost";
    public static final String MOD_BUDGET = "budget";
    public static final String MOD_DEPLOY = "deployVersion";

    @Autowired
    private DataSource dataSource;

    @Autowired(required = false)
    @Qualifier("feishuNotifyExecutor")
    private Executor asyncExecutor;

    public void recordAsync(String moduleKey, String actionKey, String actor,
                            String targetType, String targetId, String summary,
                            Object detail, boolean success, String errorMessage) {
        Runnable task = () -> {
            try {
                record(moduleKey, actionKey, actor, targetType, targetId, summary, detail, success, errorMessage);
            } catch (Exception e) {
                log.warn("写入 sys_biz_audit_log 失败 module={} action={}: {}",
                        moduleKey, actionKey, e.getMessage());
            }
        };
        if (asyncExecutor != null) {
            try {
                asyncExecutor.execute(task);
                return;
            } catch (Exception ignore) {
                /* fall through */
            }
        }
        try {
            task.run();
        } catch (Exception ignore) {
            /* swallow */
        }
    }

    public void ok(String moduleKey, String actionKey, String actor,
                   String targetType, String targetId, String summary, Object detail) {
        recordAsync(moduleKey, actionKey, actor, targetType, targetId, summary, detail, true, null);
    }

    public void fail(String moduleKey, String actionKey, String actor,
                     String targetType, String targetId, String summary, String errorMessage) {
        recordAsync(moduleKey, actionKey, actor, targetType, targetId, summary, null, false, errorMessage);
    }

    public void record(String moduleKey, String actionKey, String actor,
                       String targetType, String targetId, String summary,
                       Object detail, boolean success, String errorMessage) {
        ensureTable();
        String detailJson = null;
        if (detail != null) {
            try {
                detailJson = detail instanceof String ? (String) detail : JSON.toJSONString(detail);
            } catch (Exception e) {
                detailJson = String.valueOf(detail);
            }
        }
        new JdbcTemplate(dataSource).update(
                "INSERT INTO dbo.sys_biz_audit_log "
                        + "(module_key, action_key, actor, target_type, target_id, summary, detail_json, success, error_message) "
                        + "VALUES (?,?,?,?,?,?,?,?,?)",
                trim(moduleKey, 64),
                trim(actionKey, 64),
                trim(actor, 128),
                trim(targetType, 64),
                trim(targetId, 256),
                trim(summary, 1000),
                detailJson,
                success,
                trim(errorMessage, 2000));
    }

    /**
     * 列表查询（&lt;3s）：不返回 detail_json；有界 COUNT；OFFSET/FETCH + 覆盖索引。
     */
    public Map<String, Object> list(String moduleKey, String actionKey, String actor,
                                    Boolean success, int page, int size) {
        ensureTable();
        int pageNo = LogQuerySupport.pageNo(page);
        int pageSize = LogQuerySupport.pageSize(size);
        long offset = LogQuerySupport.offset(pageNo, pageSize);

        StringBuilder where = new StringBuilder(" WHERE 1=1 ");
        java.util.List<Object> args = new java.util.ArrayList<>();
        if (StringUtils.hasText(moduleKey)) {
            where.append(" AND module_key = ? ");
            args.add(moduleKey.trim());
        }
        if (StringUtils.hasText(actionKey)) {
            where.append(" AND action_key = ? ");
            args.add(actionKey.trim());
        }
        if (StringUtils.hasText(actor)) {
            // 前缀匹配才能用索引；禁止两侧 %
            where.append(" AND actor LIKE ? ");
            args.add(actor.trim() + "%");
        }
        if (success != null) {
            where.append(" AND success = ? ");
            args.add(success);
        }

        boolean noFilter = args.isEmpty();
        long total;
        boolean truncated;
        if (noFilter) {
            total = LogQuerySupport.approxRows(dataSource, "sys_biz_audit_log");
            truncated = true;
        } else {
            long[] capped = LogQuerySupport.countCapped(
                    dataSource, "dbo.sys_biz_audit_log t" + where, args.toArray());
            total = capped[0];
            truncated = capped[1] == 1L;
        }

        String cols = "id, module_key, action_key, actor, target_type, target_id, summary, "
                + "success, error_message, created_at";
        List<Map<String, Object>> rows = total <= 0 && !noFilter
                ? Collections.emptyList()
                : LogQuerySupport.pageByIdDesc(
                        dataSource, "sys_biz_audit_log", cols, where.toString(),
                        offset, pageSize, args.toArray());

        List<Map<String, Object>> list = new java.util.ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", row.get("id"));
            m.put("moduleKey", row.get("module_key"));
            m.put("actionKey", row.get("action_key"));
            m.put("actor", row.get("actor"));
            m.put("targetType", row.get("target_type"));
            m.put("targetId", row.get("target_id"));
            m.put("summary", row.get("summary"));
            Object ok = row.get("success");
            m.put("success", ok instanceof Boolean ? ok : (ok instanceof Number && ((Number) ok).intValue() == 1));
            m.put("errorMessage", row.get("error_message"));
            m.put("createdAt", row.get("created_at"));
            list.add(m);
        }
        return LogQuerySupport.pageResult(pageNo, pageSize, total, truncated, list);
    }

    /** 详情（含 detail_json），按需点开，不走列表 */
    public Map<String, Object> getDetail(long id) {
        ensureTable();
        List<Map<String, Object>> rows = LogQuerySupport.queryMaps(dataSource,
                "SELECT TOP 1 id, module_key, action_key, actor, target_type, target_id, summary, "
                        + "detail_json, success, error_message, created_at "
                        + "FROM dbo.sys_biz_audit_log WHERE id = ?",
                id);
        if (rows.isEmpty()) return null;
        Map<String, Object> row = rows.get(0);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", row.get("id"));
        m.put("moduleKey", row.get("module_key"));
        m.put("actionKey", row.get("action_key"));
        m.put("actor", row.get("actor"));
        m.put("targetType", row.get("target_type"));
        m.put("targetId", row.get("target_id"));
        m.put("summary", row.get("summary"));
        m.put("detailJson", row.get("detail_json"));
        Object ok = row.get("success");
        m.put("success", ok instanceof Boolean ? ok : (ok instanceof Number && ((Number) ok).intValue() == 1));
        m.put("errorMessage", row.get("error_message"));
        m.put("createdAt", row.get("created_at"));
        return m;
    }

    private void ensureTable() {
        JdbcTemplate jt = new JdbcTemplate(dataSource);
        jt.execute(
                "IF OBJECT_ID(N'dbo.sys_biz_audit_log', N'U') IS NULL "
                        + "CREATE TABLE dbo.sys_biz_audit_log ("
                        + " id BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,"
                        + " module_key NVARCHAR(64) NOT NULL,"
                        + " action_key NVARCHAR(64) NOT NULL,"
                        + " actor NVARCHAR(128) NULL,"
                        + " target_type NVARCHAR(64) NULL,"
                        + " target_id NVARCHAR(256) NULL,"
                        + " summary NVARCHAR(1000) NULL,"
                        + " detail_json NVARCHAR(MAX) NULL,"
                        + " success BIT NOT NULL CONSTRAINT DF_sys_biz_audit_ok2 DEFAULT (1),"
                        + " error_message NVARCHAR(2000) NULL,"
                        + " created_at DATETIME2(0) NOT NULL CONSTRAINT DF_sys_biz_audit_created2 DEFAULT (SYSUTCDATETIME())"
                        + ")");
    }

    private static String trim(String v, int max) {
        if (v == null) return null;
        String t = v.trim();
        return t.length() <= max ? t : t.substring(0, max);
    }
}
