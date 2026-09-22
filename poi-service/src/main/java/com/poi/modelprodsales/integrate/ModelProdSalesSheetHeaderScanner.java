package com.poi.modelprodsales.integrate;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 在前 10 行、前 {@link ModelProdSalesSheetLayout#HEADER_SCAN_MAX_KEY_COLS} 列内定位四键表头行，并解析整行月列。
 * 同一表头出现多次时，以<strong>第一次</strong>（最靠左）为准。
 */
public final class ModelProdSalesSheetHeaderScanner {

    private ModelProdSalesSheetHeaderScanner() {
    }

    public static ModelProdSalesSheetLayout scan(Sheet sheet, List<Integer> years) {
        if (sheet == null) {
            throw new IllegalArgumentException("Sheet 不能为空");
        }
        String sheetName = sheet.getSheetName();
        HeaderKeyScan header = resolveHeaderKeys(sheet, sheetName);
        Set<String> expectedMonths = expectedMonthLabels(years);
        Map<String, Integer> monthCols = readMonthColumns(sheet, header.headerRow0, expectedMonths);
        Map<String, Integer> optionalCols = readOptionalColumns(sheet, header.headerRow0);
        // 数据末行由 DatasetBuilder.appendRows 扫描后回填，避免此处再扫一遍数据区
        return new ModelProdSalesSheetLayout(sheetName, header.headerRow0, header.keyCols, monthCols,
                header.headerRow0, optionalCols);
    }

    private static final class HeaderKeyScan {
        final int headerRow0;
        final Map<String, Integer> keyCols;

        HeaderKeyScan(int headerRow0, Map<String, Integer> keyCols) {
            this.headerRow0 = headerRow0;
            this.keyCols = keyCols;
        }
    }

    /** 一次扫描同时定位表头行与四键列 */
    private static HeaderKeyScan resolveHeaderKeys(Sheet sheet, String sheetName) {
        for (int r = 0; r < ModelProdSalesSheetLayout.HEADER_SCAN_MAX_ROWS; r++) {
            Map<String, Integer> found = scanKeyColumnsInRow(sheet, r);
            if (found.size() == ModelProdSalesSheetLayout.REQUIRED_KEY_HEADERS.length) {
                return new HeaderKeyScan(r, found);
            }
        }
        throw new IllegalArgumentException("Sheet「" + sheetName + "」在前 "
                + ModelProdSalesSheetLayout.HEADER_SCAN_MAX_ROWS + " 行、前 "
                + ModelProdSalesSheetLayout.HEADER_SCAN_MAX_KEY_COLS
                + " 列内未找到完整四键表头（大机种/机种-DP/MRP/客户/配置）");
    }

    private static Map<String, Integer> scanKeyColumnsInRow(Sheet sheet, int headerRow0) {
        Map<String, Integer> found = new HashMap<>();
        Row row = sheet.getRow(headerRow0);
        if (row == null) {
            return found;
        }
        int maxCol = Math.min(
                (int) row.getLastCellNum(),
                ModelProdSalesSheetLayout.HEADER_SCAN_MAX_KEY_COLS);
        if (maxCol < 0) {
            return found;
        }
        for (int c = 0; c < maxCol; c++) {
            String text = ModelProdSalesCellReader.read(sheet, headerRow0, c);
            mapKeyAlias(found, text, c);
        }
        // 缺「大机种」时用机种列补齐，避免旧表/外部源无大机种列时整表扫失败
        if (!found.containsKey(ModelProdSalesSheetLayout.KEY_MAJOR_MODEL)
                && found.containsKey(ModelProdSalesSheetLayout.KEY_MODEL_DP_MRP)) {
            found.put(ModelProdSalesSheetLayout.KEY_MAJOR_MODEL,
                    found.get(ModelProdSalesSheetLayout.KEY_MODEL_DP_MRP));
        }
        return found;
    }

    private static void mapKeyAlias(Map<String, Integer> found, String text, int col) {
        if (text == null || text.isEmpty() || found.containsValue(col)) {
            return;
        }
        if (ModelProdSalesSheetLayout.KEY_MAJOR_MODEL.equals(text)
                || com.poi.modelprodsales.ModelProdSalesConstants.ALIAS_MAJOR_MODEL.equals(text)) {
            putIfAbsent(found, ModelProdSalesSheetLayout.KEY_MAJOR_MODEL, col);
            return;
        }
        if (ModelProdSalesSheetLayout.KEY_MODEL_DP_MRP.equals(text)
                || com.poi.modelprodsales.ModelProdSalesConstants.ALIAS_MODEL_DP_MRP.equals(text)) {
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

    private static Map<String, Integer> readMonthColumns(Sheet sheet, int headerRow0, Set<String> expectedMonths) {
        Map<String, Integer> monthCols = new LinkedHashMap<>();
        Row row = sheet.getRow(headerRow0);
        if (row == null || expectedMonths.isEmpty()) {
            return monthCols;
        }
        short last = row.getLastCellNum();
        for (int c = 0; c < last; c++) {
            String text = ModelProdSalesCellReader.read(sheet, headerRow0, c);
            if (expectedMonths.contains(text) && !monthCols.containsKey(text)) {
                monthCols.put(text, c);
            }
        }
        return monthCols;
    }

    private static Map<String, Integer> readOptionalColumns(Sheet sheet, int headerRow0) {
        Map<String, Integer> optional = new LinkedHashMap<>();
        String bizHeader = com.poi.modelprodsales.ModelProdSalesConstants.COL_BIZ_CATEGORY;
        Integer bizCol = findOptionalColInRow(sheet, headerRow0, bizHeader);
        if (bizCol == null) {
            int start = Math.max(0, headerRow0 - 2);
            int end = Math.min(sheet.getLastRowNum(), headerRow0 + 2);
            for (int r = start; r <= end; r++) {
                if (r == headerRow0) {
                    continue;
                }
                bizCol = findOptionalColInRow(sheet, r, bizHeader);
                if (bizCol != null) {
                    break;
                }
            }
        }
        if (bizCol != null) {
            optional.put(bizHeader, bizCol);
        }
        return optional;
    }

    private static Integer findOptionalColInRow(Sheet sheet, int row0, String headerText) {
        Row row = sheet.getRow(row0);
        if (row == null) {
            return null;
        }
        short last = row.getLastCellNum();
        for (int c = 0; c < last; c++) {
            String text = ModelProdSalesCellReader.read(sheet, row0, c);
            if (headerText.equals(text)) {
                return c;
            }
        }
        return null;
    }

    private static Set<String> expectedMonthLabels(List<Integer> years) {
        Set<String> labels = new HashSet<>();
        for (int year : years) {
            for (int month = 1; month <= ModelProdSalesLayout.MONTHS_PER_YEAR; month++) {
                labels.add(ModelProdSalesLayout.monthHeaderText(year, month));
            }
        }
        return labels;
    }
}
