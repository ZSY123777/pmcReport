package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 投产明细导出：周列默认公式（良率 PO、Module 联动），样式处理后再刷一遍以免被覆盖。 */
final class PpDetailExportFormulas {

    private PpDetailExportFormulas() {
    }

    /**
     * 周列是否把库里的 QtyValue 写进格子。
     * Plan Output / 公式 Module Plan Input：无批注则留空走公式；有批注才写入手填数。
     */
    static boolean writeDbWeekQty(Map<String, Object> meta, Collection<Map<String, Object>> scopeRows, String note) {
        if (note != null && !note.trim().isEmpty()) {
            return true;
        }
        String item = str(meta.get("Item")).toLowerCase(Locale.ROOT);
        if (item.contains("plan") && item.contains("output")) {
            return false;
        }
        if (item.contains("plan") && item.contains("input") && isModuleStage(meta.get("ProcessStage"))) {
            String line = projectLineKey(meta);
            int modPi = 0;
            for (Map<String, Object> r : scopeRows) {
                if (!projectLineKey(r).equals(line)) {
                    continue;
                }
                String it = str(r.get("Item")).toLowerCase(Locale.ROOT);
                if (it.contains("plan") && it.contains("input") && isModuleStage(r.get("ProcessStage"))) {
                    modPi++;
                }
            }
            if (modPi <= 1) {
                return false;
            }
            return PpFactoryField.isBaselineFactory(str(meta.get("BatchQty")));
        }
        return true;
    }

    private static boolean isModuleStage(Object stage) {
        String t = str(stage).toLowerCase(Locale.ROOT);
        return t.contains("module") || t.contains("模块");
    }

    private static String projectLineKey(Map<String, Object> row) {
        return str(row.get("ProjectName")) + "|" + str(row.get("ProjectCode")) + "|"
                + str(row.get("LineType")).trim().toLowerCase(Locale.ROOT);
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    static void applyWeekFormulas(Sheet sheet, PpSheetLayout layout,
                                  List<PpModuleInputFormulas.RowRef> placed,
                                  List<Map<String, Object>> placedMeta,
                                  List<Integer> weekCols) {
        if (sheet == null || layout == null || placed == null || weekCols == null || placed.isEmpty()) {
            return;
        }
        for (int i = 0; i < placed.size(); i++) {
            PpModuleInputFormulas.RowRef self = placed.get(i);
            Map<String, Object> meta = placedMeta != null && i < placedMeta.size()
                    ? placedMeta.get(i) : Map.of();
            PpDetailPeriodFormulas.writeMissingFormulas(sheet, layout, self.excelRow1, meta, weekCols,
                    self.manualWeekCols);
        }
        for (PpModuleInputFormulas.RowRef self : placed) {
            for (int col : weekCols) {
                if (self.manualWeekCols.contains(col)) {
                    continue;
                }
                String formula = PpModuleInputFormulas.formula(self, col, placed, weekCols);
                if (formula == null || formula.isEmpty()) {
                    continue;
                }
                Row row = sheet.getRow(self.excelRow1 - 1);
                if (row == null) {
                    row = sheet.createRow(self.excelRow1 - 1);
                }
                Cell cell = row.getCell(col - 1);
                if (cell == null) {
                    cell = row.createCell(col - 1);
                }
                String stored = formula.startsWith("=") ? formula.substring(1) : formula;
                cell.setCellFormula(stored);
            }
        }
    }
}
