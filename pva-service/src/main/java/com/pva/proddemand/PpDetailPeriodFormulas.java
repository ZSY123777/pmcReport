package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 投产明细 Plan Output：与原始上传表同一套公式。
 * IF(ISBLANK(OFFSET(RI,0,$K)),OFFSET(PI),OFFSET(RI))*OFFSET(INDEX(良率,MATCH($B,良率!$A:$A),MATCH(周头)),0,$K)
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
        return defaultFormula(layout, excelRow1, col1, meta, null);
    }

    static String defaultFormula(PpSheetLayout layout, int excelRow1, int col1, Map<String, Object> meta,
                                 List<Integer> weekColsOrdered) {
        return defaultFormula(layout, excelRow1, col1, meta, weekColsOrdered, null);
    }

    static String defaultFormula(PpSheetLayout layout, int excelRow1, int col1, Map<String, Object> meta,
                                 List<Integer> weekColsOrdered, Collection<Map<String, Object>> scopeRows) {
        return defaultFormula(layout, excelRow1, col1, meta, weekColsOrdered, scopeRows, null);
    }

    static String defaultFormula(PpSheetLayout layout, int excelRow1, int col1, Map<String, Object> meta,
                                 List<Integer> weekColsOrdered, Collection<Map<String, Object>> scopeRows,
                                 java.util.List<PpModuleInputFormulas.RowRef> placed) {
        if (layout == null || meta == null) {
            return null;
        }
        String item = str(meta.get("Item"));
        if (isPlanOutput(item)) {
            int weekOff = PpProcessCycle.resolveWeekIndexOffset(meta, scopeRows);
            if (weekColsOrdered != null
                    && !PpDetailWeekOffsetGuard.allowPlanOutputFormula(col1, weekColsOrdered, weekOff)) {
                return null;
            }
            int kCol1 = layout.processSubCol + 1;
            int[] piRi = piRiExcelRows(excelRow1, placed, meta, kCol1);
            return planOutputYieldFormula(layout, excelRow1, col1, piRi[0], piRi[1], weekOff, weekColsOrdered);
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
                                      java.util.Set<Integer> manualCols1Based, List<Integer> weekColsOrdered) {
        writeMissingFormulas(sheet, layout, excelRow1, meta, weekCols1Based, manualCols1Based, weekColsOrdered, null);
    }

    static void writeMissingFormulas(Sheet sheet, PpSheetLayout layout, int excelRow1, Map<String, Object> meta,
                                      java.util.Collection<Integer> weekCols1Based,
                                      java.util.Set<Integer> manualCols1Based, List<Integer> weekColsOrdered,
                                      Collection<Map<String, Object>> scopeRows) {
        writeMissingFormulas(sheet, layout, excelRow1, meta, weekCols1Based, manualCols1Based, weekColsOrdered,
                scopeRows, null);
    }

    static void writeMissingFormulas(Sheet sheet, PpSheetLayout layout, int excelRow1, Map<String, Object> meta,
                                      java.util.Collection<Integer> weekCols1Based,
                                      java.util.Set<Integer> manualCols1Based, List<Integer> weekColsOrdered,
                                      Collection<Map<String, Object>> scopeRows,
                                      java.util.List<PpModuleInputFormulas.RowRef> placed) {
        if (sheet == null || layout == null || weekCols1Based == null) {
            return;
        }
        List<Integer> weeks = weekColsOrdered != null ? weekColsOrdered : new java.util.ArrayList<>(weekCols1Based);
        for (int col1 : weekCols1Based) {
            if (manualCols1Based != null && manualCols1Based.contains(col1)) {
                continue;
            }
            Row row = sheet.getRow(excelRow1 - 1);
            Cell existing = row == null ? null : row.getCell(col1 - 1);
            if (existing != null && existing.getCellType() == org.apache.poi.ss.usermodel.CellType.NUMERIC) {
                continue;
            }
            String f = defaultFormula(layout, excelRow1, col1, meta, weeks, scopeRows, placed);
            if (f == null) {
                continue;
            }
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
     * 原始上传表：OFFSET(上一行,0,$K) 取实投，空则再偏一行取理论；良率 MATCH 辅助列 B↔良率 A，再 OFFSET($K)。
     */
    private static String planOutputYieldFormula(PpSheetLayout layout, int excelRow1, int col1, int piRow1,
                                                 int riRow1, int cycle, List<Integer> weekCols) {
        if (weekCols != null && !weekCols.isEmpty()) {
            int destIdx = weekCols.indexOf(col1);
            int srcIdx = destIdx + cycle;
            if (destIdx < 0 || srcIdx < 0 || srcIdx >= weekCols.size()) {
                return null;
            }
        }
        String destCol = PpExportTemplateTrim.columnName(col1);
        String kRef = "$" + PpExportTemplateTrim.columnName(layout.processSubCol + 1) + excelRow1;
        int riRow = Math.max(1, riRow1);
        int piRow = Math.max(1, piRow1);
        String riOff = "OFFSET(" + destCol + riRow + ",0," + kRef + ")";
        String piOff = piRow == riRow - 1
                ? "OFFSET(" + destCol + riRow + ",-1," + kRef + ")"
                : "OFFSET(" + destCol + piRow + ",0," + kRef + ")";
        String input = "IF(ISBLANK(" + riOff + ")," + piOff + "," + riOff + ")";
        String yieldVal = "OFFSET(INDEX(" + YIELD_SHEET + "!$P:$BK,MATCH($B" + excelRow1
                + "," + YIELD_SHEET + "!$A:$A,0),MATCH(" + destCol + "$" + WEEK_HEADER_ROW
                + "," + YIELD_SHEET + "!$P$3:$BK$3,0)),0," + kRef + ")";
        return input + "*" + yieldVal;
    }

    /** PC 排序导出时 PI/RI/PO 不一定相邻，按 trio 找真实 Excel 行（与 {@link PpPlanOutputValues#sibling} 一致）。 */
    private static int[] piRiExcelRows(int poExcelRow1, java.util.List<PpModuleInputFormulas.RowRef> placed,
                                       Map<String, Object> meta, int kCol1) {
        int piRow = Math.max(1, poExcelRow1 - 2);
        int riRow = Math.max(1, poExcelRow1 - 1);
        if (placed == null || placed.isEmpty()) {
            return new int[] {piRow, riRow};
        }
        PpModuleInputFormulas.RowRef po = null;
        for (PpModuleInputFormulas.RowRef r : placed) {
            if (r.excelRow1 == poExcelRow1) {
                po = r;
                break;
            }
        }
        if (po == null && meta != null && isPlanOutput(str(meta.get("Item")))) {
            po = new PpModuleInputFormulas.RowRef(poExcelRow1, meta, java.util.Set.of(), kCol1);
        }
        if (po == null || !"PO".equals(po.item)) {
            return new int[] {piRow, riRow};
        }
        PpModuleInputFormulas.RowRef pi = PpPlanOutputValues.sibling(placed, po, "PI");
        PpModuleInputFormulas.RowRef ri = PpPlanOutputValues.sibling(placed, po, "RI");
        if (pi != null) {
            piRow = pi.excelRow1;
        }
        if (ri != null) {
            riRow = ri.excelRow1;
        }
        return new int[] {piRow, riRow};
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
