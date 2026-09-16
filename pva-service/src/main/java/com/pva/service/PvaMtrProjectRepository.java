package com.pva.service;

import com.pva.excel.CellValues;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Repository
public class PvaMtrProjectRepository {

    private static final int BATCH_SIZE = 800;
    private final JdbcTemplate jdbcTemplate;

    public PvaMtrProjectRepository(@Qualifier("mtrDbJdbcTemplate") JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * 按料号查 MTR 项目关系（与 /mtrPartQuery 同一视图），返回 [项目名, 项目号]。
     * 同一料号多项目时取 ORDER BY ProjCode 第一条。
     */
    public Map<String, String[]> findProjectPairsByPartNos(List<String> partNos) {
        Map<String, String[]> result = new LinkedHashMap<String, String[]>();
        if (partNos == null || partNos.isEmpty()) {
            return result;
        }
        Set<String> queryKeys = new LinkedHashSet<String>();
        for (String partNo : partNos) {
            if (partNo == null) {
                continue;
            }
            String raw = partNo.trim();
            if (raw.isEmpty()) {
                continue;
            }
            queryKeys.add(raw);
            String full = CellValues.partMatchKeyKeepRevision(raw);
            String strip = CellValues.partMatchKey(raw);
            if (!full.isEmpty()) {
                queryKeys.add(full);
            }
            if (!strip.isEmpty()) {
                queryKeys.add(strip);
            }
        }
        List<String> all = new ArrayList<String>(queryKeys);
        for (int start = 0; start < all.size(); start += BATCH_SIZE) {
            List<String> batch = all.subList(start, Math.min(start + BATCH_SIZE, all.size()));
            if (batch.isEmpty()) {
                continue;
            }
            StringBuilder placeholders = new StringBuilder();
            for (int i = 0; i < batch.size(); i++) {
                if (i > 0) {
                    placeholders.append(',');
                }
                placeholders.append('?');
            }
            String sql = "SELECT PartNo, ProjCode, ProjName FROM Vw_MtrProjectRelation "
                    + "WHERE PartNo IN (" + placeholders + ") ORDER BY PartNo, ProjCode";
            jdbcTemplate.query(sql, batch.toArray(), rs -> {
                String partNo = rs.getString("PartNo");
                if (partNo == null || partNo.trim().isEmpty()) {
                    return;
                }
                String name = rs.getString("ProjName");
                String no = rs.getString("ProjCode");
                if ((name == null || name.trim().isEmpty()) && (no == null || no.trim().isEmpty())) {
                    return;
                }
                String[] pair = new String[]{
                        name == null ? "" : name.trim(),
                        no == null ? "" : no.trim()
                };
                putMtrKey(result, partNo.trim(), pair);
                putMtrKey(result, CellValues.partMatchKeyKeepRevision(partNo), pair);
                putMtrKey(result, CellValues.partMatchKey(partNo), pair);
            });
        }
        return result;
    }

    private static void putMtrKey(Map<String, String[]> result, String key, String[] pair) {
        if (key == null || key.isEmpty() || result.containsKey(key)) {
            return;
        }
        result.put(key, pair);
    }

    /** @deprecated 保留给旧调用；请用 {@link #findProjectPairsByPartNos} */
    public Map<String, String> findFirstProjectByPartNos(List<String> partNos) {
        Map<String, String> result = new LinkedHashMap<String, String>();
        for (Map.Entry<String, String[]> e : findProjectPairsByPartNos(partNos).entrySet()) {
            String name = e.getValue()[0];
            if (name != null && !name.isEmpty()) {
                result.put(e.getKey(), name);
            }
        }
        return result;
    }

    /** 同一料号关联到的全部项目键（项目号优先，否则项目名）。 */
    public Map<String, Set<String>> findDistinctProjectKeysByPartNos(List<String> partNos) {
        Map<String, Set<String>> result = new LinkedHashMap<String, Set<String>>();
        if (partNos == null || partNos.isEmpty()) {
            return result;
        }
        Set<String> queryKeys = new LinkedHashSet<String>();
        for (String partNo : partNos) {
            if (partNo == null) {
                continue;
            }
            String raw = partNo.trim();
            if (raw.isEmpty()) {
                continue;
            }
            queryKeys.add(raw);
            String full = CellValues.partMatchKeyKeepRevision(raw);
            String strip = CellValues.partMatchKey(raw);
            if (!full.isEmpty()) {
                queryKeys.add(full);
            }
            if (!strip.isEmpty()) {
                queryKeys.add(strip);
            }
        }
        List<String> all = new ArrayList<String>(queryKeys);
        for (int start = 0; start < all.size(); start += BATCH_SIZE) {
            List<String> batch = all.subList(start, Math.min(start + BATCH_SIZE, all.size()));
            if (batch.isEmpty()) {
                continue;
            }
            StringBuilder placeholders = new StringBuilder();
            for (int i = 0; i < batch.size(); i++) {
                if (i > 0) {
                    placeholders.append(',');
                }
                placeholders.append('?');
            }
            String sql = "SELECT PartNo, ProjCode, ProjName FROM Vw_MtrProjectRelation "
                    + "WHERE PartNo IN (" + placeholders + ")";
            jdbcTemplate.query(sql, batch.toArray(), rs -> {
                String partNo = rs.getString("PartNo");
                if (partNo == null || partNo.trim().isEmpty()) {
                    return;
                }
                String key = PvaProjectText.projectKey(rs.getString("ProjCode"), rs.getString("ProjName"));
                if (key.isEmpty()) {
                    return;
                }
                addProjectKey(result, partNo.trim(), key);
                addProjectKey(result, CellValues.partMatchKeyKeepRevision(partNo), key);
                addProjectKey(result, CellValues.partMatchKey(partNo), key);
            });
        }
        return result;
    }

    private static void addProjectKey(Map<String, Set<String>> result, String partKey, String projectKey) {
        if (partKey == null || partKey.isEmpty() || projectKey == null || projectKey.isEmpty()) {
            return;
        }
        Set<String> keys = result.get(partKey);
        if (keys == null) {
            keys = new LinkedHashSet<String>();
            result.put(partKey, keys);
        }
        keys.add(projectKey);
    }

    public static List<String> distinctPartNos(List<Map<String, Object>> rows) {
        Map<String, Boolean> seen = new LinkedHashMap<String, Boolean>();
        for (Map<String, Object> row : rows) {
            Object value = row.get("MaterialNo");
            if (value != null && !String.valueOf(value).trim().isEmpty()) {
                seen.put(String.valueOf(value).trim(), Boolean.TRUE);
            }
        }
        return new ArrayList<String>(seen.keySet());
    }
}
