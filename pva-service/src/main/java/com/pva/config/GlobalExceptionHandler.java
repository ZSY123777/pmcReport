package com.pva.config;

import com.pva.common.Result;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Result<Void> handleIllegalArgument(IllegalArgumentException e) {
        return Result.error(e.getMessage());
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public Result<Void> handleMaxUpload(MaxUploadSizeExceededException e) {
        return Result.error("文件过大，请缩小 Excel 后再上传");
    }

    @ExceptionHandler(BadSqlGrammarException.class)
    public Result<Void> handleSql(BadSqlGrammarException e) {
        log.error("SQL error", e);
        String msg = e.getMessage() == null ? "" : e.getMessage();
        if (msg.contains("Invalid object name") || msg.contains("对象名") || msg.contains("不存在")) {
            String table = extractMissingTable(msg);
            if (table != null && table.startsWith("PP_")) {
                return Result.error("投产需求计划表不存在：" + table + "，请在 ProjMTR 执行 sql/PP_ProdDemandPlan.sql");
            }
            if (table != null && table.startsWith("BN_")) {
                return Result.error("瓶颈明细表不存在：" + table + "，请重启 pva-service 或执行 sql/BottleneckDetail.sql");
            }
            if (table != null && table.startsWith("PVA_")) {
                return Result.error("数据库表不存在：" + table + "，请确认已在 ProjMTR 执行对应建表脚本");
            }
            return Result.error("数据库表不存在，请确认已在 ProjMTR 建表（瓶颈明细执行 BottleneckDetail.sql）");
        }
        return Result.error("数据库执行失败：" + e.getSQLException().getMessage());
    }

    @ExceptionHandler(Exception.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public Result<Void> handleOther(Exception e) {
        log.error("request failed", e);
        if (e.getMessage() != null && !e.getMessage().isEmpty()) {
            return Result.error(e.getMessage());
        }
        return Result.error("操作失败：" + e.getClass().getSimpleName());
    }

    private static String extractMissingTable(String msg) {
        if (msg == null) {
            return null;
        }
        int i = msg.indexOf("dbo.");
        if (i < 0) {
            i = msg.indexOf("'");
        }
        if (i < 0) {
            return null;
        }
        int start = msg.indexOf("BN_", i);
        if (start < 0) {
            start = msg.indexOf("PVA_", i);
        }
        if (start < 0) {
            return null;
        }
        int end = start;
        while (end < msg.length()) {
            char c = msg.charAt(end);
            if (Character.isLetterOrDigit(c) || c == '_') {
                end++;
            } else {
                break;
            }
        }
        return msg.substring(start, end);
    }
}
