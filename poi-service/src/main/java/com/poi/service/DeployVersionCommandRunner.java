package com.poi.service;

import com.poi.config.DeployVersionProperties;
import com.poi.deploy.DeployConfigReader;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import javax.annotation.PostConstruct;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

@Slf4j
@Component
class DeployVersionCommandRunner {

    @Autowired
    private DeployVersionProperties properties;

    private String effectiveSshHost;
    private String effectiveSshUser;
    private String effectiveSshKeyPath;

    @PostConstruct
    void init() {
        if (!isSshMode()) {
            log.info("deploy.version mode=local deployDir={} agentDir={}",
                    properties.getDeployDir(), properties.getAgentDir());
            return;
        }
        effectiveSshHost = properties.getSshHost();
        effectiveSshUser = properties.getSshUser();
        effectiveSshKeyPath = properties.getSshKeyPath();

        Map<String, String> cfg = DeployConfigReader.read(properties.getDeployConfigPath());
        if (!StringUtils.hasText(effectiveSshHost) && StringUtils.hasText(cfg.get("REMOTE_IP"))) {
            effectiveSshHost = cfg.get("REMOTE_IP");
        }
        if (!StringUtils.hasText(effectiveSshUser) && StringUtils.hasText(cfg.get("REMOTE_USER"))) {
            effectiveSshUser = cfg.get("REMOTE_USER");
        }
        if (!StringUtils.hasText(effectiveSshKeyPath) && StringUtils.hasText(cfg.get("SSH_KEY_PATH"))) {
            effectiveSshKeyPath = cfg.get("SSH_KEY_PATH");
        }
        log.info("deploy.version mode=ssh target={}@{}", effectiveSshUser, effectiveSshHost);
    }

    String run(String scriptPath, String... subArgs) {
        boolean useSsh = isSshMode();
        List<String> cmd = useSsh ? buildSshCommand(scriptPath, subArgs) : buildLocalCommand(scriptPath, subArgs);

        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.environment().put("DEPLOY_DIR", properties.getDeployDir());
        pb.environment().put("AGENT_DIR", properties.getAgentDir());
        pb.redirectErrorStream(true);

        log.info("deploy-control ({}): {}", useSsh ? "ssh" : "local", String.join(" ", cmd));
        try {
            Process process = pb.start();
            String output = readAll(process.getInputStream());
            boolean finished = process.waitFor(properties.getCommandTimeoutSeconds(), TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                throw new IllegalStateException("deploy-control 超时（" + properties.getCommandTimeoutSeconds() + "s）");
            }
            int code = process.exitValue();
            if (code != 0) {
                throw new IllegalStateException("deploy-control 失败 (exit " + code + "): " + output);
            }
            return output;
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            String hint = useSsh
                    ? "请确认 SSH 可用且远端 deploy-control.sh 存在"
                    : "请确认 " + scriptPath + " 存在且可执行";
            throw new IllegalStateException("执行 deploy-control 失败: " + e.getMessage() + "；" + hint, e);
        }
    }

    /**
     * 本地模式后台 detached 执行（切换/回滚会重启 poi-service，不能同步等待）。
     * Windows：Start-Process；Ubuntu：nohup bash。
     */
    void runDetached(String scriptPath, String... subArgs) {
        if (isSshMode()) {
            throw new IllegalStateException("runDetached 不支持 ssh 模式");
        }
        try {
            if (isWindows()) {
                runDetachedWindows(scriptPath, subArgs);
            } else {
                runDetachedLinux(scriptPath, subArgs);
            }
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("启动后台 deploy-control 失败: " + e.getMessage(), e);
        }
    }

    private void runDetachedWindows(String scriptPath, String... subArgs) throws Exception {
        if (!scriptPath.toLowerCase(Locale.ROOT).endsWith(".ps1")) {
            throw new IllegalStateException("Windows runDetached 需要 .ps1 脚本");
        }
        Path scriptDir = Paths.get(scriptPath).getParent();
        Path logDir = scriptDir == null ? Paths.get(".") : scriptDir.resolve("logs");
        Files.createDirectories(logDir);
        String logBase = logDir.resolve("activate-" + System.currentTimeMillis() + ".log").toString();

        List<String> psArgs = new ArrayList<>();
        psArgs.add("-NoProfile");
        psArgs.add("-ExecutionPolicy");
        psArgs.add("Bypass");
        psArgs.add("-File");
        psArgs.add(scriptPath);
        psArgs.addAll(Arrays.asList(subArgs));

        StringBuilder argLiteral = new StringBuilder();
        argLiteral.append("@(");
        for (int i = 0; i < psArgs.size(); i++) {
            if (i > 0) {
                argLiteral.append(',');
            }
            argLiteral.append('\'').append(psArgs.get(i).replace("'", "''")).append('\'');
        }
        argLiteral.append(')');

        String deployDir = properties.getDeployDir() == null ? "" : properties.getDeployDir();
        String agentDir = properties.getAgentDir() == null ? "" : properties.getAgentDir();
        String command = "$env:DEPLOY_DIR='" + deployDir.replace("'", "''") + "'; "
                + "$env:AGENT_DIR='" + agentDir.replace("'", "''") + "'; "
                + "Start-Process -FilePath powershell.exe -WindowStyle Hidden "
                + "-ArgumentList " + argLiteral + " "
                + "-RedirectStandardOutput '" + logBase.replace("'", "''") + "' "
                + "-RedirectStandardError '" + (logBase + ".err").replace("'", "''") + "'";

        ProcessBuilder pb = new ProcessBuilder(
                "powershell", "-NoProfile", "-ExecutionPolicy", "Bypass", "-Command", command);
        pb.redirectErrorStream(true);
        pb.start();
        // 不 wait：activate 会重启 poi-service，必须让 HTTP 先返回 pending
        log.info("deploy-control detached windows: {} log={}", String.join(" ", subArgs), logBase);
    }

