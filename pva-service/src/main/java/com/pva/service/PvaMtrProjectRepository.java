package com.pva.service;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Repository
public class PvaMtrProjectRepository {

    private static final int BATCH_SIZE = 800;
    private final JdbcTemplate jdbcTemplate;

    public PvaMtrProjectRepository(@Qualifier("mtrDbJdbcTemplate") JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Map<String, String> findFirstProjectByPartNos(List<String> partNos) {
        Map<String, String> result = new LinkedHashMap<String, String>();
        for (int start = 0; start < partNos.size(); start += BATCH_SIZE) {
            List<String> batch = partNos.subList(start, Math.min(start + BATCH_SIZE, partNos.size()));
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
            String sql = "SELECT PartNo, ProjName FROM Vw_MtrProjectRelation "
                    + "WHERE PartNo IN (" + placeholders + ") ORDER BY PartNo, ProjCode";
            jdbcTemplate.query(sql, batch.toArray(), rs -> {
                String partNo = rs.getString("PartNo");
                String project = rs.getString("ProjName");
                if (partNo != null && project != null && !project.trim().isEmpty()
                        && !result.containsKey(partNo)) {
                    result.put(partNo, project);
                }
            });
        }
        return result;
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
