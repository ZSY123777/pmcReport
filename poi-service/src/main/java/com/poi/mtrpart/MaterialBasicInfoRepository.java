package com.poi.mtrpart;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * MTR 物料库原始数据查询，仅负责 WHERE 查询，不做业务聚合。
 */
@Repository
class MaterialBasicInfoRepository {

    /** SQL Server 单条语句参数上限约 2100，留余量按批查询 */
    static final int BATCH_SIZE = 1000;

    private final JdbcTemplate jdbcTemplate;

    MaterialBasicInfoRepository(@Qualifier("mtrDbJdbcTemplate") JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    List<MtrBasicInfoRow> findBasicInfoByPartNos(List<String> partNos) {
        return queryInBatches(partNos, this::queryBasicInfoBatch);
    }

    List<MtrProjectRow> findProjectsByPartNos(List<String> partNos) {
        return queryInBatches(partNos, this::queryProjectBatch);
    }

    /** 按项目号（ProjCode）查项目关系，同码多行按 PartNo 排序取调用方首条即可 */
    List<MtrProjectRow> findProjectsByProjCodes(List<String> projCodes) {
        return queryInBatches(projCodes, this::queryProjectByCodeBatch);
    }

    List<MtrMpnRow> findMpnByPartNos(List<String> partNos) {
        return queryInBatches(partNos, this::queryMpnBatch);
    }

    private List<MtrBasicInfoRow> queryBasicInfoBatch(List<String> batch) {
        String placeholders = placeholders(batch.size());
        // 自动获取仍只读基础列，避免 Rev 列差异拖垮回填
        String sql = "SELECT PartNo, ExtPN, DescTxt FROM Vw_MtrBasicInfo WHERE PartNo IN (" + placeholders + ")";
        return jdbcTemplate.query(sql, batch.toArray(), (rs, rowNum) -> new MtrBasicInfoRow(
                rs.getString("PartNo"),
                rs.getString("ExtPN"),
                rs.getString("DescTxt"),
                null
        ));
    }

    private List<MtrBasicInfoRow> queryBasicInfoRevBatch(List<String> batch) {
        String placeholders = placeholders(batch.size());
        String sql = "SELECT PartNo, Rev FROM Vw_MtrBasicInfo WHERE PartNo IN (" + placeholders + ")";
        return jdbcTemplate.query(sql, batch.toArray(), (rs, rowNum) -> new MtrBasicInfoRow(
                rs.getString("PartNo"),
                null,
                null,
                rs.getString("Rev")
        ));
    }

    List<MtrBasicInfoRow> findBasicInfoRevsByPartNos(List<String> partNos) {
        return queryInBatches(partNos, this::queryBasicInfoRevBatch);
    }

    private List<MtrProjectRow> queryProjectBatch(List<String> batch) {
        String placeholders = placeholders(batch.size());
        String sql = "SELECT PartNo, ProjCode, ProjName, [name] FROM Vw_MtrProjectRelation WHERE PartNo IN ("
                + placeholders + ") ORDER BY PartNo, ProjCode";
        return jdbcTemplate.query(sql, batch.toArray(), (rs, rowNum) -> new MtrProjectRow(
                rs.getString("PartNo"),
                rs.getString("ProjCode"),
                rs.getString("ProjName"),
                rs.getString("name")
        ));
    }

    private List<MtrProjectRow> queryProjectByCodeBatch(List<String> batch) {
        String placeholders = placeholders(batch.size());
        String sql = "SELECT PartNo, ProjCode, ProjName, [name] FROM Vw_MtrProjectRelation WHERE ProjCode IN ("
                + placeholders + ") ORDER BY ProjCode, PartNo";
        return jdbcTemplate.query(sql, batch.toArray(), (rs, rowNum) -> new MtrProjectRow(
                rs.getString("PartNo"),
                rs.getString("ProjCode"),
                rs.getString("ProjName"),
                rs.getString("name")
        ));
    }

    private List<MtrMpnRow> queryMpnBatch(List<String> batch) {
        String placeholders = placeholders(batch.size());
        String sql = "SELECT MtrPartNo, SupplierName, VendorPN FROM Vw_MtrMpnRelation WHERE MtrPartNo IN ("
                + placeholders + ")";
        return jdbcTemplate.query(sql, batch.toArray(), (rs, rowNum) -> new MtrMpnRow(
                rs.getString("MtrPartNo"),
                rs.getString("SupplierName"),
                rs.getString("VendorPN")
        ));
    }

    private <T> List<T> queryInBatches(List<String> partNos, BatchQuery<T> query) {
        if (partNos.isEmpty()) {
            return new ArrayList<>();
        }
        List<T> all = new ArrayList<>();
        for (int i = 0; i < partNos.size(); i += BATCH_SIZE) {
            List<String> batch = partNos.subList(i, Math.min(i + BATCH_SIZE, partNos.size()));
            all.addAll(query.execute(batch));
        }
        return all;
    }

    static Map<String, String> toExtPnMap(List<MtrBasicInfoRow> rows) {
        Map<String, String> map = new LinkedHashMap<>();
        for (MtrBasicInfoRow row : rows) {
            if (row.getPartNo() == null) {
                continue;
            }
            map.putIfAbsent(row.getPartNo(), nullToEmpty(row.getExtPN()));
        }
        return map;
    }

    /** PartNo → DescTxt（同料号多行取首条） */
    static Map<String, String> toDescTxtMap(List<MtrBasicInfoRow> rows) {
        Map<String, String> map = new LinkedHashMap<>();
        for (MtrBasicInfoRow row : rows) {
            if (row.getPartNo() == null) {
                continue;
            }
            map.putIfAbsent(row.getPartNo(), nullToEmpty(row.getDescTxt()));
        }
        return map;
    }

    /** PartNo → 去重后的 Rev 列表（同料号可多版本） */
    static Map<String, List<String>> toRevsByPartNoMap(List<MtrBasicInfoRow> rows) {
        Map<String, List<String>> map = new LinkedHashMap<>();
        for (MtrBasicInfoRow row : rows) {
            if (row.getPartNo() == null) {
                continue;
            }
            String rev = nullToEmpty(row.getRev()).trim();
            if (rev.isEmpty()) {
                map.putIfAbsent(row.getPartNo(), new ArrayList<>());
                continue;
            }
            List<String> list = map.computeIfAbsent(row.getPartNo(), k -> new ArrayList<>());
            boolean exists = false;
            for (String existing : list) {
                if (existing.equalsIgnoreCase(rev)) {
                    exists = true;
                    break;
                }
            }
            if (!exists) {
                list.add(rev);
            }
        }
        return map;
    }

    static Map<String, List<MtrProjectRow>> groupProjects(List<MtrProjectRow> rows) {
        return rows.stream()
                .filter(row -> row.getPartNo() != null)
                .collect(Collectors.groupingBy(MtrProjectRow::getPartNo, LinkedHashMap::new, Collectors.toList()));
    }

    /** ProjCode → ProjName（同码多行取首条） */
    static Map<String, String> toProjNameByCodeMap(List<MtrProjectRow> rows) {
        Map<String, String> map = new LinkedHashMap<>();
        for (MtrProjectRow row : rows) {
            String code = nullToEmpty(row.getProjCode()).trim();
            if (code.isEmpty()) {
                continue;
            }
            map.putIfAbsent(code, nullToEmpty(row.getProjName()).trim());
        }
        return map;
    }

    static Map<String, List<MtrMpnRow>> groupMpn(List<MtrMpnRow> rows) {
        return rows.stream()
                .filter(row -> row.getPartNo() != null)
                .collect(Collectors.groupingBy(MtrMpnRow::getPartNo, LinkedHashMap::new, Collectors.toList()));
    }

    private static String placeholders(int size) {
        StringBuilder sb = new StringBuilder(size * 2);
        for (int i = 0; i < size; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append('?');
        }
        return sb.toString();
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    @FunctionalInterface
    private interface BatchQuery<T> {
        List<T> execute(List<String> batch);
    }
}
