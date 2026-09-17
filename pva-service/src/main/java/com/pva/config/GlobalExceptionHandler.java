package com.pva.config;

import com.pva.common.Result;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(IllegalArgumentException.class)
    public Result<Void> handleIllegalArgument(IllegalArgumentException e) {
        return Result.error(e.getMessage());
    }

    @ExceptionHandler(IllegalStateException.class)
    public Result<Void> handleIllegalState(IllegalStateException e) {
        log.error("operation failed", e);
        return Result.error(e.getMessage() == null ? "操作失败" : e.getMessage());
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
            return Result.error("数据库表不存在，请确认已在 ProjMTR 建表 PVA_DoWip / PVA_Opo / PVA_RdInventory / PVA_Wip");
        }
        return Result.error("数据库执行失败：" + e.getSQLException().getMessage());
    }

    @ExceptionHandler(Exception.class)
    public Result<Void> handleOther(Exception e) {
        log.error("import failed", e);
        if (isOutOfMemory(e)) {
            return Result.error(
                    "Excel 过大，pva-service 内存不足（Java heap space）。"
                            + "请用部署脚本重启并将 PVA_JAVA_OPTS 调到 -Xmx6g 以上，或拆分 Excel 后再导入。");
        }
        return Result.error(e.getMessage() == null ? "导入失败" : e.getMessage());
    }

    private static boolean isOutOfMemory(Throwable t) {
        for (Throwable cur = t; cur != null; cur = cur.getCause()) {
            if (cur instanceof OutOfMemoryError) {
                return true;
            }
            String msg = cur.getMessage();
            if (msg != null && msg.contains("OutOfMemoryError")) {
                return true;
            }
        }
        return false;
    }
}
