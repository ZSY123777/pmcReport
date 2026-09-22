package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Sheet;

/**
 * 各 Sheet 列宽、行高（来源：20260906 标准瓶颈表，写死在代码中）。
 */
public final class BnSheetTheme {

    private BnSheetTheme() {
    }

    public static final class AltGroup {
        public static final float HEADER_HEIGHT = 27f;
        public static final double[] COL_WIDTHS = {14.89, 7.11, 33.33, 9.11, 10.55};
    }

    public static final class ProdPlan {
        public static final float HEADER_HEIGHT = 15.75f;
        public static final float DATA_HEIGHT = 11.4f;
        public static final int[] COLS = {1, 2, 3, 4, 5, 6, 7, 9, 12, 15, 16, 20, 21, 22, 23};
        public static final double[] WIDTHS = {25.33, 9.33, 28.0, 8.66, 9.22, 9.89, 9.22, 9.0, 10.55, 10.78, 9.22, 9.0, 9.22, 9.11, 12.33};
        public static final double DEFAULT_PERIOD_WIDTH = 9.22;
    }

    public static final class BomList {
        public static final float HEADER_HEIGHT = 15f;
        public static final float SUB_HEADER_HEIGHT = 15f;
        public static final float DATA_HEIGHT = 15f;
        public static final int[] COLS = {1, 2, 3, 4, 5, 6, 7, 8, 10, 11, 12, 18, 21, 22};
        public static final double[] WIDTHS = {31.11, 12.89, 9.89, 10.44, 9.89, 19.44, 16.0, 9.89, 10.33, 48.55, 9.89, 9.89, 8.66, 8.66};
        public static final double DEFAULT_COL_WIDTH = 9.89;
    }

    public static final class MaterialMaster {
        public static final int[] COLS = {2, 3, 4, 5, 6, 7, 9, 11, 13, 14, 15, 16, 17, 18, 19, 20, 21};
        public static final double[] WIDTHS = {15.55, 16.44, 3.66, 38.44, 6.44, 10.11, 5.44, 10.11, 5.44, 7.33, 9.11, 10.11, 13.66, 20.11, 18.33, 6.44, 5.44};
        public static final double DEFAULT_COL_WIDTH = 10.0;
    }

    public static final class RdDemand {
        public static final float HEADER_HEIGHT = 17.4f;
        public static final float DATA_HEIGHT = 17.4f;
        public static final int[] COLS = {2, 3, 4, 5, 6, 7, 8, 9, 12, 13, 14, 15, 21};
        public static final double[] WIDTHS = {51.55, 14.66, 15.44, 9.11, 17.22, 9.11, 12.55, 9.11, 15.33, 9.44, 8.89, 9.11, 12.78};
        public static final double DEFAULT_PERIOD_WIDTH = 9.5;
    }

    public static final class Inventory {
        public static final int[] COLS = {1, 2, 3, 4, 5, 6, 7, 8, 9, 12, 13, 14, 15, 16, 19, 20, 22, 23};
        public static final double[] WIDTHS = {9.55, 18.33, 3.66, 38.44, 3.66, 7.33, 16.44, 11.55, 14.22, 11.55, 13.89, 15.33, 15.22, 11.55, 6.55, 9.0, 20.66, 17.89};
        public static final double DEFAULT_COL_WIDTH = 11.0;
    }

    public static final class InventoryBlock {
        public static final float HEADER_HEIGHT = 15.6f;
        public static final int[] COLS = {2, 9, 14, 18};
        public static final double[] WIDTHS = {12.11, 10.66, 13.66, 14.55};
        public static final double DEFAULT_COL_WIDTH = 10.5;
    }

    public static final class ArrivalPlan {
        public static final float DATA_HEIGHT = 15f;
        public static final int[] COLS = {1, 2, 5, 6, 7, 10, 13, 15};
        public static final double[] WIDTHS = {13.11, 11.55, 11.55, 12.55, 11.55, 12.55, 11.55, 12.55};
        public static final double DEFAULT_PERIOD_WIDTH = 11.55;
    }

    public static final class LocationOwner {
        public static final float HEADER_HEIGHT = 30f;
        public static final float DATA_HEIGHT = 15f;
        public static final int[] COLS = {1, 3, 4, 5, 6};
        public static final double[] WIDTHS = {8.89, 19.0, 13.78, 5.44, 10.33};
        public static final double DEFAULT_COL_WIDTH = 12.0;
    }

    public static void applyColWidths(Sheet sheet, int[] cols, double[] widths) {
        for (int i = 0; i < cols.length && i < widths.length; i++) {
            setColWidth(sheet, cols[i], widths[i]);
        }
    }

    public static void applyColWidthRange(Sheet sheet, int fromCol1, int toCol1, double width) {
        for (int c = fromCol1; c <= toCol1; c++) {
            setColWidth(sheet, c, width);
        }
    }

    public static void setColWidth(Sheet sheet, int col1, double width) {
        sheet.setColumnWidth(col1 - 1, (int) Math.round(width * 256));
    }

    public static void setRowHeight(Sheet sheet, int row1, float heightPt) {
        if (heightPt <= 0) {
            return;
        }
        org.apache.poi.ss.usermodel.Row row = sheet.getRow(row1 - 1);
        if (row == null) {
            row = sheet.createRow(row1 - 1);
        }
        row.setHeightInPoints(heightPt);
    }
}
