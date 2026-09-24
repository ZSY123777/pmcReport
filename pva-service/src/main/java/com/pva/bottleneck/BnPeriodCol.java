package com.pva.bottleneck;

import org.springframework.jdbc.core.JdbcTemplate;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** 源表周期列（投产计划 / RD / 到料）。 */
final class BnPeriodCol implements BnPeriodLayout.ColLabel {

    final int col;
    final String label;

    BnPeriodCol(int col, String label) {
        this.col = col;
        this.label = label;
    }

    @Override
    public int getCol() {
        return col;
    }

    @Override
    public String getLabel() {
        return label;
    }

    static List<BnPeriodCol> load(JdbcTemplate jdbc, String table, String user, int firstExportCol) {
        List<Map<String, Object>> rows = BnUserDataScope.queryForList(jdbc,
                "SELECT PeriodColNo, MAX(PeriodLabel) AS PeriodLabel FROM dbo." + table
                        + " WHERE UploadUser=? AND PeriodLabel IS NOT NULL AND LTRIM(RTRIM(PeriodLabel))<>'' "
                        + " AND PeriodColNo IS NOT NULL AND PeriodColNo > 0 "
                        + " GROUP BY PeriodColNo ORDER BY PeriodColNo", user);
        return rowsToPeriodCols(rows);
    }

