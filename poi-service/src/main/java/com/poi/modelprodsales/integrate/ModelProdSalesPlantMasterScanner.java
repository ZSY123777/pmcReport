package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 扫描「投产厂区」：四键 + 比例 + 周/月列（表头可多种写法，统一映射到输出 Jan-26 / 26/1/1）。
 */
public final class ModelProdSalesPlantMasterScanner {

    private static final Pattern MONTH_YM = Pattern.compile("^(\\d{4})-(\\d{1,2})$");
    private static final Pattern MONTH_CN = Pattern.compile("^(\\d{1,2})月$");

    private ModelProdSalesPlantMasterScanner() {
    }

    public static ModelProdSalesPlantMasterLayout scan(Sheet sheet, List<Integer> years) {
        if (sheet == null) {
            throw new IllegalArgumentException("Sheet 不能为空");
        }
        String sheetName = sheet.getSheetName();
        HeaderScan header = resolveHeader(sheet, sheetName);
        Set<String> expectedMonths = expectedMonthLabels(years);
        Map<String, Integer> monthCols = readMonthColumns(sheet, header.headerRow0, expectedMonths, years);
        Map<String, Integer> weekCols = readWeekColumns(sheet, header.headerRow0, years);
        Map<String, Integer> optionalCols = readOptionalColumns(sheet, header.headerRow0);
        ModelProdSalesSheetLayout base = new ModelProdSalesSheetLayout(
                sheetName, header.headerRow0, header.keyCols, monthCols, header.headerRow0, optionalCols);
        return new ModelProdSalesPlantMasterLayout(base, header.ratioCol, header.plantCol,
                weekCols, optionalCols);
    }

    private static final class HeaderScan {
        final int headerRow0;
        final Map<String, Integer> keyCols;
        final int ratioCol;
        final Integer plantCol;

        HeaderScan(int headerRow0, Map<String, Integer> keyCols, int ratioCol, Integer plantCol) {
            this.headerRow0 = headerRow0;
            this.keyCols = keyCols;
            this.ratioCol = ratioCol;
            this.plantCol = plantCol;
        }
    }

