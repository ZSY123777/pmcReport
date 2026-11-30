package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesFinalGenerateGuard;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 集成过程可观测日志（返回给前端展示）。
 */
public final class ModelProdSalesIntegrateLog {

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");

    private final List<String> lines = new ArrayList<>();
    private final Map<String, Object> stats = new LinkedHashMap<>();
    private long stepStartMs;

    public void stat(String key, Object value) {
        stats.put(key, value);
    }

    public Map<String, Object> getStats() {
        return stats;
    }

    public List<String> getLines() {
        return lines;
    }

    public void section(String title) {
        lines.add("── " + title + " ──");
        ModelProdSalesIntegrateFileLog.section(title);
    }

    public void info(String message) {
        String line = "[" + LocalDateTime.now().format(TS) + "] " + message;
        lines.add(line);
        ModelProdSalesIntegrateFileLog.line("集成", message);
    }

    public void beginStep(String stepName) {
        stepStartMs = System.currentTimeMillis();
        ModelProdSalesFinalGenerateGuard.noteCurrent(stepName);
        info("开始：" + stepName);
    }

    public void endStep(String stepName) {
        long ms = System.currentTimeMillis() - stepStartMs;
        stat(stepName + "_ms", ms);
        info("完成：" + stepName + "（" + ms + " ms）");
    }

    public static String formatBytes(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        if (bytes < 1024 * 1024) {
            return String.format("%.1f KB", bytes / 1024.0);
        }
        return String.format("%.2f MB", bytes / (1024.0 * 1024.0));
    }
}
