package com.pva.service;

import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 到料计划 · Sheet 级释放权限。
 *
 * <p>需求是「把 Excel 里指定的 Sheet 释放给指定采购」：同一个人可能看 A 表不看 B 表，
 * 不同人看同一份文件的不同 Sheet。所以权限不能只挂在文件上，必须是
 * <b>存档 id → 人 → 允许的 sheet 名单</b> 三层。</p>
 *
 * <p>存储结构（data/arrival-plan-archive/permissions.json）：</p>
 * <pre>
 * {
 *   "&lt;archiveId&gt;": {
 *     "梁明伟": ["RD瓶颈（汇总)", "RD瓶颈汇总-CW"],
 *     "徐敏":   ["RD瓶颈（DSP TIA Drv)"]
 *   }
 * }
 * </pre>
 *
 * <p>没有配条目的人看不到这份存档的任何 Sheet；管理员不受限制。</p>
 */
@Slf4j
@Service
public class ArrivalPlanSheetPermissionStore {

    private static final String DEFAULT_FILE = "permissions.json";

    @Value("${pva.arrival-plan-archive.directory:./data/arrival-plan-archive}")
    private String directory;

    @Value("${pva.arrival-plan-archive.permissions-file:" + DEFAULT_FILE + "}")
    private String permissionsFile;

    private final ObjectMapper mapper = new ObjectMapper();

    private Path baseDir() {
        return Paths.get(directory).toAbsolutePath().normalize();
    }

    private Path file() {
        return baseDir().resolve(permissionsFile == null || permissionsFile.trim().isEmpty()
                ? DEFAULT_FILE : permissionsFile.trim());
    }

    /** 读取整份配置：archiveId -> (采购名 -> sheet 列表)。 */
    public synchronized Map<String, Map<String, List<String>>> readAll() {
        Path f = file();
        if (!Files.isRegularFile(f)) {
            return new LinkedHashMap<String, Map<String, List<String>>>();
        }
        try {
            Map<String, Map<String, List<String>>> raw = mapper.readValue(f.toFile(), grantsType());
            return raw == null ? new LinkedHashMap<String, Map<String, List<String>>>() : raw;
        } catch (Exception e) {
            log.warn("Sheet 释放权限解析失败，按空配置处理: {}", e.getMessage());
            return new LinkedHashMap<String, Map<String, List<String>>>();
        }
    }

    /** 某份存档的完整授权表（采购名 -> sheet 列表）。 */
    public synchronized Map<String, List<String>> forArchive(String archiveId) {
        Map<String, List<String>> got = readAll().get(norm(archiveId));
        return got == null ? new LinkedHashMap<String, List<String>>() : got;
    }

    /**
     * 该登录人被允许查看的 Sheet。
     *
     * @param admin 管理员/上传人：返回 null 表示「全部可见」
     */
    public synchronized Set<String> allowedSheets(String archiveId, String viewer, boolean admin) {
        if (admin) {
            return null;
        }
        String me = ArrivalPlanArchiveFilter.plainName(viewer);
        if (me.isEmpty()) {
            return new LinkedHashSet<String>();
        }
        Map<String, List<String>> all = forArchive(archiveId);
        for (Map.Entry<String, List<String>> e : all.entrySet()) {
            if (ArrivalPlanArchiveFilter.plainName(e.getKey()).equalsIgnoreCase(me)) {
                List<String> sheets = e.getValue();
                return sheets == null
                        ? new LinkedHashSet<String>() : new LinkedHashSet<String>(sheets);
            }
        }
        return new LinkedHashSet<String>();
    }

    /** 覆盖某份存档的授权表。 */
    public synchronized void saveForArchive(String archiveId, Map<String, List<String>> grants)
            throws IOException {
        String id = norm(archiveId);
        if (id.isEmpty()) {
            throw new IllegalArgumentException("存档 id 不能为空");
        }
        Map<String, Map<String, List<String>>> all = readAll();
        if (grants == null || grants.isEmpty()) {
            all.remove(id);
        } else {
            Map<String, List<String>> cleaned = new LinkedHashMap<String, List<String>>();
            for (Map.Entry<String, List<String>> e : grants.entrySet()) {
                String person = e.getKey() == null ? "" : e.getKey().trim();
                if (person.isEmpty()) {
                    continue;
                }
                List<String> sheets = new ArrayList<String>();
                if (e.getValue() != null) {
                    for (String s : e.getValue()) {
                        if (s != null && !s.trim().isEmpty()) {
                            sheets.add(s.trim());
                        }
                    }
                }
                cleaned.put(person, sheets);
            }
            all.put(id, cleaned);
        }
        write(all);
    }

    /** 删除某份存档的全部授权（存档被删时调用）。 */
    public synchronized void dropArchive(String archiveId) throws IOException {
        Map<String, Map<String, List<String>>> all = readAll();
        if (all.remove(norm(archiveId)) != null) {
            write(all);
        }
    }

    private void write(Map<String, Map<String, List<String>>> all) throws IOException {
        Files.createDirectories(baseDir());
        Path tmp = file().resolveSibling(file().getFileName() + ".tmp");
        mapper.writerWithDefaultPrettyPrinter().writeValue(tmp.toFile(), all);
        Files.move(tmp, file(), StandardCopyOption.REPLACE_EXISTING);
    }

    private static String norm(String s) {
        return s == null ? "" : s.trim();
    }

    /** archiveId -> (采购名 -> sheet 列表) 的类型。 */
    private JavaType grantsType() {
        JavaType stringType = mapper.getTypeFactory().constructType(String.class);
        JavaType sheetList = mapper.getTypeFactory()
                .constructCollectionType(List.class, String.class);
        JavaType personToSheets = mapper.getTypeFactory()
                .constructMapType(LinkedHashMap.class, stringType, sheetList);
        return mapper.getTypeFactory()
                .constructMapType(LinkedHashMap.class, stringType, personToSheets);
    }
}