    private static HeaderScan resolveHeader(Sheet sheet, String sheetName) {
        for (int r = 0; r < ModelProdSalesSheetLayout.HEADER_SCAN_MAX_ROWS; r++) {
            Map<String, Integer> keys = scanKeyColumnsInRow(sheet, r);
            Integer ratioCol = findRatioColumn(sheet, r);
            if (keys.size() == ModelProdSalesSheetLayout.REQUIRED_KEY_HEADERS.length && ratioCol != null) {
                Integer plantCol = findOptionalColumn(sheet, r, ModelProdSalesConstants.COL_PLANT_AREA);
                return new HeaderScan(r, keys, ratioCol, plantCol);
            }
        }
        throw new IllegalArgumentException("Sheet「" + sheetName + "」未找到完整表头（四键 + "
                + ModelProdSalesConstants.RATIO_HEADER + "）");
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
        // 缺「大机种」时用「机种-DP/MRP」补齐（与 Bundle resolveMajorModelCol 一致）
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

    private static Integer findRatioColumn(Sheet sheet, int headerRow0) {
        Row row = sheet.getRow(headerRow0);
        if (row == null) {
            return null;
        }
        int maxCol = (int) row.getLastCellNum();
        for (int c = 0; c < maxCol; c++) {
            if (ModelProdSalesConstants.RATIO_HEADER.equals(
                    ModelProdSalesCellReader.read(sheet, headerRow0, c))) {
                return c;
            }
        }
        return null;
    }

    private static Integer findOptionalColumn(Sheet sheet, int headerRow0, String header) {
        Row row = sheet.getRow(headerRow0);
        if (row == null) {
            return null;
        }
        int maxCol = (int) row.getLastCellNum();
        for (int c = 0; c < maxCol; c++) {
            if (header.equals(ModelProdSalesCellReader.read(sheet, headerRow0, c))) {
                return c;
            }
        }
        return null;
    }

    private static Map<String, Integer> readMonthColumns(Sheet sheet, int headerRow0,
                                                         Set<String> expectedMonths,
                                                         List<Integer> years) {
        Map<String, Integer> monthCols = new LinkedHashMap<>();
        Row row = sheet.getRow(headerRow0);
        if (row == null) {
            return monthCols;
        }
        short last = row.getLastCellNum();
        for (int c = 0; c < last; c++) {
            String text = ModelProdSalesCellReader.read(sheet, headerRow0, c);
            String label = normalizeMonthLabel(text, expectedMonths, years);
            if (label != null && !monthCols.containsKey(label)) {
                monthCols.put(label, c);
            }
        }
        return monthCols;
    }

    private static Map<String, Integer> readWeekColumns(Sheet sheet, int headerRow0, List<Integer> years) {
        Map<String, Integer> weekCols = new LinkedHashMap<>();
        Row row = sheet.getRow(headerRow0);
        if (row == null) {
            return weekCols;
        }
        short last = row.getLastCellNum();
        for (int c = 0; c < last; c++) {
            String text = ModelProdSalesCellReader.read(sheet, headerRow0, c);
            String label = normalizeWeekLabel(text, years);
            if (label != null && !weekCols.containsKey(label)) {
                weekCols.put(label, c);
            }
        }
        return weekCols;
    }

    static String normalizeMonthLabel(String text, Set<String> expectedMonths, List<Integer> years) {
        if (text == null || text.isEmpty()) {
            return null;
        }
        if (expectedMonths.contains(text)) {
            return text;
        }
        Matcher ym = MONTH_YM.matcher(text);
        if (ym.matches()) {
            int y = Integer.parseInt(ym.group(1));
            int mo = Integer.parseInt(ym.group(2));
            if (mo >= 1 && mo <= 12 && years.contains(y)) {
                return ModelProdSalesLayout.monthHeaderText(y, mo);
            }
        }
        Matcher cn = MONTH_CN.matcher(text);
        if (cn.matches() && !years.isEmpty()) {
            int mo = Integer.parseInt(cn.group(1));
            if (mo >= 1 && mo <= 12) {
                return ModelProdSalesLayout.monthHeaderText(years.get(0), mo);
            }
        }
        return null;
    }

    static String normalizeWeekLabel(String text, List<Integer> years) {
        if (text == null || text.isEmpty()) {
            return null;
        }
        for (int year : years) {
            for (int month = 1; month <= ModelProdSalesLayout.MONTHS_PER_YEAR; month++) {
                for (int w = 0; w < ModelProdSalesLayout.WEEKS_PER_MONTH; w++) {
                    String canonical = ModelProdSalesLayout.weekHeaderText(year, month, w);
                    if (canonical.equals(text)) {
                        return canonical;
                    }
                    String fullYear = year + "/" + month + "/" + ModelProdSalesLayout.weekDay(w);
                    if (fullYear.equals(text)) {
                        return canonical;
                    }
                }
            }
        }
        return null;
    }

    private static Map<String, Integer> readOptionalColumns(Sheet sheet, int headerRow0) {
        Map<String, Integer> optional = new LinkedHashMap<>();
        Row row = sheet.getRow(headerRow0);
        if (row == null) {
            return optional;
        }
        short last = row.getLastCellNum();
        for (int c = 0; c < last; c++) {
            String text = ModelProdSalesCellReader.read(sheet, headerRow0, c);
            if (isOptionalHeader(text) && !optional.containsKey(text)) {
                optional.put(text, c);
            }
        }
        return optional;
    }

    private static boolean isOptionalHeader(String text) {
        return ModelProdSalesConstants.COL_PROCESS_CYCLE.equals(text)
                || ModelProdSalesConstants.COL_OPTICAL_YIELD.equals(text)
                || ModelProdSalesConstants.COL_MODULE_YIELD.equals(text);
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
