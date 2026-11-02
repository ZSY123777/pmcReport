package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;

/**
 * 到料计划：数据区截止标记「以上此行填充」（到此行上一行截止）+ 辅助格 {@link #HELPER_LAST_ROW_COL} 供瓶颈公式引用。
 */
public final class BnArrivalPlan {

    /** 用户可在 A 列填写；标记行本身及以下不参与 MATCH/INDEX。 */
    public static final String CAP_MARKER = "以上此行填充";

    /** 旧导出误写「列」，读表/AB1 仍识别以便兼容。 */
    static final String LEGACY_CAP_MARKER = "以上此列填充";

    /** 到料计划!$AB$1：=IFERROR(MATCH(标记,$A:$A,0)-1, …) */
    public static final int HELPER_LAST_ROW_COL = 28;

    private BnArrivalPlan() {
    }

    public static boolean isCapMarker(String materialNo) {
        if (materialNo == null) {
            return false;
        }
        String t = materialNo.trim();
        return CAP_MARKER.equals(t) || LEGACY_CAP_MARKER.equals(t);
    }

    /** 导出收尾：写截止行（整行标黄）+ 辅助公式（汇总/分机种公式均读辅助格）。 */
    public static int appendCapMarkerAndHelper(Sheet sheet, int markerExcelRow1, int highlightLastCol1) {
        int r = Math.max(markerExcelRow1, BnSheetLayout.ArrivalPlan.DATA_START_ROW);
        int lastCol = Math.max(highlightLastCol1, BnSheetLayout.ArrivalPlan.COL_MATERIAL);
        BnCellWriter.set(sheet, r, BnSheetLayout.ArrivalPlan.COL_MATERIAL, CAP_MARKER);
        paintCapMarkerRow(sheet, r, lastCol);
        writeLastRowHelperFormula(sheet);
        BnExportSession.setArrivalExportLastPeriodCol(Math.max(highlightLastCol1,
                BnSheetLayout.ArrivalPlan.FIRST_PERIOD_COL));
        return r;
    }

    private static void paintCapMarkerRow(Sheet sheet, int row1, int lastCol1) {
        Workbook wb = sheet.getWorkbook();
        CellStyle fill = capMarkerRowStyle(wb);
        Row row = sheet.getRow(row1 - 1);
        if (row == null) {
            row = sheet.createRow(row1 - 1);
        }
        for (int c = 1; c <= lastCol1; c++) {
            Cell cell = row.getCell(c - 1);
            if (cell == null) {
                cell = row.createCell(c - 1);
            }
            cell.setCellStyle(fill);
            if (c == BnSheetLayout.ArrivalPlan.COL_MATERIAL) {
                cell.setCellValue(CAP_MARKER);
            } else {
                cell.setBlank();
            }
        }
    }

    private static CellStyle capMarkerRowStyle(Workbook wb) {
        CellStyle st = wb.createCellStyle();
        st.setFillForegroundColor(IndexedColors.YELLOW.getIndex());
        st.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        Font font = wb.createFont();
        font.setFontName("微软雅黑");
        font.setFontHeightInPoints((short) 9);
        st.setFont(font);
        return st;
    }

    /** 数据最后一行 Excel 行号（1-based）；无数据时返回表头行。 */
    public static int markerRowAfterData(int lastDataExcelRow1) {
        if (lastDataExcelRow1 < BnSheetLayout.ArrivalPlan.DATA_START_ROW) {
            return BnSheetLayout.ArrivalPlan.DATA_START_ROW;
        }
        return lastDataExcelRow1 + 1;
    }

    public static void writeLastRowHelperFormula(Sheet sheet) {
        String sh = BnExcelRef.sheet(BnSheetNames.ARRIVAL_PLAN);
        String f = lastDataRowMatchExpr(sh);
        BnCellWriter.setFormula(sheet, BnSheetLayout.ArrivalPlan.HEADER_ROW, HELPER_LAST_ROW_COL, f);
    }

    /** 公式内嵌：有效数据末行（1-based）= 标记行 - 1；无标记时回退大 row，兼容旧表。 */
    static String lastDataRowMatchExpr(String shQuoted) {
        int fallback = 50000;
        String aCol = shQuoted + "!$A:$A,0)-1";
        String matchPrimary = "IFERROR(MATCH(" + BnExcelRef.lit(CAP_MARKER) + "," + aCol;
        String matchLegacy = "IFERROR(MATCH(" + BnExcelRef.lit(LEGACY_CAP_MARKER) + "," + aCol;
        return "MAX(" + (BnSheetLayout.ArrivalPlan.DATA_START_ROW - 1) + "," + matchPrimary + ","
                + matchLegacy + "," + fallback + ")))";
    }

    /** 分机种/汇总到料公式内嵌：按 A 列「以上此行填充」行截止（非按列截止）。 */
    public static String lastDataRowBoundExpr() {
        return lastDataRowMatchExpr(BnExcelRef.sheet(BnSheetNames.ARRIVAL_PLAN));
    }

    /** 到料计划 AB1 与 {@link #lastDataRowBoundExpr()} 相同，便于在表内一眼看到截止行怎么算。 */
    public static String lastDataRowRef() {
        String sh = BnExcelRef.sheet(BnSheetNames.ARRIVAL_PLAN);
        return sh + "!" + BnExcelRef.addrAbs(HELPER_LAST_ROW_COL, BnSheetLayout.ArrivalPlan.HEADER_ROW);
    }

    public static String periodHeaderRange(int lastPeriodCol1) {
        String sh = BnExcelRef.sheet(BnSheetNames.ARRIVAL_PLAN);
        int hdr = BnSheetLayout.ArrivalPlan.HEADER_ROW;
        String c1 = BnExcelRef.colLetter(BnSheetLayout.ArrivalPlan.FIRST_PERIOD_COL);
        String cN = BnExcelRef.colLetter(lastPeriodCol1);
        return sh + "!$" + c1 + "$" + hdr + ":$" + cN + "$" + hdr;
    }
}
