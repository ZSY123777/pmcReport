package com.poi.deploy;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.poi.config.DeployVersionProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Windows 本地开发：直接读 .local-deploy 文件 + Agent 健康检查，避免每次 API 冷启动 PowerShell（约 4–6s）。
 */
@Slf4j
@Component
public class LocalDeployVersionReader {

    private static final int HEALTH_TIMEOUT_MS = 2000;

    @Autowired
    private DeployVersionProperties properties;

    @Autowired
    private ObjectMapper objectMapper;

    public boolean isEnabled() {
        if (!isLocalMode() || !isWindows()) {
            return false;
        }
        String script = properties.getControlScript();
        if (StringUtils.hasText(script) && script.toLowerCase(Locale.ROOT).endsWith(".ps1")) {
            return Files.isDirectory(deployRoot());
        }
        return false;
    }

    /** 版本列表 + Agent 版本 + 健康检查（供 overview 一次返回） */
    public Map<String, Object> buildFullOverview() {
        Map<String, Object> out = buildListPayload();
        out.putAll(buildStatusExtras());
        return out;
    }

    public Map<String, Object> buildListPayload() {
        Path root = deployRoot();
        String active = readText(root.resolve("active-version.txt"));
        String lastOk = readText(root.resolve("last-success-version.txt"));
        Map<String, Map<String, Object>> labels = readLabels(root.resolve("deploy-version-labels.json"));
        List<Map<String, Object>> releases = listReleases(root, active, lastOk, labels);
        List<Map<String, Object>> jobs = readJobs(root.resolve("deploy-jobs.json"));

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("activeVersion", active);
        out.put("lastSuccessVersion", lastOk);
        out.put("releases", releases);
        out.put("recentJobs", jobs.stream().limit(20).collect(Collectors.toList()));
        out.put("agentDeployVersion", readAgentDeployVersion());
        out.put("environment", "local-windows");
        return out;
    }

    public Map<String, Object> buildStatusPayload() {
        Path root = deployRoot();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("activeVersion", readText(root.resolve("active-version.txt")));
        out.put("lastSuccessVersion", readText(root.resolve("last-success-version.txt")));
        out.putAll(buildStatusExtras());
        out.put("environment", "local-windows");
        return out;
    }

    public List<String> pruneOldReleases(String operator) {
        try {
            int keep = properties.getRetentionCount() > 0 ? properties.getRetentionCount() : 10;
            List<String> removed = DeployReleaseRetention.prune(deployRoot(), keep, objectMapper);
            if (!removed.isEmpty()) {
                appendJob("prune", "", "ok", operator, "removed: " + String.join(", ", removed));
            }
            return removed;
        } catch (IOException e) {
            throw new IllegalStateException("清理旧版本失败: " + e.getMessage(), e);
        }
    }

    public void deleteVersion(String version, String operator) {
        DeployVersionIdFormat.requireValid(version);
        Path rel = deployRoot().resolve("releases").resolve(version);
        if (!Files.isDirectory(rel)) {
            throw new IllegalArgumentException("版本不存在: " + version);
        }
        try {
            deleteRecursive(rel);
        } catch (IOException e) {
            throw new IllegalStateException("删除版本目录失败: " + e.getMessage(), e);
        }
        removeVersionLabel(version);
        clearVersionPointerIfMatch(version);
        appendJob("delete", version, "ok", operator, "");
    }

