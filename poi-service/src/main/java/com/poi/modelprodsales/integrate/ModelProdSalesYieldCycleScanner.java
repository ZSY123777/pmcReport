package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 扫描「良率+生产周期」：四键（含表头别名）+ Item + 周日期列。
 */
public final class ModelProdSalesYieldCycleScanner {

    private static final int HEADER_SCAN_MAX_ROWS = 10;
    /** 四键/Item 等固定列扫描上限 */
    private static final int KEY_SCAN_MAX_COLS = 40;

    private ModelProdSalesYieldCycleScanner() {
    }

    public static ModelProdSalesYieldCycleLayout scan(Sheet sheet, List<Integer> years) {
        if (sheet == null) {
            throw new IllegalArgumentException("Sheet 不能为空");
        }
        String sheetName = sheet.getSheetName();
        HeaderScan header = resolveHeader(sheet, sheetName);
        Map<String, Integer> weekCols = readWeekColumns(sheet, header.headerRow0, years);
        return new ModelProdSalesYieldCycleLayout(sheetName, header.headerRow0, header.keyCols,
                header.itemCol, header.plantCol, header.processCol, header.processCycleCol,
                header.avgCol, weekCols, header.headerRow0);
    }

    private static final class HeaderScan {
        final int headerRow0;
        final Map<String, Integer> keyCols;
        final int itemCol;
        final Integer plantCol;
        final Integer processCol;
        final Integer processCycleCol;
        final Integer avgCol;

        HeaderScan(int headerRow0, Map<String, Integer> keyCols, int itemCol, Integer plantCol,
                   Integer processCol, Integer processCycleCol, Integer avgCol) {
            this.headerRow0 = headerRow0;
            this.keyCols = keyCols;
            this.itemCol = itemCol;
            this.plantCol = plantCol;
            this.processCol = processCol;
            this.processCycleCol = processCycleCol;
            this.avgCol = avgCol;
        }
    }

    private static HeaderScan resolveHeader(Sheet sheet, String sheetName) {
        for (int r = 0; r < HEADER_SCAN_MAX_ROWS; r++) {
            Map<String, Integer> keys = scanKeyColumnsInRow(sheet, r);
            Integer itemCol = findColumn(sheet, r, ModelProdSalesConstants.COL_ITEM);
            if (keys.size() == ModelProdSalesSheetLayout.REQUIRED_KEY_HEADERS.length && itemCol != null) {
                Integer plantCol = findColumn(sheet, r, ModelProdSalesConstants.COL_PLANT_AREA);
                Integer processCol = findColumn(sheet, r, ModelProdSalesConstants.COL_PROCESS);
                Integer processCycleCol = findColumn(sheet, r, ModelProdSalesConstants.COL_PROCESS_CYCLE);
                Integer avgCol = findColumn(sheet, r, ModelProdSalesConstants.COL_AVG);
                return new HeaderScan(r, keys, itemCol, plantCol, processCol, processCycleCol, avgCol);
            }
        }
        throw new IllegalArgumentException("Sheet「" + sheetName + "」未找到完整表头（四键 + "
                + ModelProdSalesConstants.COL_ITEM + "）");
    }

    private static Map<String, Integer> scanKeyColumnsInRow(Sheet sheet, int headerRow0) {
        Map<String, Integer> found = new HashMap<>();
        Row row = sheet.getRow(headerRow0);
        if (row == null) {
            return found;
        }
        int maxCol = Math.min((int) row.getLastCellNum(), KEY_SCAN_MAX_COLS);
        for (int c = 0; c < maxCol; c++) {
            String text = ModelProdSalesCellReader.read(sheet, headerRow0, c);
            mapKeyAlias(found, text, c);
        }
        return found;
    }

    private static void mapKeyAlias(Map<String, Integer> found, String text, int col) {
        if (text == null || text.isEmpty() || found.containsValue(col)) {
            return;
        }
        if (ModelProdSalesSheetLayout.KEY_MAJOR_MODEL.equals(text)
                || ModelProdSalesConstants.ALIAS_MAJOR_MODEL.equals(text)) {
            putIfAbsent(found, ModelProdSalesSheetLayout.KEY_MAJOR_MODEL, col);
            return;
        }
        if (ModelProdSalesSheetLayout.KEY_MODEL_DP_MRP.equals(text)
                || ModelProdSalesConstants.ALIAS_MODEL_DP_MRP.equals(text)) {
            putIfAbsent(found, ModelProdSalesSheetLayout.KEY_MODEL_DP_MRP, col);
            return;
        }
        if (ModelProdSalesSheetLayout.KEY_CUSTOMER.equals(text)) {
            putIfAbsent(found, ModelProdSalesSheetLayout.KEY_CUSTOMER, col);
            return;
        }
        if (ModelProdSalesSheetLayout.KEY_CONFIG.equals(text)) {
            putIfAbsent(found, ModelProdSalesSheetLayout.KEY_CONFIG, col);
        }
    }

    private static void putIfAbsent(Map<String, Integer> found, String key, int col) {
        if (!found.containsKey(key)) {
            found.put(key, col);
        }
    }

    private static Integer findColumn(Sheet sheet, int headerRow0, String header) {
        Row row = sheet.getRow(headerRow0);
        if (row == null) {
            return null;
        }
        int maxCol = Math.min((int) row.getLastCellNum(), KEY_SCAN_MAX_COLS);
        for (int c = 0; c < maxCol; c++) {
            if (header.equals(ModelProdSalesCellReader.read(sheet, headerRow0, c))) {
                return c;
            }
        }
        return null;
    }

    private static Map<String, Integer> readWeekColumns(Sheet sheet, int headerRow0, List<Integer> years) {
        Map<String, Integer> weekCols = new LinkedHashMap<>();
        Row row = sheet.getRow(headerRow0);
        if (row == null) {
            return weekCols;
        }
        // 周列可能远超过固定列区（多年×52 周），须扫完整行
        int last = (int) row.getLastCellNum();
        for (int c = 0; c < last; c++) {
            String text = ModelProdSalesCellReader.read(sheet, headerRow0, c);
            String label = ModelProdSalesPlantMasterScanner.normalizeWeekLabel(text, years);
            if (label != null && !weekCols.containsKey(label)) {
                weekCols.put(label, c);
            }
        }
        return weekCols;
    }
}
