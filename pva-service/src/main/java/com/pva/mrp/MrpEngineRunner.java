package com.pva.mrp;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pva.config.MrpEngineProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 调用 {@code mrp_engine/run_mrp.py}，stdout 解析为单行 JSON。
 */
@Component
public class MrpEngineRunner {

    private static final Logger log = LoggerFactory.getLogger(MrpEngineRunner.class);

    private final MrpEngineProperties props;
    private final ObjectMapper objectMapper;
    private final String dbServer;
    private final String dbName;
    private final String dbUser;
    private final String dbPassword;

    public MrpEngineRunner(
            MrpEngineProperties props,
            ObjectMapper objectMapper,
            @Value("${spring.datasource.url:}") String jdbcUrl,
            @Value("${spring.datasource.username:}") String dbUser,
            @Value("${spring.datasource.password:}") String dbPassword) {
        this.props = props;
        this.objectMapper = objectMapper;
        this.dbUser = dbUser;
        this.dbPassword = dbPassword;
        this.dbServer = parseServer(jdbcUrl);
        this.dbName = parseDatabase(jdbcUrl);
    }

    public Map<String, Object> initSchema() {
        return invoke(Arrays.asList("init-schema"), null, props.getAdminTimeoutMs());
    }

    public Map<String, Object> selfcheck() {
        return invoke(Arrays.asList("selfcheck"), null, props.getAdminTimeoutMs());
    }

    public Map<String, Object> run(Map<String, Object> payload) {
        Path jsonFile = null;
        try {
            jsonFile = Files.createTempFile("mrp-run-", ".json");
            byte[] bytes = objectMapper.writeValueAsBytes(payload);
            Files.write(jsonFile, bytes);
            return invoke(Arrays.asList("run", "--json-file", jsonFile.toString()), null, props.getRunTimeoutMs());
        } catch (Exception e) {
            Map<String, Object> err = new LinkedHashMap<>();
            err.put("ok", false);
            err.put("error", "构造运算参数失败：" + e.getMessage());
            return err;
        } finally {
            if (jsonFile != null) {
                try {
                    Files.deleteIfExists(jsonFile);
                } catch (Exception ignored) {
                    // temp cleanup best-effort
                }
            }
        }
    }

    public Path resolveEngineRoot() {
        String configured = props.getEngineDir();
        if (configured != null && !configured.trim().isEmpty()) {
            Path p = Paths.get(configured.trim()).toAbsolutePath().normalize();
            if (isEngineRoot(p)) {
                return p;
            }
        }
        Path cwd = Paths.get("").toAbsolutePath().normalize();
        Path[] candidates = new Path[]{
                cwd.resolve("mrp_engine"),
                cwd.resolve("pva-service").resolve("mrp_engine"),
                cwd.getParent() != null ? cwd.getParent().resolve("pva-service").resolve("mrp_engine") : null
        };
        for (Path c : candidates) {
            if (c != null && isEngineRoot(c)) {
                return c;
            }
        }
        return cwd.resolve("mrp_engine");
    }

    private static boolean isEngineRoot(Path root) {
        return Files.isRegularFile(root.resolve("run_mrp.py"));
    }

    private Map<String, Object> invoke(List<String> args, Map<String, String> extraEnv, long timeoutMs) {
        Path root = resolveEngineRoot();
        Path script = root.resolve("run_mrp.py");
        if (!Files.isRegularFile(script)) {
            Map<String, Object> err = new LinkedHashMap<>();
            err.put("ok", false);
            err.put("error", "未找到 MRP 引擎：" + script);
            return err;
        }

        List<String> cmd = new ArrayList<>();
        cmd.add(props.getPython());
        cmd.add(script.toString());
        cmd.addAll(args);

        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.directory(root.toFile());
        Map<String, String> env = pb.environment();
        if (dbServer != null && !dbServer.isEmpty()) {
            env.put("MRP_DB_SERVER", dbServer);
            env.put("MRP_DB_NAME", dbName != null ? dbName : "ProjMTR");
            env.put("MRP_DB_USER", dbUser);
            env.put("MRP_DB_PASSWORD", dbPassword);
        }
        if (extraEnv != null) {
            env.putAll(extraEnv);
        }

        try {
            Process proc = pb.start();
            String stdout = readStream(proc.getInputStream());
            String stderr = readStream(proc.getErrorStream());
            boolean finished = proc.waitFor(timeoutMs, TimeUnit.MILLISECONDS);
            if (!finished) {
                proc.destroyForcibly();
                Map<String, Object> err = new LinkedHashMap<>();
                err.put("ok", false);
                err.put("error", "MRP 引擎超时（" + timeoutMs + "ms）");
                return err;
            }
            int code = proc.exitValue();
            Map<String, Object> parsed = parseLastJsonLine(stdout);
            if (parsed.isEmpty()) {
                Map<String, Object> err = new LinkedHashMap<>();
                err.put("ok", false);
                err.put("error", "引擎无 JSON 输出，exit=" + code);
                if (!stderr.isEmpty()) {
                    err.put("stderr", stderr.length() > 2000 ? stderr.substring(stderr.length() - 2000) : stderr);
                }
                return err;
            }
            if (code != 0 && !parsed.containsKey("ok")) {
                parsed.put("ok", false);
            }
            if (!stderr.isEmpty()) {
                log.info("mrp_engine stderr: {}", stderr.length() > 500 ? stderr.substring(0, 500) + "…" : stderr);
            }
            return parsed;
        } catch (Exception e) {
            log.warn("mrp_engine 调用失败: {}", e.getMessage());
            Map<String, Object> err = new LinkedHashMap<>();
            err.put("ok", false);
            err.put("error", e.getMessage());
            return err;
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> parseLastJsonLine(String stdout) {
        if (stdout == null || stdout.trim().isEmpty()) {
            return Collections.emptyMap();
        }
        String[] lines = stdout.split("\r?\n");
        for (int i = lines.length - 1; i >= 0; i--) {
            String line = lines[i].trim();
            if (line.isEmpty() || !line.startsWith("{")) {
                continue;
            }
            try {
                return objectMapper.readValue(line, Map.class);
            } catch (Exception ignored) {
                // try previous line
            }
        }
        return Collections.emptyMap();
    }

    private static String readStream(java.io.InputStream in) throws Exception {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (sb.length() > 0) {
                    sb.append('\n');
                }
                sb.append(line);
            }
        }
        return sb.toString();
    }

    private static String parseServer(String jdbcUrl) {
        if (jdbcUrl == null) {
            return "";
        }
        // jdbc:sqlserver://10.168.0.104:1433;databaseName=ProjMTR;...
        int start = jdbcUrl.indexOf("//");
        if (start < 0) {
            return "";
        }
        int end = jdbcUrl.indexOf(';', start);
        String hostPort = end > start ? jdbcUrl.substring(start + 2, end) : jdbcUrl.substring(start + 2);
        int colon = hostPort.indexOf(':');
        return colon > 0 ? hostPort.substring(0, colon) : hostPort;
    }

    private static String parseDatabase(String jdbcUrl) {
        if (jdbcUrl == null) {
            return "";
        }
        String key = "databaseName=";
        int i = jdbcUrl.indexOf(key);
        if (i < 0) {
            return "";
        }
        int start = i + key.length();
        int end = jdbcUrl.indexOf(';', start);
        return end > start ? jdbcUrl.substring(start, end) : jdbcUrl.substring(start);
    }
}