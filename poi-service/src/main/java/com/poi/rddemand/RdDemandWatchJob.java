package com.poi.rddemand;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * RD 共享目录盯盘：调用本机 watch.ps1 -Once（含亿赛通密文走 Excel）。
 * 仅适合已登录亿赛通的 Windows；生产 Ubuntu 默认关闭。
 */
@Slf4j
@Component
public class RdDemandWatchJob {

    private final AtomicBoolean running = new AtomicBoolean(false);

    @Value("${rd-demand.watch.script-path:D:/report/.local-deploy/rd-demand-watch/watch.ps1}")
    private String scriptPath;

    @Value("${rd-demand.watch.timeout-minutes:40}")
    private int timeoutMinutes;

    public void scanOnce() {
        if (!running.compareAndSet(false, true)) {
            log.warn("RD共享盯盘：上一轮仍在执行，本轮跳过");
            return;
        }
        try {
            doScan();
        } finally {
            running.set(false);
        }
    }

    private void doScan() {
        if (!isWindows()) {
            log.info("RD共享盯盘：非 Windows，跳过");
            return;
        }
        String path = scriptPath == null ? "" : scriptPath.trim();
        if (!StringUtils.hasText(path)) {
            log.warn("RD共享盯盘：未配置 rd-demand.watch.script-path");
            return;
        }
        File script = new File(path);
        if (!script.isFile()) {
            log.warn("RD共享盯盘：脚本不存在 {}", script.getAbsolutePath());
            return;
        }
        ProcessBuilder pb = new ProcessBuilder(
                "powershell.exe",
                "-NoProfile",
                "-ExecutionPolicy", "Bypass",
                "-File", script.getAbsolutePath(),
                "-Once"
        );
        pb.directory(script.getParentFile());
        pb.redirectErrorStream(true);
        log.info("RD共享盯盘：开始执行 {}", script.getAbsolutePath());
        try {
            Process process = pb.start();
            Charset cs;
            try {
                cs = Charset.forName("GBK");
            } catch (Exception e) {
                cs = StandardCharsets.UTF_8;
            }
            StringBuilder out = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), cs))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (out.length() < 4000) {
                        out.append(line).append('\n');
                    }
                    log.info("RD共享盯盘| {}", line);
                }
            }
            boolean finished = process.waitFor(Math.max(5, timeoutMinutes), TimeUnit.MINUTES);
            if (!finished) {
                process.destroyForcibly();
                throw new IllegalStateException("盯盘超时（>" + timeoutMinutes + " 分钟）");
            }
            int code = process.exitValue();
            if (code != 0) {
                log.warn("RD共享盯盘：退出码 {} 输出片段:\n{}", code, out);
            } else {
                log.info("RD共享盯盘：完成 exit=0");
            }
        } catch (Exception e) {
            log.error("RD共享盯盘失败: {}", e.getMessage());
            throw new IllegalStateException("RD共享盯盘失败: " + e.getMessage(), e);
        }
    }

    private static boolean isWindows() {
        String os = System.getProperty("os.name", "");
        return os.toLowerCase().contains("win");
    }
}
