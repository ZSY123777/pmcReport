package com.poi.config;

import com.poi.common.Result;
import com.poi.schema.SchemaPatchService;
import com.poi.schema.SysExceptionLogService;
import com.poi.util.ApiMessageUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import javax.servlet.http.HttpServletRequest;

/**
 * 未捕获异常：异步落库 + 缺表/缺列时触发 schema 自动补丁（不阻断已返回的业务语义）。
 * 各 Controller 已用 try/catch 的路径不会进这里。
 */
@Slf4j
@Order(100)
@RestControllerAdvice
public class GlobalExceptionHandler {

    @Autowired(required = false)
    private SysExceptionLogService exceptionLogService;

    @Autowired(required = false)
    private SchemaPatchService schemaPatchService;

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.OK)
    public Result<?> handleBusiness(IllegalArgumentException e, HttpServletRequest request) {
        return ApiMessageUtils.failResult(e, "业务校验", log);
    }

    @ExceptionHandler(Exception.class)
    @ResponseStatus(HttpStatus.OK)
    public Result<?> handleOther(Exception e, HttpServletRequest request) {
        String path = request == null ? null : request.getRequestURI();
        if (exceptionLogService != null && !ApiMessageUtils.isBusinessError(e)) {
            exceptionLogService.recordAsync("api", path, e, null);
        }
        boolean patched = false;
        if (schemaPatchService != null && SchemaPatchService.looksLikeSchemaError(e)) {
            try {
                patched = schemaPatchService.tryApplyOnSchemaError(path);
            } catch (Exception ignore) {
                /* 自动补丁失败不影响错误响应 */
            }
        }
        Result<?> result = ApiMessageUtils.failResult(e, "未捕获异常 path=" + path, log);
        if (patched && result != null && result.getMessage() != null) {
            result.setMessage(result.getMessage() + "（已尝试自动补齐数据库脚本，请再试一次）");
        }
        return result;
    }
}
