package com.pva.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/**
 * MC 增量文件：每个 MC 一份小 xlsx，谁也只写自己的那份。
 *
 * <p>结构：</p>
 * <ul>
 *   <li>sheet「__MC行」—— 从个人视图追加区整块搬来的行（贴进来的）；</li>
 *   <li>其余 sheet —— MC 导入的 Excel，按 sheet 名原样保存（公式已转值）。</li>
 * </ul>
 *
 * <p>两个人同时保存各写各的文件，不会互相覆盖；合并视图由
 * {@link ArrivalPlanMcMergeService} 按名单把增量叠到基表上。</p>
 */
@Slf4j
@Service
public class ArrivalPlanMcOverlayStore {

    public static final String MC_ROWS_SHEET = "__MC行";
    private static final String ORDER_SUFFIX = ".order";
    private static final AtomicLong ORDER_SEQ = new AtomicLong();

    @Value("${pva.arrival-plan-archive.directory:./data/arrival-plan-archive}")
    private String directory;

    public synchronized void save(String archiveId, String mc, byte[] data) throws IOException {
        Path target = fileFor(archiveId, mc);
        boolean firstSave = !Files.isRegularFile(target);
        Files.createDirectories(target.getParent());
        Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
        Files.write(tmp, data);
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        if (firstSave) {
            // 记录「第一次提交」顺序：合并时先交的人在上面，后交的人接着往下排。
            // 之后同一个人再改，不改变他的位置，避免整表跳动。
            Path order = orderFile(archiveId, mc);
            if (!Files.isRegularFile(order)) {
                long seq = System.currentTimeMillis() * 1_000_000L
                        + (ORDER_SEQ.incrementAndGet() % 1_000_000L);
                Files.write(order, Long.toString(seq).getBytes(StandardCharsets.UTF_8));
            }
        }
    }

    public synchronized byte[] load(String archiveId, String mc) {
        try {
            Path path = fileFor(archiveId, mc);
            if (!Files.isRegularFile(path)) {
                return null;
            }
            return Files.readAllBytes(path);
        } catch (IOException e) {
            log.warn("读取 MC 增量失败 id={} mc={}: {}", archiveId, mc, e.getMessage());
            return null;
        }
    }

    public synchronized boolean exists(String archiveId, String mc) {
        return Files.isRegularFile(fileFor(archiveId, mc));
    }

    public synchronized long mtime(String archiveId, String mc) {
        try {
            Path path = fileFor(archiveId, mc);
            if (!Files.isRegularFile(path)) {
                return 0L;
            }
            return Files.getLastModifiedTime(path).toMillis();
        } catch (Exception e) {
            return 0L;
        }
    }

    /**
     * 有增量的 MC 名单，按首次提交顺序排列（同序时按名字兜底）。
     *
     * <p>合并视图用这个顺序把各人的行往下叠：先填的人在上面，后填的人接在下面。</p>
     */
    public synchronized List<String> listMcs(String archiveId) {
        List<String> out = new ArrayList<String>();
        Path dir = baseDir().resolve(safe(archiveId));
        if (!Files.isDirectory(dir)) {
            return out;
        }
        try (java.util.stream.Stream<Path> s = Files.list(dir)) {
            s.filter(p -> p.getFileName().toString().endsWith(".xlsx"))
                    .map(p -> p.getFileName().toString())
                    .map(n -> n.substring(0, n.length() - ".xlsx".length()))
                    .forEach(out::add);
        } catch (IOException e) {
            log.warn("列出 MC 增量失败 id={}: {}", archiveId, e.getMessage());
        }
        out.sort(new Comparator<String>() {
            @Override
            public int compare(String a, String b) {
                int c = Long.compare(orderOf(archiveId, a), orderOf(archiveId, b));
                return c != 0 ? c : a.compareTo(b);
            }
        });
        return out;
    }

    /** 该存档全部增量的最大修改时间（没有增量返回 0）。 */
    public synchronized long maxMtime(String archiveId) {
        long max = 0L;
        for (String mc : listMcs(archiveId)) {
            max = Math.max(max, mtime(archiveId, mc));
        }
        return max;
    }

    public synchronized void drop(String archiveId, String mc) {
        try {
            Files.deleteIfExists(fileFor(archiveId, mc));
            Files.deleteIfExists(orderFile(archiveId, mc));
        } catch (IOException e) {
            log.warn("删除 MC 增量失败 id={} mc={}: {}", archiveId, mc, e.getMessage());
        }
    }

    public synchronized void dropArchive(String archiveId) {
        try {
            Path dir = baseDir().resolve(safe(archiveId));
            if (!Files.isDirectory(dir)) {
                return;
            }
            try (java.util.stream.Stream<Path> s = Files.list(dir)) {
                s.forEach(p -> {
                    try {
                        Files.deleteIfExists(p);
                    } catch (IOException ignore) {
                        // 清理失败不影响删除
                    }
                });
            }
            Files.deleteIfExists(dir);
        } catch (IOException e) {
            log.warn("清理 MC 增量目录失败 id={}: {}", archiveId, e.getMessage());
        }
    }

    private Path baseDir() {
        return Paths.get(directory).resolve("mc-overlay");
    }

    private Path fileFor(String archiveId, String mc) {
        return baseDir().resolve(safe(archiveId)).resolve(safe(mc) + ".xlsx");
    }

    private Path orderFile(String archiveId, String mc) {
        return baseDir().resolve(safe(archiveId)).resolve(safe(mc) + ORDER_SUFFIX);
    }

    private long orderOf(String archiveId, String mc) {
        try {
            Path order = orderFile(archiveId, mc);
            if (Files.isRegularFile(order)) {
                return Long.parseLong(new String(Files.readAllBytes(order),
                        StandardCharsets.UTF_8).trim());
            }
            Path xlsx = fileFor(archiveId, mc);
            return Files.isRegularFile(xlsx)
                    ? Files.getLastModifiedTime(xlsx).toMillis() : 0L;
        } catch (Exception e) {
            return 0L;
        }
    }

    private static String safe(String raw) {
        String s = raw == null ? "" : raw.trim();
        return s.replaceAll("[\\\\/:*?\"<>|]", "_");
    }
}
