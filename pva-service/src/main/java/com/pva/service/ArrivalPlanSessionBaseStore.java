package com.pva.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * 打开编辑器时的视图快照。管理员保存时用它判断「相对打开时改了哪些格」，
 * 再把这些格写回当前总表，避免用打开时的旧整表覆盖别人刚保存的行。
 */
@Slf4j
@Service
public class ArrivalPlanSessionBaseStore {

    private static final String SUBDIR = "session-base";

    @Value("${pva.arrival-plan-archive.directory:./data/arrival-plan-archive}")
    private String directory;

    public void save(String archiveId, String viewer, boolean seeAll, byte[] data) {
        if (data == null || data.length == 0) {
            return;
        }
        try {
            Path dir = baseDir();
            Files.createDirectories(dir);
            Files.write(fileFor(archiveId, viewer, seeAll), data);
        } catch (Exception e) {
            log.warn("保存打开时基线失败 id={} viewer={}: {}", archiveId, viewer, e.getMessage());
        }
    }

    public byte[] load(String archiveId, String viewer, boolean seeAll) {
        try {
            Path path = fileFor(archiveId, viewer, seeAll);
            if (!Files.isRegularFile(path)) {
                return null;
            }
            return Files.readAllBytes(path);
        } catch (Exception e) {
            log.warn("读取打开时基线失败 id={} viewer={}: {}", archiveId, viewer, e.getMessage());
            return null;
        }
    }

    public void dropArchive(String archiveId) {
        try {
            Path dir = baseDir();
            if (!Files.isDirectory(dir)) {
                return;
            }
            String prefix = safe(archiveId) + "__";
            try (java.util.stream.Stream<Path> s = Files.list(dir)) {
                s.filter(p -> p.getFileName().toString().startsWith(prefix))
                        .forEach(p -> {
                            try {
                                Files.deleteIfExists(p);
                            } catch (Exception ignore) {
                                // 清理失败不影响删除存档
                            }
                        });
            }
        } catch (Exception e) {
            log.warn("清理打开时基线失败 id={}: {}", archiveId, e.getMessage());
        }
    }

    private Path baseDir() {
        return Paths.get(directory).resolve(SUBDIR);
    }

    private Path fileFor(String archiveId, String viewer, boolean seeAll) {
        String who = ArrivalPlanArchiveFilter.plainName(viewer);
        if (who.isEmpty()) {
            who = "unknown";
        }
        String scope = seeAll ? "all" : "mine";
        return baseDir().resolve(safe(archiveId) + "__" + safe(who) + "__" + scope + ".xlsx");
    }

    private static String safe(String raw) {
        String s = raw == null ? "" : raw.trim();
        return s.replaceAll("[\\\\/:*?\"<>|]", "_");
    }
}
