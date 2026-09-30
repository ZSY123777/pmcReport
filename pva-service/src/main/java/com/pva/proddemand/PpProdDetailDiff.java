package com.pva.proddemand;

import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

/** 投产明细差异对比：current vs compare，按 (项目+Item+周) 匹配算差值。 */
public class PpProdDetailDiff {

    private final JdbcTemplate jdbc;

    public PpProdDetailDiff(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Map<String, Object> compute(String user, String curVersion, String prevVersion) {
        List<Map<String, Object>> curRows = loadRows(user, curVersion);
        List<Map<String, Object>> prevRows;
        if (curVersion.equals(prevVersion)) {
            // 同版本内对比最新两批
            prevRows = loadPrevRows(user, curVersion);
        } else {
            prevRows = loadRows(user, prevVersion);
        }

        // key = ProjectCode|ProjectName|Item，value = Map<PeriodKey, Qty>
        Map<String, Map<String, Object>> curMeta = new LinkedHashMap<>();
        Map<String, Map<String, BigDecimal>> curPeriods = new LinkedHashMap<>();
        Map<String, Map<String, BigDecimal>> prevPeriods = new LinkedHashMap<>();
        Map<String, Map<String, Object>> prevMeta = new LinkedHashMap<>();

        indexRows(curRows, curMeta, curPeriods);
        indexRows(prevRows, prevMeta, prevPeriods);

        // 合并所有 key 和所有周
        TreeSet<String> allKeys = new TreeSet<>();
        allKeys.addAll(curMeta.keySet());
        allKeys.addAll(prevMeta.keySet());
        TreeSet<LocalDate> allWeeks = new TreeSet<>();
        for (Map<String, BigDecimal> m : curPeriods.values()) {
            for (String k : m.keySet()) {
                if (k.startsWith("W")) {
                    allWeeks.add(LocalDate.parse(k.substring(1)));
                }
            }
        }
        for (Map<String, BigDecimal> m : prevPeriods.values()) {
            for (String k : m.keySet()) {
                if (k.startsWith("W")) {
                    allWeeks.add(LocalDate.parse(k.substring(1)));
                }
            }
        }

        List<Map<String, Object>> diffRows = new ArrayList<>();
        int totalChanged = 0;
        BigDecimal totalNet = BigDecimal.ZERO;
        for (String key : allKeys) {
            Map<String, Object> meta = curMeta.containsKey(key) ? curMeta.get(key) : prevMeta.get(key);
            Map<String, BigDecimal> curP = curPeriods.getOrDefault(key, Map.of());
            Map<String, BigDecimal> prevP = prevPeriods.getOrDefault(key, Map.of());

            boolean hasDiff = false;
            BigDecimal netDiff = BigDecimal.ZERO;
            Map<String, BigDecimal> weekDiffs = new TreeMap<>();
            for (LocalDate w : allWeeks) {
                String wk = "W" + w;
                BigDecimal c = curP.get(wk);
                BigDecimal p = prevP.get(wk);
                BigDecimal d = (c == null ? BigDecimal.ZERO : c).subtract(p == null ? BigDecimal.ZERO : p);
                if (d.compareTo(BigDecimal.ZERO) != 0) {
                    hasDiff = true;
                    netDiff = netDiff.add(d);
                }
                weekDiffs.put(wk, d);
            }
            if (!hasDiff) {
                continue;
            }
            totalChanged++;
            totalNet = totalNet.add(netDiff);

            Map<String, Object> row = new LinkedHashMap<>();
            row.put("key", key);
            row.put("PC", meta.get("PC"));
            row.put("PM", meta.get("PM"));
            row.put("ProjectName", meta.get("ProjectName"));
            row.put("ProjectCode", meta.get("ProjectCode"));
            row.put("Item", meta.get("Item"));
            row.put("netDiff", netDiff.setScale(4, RoundingMode.HALF_UP));
            row.put("weeks", weekDiffs);
            diffRows.add(row);
        }

        // 周列表
        List<String> weekLabels = new ArrayList<>();
        for (LocalDate w : allWeeks) {
            weekLabels.add(PpPeriodHeader.formatWeekLabel(w));
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("currentVersion", curVersion);
        out.put("compareVersion", prevVersion);
        out.put("totalChanged", totalChanged);
        out.put("totalNet", totalNet.setScale(4, RoundingMode.HALF_UP));
        out.put("weeks", weekLabels);
        out.put("rows", diffRows);
        return out;
    }

    private List<Map<String, Object>> loadRows(String user, String version) {
        return jdbc.queryForList(
                "SELECT PC, PM, ProjectName, ProjectCode, Item, PeriodKind, PeriodLabel, PeriodDate, QtyValue "
                        + "FROM dbo.PP_ProdDetail WHERE UploadUser=? AND VersionNo=? "
                        + "AND PeriodKind='WEEK' "
                        + "AND UploadTime=(SELECT MAX(UploadTime) FROM dbo.PP_ProdDetail WHERE UploadUser=? AND VersionNo=?) "
                        + "ORDER BY RowNo, PeriodColNo",
                user, version, user, version);
    }

    /** 取倒数第二个 UploadTime 对应的数据（上一批次）。 */
    private List<Map<String, Object>> loadPrevRows(String user, String version) {
        return jdbc.queryForList(
                "SELECT PC, PM, ProjectName, ProjectCode, Item, PeriodKind, PeriodLabel, PeriodDate, QtyValue "
                        + "FROM dbo.PP_ProdDetail WHERE UploadUser=? AND VersionNo=? "
                        + "AND PeriodKind='WEEK' "
                        + "AND UploadTime=(SELECT MAX(UploadTime) FROM dbo.PP_ProdDetail WHERE UploadUser=? AND VersionNo=? "
                        + "AND UploadTime<(SELECT MAX(UploadTime) FROM dbo.PP_ProdDetail WHERE UploadUser=? AND VersionNo=?)) "
                        + "ORDER BY RowNo, PeriodColNo",
                user, version, user, version, user, version);
    }

    private void indexRows(List<Map<String, Object>> rows, Map<String, Map<String, Object>> meta,
                           Map<String, Map<String, BigDecimal>> periods) {
        for (Map<String, Object> r : rows) {
            String key = keyOf(r);
            meta.putIfAbsent(key, r);
            BigDecimal qty = dec(r.get("QtyValue"));
            if (qty == null) {
                continue;
            }
            LocalDate d = toDate(r.get("PeriodDate"));
            if (d == null) {
                continue;
            }
            periods.computeIfAbsent(key, k -> new LinkedHashMap<>())
                    .put("W" + d, qty);
        }
    }

    private static String keyOf(Map<String, Object> r) {
        String code = str(r.get("ProjectCode"));
        String name = str(r.get("ProjectName"));
        String item = str(r.get("Item"));
        return (code.isEmpty() ? name : code) + "|" + item;
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private static BigDecimal dec(Object o) {
        if (o == null) return null;
        if (o instanceof BigDecimal) return (BigDecimal) o;
        if (o instanceof Number) return BigDecimal.valueOf(((Number) o).doubleValue());
        try { return new BigDecimal(str(o)); } catch (Exception e) { return null; }
    }

    private static LocalDate toDate(Object o) {
        if (o instanceof Date) return ((Date) o).toLocalDate();
        if (o instanceof java.util.Date) return ((java.util.Date) o).toInstant()
                .atZone(java.time.ZoneId.systemDefault()).toLocalDate();
        return null;
    }
}
