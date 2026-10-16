package com.poi.schema;

import org.apache.ibatis.executor.Executor;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.plugin.Interceptor;
import org.apache.ibatis.plugin.Intercepts;
import org.apache.ibatis.plugin.Invocation;
import org.apache.ibatis.plugin.Plugin;
import org.apache.ibatis.plugin.Signature;
import org.apache.ibatis.session.ResultHandler;
import org.apache.ibatis.session.RowBounds;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

import java.util.Properties;

/**
 * MyBatis 执行耗时拦截：超过阈值记入 {@link SysSlowSqlLogService}。
 */
@Component
@Intercepts({
        @Signature(type = Executor.class, method = "update", args = {MappedStatement.class, Object.class}),
        @Signature(type = Executor.class, method = "query",
                args = {MappedStatement.class, Object.class, RowBounds.class, ResultHandler.class}),
        @Signature(type = Executor.class, method = "query",
                args = {MappedStatement.class, Object.class, RowBounds.class, ResultHandler.class,
                        org.apache.ibatis.cache.CacheKey.class, BoundSql.class})
})
public class SysSlowSqlInterceptor implements Interceptor {

    private final SysSlowSqlLogService slowSqlLogService;
    private final SysMonitorProperties properties;

    public SysSlowSqlInterceptor(SysSlowSqlLogService slowSqlLogService, SysMonitorProperties properties) {
        this.slowSqlLogService = slowSqlLogService;
        this.properties = properties;
    }

    @Override
    public Object intercept(Invocation invocation) throws Throwable {
        long t0 = System.nanoTime();
        try {
            return invocation.proceed();
        } finally {
            long ms = (System.nanoTime() - t0) / 1_000_000L;
            if (ms >= properties.getSlowSqlMs()) {
                MappedStatement msStmt = (MappedStatement) invocation.getArgs()[0];
                Object parameter = invocation.getArgs().length > 1 ? invocation.getArgs()[1] : null;
                String sql = extractSql(msStmt, parameter, invocation.getArgs());
                String path = currentRequestPath();
                slowSqlLogService.recordAsync(ms, msStmt.getId(), sql, path);
            }
        }
    }

    private static String extractSql(MappedStatement ms, Object parameter, Object[] args) {
        try {
            BoundSql boundSql = null;
            for (Object arg : args) {
                if (arg instanceof BoundSql) {
                    boundSql = (BoundSql) arg;
                    break;
                }
            }
            if (boundSql == null) {
                boundSql = ms.getBoundSql(parameter);
            }
            return boundSql != null ? boundSql.getSql() : null;
        } catch (Exception e) {
            return null;
        }
    }

    private static String currentRequestPath() {
        try {
            RequestAttributes attrs = RequestContextHolder.getRequestAttributes();
            if (attrs == null) return null;
            Object path = attrs.getAttribute(SysHttpTrafficFilter.ATTR_PATH, RequestAttributes.SCOPE_REQUEST);
            return path != null ? String.valueOf(path) : null;
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    public Object plugin(Object target) {
        return Plugin.wrap(target, this);
    }

    @Override
    public void setProperties(Properties properties) {
        /* no-op */
    }
}
