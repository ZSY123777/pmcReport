package com.poi.schema;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;

/**
 * 供 {@link com.poi.util.ApiMessageUtils} 等非 Spring 工具类在检测到缺表/缺列时触发自动补丁，
 * 并把非业务异常异步写入 {@code sys_exception_log}。
 */
@Component
public class SchemaErrorBridge {

    private static volatile SchemaErrorBridge INSTANCE;

    @Autowired
    private SchemaPatchService schemaPatchService;

    @Autowired
    private SysExceptionLogService exceptionLogService;

    @PostConstruct
    public void register() {
        INSTANCE = this;
    }

    public static void onFailure(Throwable e, String topic) {
        SchemaErrorBridge bridge = INSTANCE;
        if (bridge == null || e == null) return;
        try {
            if (!(e instanceof IllegalArgumentException) && bridge.exceptionLogService != null) {
                bridge.exceptionLogService.recordAsync("api", topic, e, null);
            }
            if (SchemaPatchService.looksLikeSchemaError(e) && bridge.schemaPatchService != null) {
                bridge.schemaPatchService.tryApplyOnSchemaError(topic);
            }
        } catch (Exception ignore) {
            /* never break caller */
        }
    }

    public static boolean wasSchemaError(Throwable e) {
        return SchemaPatchService.looksLikeSchemaError(e);
    }
}
