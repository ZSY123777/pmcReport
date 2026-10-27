package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** 投产明细导出：周列默认公式（良率 PO、Module 联动），样式处理后再刷一遍以免被覆盖。 */
final class PpDetailExportFormulas {

    private PpDetailExportFormulas() {
    }

    /**
     * 周列是否把库里的 QtyValue 写进格子。
     * Plan Output / 公式 Module Plan Input：无批注则留空走公式；有批注才写入手填数。
     */
    static boolean writeDbWeekQty(Map<String, Object> meta, Collection<Map<String, Object>> scopeRows, String note) {
        return writeDbWeekQty(meta, scopeRows, note, false);
    }

    /**
     * @param hasStoredQty 库里有实际 QtyValue（如 85）时写回格子，不要被公式结果（如 212）盖掉。
     */
    static boolean writeDbWeekQty(Map<String, Object> meta, Collection<Map<String, Object>> scopeRows, String note,
                                  boolean hasStoredQty) {
        if (note != null && !note.trim().isEmpty()) {
            return true;
        }
        String item = str(meta.get("Item")).toLowerCase(Locale.ROOT);
        if (item.contains("plan") && item.contains("output")) {
            return false;
        }
        if (hasStoredQty) {
            return true;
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

    /** Plan Output 走公式，只有批注手填才盖库值。 */
    static boolean shouldOverlayDbWeekQty(Map<String, Object> meta, String note) {
        if (note != null && !note.trim().isEmpty()) {
            return true;
        }
        String item = str(meta.get("Item")).toLowerCase(Locale.ROOT);
        return !(item.contains("plan") && item.contains("output"));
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

    private static java.time.LocalDate weekHeaderDate(Row header, Row dateBand, int col0, int headerRow1) {
        java.time.LocalDate d = PpExportSheetStyles.dateAt(header == null ? null : header.getCell(col0));
        if (d != null) {
            PpPeriodHeader h = PpPeriodHeader.parse(header.getCell(col0), col0 + 1);
            if (h != null && PpPeriodHeader.KIND_WEEK.equals(h.kind)) {
                return d;
            }
            if (PpExportSheetStyles.dateAt(header.getCell(col0)) != null) {
                return d;
            }
        }
        if (headerRow1 > 2 && dateBand != null) {
            PpPeriodHeader h = PpPeriodHeader.parse(dateBand.getCell(col0), col0 + 1);
            if (h != null && PpPeriodHeader.KIND_WEEK.equals(h.kind) && h.periodDate != null) {
                return h.periodDate;
            }
            d = PpExportSheetStyles.dateAt(dateBand.getCell(col0));
            if (d != null) {
                return d;
            }
        }
        return null;
    }

    /** 全量导出 XML 填完后，按表上已有行补写 Plan Output / Module Plan Input 公式。 */
    static void applyFromSheet(Sheet sheet, PpSheetLayout layout, int headerRow1, int dataStart1, int dataEnd1) {
        applyFromSheet(sheet, layout, headerRow1, dataStart1, dataEnd1, Map.of());
    }

    static void applyFromSheet(Sheet sheet, PpSheetLayout layout, int headerRow1, int dataStart1, int dataEnd1,
                               Map<String, BigDecimal> yields) {
        if (sheet == null || layout == null || dataEnd1 < dataStart1) {
            return;
        }
        Row header = sheet.getRow(headerRow1 - 1);
        if (header == null) {
            return;
        }
        Row dateBand = headerRow1 > 2 ? sheet.getRow(0) : null;
        List<Integer> weekCols = new ArrayList<>();
        int last = Math.max(header.getLastCellNum(), dateBand == null ? 0 : dateBand.getLastCellNum());
        for (int c = Math.max(0, layout.itemCol + 1); c < last; c++) {
            if (weekHeaderDate(header, dateBand, c, headerRow1) != null) {
                weekCols.add(c + 1);
            }
        }
        if (weekCols.isEmpty()) {
            return;
        }
        List<PpModuleInputFormulas.RowRef> placed = new ArrayList<>();
        List<Map<String, Object>> placedMeta = new ArrayList<>();
        Map<String, Object> carried = new LinkedHashMap<>();
        for (int r = dataStart1; r <= dataEnd1; r++) {
            Row row = sheet.getRow(r - 1);
            if (row == null) {
                continue;
            }
            String pc = textAt(row, layout.pcCol);
            if (!pc.isEmpty()) {
                carried.put("PC", pc);
                putIfPresent(carried, "ProductFamily", textAt(row, layout.productFamilyCol));
                putIfPresent(carried, "PM", textAt(row, layout.pmCol));
                putIfPresent(carried, "ProjectName", textAt(row, layout.projectNameCol));
                putIfPresent(carried, "ProjectCode", textAt(row, layout.projectCodeCol));
                putIfPresent(carried, "BatchQty", textAt(row, layout.batchQtyCol));
                putIfPresent(carried, "LineType", textAt(row, layout.lineTypeCol));
                putIfPresent(carried, "ProcessStage", textAt(row, layout.processStageCol));
            }
            if (str(carried.get("PC")).isEmpty()) {
                continue;
            }
            Map<String, Object> meta = new LinkedHashMap<>(carried);
            String processSub = textAt(row, layout.processSubCol);
            if (!processSub.isEmpty()) {
                meta.put("ProcessSub", processSub);
            }
            String item = textAt(row, layout.itemCol);
            if (!item.isEmpty()) {
                meta.put("Item", item);
            }
            HashSet<Integer> manual = new HashSet<>();
            for (int col1 : weekCols) {
                Cell cell = row.getCell(col1 - 1);
                if (cell == null) {
                    continue;
                }
                // 库值已写成数字（含 Plan Output 的 0/85）时不要再套公式。
                if (cell.getCellType() == CellType.NUMERIC) {
                    manual.add(col1);
                }
            }
            placed.add(new PpModuleInputFormulas.RowRef(r, meta, manual, layout.processSubCol + 1));
            placedMeta.add(meta);
        }
        applyWeekFormulas(sheet, layout, placed, placedMeta, weekCols);
    }

    private static void putIfPresent(Map<String, Object> meta, String key, String value) {
        if (value != null && !value.isEmpty()) {
            meta.put(key, value);
        }
    }

    private static boolean isFormulaLogicItem(Map<String, Object> meta) {
        String item = str(meta.get("Item")).toLowerCase(Locale.ROOT);
        if (item.contains("plan") && item.contains("output")) {
            return true;
        }
        return item.contains("plan") && item.contains("input") && isModuleStage(meta.get("ProcessStage"));
    }

    private static String textAt(Row row, int col0) {
        if (row == null || col0 < 0) {
            return "";
        }
        try {
            return com.pva.excel.CellValues.rawCellText(row.getCell(col0)).trim();
        } catch (RuntimeException ex) {
            return "";
        }
    }

    static void applyWeekFormulas(Sheet sheet, PpSheetLayout layout,
                                  List<PpModuleInputFormulas.RowRef> placed,
                                  List<Map<String, Object>> placedMeta,
                                  List<Integer> weekCols) {
        applyWeekFormulas(sheet, layout, placed, placedMeta, weekCols, false);
    }

    /**
     * @param formulasBeforeDbOverlay true：周列先写默认/Module 公式，再由 {@link #overlayDbWeekQty} 用库值覆盖。
     */
    static void applyWeekFormulas(Sheet sheet, PpSheetLayout layout,
                                  List<PpModuleInputFormulas.RowRef> placed,
                                  List<Map<String, Object>> placedMeta,
                                  List<Integer> weekCols, boolean formulasBeforeDbOverlay) {
        if (sheet == null || layout == null || placed == null || weekCols == null || placed.isEmpty()) {
            return;
        }
        for (int i = 0; i < placed.size(); i++) {
            PpModuleInputFormulas.RowRef self = placed.get(i);
            Map<String, Object> meta = placedMeta != null && i < placedMeta.size()
                    ? placedMeta.get(i) : Map.of();
            Set<Integer> skipManual = formulasBeforeDbOverlay ? Set.of() : self.manualWeekCols;
            List<Map<String, Object>> scope = placedMeta != null ? placedMeta : List.of();
            PpDetailPeriodFormulas.writeMissingFormulas(sheet, layout, self.excelRow1, meta, weekCols, skipManual,
                    weekCols, scope, placed);
        }
        for (PpModuleInputFormulas.RowRef self : placed) {
            for (int col : weekCols) {
                if (!formulasBeforeDbOverlay && self.manualWeekCols.contains(col)) {
                    continue;
                }
                if (!formulasBeforeDbOverlay && numericCell(sheet, self.excelRow1, col)) {
                    continue;
                }
                String formula = PpModuleInputFormulas.formula(self, col, placed, weekCols, formulasBeforeDbOverlay);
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

    /** 库里有 QtyValue 的周列（含 0），用于 Module 公式 peer 判断与二次 apply 时跳过公式。 */
    static Set<Integer> manualWeekColsFromDb(Map<Integer, BigDecimal> qtyByCol, Collection<Integer> weekCols,
                                             int minCol1) {
        Set<Integer> manual = new HashSet<>();
        if (qtyByCol == null || weekCols == null) {
            return manual;
        }
        for (Map.Entry<Integer, BigDecimal> pe : qtyByCol.entrySet()) {
            int col = pe.getKey();
            if (col < minCol1 || !weekCols.contains(col) || pe.getValue() == null) {
                continue;
            }
            manual.add(col);
        }
        return manual;
    }

    private static boolean numericCell(Sheet sheet, int excelRow1, int col1) {
        if (sheet == null || excelRow1 < 1 || col1 < 1) {
            return false;
        }
        Row row = sheet.getRow(excelRow1 - 1);
        Cell cell = row == null ? null : row.getCell(col1 - 1);
        return cell != null && cell.getCellType() == CellType.NUMERIC;
    }

    /** 用库内数量覆盖周列（含 Plan Output 公式格），null 不覆盖。 */
    static void overlayDbWeekQty(Sheet sheet, int excelRow1, Map<Integer, BigDecimal> qtyByCol,
                                 Collection<Integer> weekCols, int minCol1) {
        if (sheet == null || qtyByCol == null || weekCols == null) {
            return;
        }
        for (Map.Entry<Integer, BigDecimal> pe : qtyByCol.entrySet()) {
            int col = pe.getKey();
            BigDecimal v = pe.getValue();
            if (v == null || col < minCol1 || !weekCols.contains(col)) {
                continue;
            }
            PpCellWriter.set(sheet, excelRow1, col, v);
        }
    }
}
