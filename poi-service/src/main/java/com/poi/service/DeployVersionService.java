package com.poi.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.poi.config.DeployVersionProperties;
import com.poi.deploy.LocalDeployVersionReader;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
public class DeployVersionService {

    @Autowired
    private DeployVersionProperties properties;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private DeployVersionCommandRunner commandRunner;

    @Autowired
    private LocalDeployVersionReader localDeployVersionReader;

    public Map<String, Object> overview() {
        if (localDeployVersionReader.isEnabled()) {
            return localDeployVersionReader.buildFullOverview();
        }
        return runJsonCommand("list");
    }

    public Map<String, Object> status() {
        if (localDeployVersionReader.isEnabled()) {
            return localDeployVersionReader.buildStatusPayload();
        }
        return runJsonCommand("status");
    }

    public Map<String, Object> register(String version, String operator, String note) {
        List<String> args = new ArrayList<>();
        args.add("register");
        args.add(version);
        if (StringUtils.hasText(operator)) {
            args.add(operator);
        }
        if (StringUtils.hasText(note)) {
            if (!StringUtils.hasText(operator)) {
                args.add("");
            }
            args.add(note);
        }
        runTextCommand(args.toArray(new String[0]));
        if (localDeployVersionReader.isEnabled()) {
            localDeployVersionReader.pruneOldReleases(operator);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("version", version);
        out.put("registered", true);
        return out;
    }

    public Map<String, Object> activate(String version, boolean agentOnly, String operator) {
        List<String> args = buildActivateArgs(version, agentOnly, operator);
        if (localDeployVersionReader.isEnabled()) {
            commandRunner.runDetached(resolveControlScript(), args.toArray(new String[0]));
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("activated", version);
            out.put("agentOnly", agentOnly);
            out.put("pending", true);
            out.put("message", "切换已提交，正在同步文件并重启前后端与 Agent（约 1–3 分钟）");
            return out;
        }
        runTextCommand(args.toArray(new String[0]));
        Map<String, Object> out = overview();
        out.put("activated", version);
        out.put("agentOnly", agentOnly);
        return out;
    }

    public Map<String, Object> rollbackLastSuccess(String operator) {
        if (localDeployVersionReader.isEnabled()) {
            List<String> args = new ArrayList<>();
            args.add("rollback-last-success");
            if (StringUtils.hasText(operator)) {
                args.add(operator);
            }
            commandRunner.runDetached(resolveControlScript(), args.toArray(new String[0]));
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("rolledBack", true);
            out.put("pending", true);
            out.put("message", "回滚已提交，正在重启前后端与 Agent（约 1–3 分钟）");
            return out;
        }
        List<String> args = new ArrayList<>();
        args.add("rollback-last-success");
        if (StringUtils.hasText(operator)) {
            args.add(operator);
        }
        runTextCommand(args.toArray(new String[0]));
        Map<String, Object> out = overview();
        out.put("rolledBack", true);
        return out;
    }

    private List<String> buildActivateArgs(String version, boolean agentOnly, String operator) {
        List<String> args = new ArrayList<>();
        args.add("activate");
        args.add(version);
        if (agentOnly) {
            args.add("--agent-only");
        }
        if (StringUtils.hasText(operator)) {
            args.add(operator);
        }
        return args;
    }

    public Map<String, Object> markSuccess(String version, String operator) {
        if (localDeployVersionReader.isEnabled()) {
            localDeployVersionReader.markSuccess(version, operator);
            Map<String, Object> out = overview();
            out.put("markedSuccess", version);
            return out;
        }
        List<String> args = buildVersionOpArgs("mark-success", version, operator);
        runTextCommand(args.toArray(new String[0]));
        Map<String, Object> out = overview();
        out.put("markedSuccess", version);
        return out;
    }

    public Map<String, Object> markFailed(String version, String operator) {
        if (localDeployVersionReader.isEnabled()) {
            localDeployVersionReader.markFailed(version, operator);
            Map<String, Object> out = overview();
            out.put("markedFailed", version);
            return out;
        }
        List<String> args = buildVersionOpArgs("mark-failed", version, operator);
        runTextCommand(args.toArray(new String[0]));
        Map<String, Object> out = overview();
        out.put("markedFailed", version);
        return out;
    }

    public Map<String, Object> deleteVersion(String version, String operator) {
        if (localDeployVersionReader.isEnabled()) {
            localDeployVersionReader.deleteVersion(version, operator);
            Map<String, Object> out = overview();
            out.put("deleted", version);
            return out;
        }
        List<String> args = buildVersionOpArgs("delete", version, operator);
        runTextCommand(args.toArray(new String[0]));
        Map<String, Object> out = overview();
        out.put("deleted", version);
        return out;
    }

    private List<String> buildVersionOpArgs(String action, String version, String operator) {
        if (!StringUtils.hasText(version)) {
            throw new IllegalArgumentException("version 不能为空");
        }
        List<String> args = new ArrayList<>();
        args.add(action);
        args.add(version.trim());
        if (StringUtils.hasText(operator)) {
            args.add(operator);
        }
        return args;
    }

    private String resolveControlScript() {
        if (StringUtils.hasText(properties.getControlScript())) {
            return properties.getControlScript().trim();
        }
        String base = properties.getDeployDir();
        if (!StringUtils.hasText(base)) {
            throw new IllegalStateException("deploy.version.deploy-dir 未配置");
        }
        boolean windows = System.getProperty("os.name", "").toLowerCase().contains("win");
        if (windows) {
            return base.replaceAll("[/\\\\]+$", "") + "/scripts/deploy-control.ps1";
        }
        return base.replaceAll("/+$", "") + "/scripts/deploy-control.sh";
    }

    private Map<String, Object> runJsonCommand(String... subArgs) {
        String text = runTextCommand(subArgs);
        String trimmed = text == null ? "" : text.trim();
        if (!StringUtils.hasText(trimmed)) {
            return new LinkedHashMap<>();
        }
        try {
            return objectMapper.readValue(trimmed, new TypeReference<Map<String, Object>>() {
            });
        } catch (Exception e) {
            throw new IllegalStateException("解析 deploy-control 输出失败: " + trimmed, e);
        }
    }

    private String runTextCommand(String... subArgs) {
        return commandRunner.run(resolveControlScript(), subArgs);
    }
}
