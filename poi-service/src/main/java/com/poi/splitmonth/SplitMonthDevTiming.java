package com.poi.splitmonth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 拆月成周耗时诊断：<strong>仅本地/dev profile 启用</strong>，prod 不写日志、不落盘。
 * <p>输出：控制台 {@code [拆月耗时]} + {@code logs/split-month-timing-latest.log}（覆盖）。
 */
@Component
public class SplitMonthDevTiming {

    public static final String LATEST_FILE = "split-month-timing-latest.log";

    private static final Logger log = LoggerFactory.getLogger(SplitMonthDevTiming.class);
    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");
    private static final ThreadLocal<StringBuilder> SESSION = new ThreadLocal<>();

    private static volatile boolean enabled;

    private final Environment environment;

    public SplitMonthDevTiming(Environment environment) {
        this.environment = environment;
    }

    @PostConstruct
    void init() {
        boolean isDev = environment.acceptsProfiles(Profiles.of("dev"));
        boolean isProd = environment.acceptsProfiles(Profiles.of("prod"));
        enabled = isDev && !isProd;
        if (enabled) {
            log.info("拆月耗时诊断已开启（仅 dev）。latest={}", latestPath().toAbsolutePath());
        } else {
            log.debug("拆月耗时诊断关闭（非纯 dev / 含 prod）");
        }
    }

    /** 单测或脚本可强制开关；生产代码勿调用。 */
    public static void setEnabledForTest(boolean on) {
        enabled = on;
    }

    public static boolean isEnabled() {
        return enabled;
    }

    public static Path logDir() {
        return Paths.get(System.getProperty("user.dir", "."), "logs");
    }

    public static Path latestPath() {
        return logDir().resolve(LATEST_FILE);
    }

    public static void begin(String title) {
        if (!enabled) {
            return;
        }
        StringBuilder sb = new StringBuilder(4096);
        SESSION.set(sb);
        sb.append("========== ").append(title == null ? "拆月成周" : title)
                .append(' ').append(LocalDateTime.now().format(TS))
                .append(" ==========\n");
        sb.append("file=").append(latestPath().toAbsolutePath()).append("\n\n");
        log.info("[拆月耗时] BEGIN {}", title);
    }

    public static void line(String message) {
        if (!enabled || message == null) {
            return;
        }
        StringBuilder sb = SESSION.get();
        String msg = LocalDateTime.now().format(TS) + " | " + message;
        if (sb != null) {
            sb.append(msg).append('\n');
            // 进行中也落盘，超时/杀进程时仍能看到已完成分段
            flush(sb.toString());
        }
        log.info("[拆月耗时] {}", message);
    }

    public static long start() {
        return System.nanoTime();
    }

    public static void elapsed(String step, long startNs) {
        if (!enabled) {
            return;
        }
        long ms = Math.max(0L, (System.nanoTime() - startNs) / 1_000_000L);
        line(step + "  " + ms + " ms");
    }

    public static void end(String status) {
        if (!enabled) {
            return;
        }
        StringBuilder sb = SESSION.get();
        if (sb != null) {
            sb.append("\n========== END status=").append(status == null ? "OK" : status)
                    .append(' ').append(LocalDateTime.now().format(TS))
                    .append(" ==========\n");
            flush(sb.toString());
            SESSION.remove();
        }
        log.info("[拆月耗时] END status={}", status);
    }

    private static void flush(String content) {
        try {
            Path dir = logDir();
            Files.createDirectories(dir);
            Files.writeString(latestPath(), content, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
        } catch (IOException e) {
            log.warn("拆月耗时日志落盘失败: {}", e.getMessage());
        }
    }
}
