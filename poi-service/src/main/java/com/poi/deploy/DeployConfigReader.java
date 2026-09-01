package com.poi.deploy;

import lombok.extern.slf4j.Slf4j;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 读取 deploy.config（KEY=VALUE），供本地开发 SSH 参数补全。
 */
@Slf4j
public final class DeployConfigReader {

    private DeployConfigReader() {
    }

    public static Map<String, String> read(String configPath) {
        Map<String, String> out = new HashMap<>();
        if (!StringUtils.hasText(configPath)) {
            return out;
        }
        Path path = Paths.get(configPath.trim());
        if (!Files.isRegularFile(path)) {
            log.warn("deploy.config 不存在: {}", path);
            return out;
        }
        try {
            List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
            for (String raw : lines) {
                String line = raw == null ? "" : raw.trim();
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                int idx = line.indexOf('=');
                if (idx < 1) {
                    continue;
                }
                String key = line.substring(0, idx).trim();
                String val = line.substring(idx + 1).trim();
                out.put(key, val);
            }
        } catch (IOException e) {
            log.warn("读取 deploy.config 失败: {}", e.getMessage());
        }
        return out;
    }
}
