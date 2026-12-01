package com.poi.schema;

import com.poi.feishu.FeishuLoginAlertService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import javax.sql.DataSource;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.concurrent.Executor;

/**
 * 系统异常异步落库（不影响主业务）。
 */
@Slf4j
@Service
public class SysExceptionLogService {

    @Autowired
    private DataSource dataSource;

    @Autowired(required = false)
    @Qualifier("feishuNotifyExecutor")
    private Executor asyncExecutor;

    @Autowired(required = false)
    @Lazy
    private FeishuLoginAlertService loginAlertService;

    public void recordAsync(String source, String path, Throwable error, String username) {
        if (error == null) return;
        Runnable task = () -> {
            try {
                record(source, path, error, username);
            } catch (Exception e) {
                log.warn("写入 sys_exception_log 失败: {}", e.getMessage());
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

    public void record(String source, String path, Throwable error, String username) {
        if (error == null) return;
        String msg = trim(deepestMessage(error), 2000);
        try {
            String cls = error.getClass().getName();
            String stack = trim(stackTrace(error), 8000);
            new JdbcTemplate(dataSource).update(
                    "INSERT INTO dbo.sys_exception_log (source, path, exception_class, message, stack_trace, username) "
                            + "VALUES (?,?,?,?,?,?)",
                    trim(source, 64),
                    trim(path, 512),
                    trim(cls, 256),
                    msg,
                    stack,
                    trim(username, 128));
        } catch (Exception e) {
            // 表可能尚未创建：尽量不抛
            log.debug("sys_exception_log 写入跳过: {}", e.getMessage());
        }
        if (loginAlertService != null) {
            try {
                loginAlertService.notifyCodeError(StringUtils.hasText(path) ? path : source, msg);
            } catch (Exception e) {
                log.warn("代码报错私信失败: {}", e.getMessage());
            }
        }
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

    private static String stackTrace(Throwable e) {
        StringWriter sw = new StringWriter();
        e.printStackTrace(new PrintWriter(sw));
        return sw.toString();
    }

    private static String trim(String v, int max) {
        if (v == null) return null;
        String t = v.trim();
        return t.length() <= max ? t : t.substring(0, max);
    }
}
