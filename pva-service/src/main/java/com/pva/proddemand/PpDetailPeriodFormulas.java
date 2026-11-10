package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

import java.util.Map;

/**
 * 投产明细周期格默认公式（与上传模版 Plan Output 一致：上一行 OFFSET + 良率 INDEX/MATCH）。
 */
final class PpDetailPeriodFormulas {

    private static final int WEEK_HEADER_ROW = 3;
    private static final String YIELD_SHEET = "良率";

    private PpDetailPeriodFormulas() {
    }

    static boolean supportsDefaultFormula(PpPeriodHeader ph) {
        return ph != null && PpPeriodHeader.KIND_WEEK.equals(ph.kind);
    }

    static String defaultFormula(PpSheetLayout layout, int excelRow1, int col1, Map<String, Object> meta) {
        if (layout == null || meta == null) {
            return null;
        }
        String item = str(meta.get("Item"));
        if (isPlanOutput(item)) {
            return planOutputYieldFormula(layout, excelRow1, col1);
        }
        return null;
    }

    static void writeMissingFormulas(Sheet sheet, PpSheetLayout layout, int excelRow1, Map<String, Object> meta,
                                      java.util.Collection<Integer> weekCols1Based,
                                      java.util.Set<Integer> manualCols1Based) {
        writeMissingFormulas(sheet, layout, excelRow1, meta, weekCols1Based, manualCols1Based, null);
    }

    static void writeMissingFormulas(Sheet sheet, PpSheetLayout layout, int excelRow1, Map<String, Object> meta,
                                      java.util.Collection<Integer> weekCols1Based,
                                      java.util.Set<Integer> manualCols1Based,
                                      java.util.Map<Integer, java.time.LocalDate> colToDate) {
        if (sheet == null || layout == null || weekCols1Based == null) {
            return;
        }
        for (int col1 : weekCols1Based) {
            if (manualCols1Based != null && manualCols1Based.contains(col1)) {
                continue;
            }
            if (colToDate != null && PpWeekWindow.isHistoricalWeek(colToDate.get(col1))) {
                continue;
            }
            String f = defaultFormula(layout, excelRow1, col1, meta);
            if (f == null) {
                continue;
            }
            Row row = sheet.getRow(excelRow1 - 1);
            if (row == null) {
                row = sheet.createRow(excelRow1 - 1);
            }
            Cell cell = row.getCell(col1 - 1);
            if (cell == null) {
                cell = row.createCell(col1 - 1);
            }
            cell.setCellFormula(stripLeadingEquals(f));
        }
    }

    /**
     * IF(ISBLANK(OFFSET(上,-,K)),OFFSET(上,-1,K),OFFSET(上,0,K)) * SUMIFS(OFFSET(良率同列,K),良率A,joinKey)
     * 不用 MATCH/INDEX，SUMIFS 找不到时返回 0 而非 #N/A。
     */
    private static String planOutputYieldFormula(PpSheetLayout layout, int excelRow1, int col1) {
        String col = PpExportTemplateTrim.columnName(col1);
        String kCol = PpExportTemplateTrim.columnName(layout.processSubCol + 1);
        String yieldKeyCol = PpExportTemplateTrim.columnName(yieldKeyCol1(layout));
        String kRef = "$" + kCol + "$" + excelRow1;
        String joinRef = "$" + yieldKeyCol + "$" + excelRow1;
        int aboveRow = Math.max(1, excelRow1 - 1);
        String above = col + aboveRow;
        String piPick = "IF(ISBLANK(OFFSET(" + above + ",0," + kRef + ")),OFFSET(" + above + ",-1," + kRef + "),OFFSET("
                + above + ",0," + kRef + "))";
        String yieldBase = "'" + YIELD_SHEET + "'!" + col + "$1:" + col + "$4000";
        String yieldShifted = "OFFSET(" + yieldBase + ",0," + kRef + ")";
        String criteriaRange = "'" + YIELD_SHEET + "'!$A$1:$A$4000";
        String yieldPart = "SUMIFS(" + yieldShifted + "," + criteriaRange + "," + joinRef + ")";
        return "IF(OR(ISBLANK(" + piPick + "),(" + piPick + ")=0),\"\",IFERROR(" + piPick + "*" + yieldPart + ",\"\"))";
    }

    private static int yieldKeyCol1(PpSheetLayout layout) {
        if (layout.joinColEnd >= layout.joinColStart + 1) {
            return layout.joinColStart + 2;
        }
        return layout.joinColStart + 1;
    }

    private static boolean isPlanOutput(String item) {
        String t = item == null ? "" : item.trim().toLowerCase();
        return t.contains("plan") && t.contains("output");
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private static String stripLeadingEquals(String formula) {
        String f = formula == null ? "" : formula.trim();
        return f.startsWith("=") ? f.substring(1) : f;
    }
}
