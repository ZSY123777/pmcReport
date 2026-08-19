package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesExcelUtils;
import org.apache.poi.ss.usermodel.Sheet;

/**
 * 投产计划-DP 周：引用「良率+生产周期」同四键（+厂区）良率行对应周列；无周列时回退 AVG。
 */
public final class ModelProdSalesYieldCycleLinker {

    private ModelProdSalesYieldCycleLinker() {
    }

    /** 周除数：优先对应周列，否则 AVG 列。 */
    public static String divisorCellRef(ModelProdSalesYieldCycleLayout layout, String weekLabel,
                                        ModelProdSalesRecord record, Sheet yieldSheet,
                                        ModelProdSalesYieldCycleIndex index) {
        String week = weekCellRef(layout, weekLabel, record, yieldSheet, index);
        if (week != null) {
            return week;
        }
        return avgCellRef(layout, record, yieldSheet, index);
    }

    public static String weekCellRef(ModelProdSalesYieldCycleLayout layout, String weekLabel,
                                     ModelProdSalesRecord record, Sheet yieldSheet,
                                     ModelProdSalesYieldCycleIndex index) {
        if (layout == null || record == null || yieldSheet == null) {
            return null;
        }
        String weekCol = layout.weekColLetter(weekLabel);
        if (weekCol == null) {
            return null;
        }
        Integer row0 = resolveRow(layout, record, yieldSheet, index);
        if (row0 == null) {
            return null;
        }
        return ModelProdSalesExcelUtils.sheetCellRef(layout.quotedSheetName(), weekCol, row0 + 1);
    }

    public static String avgCellRef(ModelProdSalesYieldCycleLayout layout,
                                    ModelProdSalesRecord record, Sheet yieldSheet,
                                    ModelProdSalesYieldCycleIndex index) {
        if (layout == null || record == null || yieldSheet == null) {
            return null;
        }
        String avgCol = layout.avgColLetter();
        if (avgCol == null) {
            return null;
        }
        Integer row0 = resolveRow(layout, record, yieldSheet, index);
        if (row0 == null) {
            return null;
        }
        return ModelProdSalesExcelUtils.sheetCellRef(layout.quotedSheetName(), avgCol, row0 + 1);
    }

    public static double weekValue(ModelProdSalesYieldCycleLayout layout, String weekLabel,
                                   ModelProdSalesRecord record, Sheet yieldSheet,
                                   ModelProdSalesYieldCycleIndex index) {
        Integer row0 = resolveRow(layout, record, yieldSheet, index);
        if (row0 == null) {
            return Double.NaN;
        }
        Integer col = layout.weekCol(weekLabel);
        if (col != null) {
            return readNumeric(yieldSheet, row0, col);
        }
        Integer avgCol = layout.avgCol();
        if (avgCol != null) {
            return readNumeric(yieldSheet, row0, avgCol);
        }
        return Double.NaN;
    }

    public static double divisorValue(ModelProdSalesYieldCycleLayout layout, String weekLabel,
                                      ModelProdSalesRecord record, Sheet yieldSheet,
                                      ModelProdSalesYieldCycleIndex index) {
        return weekValue(layout, weekLabel, record, yieldSheet, index);
    }

    /** 投产计划-DP 除数：周列 → AVG → 占位引用，保证公式版总有可写入的良率格。 */
    public static String divisorCellRefOrDefault(ModelProdSalesYieldCycleLayout layout,
                                                 String weekLabel,
                                                 ModelProdSalesRecord record,
                                                 Sheet yieldSheet,
                                                 ModelProdSalesYieldCycleIndex index) {
        String ref = divisorCellRef(layout, weekLabel, record, yieldSheet, index);
        if (ref != null && !ref.isEmpty()) {
            return ref;
        }
        if (layout != null && record != null && yieldSheet != null) {
            String avg = avgCellRef(layout, record, yieldSheet, index);
            if (avg != null) {
                return avg;
            }
            if (weekLabel != null) {
                String week = weekCellRef(layout, weekLabel, record, yieldSheet, index);
                if (week != null) {
                    return week;
                }
            }
            String col = layout.avgColLetter();
            if (col == null && layout.getWeekColByLabel() != null
                    && !layout.getWeekColByLabel().isEmpty()) {
                col = layout.weekColLetter(layout.getWeekColByLabel().keySet().iterator().next());
            }
            if (col != null) {
                return ModelProdSalesExcelUtils.sheetCellRef(
                        layout.quotedSheetName(), col, layout.getDataStartRow0() + 1);
            }
        }
        return "1";
    }

