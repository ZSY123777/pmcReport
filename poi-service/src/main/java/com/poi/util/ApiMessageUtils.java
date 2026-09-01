package com.poi.util;

import org.slf4j.Logger;
import org.springframework.dao.DataAccessException;
import com.poi.common.Result;

/**
 * 将异常转为可展示给前端的简短中文提示，避免泄露 SQL / 堆栈。
 */
public final class ApiMessageUtils {

    /** 业务校验失败（如密码错误、参数不合法），非系统故障 */
    public static final int CODE_BUSINESS = 400;

    private ApiMessageUtils() {
    }

    /**
     * 控制器统一失败响应：预期业务错误只记一行日志，不打堆栈；系统异常才 warn + 堆栈。
     */
    public static <T> Result<T> failResult(Throwable e, String logTopic, Logger log) {
        String msg = toUserMessage(e);
        if (e instanceof IllegalArgumentException) {
            if (log != null) {
                log.info("{}：{}", logTopic, msg);
            }
            return Result.error(CODE_BUSINESS, msg);
        }
        if (log != null) {
            log.warn(logTopic, e);
        }
        return Result.error(msg);
    }

    public static boolean isBusinessError(Throwable e) {
        return e instanceof IllegalArgumentException;
    }

    public static String toUserMessage(Throwable e) {
        if (e == null) {
            return "操作失败，请稍后重试";
        }
        if (e instanceof IllegalArgumentException) {
            return trimBusiness(e.getMessage(), "操作失败，请稍后重试");
        }
        String deepest = deepestMessage(e);
        return mapTechnical(deepest);
    }

    private static String trimBusiness(String msg, String fallback) {
        if (msg == null || msg.isBlank()) {
            return fallback;
        }
        String t = msg.trim();
        if (t.length() > 200 || looksTechnical(t)) {
            return fallback;
        }
        return t;
    }

    private static String mapTechnical(String msg) {
        if (msg == null || msg.isBlank()) {
            return "操作失败，请稍后重试";
        }
        if (msg.contains("对象名") && msg.contains("无效")) {
            if (containsAny(msg, "file_vault")) {
                return "文件库表尚未创建或字段不完整，请在 BudgetDB 执行 sql/file_vault_prod_release.sql 后重启后端";
            }
            if (containsAny(msg, "out_th")) {
                return "OutTH 表尚未创建或字段不完整，请在 BudgetDB 执行 sql/out_th_prod_release.sql 后重启后端";
            }
            return "数据库表不存在，请联系管理员执行建表脚本";
        }
        if (msg.contains("列名") && msg.contains("无效")) {
            String col = extractSqlColumnName(msg);
            if (col != null && containsAny(msg, "out_th")) {
                return "OutTH 表缺少字段「" + col + "」，请在 BudgetDB 执行 sql/out_th_prod_release.sql 后重启后端";
            }
            // SQL Server 常只报列名、不含表名；按已知 OutTH 字段路由到正确脚本
            if (col != null && isOutThColumn(col)) {
                return "OutTH 表缺少字段「" + col + "」，请在 BudgetDB 执行 sql/out_th_prod_release.sql（PATCH 2026-08-04-A）后重试";
            }
            if (col != null) {
                return "数据库表缺少字段「" + col + "」，请在 BudgetDB 执行 sql/file_vault_prod_release.sql 后重启后端";
            }
            return "数据库字段不完整，请在 BudgetDB 执行 sql/file_vault_prod_release.sql 后重启后端";
        }
        if (msg.contains("SQLServerException")
                || msg.contains("### Error")
                || msg.contains("bad SQL grammar")
                || msg.contains("Communications link failure")
                || msg.contains("Connection refused")) {
            return "服务暂不可用，请确认后端与数据库已启动后重试";
        }
        if (looksTechnical(msg)) {
            if (msg.contains("deploy-control")) {
                return trimBusiness(msg, "操作失败，请稍后重试");
            }
            return "操作失败，请稍后重试";
        }
        if (msg.length() > 200) {
            return "操作失败，请稍后重试";
        }
        return msg.trim();
    }

    private static boolean looksTechnical(String msg) {
        return msg.contains("Exception")
                || msg.contains("###")
                || msg.contains("nested exception")
                || msg.contains("Mapper.")
                || msg.contains("jdbc.")
                || msg.contains("Cause:");
    }

    private static String extractSqlColumnName(String msg) {
        // SQL Server: 列名 'status' 无效。 / Invalid column name 'status'.
        int q1 = msg.indexOf('\'');
        if (q1 >= 0) {
            int q2 = msg.indexOf('\'', q1 + 1);
            if (q2 > q1) {
                String col = msg.substring(q1 + 1, q2).trim();
                if (!col.isEmpty() && col.length() <= 64) {
                    return col;
                }
            }
        }
        if (msg.contains("password_hash")) {
            return "password_hash（应改为 password）";
        }
        return null;
    }

    private static boolean containsAny(String haystack, String... needles) {
        for (String n : needles) {
            if (haystack.contains(n)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isOutThColumn(String col) {
        if (col == null || col.isBlank()) {
            return false;
        }
        String c = col.trim().toLowerCase();
        return "role_code".equals(c)
                || c.startsWith("out_th_")
                || "waybill_no".equals(c)
                || "oa_no".equals(c)
                || "mc_sync_notice".equals(c)
                || "product_name".equals(c)
                || "actual_suzhou_date".equals(c)
                || "arrive_thailand_date".equals(c);
    }

    private static String deepestMessage(Throwable e) {
        Throwable cur = e;
        String last = null;
        while (cur != null) {
            if (cur.getMessage() != null && !cur.getMessage().isBlank()) {
                last = cur.getMessage();
            }
            cur = cur.getCause();
        }
        if (last != null) {
            return last;
        }
        if (e instanceof DataAccessException && e.getCause() != null) {
            return e.getCause().getMessage();
        }
        return e.getMessage();
    }
}
