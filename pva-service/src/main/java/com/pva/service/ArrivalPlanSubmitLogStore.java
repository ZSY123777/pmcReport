package com.pva.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pva.util.PvaDateTimes;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 到料计划提交记录：每次成功写回总表记一笔，含谁、何时、哪一行哪一格从什么改成什么。
 *
 * <p>落盘在存档目录 {@code submit-log/{id}.json}。打开页面展开文件时读取。
 * 功能上线前的历史保存，会按 versions/ 备份补一版（操作人可能为空）。</p>
 */
@Slf4j
@Service
public class ArrivalPlanSubmitLogStore {

    private static final String SUBDIR = "submit-log";
    private static final int MAX_ITEMS = 200;

    @Value("${pva.arrival-plan-archive.directory:./data/arrival-plan-archive}")
    private String directory;

    @Autowired
    private ArrivalPlanArchiveStore store;

    @Autowired
    private ArrivalPlanSheetCacheStore sheetCache;

    private final ObjectMapper mapper = new ObjectMapper();

    public synchronized void append(String archiveId, String actor, String source, String type,
                                    int written, int insertedRows, String backup,
                                    List<Map<String, Object>> changes) {
        try {
            Map<String, Object> root = readRoot(archiveId);
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> items = (List<Map<String, Object>>) root.get("items");
            if (items == null) {
                items = new ArrayList<Map<String, Object>>();
            }
            Map<String, Object> item = new LinkedHashMap<String, Object>();
            long now = System.currentTimeMillis();
            item.put("id", UUID.randomUUID().toString().replace("-", ""));
            item.put("at", now);
            item.put("atText", formatAt(now));
            item.put("actor", actor == null ? "" : actor);
            item.put("source", source == null ? "" : source);
            item.put("type", type == null ? "" : type);
            item.put("written", written);
            item.put("insertedRows", insertedRows);
            item.put("backup", backup == null ? "" : backup);
            List<Map<String, Object>> clipped = clip(changes);
            item.put("changeCount", changes == null ? 0 : changes.size());
            item.put("truncated", changes != null && changes.size() > clipped.size());
            item.put("changes", clipped);
            items.add(0, item);
            while (items.size() > MAX_ITEMS) {
                items.remove(items.size() - 1);
            }
            root.put("items", items);
            writeRoot(archiveId, root);
        } catch (Exception e) {
            log.warn("提交记录落盘失败 id={}: {}", archiveId, e.getMessage());
        }
    }

    public synchronized List<Map<String, Object>> list(String archiveId) {
        try {
            Map<String, Object> root = readRoot(archiveId);
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> items = (List<Map<String, Object>>) root.get("items");
            if (items != null) {
                return items;
            }
            return new ArrayList<Map<String, Object>>();
        } catch (Exception e) {
            log.warn("读取提交记录失败 id={}: {}", archiveId, e.getMessage());
            return new ArrayList<Map<String, Object>>();
        }
    }

    public synchronized void drop(String archiveId) {
        try {
            Files.deleteIfExists(fileFor(archiveId));
        } catch (Exception e) {
            log.warn("删除提交记录失败 id={}: {}", archiveId, e.getMessage());
        }
    }