    /** 制程=光学/Module 等：同四键对应周良率。 */
    public static String processWeekCellRef(ModelProdSalesYieldCycleLayout layout,
                                            String weekLabel, String process,
                                            ModelProdSalesRecord record, Sheet yieldSheet,
                                            ModelProdSalesYieldCycleProcessIndex index) {
        if (layout == null || record == null || yieldSheet == null || process == null) {
            return null;
        }
        String weekCol = layout.weekColLetter(weekLabel);
        if (weekCol == null) {
            return avgCellRefForProcess(layout, record, yieldSheet, index, process);
        }
        Integer row0 = resolveProcessRow(layout, record, yieldSheet, index, process);
        if (row0 == null) {
            return null;
        }
        return ModelProdSalesExcelUtils.sheetCellRef(layout.quotedSheetName(), weekCol, row0 + 1);
    }

    /** 制程周期（周，可负）：来自良率表制程行，如 -4 表示产出周回溯 4 周取数。 */
    public static int processCycleWeeks(ModelProdSalesYieldCycleLayout layout, String process,
                                        ModelProdSalesRecord record, Sheet yieldSheet,
                                        ModelProdSalesYieldCycleProcessIndex index) {
        return resolveProcessCycleWeeks(layout, process, record, yieldSheet, index);
    }

    private static String avgCellRefForProcess(ModelProdSalesYieldCycleLayout layout,
                                               ModelProdSalesRecord record, Sheet yieldSheet,
                                               ModelProdSalesYieldCycleProcessIndex index,
                                               String process) {
        String avgCol = layout.avgColLetter();
        if (avgCol == null) {
            return null;
        }
        Integer row0 = resolveProcessRow(layout, record, yieldSheet, index, process);
        if (row0 == null) {
            return null;
        }
        return ModelProdSalesExcelUtils.sheetCellRef(layout.quotedSheetName(), avgCol, row0 + 1);
    }

    private static Integer resolveProcessRow(ModelProdSalesYieldCycleLayout layout,
                                             ModelProdSalesRecord record, Sheet sheet,
                                             ModelProdSalesYieldCycleProcessIndex index,
                                             String process) {
        if (index != null && !index.isEmpty()) {
            Integer row = index.rowFor(record, process);
            if (row != null && processRowMatches(sheet, layout, row, record, process)) {
                return row;
            }
        }
        if (layout.processCol() == null) {
            return null;
        }
        int last = layout.resolveLastDataRow0(sheet);
        for (int r = layout.getDataStartRow0(); r <= last; r++) {
            if (processRowMatches(sheet, layout, r, record, process)) {
                return r;
            }
        }
        return null;
    }

    static boolean processRowMatches(Sheet sheet, ModelProdSalesYieldCycleLayout layout, int row0,
                                     ModelProdSalesRecord record, String process) {
        int majorCol = layout.keyCol(ModelProdSalesSheetLayout.KEY_MAJOR_MODEL);
        int modelCol = layout.keyCol(ModelProdSalesSheetLayout.KEY_MODEL_DP_MRP);
        int customerCol = layout.keyCol(ModelProdSalesSheetLayout.KEY_CUSTOMER);
        int configCol = layout.keyCol(ModelProdSalesSheetLayout.KEY_CONFIG);
        if (!ModelProdSalesSalesForecastLinker.rowMatches(
                sheet, row0, majorCol, modelCol, customerCol, configCol, record)) {
            return false;
        }
        String proc = ModelProdSalesCellReader.read(sheet, row0, layout.processCol());
        if (!ModelProdSalesProcessNames.matches(proc, process)) {
            return false;
        }
        Integer plantCol = layout.plantCol();
        if (record.hasPlantRatio() && plantCol != null) {
            String plant = ModelProdSalesKeyNormalizer.norm(
                    ModelProdSalesCellReader.read(sheet, row0, plantCol));
            if (!plant.isEmpty()) {
                return ModelProdSalesKeyNormalizer.equals(record.getRatio(), plant);
            }
        }
        return true;
    }