    /** 仅有 PeriodLabel、缺 PeriodColNo 的到料行（导入/拆月异常时靠标签与投产列对齐）。 */
    static List<BnPeriodCol> loadLabelsWithoutColNo(JdbcTemplate jdbc, String table, String user) {
        List<Map<String, Object>> rows = BnUserDataScope.queryForList(jdbc,
                "SELECT DISTINCT PeriodLabel FROM dbo." + table
                        + " WHERE UploadUser=? AND PeriodLabel IS NOT NULL AND LTRIM(RTRIM(PeriodLabel))<>'' "
                        + " AND (PeriodColNo IS NULL OR PeriodColNo <= 0)", user);
        List<BnPeriodCol> out = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            String label = BnPeriodUtil.canonicalPeriodLabel(String.valueOf(row.get("PeriodLabel")));
            if (!label.isEmpty()) {
                out.add(new BnPeriodCol(0, label));
            }
        }
        return out;
    }

    /**
     * 到料计划导出：按时间线排表头并连续写入 Excel 列（从 {@link BnSheetLayout.ArrivalPlan#FIRST_PERIOD_COL} 起）。
     * 不得把投产/RD 的 PeriodColNo 直接套到到料 Sheet（首列不同，拆月后会表头错乱）。
     */
    static List<BnPeriodCol> arrivalExportPeriods(List<BnPeriodCol> arrival, List<BnPeriodCol> prod,
                                                  List<BnPeriodCol> rd, List<BnPeriodCol> orphanLabels) {
        List<String> master = masterPeriodOrder(prod, rd);
        LinkedHashSet<String> arrivalLabels = new LinkedHashSet<>();
        TreeMap<Integer, String> arrivalByCol = new TreeMap<>();
        collectArrivalLabels(arrival, orphanLabels, arrivalLabels, arrivalByCol);

        List<String> ordered = orderArrivalExportLabels(master, arrivalLabels, arrivalByCol);
        int exportCol = BnSheetLayout.ArrivalPlan.FIRST_PERIOD_COL;
        List<BnPeriodCol> out = new ArrayList<>(ordered.size());
        for (String label : ordered) {
            out.add(new BnPeriodCol(exportCol++, label));
        }
        return out;
    }

    private static List<String> masterPeriodOrder(List<BnPeriodCol> prod, List<BnPeriodCol> rd) {
        LinkedHashSet<String> order = new LinkedHashSet<>();
        appendSortedByCol(order, prod);
        appendSortedByCol(order, rd);
        return new ArrayList<>(order);
    }

    private static void appendSortedByCol(LinkedHashSet<String> order, List<BnPeriodCol> periods) {
        if (periods == null) {
            return;
        }
        List<BnPeriodCol> sorted = new ArrayList<>(periods);
        sorted.sort((a, b) -> Integer.compare(a.col, b.col));
        for (BnPeriodCol pc : sorted) {
            String canon = BnPeriodUtil.canonicalPeriodLabel(pc.label);
            if (!canon.isEmpty()) {
                order.add(canon);
            }
        }
    }

    private static void collectArrivalLabels(List<BnPeriodCol> arrival, List<BnPeriodCol> orphanLabels,
                                           LinkedHashSet<String> arrivalLabels, TreeMap<Integer, String> arrivalByCol) {
        if (arrival != null) {
            for (BnPeriodCol pc : arrival) {
                String canon = BnPeriodUtil.canonicalPeriodLabel(pc.label);
                if (canon.isEmpty()) {
                    continue;
                }
                arrivalLabels.add(canon);
                if (pc.col > 0) {
                    mergeColLabel(arrivalByCol, pc.col, canon);
                }
            }
        }
        if (orphanLabels != null) {
            for (BnPeriodCol pc : orphanLabels) {
                String canon = BnPeriodUtil.canonicalPeriodLabel(pc.label);
                if (!canon.isEmpty()) {
                    arrivalLabels.add(canon);
                }
            }
        }
    }

    /** 在投产/RD 时间线中补全到料缺失的中间周列，再追加到料独有列。 */
    private static List<String> orderArrivalExportLabels(List<String> master, LinkedHashSet<String> arrivalLabels,
                                                         TreeMap<Integer, String> arrivalByCol) {
        if (arrivalLabels.isEmpty()) {
            return List.of();
        }
        List<String> ordered = new ArrayList<>();
        if (!master.isEmpty()) {
            int min = master.size();
            int max = -1;
            for (int i = 0; i < master.size(); i++) {
                if (arrivalLabels.contains(master.get(i))) {
                    min = Math.min(min, i);
                    max = Math.max(max, i);
                }
            }
            if (max >= min) {
                ordered.addAll(master.subList(min, max + 1));
            }
        }
        LinkedHashSet<String> seen = new LinkedHashSet<>(ordered);
        List<BnPeriodCol> extra = new ArrayList<>();
        for (String label : arrivalLabels) {
            if (!seen.contains(label)) {
                int col = 0;
                for (Map.Entry<Integer, String> e : arrivalByCol.entrySet()) {
                    if (label.equals(e.getValue())) {
                        col = e.getKey();
                        break;
                    }
                }
                extra.add(new BnPeriodCol(col, label));
            }
        }
        extra.sort((a, b) -> {
            if (a.col != b.col) {
                return Integer.compare(a.col, b.col);
            }
            return a.label.compareTo(b.label);
        });
        for (BnPeriodCol pc : extra) {
            if (seen.add(pc.label)) {
                ordered.add(pc.label);
            }
        }
        if (ordered.isEmpty()) {
            ordered.addAll(arrivalLabels);
        }
        return ordered;
    }

    private static void mergeColLabel(Map<Integer, String> byCol, int col, String label) {
        String canon = BnPeriodUtil.canonicalPeriodLabel(label);
        if (canon.isEmpty()) {
            return;
        }
        String existing = byCol.get(col);
        if (existing == null || existing.isEmpty()) {
            byCol.put(col, canon);
            return;
        }
        if (!existing.equals(canon) && canon.length() > existing.length()) {
            byCol.put(col, canon);
        }
    }

    private static List<BnPeriodCol> rowsToPeriodCols(List<Map<String, Object>> rows) {
        List<BnPeriodCol> periods = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Object colNo = row.get("PeriodColNo");
            if (colNo == null) {
                continue;
            }
            int excelCol = ((Number) colNo).intValue();
            if (excelCol <= 0) {
                continue;
            }
            String label = BnPeriodUtil.canonicalPeriodLabel(String.valueOf(row.get("PeriodLabel")));
            if (!label.isEmpty()) {
                periods.add(new BnPeriodCol(excelCol, label));
            }
        }
        return periods;
    }
}
