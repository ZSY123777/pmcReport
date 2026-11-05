package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;

import com.poi.modelprodsales.ModelProdSalesConstants;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * 厂别「产销xxxx」动态列布局：与「产销汇总」表头周/月完全一致
 * （近月周列在前 → 远月月列在后，无桥接）。
 */
public final class ModelProdSalesBundleAlignedLayout {

    public enum Kind {
        WEEK,
        MONTH
    }

    public static final class DynCol {
        private final int col0;
        private final String label;
        private final String groupLabel;
        private final Kind kind;
        private final int year;
        private final int month;
        /** 周序号 0..3；月列为 -1 */
        private final int weekIndex;

        DynCol(int col0, String label, String groupLabel, Kind kind, int year, int month, int weekIndex) {
            this.col0 = col0;
            this.label = label;
            this.groupLabel = groupLabel == null ? "" : groupLabel;
            this.kind = kind;
            this.year = year;
            this.month = month;
            this.weekIndex = weekIndex;
        }

        public int col0() {
            return col0;
        }

        public String label() {
            return label;
        }

        public String groupLabel() {
            return groupLabel;
        }

        public Kind kind() {
            return kind;
        }

        public int year() {
            return year;
        }

        public int month() {
            return month;
        }

        public int weekIndex() {
            return weekIndex;
        }

        public boolean isWeek() {
            return kind == Kind.WEEK;
        }

        public boolean isMonth() {
            return kind == Kind.MONTH;
        }
    }

    private final List<DynCol> dynCols;
    private final int totalCols;

    private ModelProdSalesBundleAlignedLayout(List<DynCol> dynCols, int totalCols) {
        this.dynCols = dynCols;
        this.totalCols = totalCols;
    }

    public static ModelProdSalesBundleAlignedLayout empty() {
        return new ModelProdSalesBundleAlignedLayout(Collections.<DynCol>emptyList(),
                ModelProdSalesHeaderCatalog.plantFixedCount());
    }

    /**
     * 从「产销汇总」表头解析动态列，映射到厂别 Sheet（固定列含「类别」，动态起点 +1）。
     */
    public static ModelProdSalesBundleAlignedLayout fromBundle(Sheet bundleSheet) {
        if (bundleSheet == null) {
            return empty();
        }
        int headerRow0 = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
        int groupRow0 = headerRow0 - 1;
        Row header = bundleSheet.getRow(headerRow0);
        if (header == null) {
            return empty();
        }
        int srcFixed = ModelProdSalesHeaderCatalog.fillFixedCount();
        short last = header.getLastCellNum();
        if (last <= srcFixed) {
            return empty();
        }
        List<DynCol> out = new ArrayList<DynCol>();
        for (int srcCol = srcFixed; srcCol < last; srcCol++) {
            String label = ModelProdSalesCellReader.read(bundleSheet, headerRow0, srcCol);
            if (label == null || label.trim().isEmpty()) {
                continue;
            }
            String t = label.trim();
            String group = ModelProdSalesCellReader.read(bundleSheet, groupRow0, srcCol);
            int plantCol = ModelProdSalesHeaderCatalog.plantFixedCount() + (srcCol - srcFixed);
            int[] weekParts = parseWeekLabel(t);
            if (weekParts != null) {
                out.add(new DynCol(plantCol, t, group, Kind.WEEK,
                        weekParts[0], weekParts[1], weekParts[2]));
                continue;
            }
            int[] monthParts = parseMonthLabel(t);
            if (monthParts != null) {
                out.add(new DynCol(plantCol, t, group, Kind.MONTH,
                        monthParts[0], monthParts[1], -1));
            }
        }
        if (out.isEmpty()) {
            return empty();
        }
        int total = out.get(out.size() - 1).col0() + 1;
        return new ModelProdSalesBundleAlignedLayout(Collections.unmodifiableList(out), total);
    }

    public boolean isEmpty() {
        return dynCols.isEmpty();
    }

    public List<DynCol> dynCols() {
        return dynCols;
    }

    public int totalCols() {
        return totalCols;
    }

    public ModelProdSalesWeekAxis weekAxis() {
        List<Integer> cols = new ArrayList<Integer>();
        List<String> labels = new ArrayList<String>();
        for (DynCol d : dynCols) {
            if (d.isWeek()) {
                cols.add(d.col0());
                labels.add(d.label());
            }
        }
        int[] arr = new int[cols.size()];
        for (int i = 0; i < cols.size(); i++) {
            arr[i] = cols.get(i);
        }
        return ModelProdSalesWeekAxis.ofArrays(arr, labels.toArray(new String[0]));
    }

    /**
     * 某月列对应的四周列范围 {@code [first, last]}（含）；找不到返回 null。
     */
    public int[] weekColsForMonth(DynCol monthCol) {
        if (monthCol == null || !monthCol.isMonth()) {
            return null;
        }
        int first = -1;
        int last = -1;
        for (DynCol d : dynCols) {
            if (!d.isWeek()) {
                continue;
            }
            if (d.year() != monthCol.year() || d.month() != monthCol.month()) {
                continue;
            }
            if (first < 0 || d.col0() < first) {
                first = d.col0();
            }
            if (d.col0() > last) {
                last = d.col0();
            }
        }
        return first >= 0 && last >= first ? new int[]{first, last} : null;
    }

    /** yy/m/w → [year, month, weekIndex0] */
    public static int[] parseWeekLabel(String label) {
        if (label == null || label.trim().isEmpty()) {
            return null;
        }
        String[] p = label.trim().split("/");
        if (p.length < 3) {
            return null;
        }
        try {
            int yy = Integer.parseInt(p[0].trim());
            int month = Integer.parseInt(p[1].trim());
            int day = Integer.parseInt(p[2].trim());
            int year = yy < 100 ? 2000 + yy : yy;
            int weekIndex;
            if (day == 1) {
                weekIndex = 0;
            } else if (day == 8) {
                weekIndex = 1;
            } else if (day == 15) {
                weekIndex = 2;
            } else if (day == 22) {
                weekIndex = 3;
            } else {
                return null;
            }
            if (month < 1 || month > 12) {
                return null;
            }
            return new int[]{year, month, weekIndex};
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /** Jan-26 → [year, month] */
    static int[] parseMonthLabel(String label) {
        if (label == null || label.trim().isEmpty()) {
            return null;
        }
        String t = label.trim();
        String[] months = {"Jan", "Feb", "Mar", "Apr", "May", "Jun",
                "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"};
        for (int i = 0; i < months.length; i++) {
            if (t.regionMatches(true, 0, months[i], 0, 3) && t.length() >= 6 && t.charAt(3) == '-') {
                try {
                    int yy = Integer.parseInt(t.substring(4).trim());
                    int year = yy < 100 ? 2000 + yy : yy;
                    return new int[]{year, i + 1};
                } catch (NumberFormatException ignored) {
                    return null;
                }
            }
        }
        return null;
    }

    /** 规范化分组标签（周列上方 period，如 Jul-26） */
    public static String normalizeGroupLabel(String raw, DynCol col) {
        if (raw != null && !raw.trim().isEmpty()) {
            return raw.trim();
        }
        if (col == null) {
            return "";
        }
        if (col.isWeek()) {
            return ModelProdSalesLayout.periodLabel(col.year(), col.month());
        }
        return String.format(Locale.ROOT, "%d", col.year());
    }
}