    /**
     * 模块投入/产出良率周引用：优先制程行；无匹配时回退 Item=良率 行（与投产计划-DP 同源）。
     */
    public static String moduleYieldWeekRef(ModelProdSalesYieldCycleLayout layout,
                                            String weekLabel, String process,
                                            ModelProdSalesRecord record, Sheet yieldSheet,
                                            ModelProdSalesYieldCycleProcessIndex processIndex,
                                            ModelProdSalesYieldCycleIndex yieldIndex,
                                            boolean allowYieldItemFallback) {
        String processRef = processWeekCellRef(
                layout, weekLabel, process, record, yieldSheet, processIndex);
        if (processRef != null) {
            return processRef;
        }
        if (!allowYieldItemFallback || yieldIndex == null) {
            return null;
        }
        return divisorCellRef(layout, weekLabel, record, yieldSheet, yieldIndex);
    }

    /**
     * 始终返回可写入公式的良率格引用（源格为空时公式仍保留，运行时显示 "-"）。
     */
    public static String moduleYieldWeekRefOrDefault(ModelProdSalesYieldCycleLayout layout,
                                                     String weekLabel, String process,
                                                     ModelProdSalesRecord record, Sheet yieldSheet,
                                                     ModelProdSalesYieldCycleProcessIndex processIndex,
                                                     ModelProdSalesYieldCycleIndex yieldIndex,
                                                     boolean allowYieldItemFallback) {
        String ref = moduleYieldWeekRef(layout, weekLabel, process, record, yieldSheet,
                processIndex, yieldIndex, allowYieldItemFallback);
        if (ref != null && !ref.isEmpty()) {
            return ref;
        }
        if (layout != null && record != null && yieldSheet != null) {
            String avg = avgCellRef(layout, record, yieldSheet, yieldIndex);
            if (avg != null) {
                return avg;
            }
            if (weekLabel != null) {
                String week = weekCellRef(layout, weekLabel, record, yieldSheet, yieldIndex);
                if (week != null) {
                    return week;
                }
            }
            String col = layout.avgColLetter();
            if (col == null && layout.getWeekColByLabel() != null
                    && !layout.getWeekColByLabel().isEmpty()) {
                col = layout.weekColLetter(layout.getWeekColByLabel().keySet().iterator().next());
            }
            if (col != null) {
                int row = layout.getDataStartRow0() + 1;
                return ModelProdSalesExcelUtils.sheetCellRef(layout.quotedSheetName(), col, row);
            }
        }
        return "1";
    }

    /** 制程周期：优先良率表制程行；无行时回退投产厂区可选列（支持负数，如 -4）。 */
    public static int resolveProcessCycleWeeks(ModelProdSalesYieldCycleLayout layout, String process,
                                             ModelProdSalesRecord record, Sheet yieldSheet,
                                             ModelProdSalesYieldCycleProcessIndex processIndex) {
        Integer cycle = readProcessCycleFromRow(layout, record, yieldSheet, processIndex, process);
        if (cycle != null) {
            return cycle;
        }
        if (ModelProdSalesProcessNames.isModule(process)) {
            Integer opticalCycle = readProcessCycleFromRow(
                    layout, record, yieldSheet, processIndex,
                    ModelProdSalesConstants.PROCESS_OPTICAL);
            if (opticalCycle != null) {
                return opticalCycle;
            }
        }
        if (record != null && record.getProcessCycleWeeks() != null) {
            return record.getProcessCycleWeeks();
        }
        return 0;
    }