    private void runDetachedLinux(String scriptPath, String... subArgs) throws Exception {
        Path script = Paths.get(scriptPath);
        Path scriptDir = script.getParent();
        Path logDir;
        if (StringUtils.hasText(properties.getDeployDir())) {
            logDir = Paths.get(properties.getDeployDir().trim(), "logs");
        } else if (scriptDir != null) {
            logDir = scriptDir.resolve("logs");
        } else {
            logDir = Paths.get("logs");
        }
        Files.createDirectories(logDir);
        Path logFile = logDir.resolve("activate-" + System.currentTimeMillis() + ".log");

        String bash = StringUtils.hasText(properties.getBashPath()) ? properties.getBashPath() : "/bin/bash";
        List<String> cmd = new ArrayList<>();
        cmd.add(bash);
        cmd.add(scriptPath);
        if (subArgs != null) {
            cmd.addAll(Arrays.asList(subArgs));
        }

        ProcessBuilder pb = new ProcessBuilder(cmd);
        if (StringUtils.hasText(properties.getDeployDir())) {
            pb.environment().put("DEPLOY_DIR", properties.getDeployDir().trim());
            pb.directory(new java.io.File(properties.getDeployDir().trim()));
        }
        if (StringUtils.hasText(properties.getAgentDir())) {
            pb.environment().put("AGENT_DIR", properties.getAgentDir().trim());
        }
        pb.redirectOutput(logFile.toFile());
        pb.redirectError(logFile.toFile());
        pb.start();
        // 不 wait：activate 会杀本进程，必须先返回 pending，由前端轮询后再发私信
        log.info("deploy-control detached linux: {} log={}", String.join(" ", subArgs), logFile);
    }

    boolean isLocalMode() {
        return !isSshMode();
    }

    private boolean isSshMode() {
        String mode = properties.getMode() == null ? "local" : properties.getMode().trim().toLowerCase(Locale.ROOT);
        return "ssh".equals(mode);
    }

    private List<String> buildLocalCommand(String scriptPath, String... subArgs) {
        List<String> cmd = new ArrayList<>();
        if (scriptPath.toLowerCase(Locale.ROOT).endsWith(".ps1")) {
            cmd.add("powershell");
            cmd.add("-NoProfile");
            cmd.add("-ExecutionPolicy");
            cmd.add("Bypass");
            cmd.add("-File");
            cmd.add(scriptPath);
            if (subArgs.length > 0) {
                cmd.add(subArgs[0]);
                for (int i = 1; i < subArgs.length; i++) {
                    cmd.add(subArgs[i]);
                }
            }
            return cmd;
        }
        String bash = StringUtils.hasText(properties.getBashPath()) ? properties.getBashPath() : "/bin/bash";
        cmd.add(bash);
        cmd.add(scriptPath);
        cmd.addAll(Arrays.asList(subArgs));
        return cmd;
    }

    private List<String> buildSshCommand(String scriptPath, String... subArgs) {
        if (!StringUtils.hasText(effectiveSshHost)) {
            throw new IllegalStateException("deploy.version.mode=ssh 但未配置 ssh-host");
        }
        String user = StringUtils.hasText(effectiveSshUser) ? effectiveSshUser.trim() : "l";
        String remote = buildRemoteShell(scriptPath, subArgs);

        List<String> cmd = new ArrayList<>();
        cmd.add("ssh");
        if (StringUtils.hasText(effectiveSshKeyPath)) {
            cmd.add("-i");
            cmd.add(effectiveSshKeyPath.trim());
            cmd.add("-o");
            cmd.add("BatchMode=yes");
        }
        cmd.add("-o");
        cmd.add("StrictHostKeyChecking=accept-new");
        cmd.add(user + "@" + effectiveSshHost.trim());
        cmd.add(remote);
        return cmd;
    }

    private String buildRemoteShell(String scriptPath, String... subArgs) {
        StringBuilder sb = new StringBuilder();
        sb.append("export DEPLOY_DIR=").append(shellQuote(properties.getDeployDir()));
        sb.append(" AGENT_DIR=").append(shellQuote(properties.getAgentDir()));
        sb.append(" && ");
        String bash = StringUtils.hasText(properties.getBashPath()) ? properties.getBashPath() : "/bin/bash";
        sb.append(bash).append(' ').append(shellQuote(scriptPath));
        for (String arg : subArgs) {
            sb.append(' ').append(shellQuote(arg == null ? "" : arg));
        }
        return sb.toString();
    }

    private static String shellQuote(String value) {
        if (value == null) {
            return "''";
        }
        return "'" + value.replace("'", "'\\''") + "'";
    }

    private static boolean isWindows() {
        String os = System.getProperty("os.name", "");
        return os.toLowerCase(Locale.ROOT).contains("win");
    }

    private static String readAll(InputStream in) throws Exception {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        int n;
        while ((n = in.read(chunk)) >= 0) {
            buf.write(chunk, 0, n);
        }
        return buf.toString(StandardCharsets.UTF_8);
    }
}
