package com.poi.deploy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/** releases/ 目录保留策略：默认只留最近 N 个版本，当前运行/上次成功始终保留。 */
public final class DeployReleaseRetention {

    private DeployReleaseRetention() {
    }

    public static List<String> prune(Path deployRoot, int keep, ObjectMapper objectMapper) throws IOException {
        if (keep < 1) {
            keep = 10;
        }
        Path releasesDir = deployRoot.resolve("releases");
        if (!Files.isDirectory(releasesDir)) {
            return new ArrayList<String>();
        }

        Set<String> protect = new HashSet<>();
        String active = readText(deployRoot.resolve("active-version.txt"));
        String lastOk = readText(deployRoot.resolve("last-success-version.txt"));
        if (StringUtils.hasText(active)) {
            protect.add(active.trim());
        }
        if (StringUtils.hasText(lastOk)) {
            protect.add(lastOk.trim());
        }

        List<ReleaseRow> rows = new ArrayList<>();
        try (Stream<Path> stream = Files.list(releasesDir)) {
            stream.filter(Files::isDirectory).forEach(dir -> {
                String version = dir.getFileName().toString();
                rows.add(new ReleaseRow(version, dir, readBuiltAt(dir, objectMapper), lastModifiedMillis(dir)));
            });
        }

        rows.sort((a, b) -> DeployReleaseOrder.compareNewestFirst(
                a.getBuiltAt(), a.getFallbackEpoch(), a.getVersion(),
                b.getBuiltAt(), b.getFallbackEpoch(), b.getVersion()));

        Set<String> keepSet = new HashSet<>();
        for (int i = 0; i < rows.size() && i < keep; i++) {
            keepSet.add(rows.get(i).getVersion());
        }
        keepSet.addAll(protect);

        List<String> removed = new ArrayList<>();
        for (ReleaseRow row : rows) {
            if (keepSet.contains(row.getVersion())) {
                continue;
            }
            deleteRecursive(row.getPath());
            removed.add(row.getVersion());
        }

        if (!removed.isEmpty()) {
            removeLabels(deployRoot.resolve("deploy-version-labels.json"), removed, objectMapper);
        }
        return removed;
    }

    private static String readBuiltAt(Path releaseDir, ObjectMapper objectMapper) {
        Path manifest = releaseDir.resolve("manifest.json");
        if (!Files.isRegularFile(manifest)) {
            return "";
        }
        try {
            JsonNode node = objectMapper.readTree(manifest.toFile());
            JsonNode builtAt = node.get("builtAt");
            if (builtAt != null && !builtAt.isNull() && StringUtils.hasText(builtAt.asText())) {
                return builtAt.asText();
            }
        } catch (Exception ignored) {
        }
        return "";
    }

    private static long lastModifiedMillis(Path path) {
        try {
            return Files.getLastModifiedTime(path).toMillis();
        } catch (IOException e) {
            return 0L;
        }
    }

    @SuppressWarnings("unchecked")
    private static void removeLabels(Path labelsFile, List<String> versions, ObjectMapper objectMapper)
            throws IOException {
        if (!Files.isRegularFile(labelsFile)) {
            return;
        }
        Map<String, Object> labels = objectMapper.readValue(labelsFile.toFile(), Map.class);
        if (labels == null) {
            return;
        }
        boolean changed = false;
        for (String version : versions) {
            if (labels.remove(version) != null) {
                changed = true;
            }
        }
        if (changed) {
            objectMapper.writerWithDefaultPrettyPrinter().writeValue(labelsFile.toFile(), labels);
        }
    }

    private static void deleteRecursive(Path dir) throws IOException {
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

    private static String readText(Path path) {
        if (!Files.isRegularFile(path)) {
            return "";
        }
        try {
            return Files.readString(path).trim();
        } catch (IOException e) {
            return "";
        }
    }

    private static final class ReleaseRow {
        private final String version;
        private final Path path;
        private final String builtAt;
        private final long fallbackEpoch;

        ReleaseRow(String version, Path path, String builtAt, long fallbackEpoch) {
            this.version = version;
            this.path = path;
            this.builtAt = builtAt;
            this.fallbackEpoch = fallbackEpoch;
        }

        String getVersion() {
            return version;
        }

        Path getPath() {
            return path;
        }

        String getBuiltAt() {
            return builtAt;
        }

        long getFallbackEpoch() {
            return fallbackEpoch;
        }
    }
}
