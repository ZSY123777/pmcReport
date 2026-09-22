package com.pva.bottleneck;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 导入/导出的固定列表头元数据（列号 + 字段 + 表头文案）。 */
public final class DemandSummaryFixedColumns {

    public static final class FixedCol {
        public final int col;
        public final String fieldKey;
        public final String headerLabel;
        public final boolean qty;

        FixedCol(int col, String fieldKey, String headerLabel, boolean qty) {
            this.col = col;
            this.fieldKey = fieldKey;
            this.headerLabel = headerLabel;
            this.qty = qty;
        }
    }

    private DemandSummaryFixedColumns() {
    }

    public static List<FixedCol> fromLayout(DemandSummaryFixedLayout layout, RowHeaderLabels labels) {
        List<FixedCol> out = new ArrayList<FixedCol>();
        for (DemandSummaryFixedField field : DemandSummaryFixedField.values()) {
            int col = field.colOf(layout);
            if (col <= 0) {
                continue;
            }
            String header = labels.labelAt(col);
            if (header.isEmpty()) {
                header = field.defaultHeader;
            }
            out.add(new FixedCol(col, field.dbKey, header, field.qty));
        }
        out.sort((a, b) -> Integer.compare(a.col, b.col));
        return out;
    }

    public static List<FixedCol> fromDbRows(List<Map<String, Object>> rows) {
        List<FixedCol> out = new ArrayList<FixedCol>();
        for (Map<String, Object> row : rows) {
            int col = ((Number) row.get("PeriodColNo")).intValue();
            String fieldKey = string(row.get("PeriodGroup"));
            String header = string(row.get("PeriodLabel"));
            boolean qty = isQtyField(fieldKey);
            out.add(new FixedCol(col, fieldKey, header, qty));
        }
        return out;
    }

    public static int lastCol(List<FixedCol> cols) {
        if (cols.isEmpty()) {
            return DemandSummaryLayout.LAST_FIXED_COL;
        }
        return cols.get(cols.size() - 1).col;
    }

    private static boolean isQtyField(String fieldKey) {
        return "QtyBom".equals(fieldKey) || "DemandUsage".equals(fieldKey);
    }

    private static String string(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    /** 读取表头行各列原始标题。 */
    public static final class RowHeaderLabels {
        private final String[] labelsByCol;

        RowHeaderLabels(String[] labelsByCol) {
            this.labelsByCol = labelsByCol;
        }

        static RowHeaderLabels read(org.apache.poi.ss.usermodel.Row header,
                                    org.apache.poi.ss.usermodel.FormulaEvaluator ev) {
            String[] labels = new String[121];
            for (int c = 1; c < labels.length; c++) {
                labels[c] = DemandSummaryImporter.headerText(header, c, ev);
            }
            return new RowHeaderLabels(labels);
        }

        String labelAt(int col) {
            if (col <= 0 || col >= labelsByCol.length) {
                return "";
            }
            return labelsByCol[col] == null ? "" : labelsByCol[col];
        }
    }
}
