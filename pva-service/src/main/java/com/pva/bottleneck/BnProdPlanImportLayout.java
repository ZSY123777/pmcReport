package com.pva.bottleneck;

import com.pva.excel.CellValues;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;

/**
 * 投产计划导入列位：按第 4 行表头识别，避免模板在固定列前/中间插列后仍按旧下标读错。
 */
final class BnProdPlanImportLayout {

    static final class ColumnMap {
        final int projectAuxCol;
        final int remarkCol;
        final int sheetTitleCol;
        final int factoryCol;
        final int modelCol;
        final int processCol;
        final int firstPeriodCol;

        ColumnMap(int projectAuxCol, int remarkCol, int sheetTitleCol, int factoryCol, int modelCol,
                  int processCol, int firstPeriodCol) {
            this.projectAuxCol = projectAuxCol;
            this.remarkCol = remarkCol;
            this.sheetTitleCol = sheetTitleCol;
            this.factoryCol = factoryCol;
            this.modelCol = modelCol;
            this.processCol = processCol;
            this.firstPeriodCol = firstPeriodCol;
        }

        int projectAuxCol() {
            return projectAuxCol;
        }

        int remarkCol() {
            return remarkCol;
        }

        int sheetTitleCol() {
            return sheetTitleCol;
        }

        int factoryCol() {
            return factoryCol;
        }

        int modelCol() {
            return modelCol;
        }

        int processCol() {
            return processCol;
        }

        int firstPeriodCol() {
            return firstPeriodCol;
        }
    }

    private BnProdPlanImportLayout() {
    }

    static ColumnMap fromHeader(Row header, FormulaEvaluator ev) {
        int projectAux = colOrDefault(header, "项目辅助", BnSheetLayout.ProdPlan.COL_PROJECT_AUX);
        int remark = colOrDefault(header, "备注", BnSheetLayout.ProdPlan.COL_REMARK);
        int sheetTitle = findHeaderColumn(header, "Sheet名称");
        if (sheetTitle == 0) {
            sheetTitle = findHeaderColumn(header, "SHEET");
        }
        if (sheetTitle == 0) {
            sheetTitle = BnSheetLayout.ProdPlan.COL_SHEET_TITLE;
        }
        int factory = findHeaderColumn(header, "生产工厂");
        if (factory == 0) {
            factory = colOrDefault(header, "工厂", BnSheetLayout.ProdPlan.COL_FACTORY);
        }
        int model = colOrDefault(header, "机种", BnSheetLayout.ProdPlan.COL_MODEL);
        int process = colOrDefault(header, "制程端", BnSheetLayout.ProdPlan.COL_PROCESS);

        int minPeriod = BnSheetLayout.ProdPlan.FIRST_PERIOD_COL;
        for (int c : new int[]{projectAux, remark, sheetTitle, factory, model, process}) {
            if (c > 0) {
                minPeriod = Math.max(minPeriod, c + 1);
            }
        }
        int firstPeriod = firstPeriodHeaderCol(header, minPeriod, BnSheetLayout.ProdPlan.MAX_PERIOD_COL, ev);
        if (firstPeriod == 0) {
            firstPeriod = BnSheetLayout.ProdPlan.FIRST_PERIOD_COL;
        }
        return new ColumnMap(projectAux, remark, sheetTitle, factory, model, process, firstPeriod);
    }

    private static int firstPeriodHeaderCol(Row header, int fromCol, int toCol, FormulaEvaluator ev) {
        for (int c = fromCol; c <= toCol; c++) {
            if (periodHeaderLabel(header, c, ev).isEmpty()) {
                continue;
            }
            return c;
        }
        return 0;
    }

    static String periodHeaderLabel(Row header, int col, FormulaEvaluator ev) {
        Cell cell = header == null ? null : header.getCell(col - 1);
        String label = BnPeriodUtil.importPeriodHeaderLabel(cell);
        if (!label.isEmpty()) {
            return label;
        }
        return BnPeriodUtil.importRangeLabel(headerCellText(header, col, ev));
    }

    private static String headerCellText(Row row, int col, FormulaEvaluator ev) {
        if (row == null) {
            return "";
        }
        Cell cell = row.getCell(col - 1);
        if (cell == null) {
            return "";
        }
        if (ev != null) {
            try {
                org.apache.poi.ss.usermodel.CellValue cv = ev.evaluate(cell);
                if (cv != null && cv.getCellType() == org.apache.poi.ss.usermodel.CellType.STRING) {
                    String s = cv.getStringValue();
                    return s == null ? "" : s.trim();
                }
            } catch (RuntimeException ignored) {
                // fall through
            }
        }
        String raw = CellValues.rawCellText(cell);
        return raw == null ? "" : raw.trim();
    }

    private static int colOrDefault(Row header, String keyword, int defaultCol) {
        int col = findHeaderColumn(header, keyword);
        return col > 0 ? col : defaultCol;
    }

    private static int findHeaderColumn(Row header, String keyword) {
        if (header == null || keyword == null || keyword.isEmpty()) {
            return 0;
        }
        short last = header.getLastCellNum();
        if (last < 0) {
            return 0;
        }
        for (int c = 1; c <= last; c++) {
            String t = headerCellText(header, c, null);
            if (keyword.equals(t) || t.contains(keyword)) {
                return c;
            }
        }
        return 0;
    }
}