    List<Map<String, Object>> rebuildFromVersions(String archiveId) {
        List<Map<String, Object>> items = new ArrayList<Map<String, Object>>();
        try {
            List<String> newestFirst = sheetCache.listVersions(archiveId);
            if (newestFirst == null || newestFirst.isEmpty()) {
                return items;
            }
            List<String> oldestFirst = new ArrayList<String>(newestFirst);
            java.util.Collections.reverse(oldestFirst);
            byte[] current = store.read(archiveId).getData();
            List<byte[]> states = new ArrayList<byte[]>();
            List<String> stamps = new ArrayList<String>();
            for (String name : oldestFirst) {
                byte[] bak = sheetCache.readVersion(archiveId, name);
                if (bak == null || bak.length == 0) {
                    continue;
                }
                states.add(bak);
                stamps.add(stampOf(name));
            }
            states.add(current);
            stamps.add("");
            for (int i = 1; i < states.size(); i++) {
                List<Map<String, Object>> changes =
                        ArrivalPlanWorkbookDiff.diff(states.get(i - 1), states.get(i));
                Map<String, Object> item = new LinkedHashMap<String, Object>();
                String stamp = stamps.get(i - 1);
                item.put("id", "hist-" + i);
                item.put("at", parseStamp(stamp));
                item.put("atText", stamp.isEmpty() ? "" : stampToText(stamp));
                item.put("actor", "");
                item.put("source", "history");
                item.put("type", "history");
                item.put("written", changes.size());
                item.put("insertedRows", 0);
                item.put("backup", oldestFirst.size() >= i ? oldestFirst.get(i - 1) : "");
                item.put("changeCount", changes.size());
                item.put("truncated", changes.size() >= ArrivalPlanWorkbookDiff.MAX_CHANGES);
                item.put("changes", clip(changes));
                items.add(0, item);
            }
        } catch (Exception e) {
            log.warn("按版本备份重建提交记录失败 id={}: {}", archiveId, e.getMessage());
        }
        return items;
    }

    private static List<Map<String, Object>> clip(List<Map<String, Object>> changes) {
        if (changes == null || changes.isEmpty()) {
            return new ArrayList<Map<String, Object>>();
        }
        if (changes.size() <= ArrivalPlanWorkbookDiff.MAX_CHANGES) {
            return new ArrayList<Map<String, Object>>(changes);
        }
        return new ArrayList<Map<String, Object>>(
                changes.subList(0, ArrivalPlanWorkbookDiff.MAX_CHANGES));
    }

    private Map<String, Object> readRoot(String archiveId) throws IOException {
        Path path = fileFor(archiveId);
        if (!Files.isRegularFile(path)) {
            Map<String, Object> empty = new LinkedHashMap<String, Object>();
            empty.put("items", new ArrayList<Map<String, Object>>());
            return empty;
        }
        return mapper.readValue(path.toFile(), new TypeReference<LinkedHashMap<String, Object>>() {});
    }

    private void writeRoot(String archiveId, Map<String, Object> root) throws IOException {
        Files.createDirectories(baseDir());
        Path target = fileFor(archiveId);
        Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
        mapper.writerWithDefaultPrettyPrinter().writeValue(tmp.toFile(), root);
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
    }

    private Path baseDir() {
        return Paths.get(directory).resolve(SUBDIR);
    }

    private Path fileFor(String archiveId) {
        String id = archiveId == null ? "" : archiveId.trim();
        if (id.isEmpty() || id.contains("..") || id.contains("/") || id.contains("\\")) {
            throw new IllegalArgumentException("存档 id 不合法");
        }
        return baseDir().resolve(id + ".json");
    }

    private static String formatAt(long ms) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), PvaDateTimes.BEIJING)
                .format(PvaDateTimes.DATETIME);
    }

    private static String stampOf(String fileName) {
        if (fileName == null) {
            return "";
        }
        int p = fileName.indexOf("__");
        if (p < 0) {
            return "";
        }
        String rest = fileName.substring(p + 2);
        if (rest.endsWith(".xlsx")) {
            rest = rest.substring(0, rest.length() - 5);
        }
        return rest;
    }

    private static String stampToText(String stamp) {
        // 20261229-150251 → 2026-12-29 15:02:51
        if (stamp == null || stamp.length() < 15) {
            return stamp == null ? "" : stamp;
        }
        try {
            return stamp.substring(0, 4) + "-" + stamp.substring(4, 6) + "-" + stamp.substring(6, 8)
                    + " " + stamp.substring(9, 11) + ":" + stamp.substring(11, 13) + ":"
                    + stamp.substring(13, 15);
        } catch (Exception e) {
            return stamp;
        }
    }

    private static long parseStamp(String stamp) {
        try {
            String text = stampToText(stamp);
            if (text.length() < 19) {
                return 0L;
            }
            LocalDateTime t = LocalDateTime.parse(text, PvaDateTimes.DATETIME);
            return t.atZone(ZoneId.of("Asia/Shanghai")).toInstant().toEpochMilli();
        } catch (Exception e) {
            return 0L;
        }
    }
}
