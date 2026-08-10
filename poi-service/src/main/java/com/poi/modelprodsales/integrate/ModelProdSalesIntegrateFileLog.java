package com.poi.modelprodsales.integrate;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 机种产销集成诊断日志落盘：每次集成写入 {@code logs/model-prod-sales-integrate-latest.log}（覆盖），
 * 并追加到 {@code logs/model-prod-sales-integrate.log}。不依赖控制台，便于 Agent/运维读文件排查。
 */
public final class ModelProdSalesIntegrateFileLog {

    private static final Logger LOG = LoggerFactory.getLogger(ModelProdSalesIntegrateFileLog.class);
    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    public static final String LATEST_FILE = "model-prod-sales-integrate-latest.log";
    public static final String HISTORY_FILE = "model-prod-sales-integrate.log";

    private static final ThreadLocal<StringBuilder> SESSION = new ThreadLocal<>();

    private ModelProdSalesIntegrateFileLog() {
    }

    public static Path logDir() {
        return Paths.get(System.getProperty("user.dir", "."), "logs");
    }

    public static Path latestPath() {
        return logDir().resolve(LATEST_FILE);
    }

    public static Path historyPath() {
        return logDir().resolve(HISTORY_FILE);
    }

    public static boolean isActive() {
        return SESSION.get() != null;
    }

    public static void beginSession(String title) {
        StringBuilder sb = new StringBuilder(8192);
        SESSION.set(sb);
        sb.append("========== ").append(title == null ? "机种产销集成" : title)
                .append(' ').append(LocalDateTime.now().format(TS))
                .append(" ==========\n");
        sb.append("latest=").append(latestPath().toAbsolutePath()).append('\n');
        sb.append("history=").append(historyPath().toAbsolutePath()).append("\n\n");
    }

    public static void line(String category, String message) {
        StringBuilder sb = SESSION.get();
        if (sb == null || message == null) {
            return;
        }
        String cat = category == null ? "log" : category;
        String msg = message.replace("\r\n", "\n").replace('\r', '\n');
        for (String part : msg.split("\n", -1)) {
            sb.append('[').append(cat).append("] ").append(part).append('\n');
        }
    }

    public static void section(String title) {
        line("章节", "── " + title + " ──");
    }

    public static void endSession(String status, String summary) {
        StringBuilder sb = SESSION.get();
        if (sb == null) {
            return;
        }
        sb.append("\n========== 结束 status=").append(status == null ? "OK" : status);
        if (summary != null && !summary.isEmpty()) {
            sb.append(" summary=").append(summary);
        }
        sb.append(" ==========\n");
        flush(sb.toString());
        SESSION.remove();
    }

    public static boolean clearHistoryFiles() {
        try {
            ensureDir();
            Path latest = latestPath();
            Path history = historyPath();
            if (Files.exists(latest)) {
                Files.writeString(latest, "", StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
            }
            if (Files.exists(history)) {
                Files.delete(history);
            }
            return true;
        } catch (IOException e) {
            LOG.warn("清空机种产销集成文件日志失败: {}", e.toString());
            return false;
        }
    }

    private static void flush(String content) {
        try {
            ensureDir();
            Files.writeString(latestPath(), content, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
            Files.writeString(historyPath(), content, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            LOG.warn("写入机种产销集成文件日志失败: {}", e.toString());
        }
    }

    private static void ensureDir() throws IOException {
        Files.createDirectories(logDir());
    }
}