    public void activateVersion(String version, boolean agentOnly, String operator) {
        DeployVersionIdFormat.requireValid(version);
        Path root = deployRoot();
        Path rel = root.resolve("releases").resolve(version);
        if (!Files.isDirectory(rel)) {
            throw new IllegalArgumentException("版本不存在: " + version);
        }
        appendJob("activate", version, "running", operator, "");
        try {
            Path agentVer = rel.resolve("agent-version.json");
            if (Files.isRegularFile(agentVer)) {
                Files.copy(agentVer, agentRoot().resolve("DEPLOY_VERSION.json"),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            if (!agentOnly) {
                Path manifest = rel.resolve("manifest.json");
                if (Files.isRegularFile(manifest)) {
                    Files.copy(manifest, root.resolve("deploy.version.json"),
                            java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
                Path jarDir = root.resolve("jar");
                try (Stream<Path> stream = Files.list(rel)) {
                    java.util.Optional<Path> jar = stream
                            .filter(p -> p.getFileName().toString().endsWith(".jar"))
                            .findFirst();
                    if (jar.isPresent()) {
                        Files.createDirectories(jarDir);
                        Files.copy(jar.get(), jarDir.resolve("poi-service.jar.new"),
                                java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    }
                }
            }
            writeText(root.resolve("active-version.txt"), version);
            appendJob("activate", version, "ok", operator, "completed");
        } catch (IOException e) {
            throw new IllegalStateException("切换版本失败: " + e.getMessage(), e);
        }
    }

    public void markSuccess(String version, String operator) {
        if (!StringUtils.hasText(version)) {
            version = readText(deployRoot().resolve("active-version.txt"));
        }
        DeployVersionIdFormat.requireValid(version);
        Path rel = deployRoot().resolve("releases").resolve(version);
        if (!Files.isDirectory(rel)) {
            throw new IllegalArgumentException("版本不存在: " + version);
        }
        writeText(deployRoot().resolve("last-success-version.txt"), version);
        setVersionLabel(version, "success", operator);
        appendJob("mark-success", version, "ok", operator, "");
    }

    public void markFailed(String version, String operator) {
        DeployVersionIdFormat.requireValid(version);
        Path rel = deployRoot().resolve("releases").resolve(version);
        if (!Files.isDirectory(rel)) {
            throw new IllegalArgumentException("版本不存在: " + version);
        }
        setVersionLabel(version, "failed", operator);
        if (version.equals(readText(deployRoot().resolve("last-success-version.txt")))) {
            writeText(deployRoot().resolve("last-success-version.txt"), "");
        }
        appendJob("mark-failed", version, "ok", operator, "");
    }

    private Map<String, Object> buildStatusExtras() {
        Path root = deployRoot();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("manifest", readLiveManifest(root.resolve("deploy.version.json")));
        AgentPorts ports = readAgentPorts();
        out.put("agentHealth", fetchHealth("http://127.0.0.1:" + ports.agentPort + "/health"));
        out.put("executorHealth", fetchHealth("http://127.0.0.1:" + ports.executorPort + "/health"));
        return out;
    }

    private List<Map<String, Object>> listReleases(Path root, String active, String lastOk,
                                                   Map<String, Map<String, Object>> labels) {
        Path releasesDir = root.resolve("releases");
        if (!Files.isDirectory(releasesDir)) {
            return Collections.emptyList();
        }
        List<Path> dirs = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(releasesDir)) {
            for (Path p : stream) {
                if (Files.isDirectory(p)) {
                    dirs.add(p);
                }
            }
        } catch (IOException e) {
            log.warn("读取 releases 目录失败: {}", e.getMessage());
            return Collections.emptyList();
        }
        dirs.sort((a, b) -> DeployReleaseOrder.compareNewestFirst(
                readManifestMeta(a.resolve("manifest.json")).get("builtAt"),
                lastModifiedMillis(a),
                a.getFileName().toString(),
                readManifestMeta(b.resolve("manifest.json")).get("builtAt"),
                lastModifiedMillis(b),
                b.getFileName().toString()));
        List<Map<String, Object>> items = new ArrayList<>();
        for (Path dir : dirs) {
            String ver = dir.getFileName().toString();
            Map<String, String> meta = readManifestMeta(dir.resolve("manifest.json"));
            String markStatus = "";
            Map<String, Object> label = labels.get(ver);
            if (label != null && label.get("status") != null) {
                markStatus = String.valueOf(label.get("status"));
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("version", ver);
            row.put("builtAt", meta.get("builtAt"));
            row.put("gitCommit", meta.get("gitCommit"));
            row.put("builtBy", meta.get("builtBy"));
            if (meta.containsKey("gitFilesUploaded")) {
                row.put("gitFilesUploaded", "true".equalsIgnoreCase(meta.get("gitFilesUploaded")));
            }
            row.put("hasAgent", Files.exists(dir.resolve("desktop-agent.tgz")));
            row.put("hasFrontend", Files.exists(dir.resolve("dist.zip")));
            row.put("hasBackend", hasJar(dir));
            row.put("isActive", ver.equals(active));
            row.put("isLastSuccess", ver.equals(lastOk));
            row.put("markStatus", markStatus);
            items.add(row);
        }
        return items;
    }

    private static long lastModifiedMillis(Path path) {
        try {
            return Files.getLastModifiedTime(path).toMillis();
        } catch (IOException e) {
            return 0L;
        }
    }

    private static boolean hasJar(Path dir) {
        try (Stream<Path> s = Files.list(dir)) {
            return s.anyMatch(p -> p.getFileName().toString().endsWith(".jar"));
        } catch (IOException e) {
            return false;
        }
    }

    private Map<String, String> readManifestMeta(Path manifest) {
        Map<String, String> meta = new LinkedHashMap<>();
        if (!Files.isRegularFile(manifest)) {
            return meta;
        }
        try {
            JsonNode node = objectMapper.readTree(manifest.toFile());
            putIfPresent(meta, "builtAt", node.get("builtAt"));
            putIfPresent(meta, "gitCommit", node.get("gitCommit"));
            putIfPresent(meta, "builtBy", node.get("builtBy"));
            if (node.has("gitFilesUploaded") && !node.get("gitFilesUploaded").isNull()) {
                meta.put("gitFilesUploaded", node.get("gitFilesUploaded").asBoolean() ? "true" : "false");
            }
        } catch (Exception ignored) {
        }
        return meta;
    }

    private Map<String, Object> readLiveManifest(Path manifest) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (!Files.isRegularFile(manifest)) {
            return out;
        }
        try {
            JsonNode node = objectMapper.readTree(manifest.toFile());
            putObjIfPresent(out, "version", node.get("version"));
            putObjIfPresent(out, "builtAt", node.get("builtAt"));
            putObjIfPresent(out, "gitCommit", node.get("gitCommit"));
        } catch (Exception ignored) {
        }
        return out;
    }

    private Map<String, Object> readAgentDeployVersion() {
        Path json = agentRoot().resolve("DEPLOY_VERSION.json");
        if (Files.isRegularFile(json)) {
            try {
                JsonNode node = objectMapper.readTree(json.toFile());
                Map<String, Object> out = new LinkedHashMap<>();
                putObjIfPresent(out, "version", node.get("version"));
                putObjIfPresent(out, "builtAt", node.get("builtAt"));
                putObjIfPresent(out, "gitCommit", node.get("gitCommit"));
                putObjIfPresent(out, "gitBranch", node.get("gitBranch"));
                return out;
            } catch (Exception ignored) {
            }
        }
        AgentPorts ports = readAgentPorts();
        Map<String, Object> health = fetchHealth("http://127.0.0.1:" + ports.agentPort + "/health");
        Object deployVersion = health.get("deployVersion");
        if (deployVersion != null && StringUtils.hasText(String.valueOf(deployVersion))) {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("version", String.valueOf(deployVersion));
            out.put("source", "health");
            return out;
        }
        return Collections.emptyMap();
    }

    private Map<String, Map<String, Object>> readLabels(Path file) {
        if (!Files.isRegularFile(file)) {
            return Collections.emptyMap();
        }
        try {
            Map<String, Map<String, Object>> raw = objectMapper.readValue(
                    file.toFile(), new TypeReference<Map<String, Map<String, Object>>>() {
                    });
            return raw == null ? Collections.emptyMap() : raw;
        } catch (Exception e) {
            return Collections.emptyMap();
        }
    }

    private List<Map<String, Object>> readJobs(Path file) {
        if (!Files.isRegularFile(file)) {
            return Collections.emptyList();
        }
        try {
            JsonNode root = objectMapper.readTree(file.toFile());
            List<Map<String, Object>> flat = new ArrayList<>();
            flattenJobs(root, flat);
            flat.sort((a, b) -> String.valueOf(b.get("at")).compareTo(String.valueOf(a.get("at"))));
            return flat;
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    @SuppressWarnings("unchecked")
    private void flattenJobs(JsonNode node, List<Map<String, Object>> out) {
        if (node == null || node.isNull()) {
            return;
        }
        if (node.isArray()) {
            for (JsonNode item : node) {
                flattenJobs(item, out);
            }
            return;
        }
        if (node.isObject() && node.has("action")) {
            out.add(objectMapper.convertValue(node, Map.class));
            return;
        }
        if (node.isObject()) {
            node.fields().forEachRemaining(e -> flattenJobs(e.getValue(), out));
        }
    }

    private AgentPorts readAgentPorts() {
        int executor = 18080;
        int agent = 18081;
        Path envFile = agentRoot().resolve(".env");
        if (Files.isRegularFile(envFile)) {
            try {
                for (String line : Files.readAllLines(envFile, StandardCharsets.UTF_8)) {
                    String trimmed = line.trim();
                    if (trimmed.isEmpty() || trimmed.startsWith("#") || !trimmed.contains("=")) {
                        continue;
                    }
                    int idx = trimmed.indexOf('=');
                    String key = trimmed.substring(0, idx).trim();
                    String val = trimmed.substring(idx + 1).trim();
                    if ("EXECUTOR_PORT".equals(key) && StringUtils.hasText(val)) {
                        executor = parsePort(val, executor);
                    } else if ("AGENT_PORT".equals(key) && StringUtils.hasText(val)) {
                        agent = parsePort(val, agent);
                    }
                }
            } catch (IOException ignored) {
            }
        }
        return new AgentPorts(executor, agent);
    }

    private static int parsePort(String val, int fallback) {
        try {
            return Integer.parseInt(val.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private Map<String, Object> fetchHealth(String url) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(HEALTH_TIMEOUT_MS);
            conn.setReadTimeout(HEALTH_TIMEOUT_MS);
            int code = conn.getResponseCode();
            InputStream stream = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
            String body = readUtf8(stream);
            if (code >= 400) {
                Map<String, Object> err = new LinkedHashMap<>();
                err.put("ok", false);
                err.put("error", "HTTP " + code);
                return err;
            }
            if (!StringUtils.hasText(body)) {
                Map<String, Object> ok = new LinkedHashMap<>();
                ok.put("ok", true);
                return ok;
            }
            JsonNode node = objectMapper.readTree(body);
            @SuppressWarnings("unchecked")
            Map<String, Object> map = objectMapper.convertValue(node, Map.class);
            return map;
        } catch (Exception e) {
            Map<String, Object> err = new LinkedHashMap<>();
            err.put("ok", false);
            err.put("error", e.getMessage());
            return err;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static String readUtf8(InputStream stream) throws IOException {
        if (stream == null) {
            return "";
        }
        byte[] buf = new byte[4096];
        StringBuilder sb = new StringBuilder();
        int n;
        while ((n = stream.read(buf)) >= 0) {
            sb.append(new String(buf, 0, n, StandardCharsets.UTF_8));
        }
        stream.close();
        return sb.toString();
    }

    private void deleteRecursive(Path dir) throws IOException {
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            });
        }
    }

    private void removeVersionLabel(String version) {
        Path file = deployRoot().resolve("deploy-version-labels.json");
        Map<String, Map<String, Object>> labels = readLabels(file);
        if (labels.remove(version) != null) {
            writeLabels(file, labels);
        }
    }

    private void setVersionLabel(String version, String status, String operator) {
        Path file = deployRoot().resolve("deploy-version-labels.json");
        Map<String, Map<String, Object>> labels = readLabels(file);
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("status", status);
        entry.put("operator", operator == null ? "" : operator);
        entry.put("at", LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME));
        labels.put(version, entry);
        writeLabels(file, labels);
    }

    private void clearVersionPointerIfMatch(String version) {
        Path active = deployRoot().resolve("active-version.txt");
        Path lastOk = deployRoot().resolve("last-success-version.txt");
        if (version.equals(readText(active))) {
            writeText(active, "");
        }
        if (version.equals(readText(lastOk))) {
            writeText(lastOk, "");
        }
    }

    private void writeLabels(Path file, Map<String, Map<String, Object>> labels) {
        try {
            Files.createDirectories(file.getParent());
            objectMapper.writerWithDefaultPrettyPrinter().writeValue(file.toFile(), labels);
        } catch (IOException e) {
            throw new IllegalStateException("写入 deploy-version-labels.json 失败: " + e.getMessage(), e);
        }
    }

    private void appendJob(String action, String version, String status, String operator, String message) {
        Path file = deployRoot().resolve("deploy-jobs.json");
        List<Map<String, Object>> jobs = new ArrayList<>(readJobs(file));
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("id", UUID.randomUUID().toString().replace("-", ""));
        entry.put("action", action);
        entry.put("version", version);
        entry.put("status", status);
        entry.put("operator", operator == null ? "" : operator);
        entry.put("message", message == null ? "" : message);
        entry.put("at", ZonedDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME));
        jobs.add(0, entry);
        if (jobs.size() > 80) {
            jobs = jobs.subList(0, 80);
        }
        try {
            Files.createDirectories(file.getParent());
            objectMapper.writerWithDefaultPrettyPrinter().writeValue(file.toFile(), jobs);
        } catch (IOException e) {
            throw new IllegalStateException("写入 deploy-jobs.json 失败: " + e.getMessage(), e);
        }
    }

    private void writeText(Path path, String text) {
        try {
            Files.createDirectories(path.getParent());
            Files.writeString(path, text == null ? "" : text, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("写入文件失败: " + path, e);
        }
    }

    private static String readText(Path path) {
        if (!Files.isRegularFile(path)) {
            return "";
        }
        try {
            return Files.readString(path, StandardCharsets.UTF_8).trim();
        } catch (IOException e) {
            return "";
        }
    }

    private Path deployRoot() {
        return Paths.get(properties.getDeployDir().trim());
    }

    private Path agentRoot() {
        return Paths.get(properties.getAgentDir().trim());
    }

    private boolean isLocalMode() {
        String mode = properties.getMode();
        return !StringUtils.hasText(mode) || "local".equalsIgnoreCase(mode.trim());
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }

    private static void putIfPresent(Map<String, String> target, String key, JsonNode node) {
        if (node != null && !node.isNull()) {
            target.put(key, node.asText());
        }
    }

    private static void putObjIfPresent(Map<String, Object> target, String key, JsonNode node) {
        if (node != null && !node.isNull()) {
            target.put(key, node.isValueNode() ? node.asText() : node.toString());
        }
    }

    private static final class AgentPorts {
        final int executorPort;
        final int agentPort;

        AgentPorts(int executorPort, int agentPort) {
            this.executorPort = executorPort;
            this.agentPort = agentPort;
        }
    }
}
