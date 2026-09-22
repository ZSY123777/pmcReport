package com.pva.bottleneck;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 需求汇总导出列：在月/周块之间插入空列，并映射回导入时的源列号取数。 */
public final class DemandSummaryExportLayout {

    public static final class ExportCol {
        public final int exportCol;
        public final int sourceCol;
        public final String kind;
        public final String group;
        public final String label;
        public final boolean sixMonthTotal;
        public final boolean totalDemand;

        ExportCol(int exportCol, int sourceCol, String kind, String group, String label,
                  boolean sixMonthTotal, boolean totalDemand) {
            this.exportCol = exportCol;
            this.sourceCol = sourceCol;
            this.kind = kind == null ? "" : kind;
            this.group = group == null ? "" : group;
            this.label = label == null ? "" : label;
            this.sixMonthTotal = sixMonthTotal;
            this.totalDemand = totalDemand;
        }

        boolean isGap() {
            return "GAP".equals(kind);
        }
    }

    private DemandSummaryExportLayout() {
    }

    public static List<ExportCol> build(List<Map<String, Object>> dbColumns) {
        List<ExportCol> out = new ArrayList<>();
        if (dbColumns.isEmpty()) {
            return out;
        }
        int exportCol = ((Number) dbColumns.get(0).get("PeriodColNo")).intValue();
        String prevKind = "";
        for (Map<String, Object> row : dbColumns) {
            String kind = str(row.get("ColKind"));
            if (needsGap(prevKind, kind)) {
                out.add(new ExportCol(exportCol++, -1, "GAP", "", "", false, false));
            }
            int sourceCol = ((Number) row.get("PeriodColNo")).intValue();
            String label = str(row.get("PeriodLabel"));
            out.add(new ExportCol(exportCol++, sourceCol, kind, str(row.get("PeriodGroup")), label,
                    isSixMonthLabel(label), isTotalDemandLabel(label)));
            prevKind = kind;
        }
        return out;
    }

    public static int lastExportCol(List<ExportCol> layout) {
        if (layout.isEmpty()) {
            return DemandSummaryLayout.LAST_FIXED_COL;
        }
        return layout.get(layout.size() - 1).exportCol;
    }

    private static boolean needsGap(String prevKind, String kind) {
        if (prevKind.isEmpty() || kind.isEmpty()) {
            return false;
        }
        if ("GAP".equals(prevKind) || "GAP".equals(kind)) {
            return false;
        }
        if ("MC".equals(prevKind) || "MC".equals(kind) || "SKIP".equals(prevKind) || "SKIP".equals(kind)) {
            return false;
        }
        boolean prevMonth = "MONTH".equals(prevKind);
        boolean prevWeek = "WEEK".equals(prevKind);
        boolean month = "MONTH".equals(kind);
        boolean week = "WEEK".equals(kind);
        return (prevMonth && week) || (prevWeek && month);
    }

    private static boolean isSixMonthLabel(String label) {
        String n = normalize(label);
        return n.contains("6个月总需求") || n.contains("六个月总需求");
    }

    private static boolean isTotalDemandLabel(String label) {
        return "总需求".equals(normalize(label));
    }

    private static String normalize(String label) {
        return label == null ? "" : label.replace('\n', ' ').replace('\r', ' ').trim();
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }
}
