package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

import java.util.Map;

/**
 * 投产明细周期格默认公式（与 2026 投产需求计划模版一致）。
 * 库中无 QtyValue 时导出写公式（良率用「良率」表 INDEX/MATCH，不写成算好的数）。
 */
final class PpDetailPeriodFormulas {

    private static final int HEADER_ROW = 3;
    private static final String YIELD_SHEET = "良率";

    private PpDetailPeriodFormulas() {
    }

    /** 是否应对该格写默认公式（仅周列，不含月/年 Total）。 */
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
        if (sheet == null || layout == null || weekCols1Based == null) {
            return;
        }
        for (int col1 : weekCols1Based) {
            if (manualCols1Based != null && manualCols1Based.contains(col1)) {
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
            if (cell != null && cell.getCellType() == org.apache.poi.ss.usermodel.CellType.FORMULA) {
                continue;
            }
            if (cell == null) {
                cell = row.createCell(col1 - 1);
            }
            cell.setCellFormula(stripLeadingEquals(f));
        }
    }

    private static String planOutputYieldFormula(PpSheetLayout layout, int excelRow1, int col1) {
        String col = PpExportTemplateTrim.columnName(col1);
        String kCol = PpExportTemplateTrim.columnName(layout.processSubCol + 1);
        String joinCol = PpExportTemplateTrim.columnName(layout.joinColStart + 1);
        String poCell = col + excelRow1;
        String kRef = "$" + kCol + "$" + excelRow1;
        String joinRef = "$" + joinCol + "$" + excelRow1;
        String dateRef = col + "$" + HEADER_ROW;
        // 制程周期格：-4 往前 4 周，-1 往前 1 周（列偏移直接用该格，不取绝对值）
        String shiftedDate = "OFFSET(" + dateRef + ",0," + kRef + ")";
        String riPick = "OFFSET(" + poCell + ",-1," + kRef + ")";
        String piPick = "OFFSET(" + poCell + ",-2," + kRef + ")";
        String yield = "INDEX('" + YIELD_SHEET + "'!$P:$BK,MATCH(" + joinRef + ",'" + YIELD_SHEET
                + "'!$A:$A,0),MATCH(" + shiftedDate + ",'" + YIELD_SHEET + "'!$P$3:$BK$3,0))";
        return "IF(" + shiftedDate + "<=TODAY(),IF(ISBLANK(" + riPick + "),\"-\"," + riPick + "),IF(ISBLANK("
                + piPick + "),\"-\",IFERROR(" + piPick + "*" + yield + ",\"-\")))";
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