    private static Integer readProcessCycleFromRow(ModelProdSalesYieldCycleLayout layout,
                                                   ModelProdSalesRecord record, Sheet yieldSheet,
                                                   ModelProdSalesYieldCycleProcessIndex processIndex,
                                                   String process) {
        Integer row0 = resolveProcessRow(layout, record, yieldSheet, processIndex, process);
        if (row0 == null || layout.processCycleCol() == null) {
            return null;
        }
        double v = readNumeric(yieldSheet, row0, layout.processCycleCol());
        if (Double.isNaN(v)) {
            return null;
        }
        return (int) Math.round(v);
    }

    private static Integer resolveRow(ModelProdSalesYieldCycleLayout layout,
                                    ModelProdSalesRecord record, Sheet sheet,
                                    ModelProdSalesYieldCycleIndex index) {
        if (index != null && !index.isEmpty()) {
            Integer row = index.rowFor(record);
            if (row != null && rowMatches(sheet, layout, row, record)) {
                return row;
            }
        }
        int last = layout.resolveLastDataRow0(sheet);
        for (int r = layout.getDataStartRow0(); r <= last; r++) {
            if (rowMatches(sheet, layout, r, record)) {
                return r;
            }
        }
        return null;
    }

    static boolean rowMatches(Sheet sheet, ModelProdSalesYieldCycleLayout layout, int row0,
                              ModelProdSalesRecord record) {
        int majorCol = layout.keyCol(ModelProdSalesSheetLayout.KEY_MAJOR_MODEL);
        int modelCol = layout.keyCol(ModelProdSalesSheetLayout.KEY_MODEL_DP_MRP);
        int customerCol = layout.keyCol(ModelProdSalesSheetLayout.KEY_CUSTOMER);
        int configCol = layout.keyCol(ModelProdSalesSheetLayout.KEY_CONFIG);
        if (!ModelProdSalesSalesForecastLinker.rowMatches(
                sheet, row0, majorCol, modelCol, customerCol, configCol, record)) {
            return false;
        }
        String item = ModelProdSalesCellReader.read(sheet, row0, layout.itemCol());
        if (!ModelProdSalesKeyNormalizer.equals(
                com.poi.modelprodsales.ModelProdSalesConstants.YIELD_ITEM_LABEL, item)) {
            return false;
        }
        Integer plantCol = layout.plantCol();
        if (record.hasPlantRatio() && plantCol != null) {
            String plant = ModelProdSalesKeyNormalizer.norm(
                    ModelProdSalesCellReader.read(sheet, row0, plantCol));
            if (!plant.isEmpty()) {
                return ModelProdSalesKeyNormalizer.equals(record.getRatio(), plant);
            }
        }
        return true;
    }

    private static double readNumeric(Sheet sheet, int row0, int col0) {
        org.apache.poi.ss.usermodel.Row row = sheet.getRow(row0);
        if (row == null) {
            return Double.NaN;
        }
        org.apache.poi.ss.usermodel.Cell cell = row.getCell(col0);
        if (cell == null) {
            return Double.NaN;
        }
        if (cell.getCellType() == org.apache.poi.ss.usermodel.CellType.NUMERIC) {
            return cell.getNumericCellValue();
        }
        String text = ModelProdSalesCellReader.read(cell, sheet.getWorkbook());
        if (text.isEmpty() || "-".equals(text)) {
            return Double.NaN;
        }
        String s = text.replace(",", "").trim();
        if (s.contains("%")) {
            try {
                return Double.parseDouble(s.replace("%", "").trim()) / 100.0;
            } catch (NumberFormatException ex) {
                return Double.NaN;
            }
        }
        try {
            return Double.parseDouble(s);
        } catch (NumberFormatException ex) {
            return Double.NaN;
        }
    }
}
