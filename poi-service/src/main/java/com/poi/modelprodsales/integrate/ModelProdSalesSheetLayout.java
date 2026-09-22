package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesExcelUtils;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * 源 Sheet 表头解析结果（表头行 + 四键列 + 月列映射）。
 */
public final class ModelProdSalesSheetLayout {

    public static final String KEY_MAJOR_MODEL = "大机种";
    public static final String KEY_MODEL_DP_MRP = "机种-DP/MRP";
    public static final String KEY_CUSTOMER = "客户";
    public static final String KEY_CONFIG = "配置";

    public static final String[] REQUIRED_KEY_HEADERS = {
            KEY_MAJOR_MODEL, KEY_MODEL_DP_MRP, KEY_CUSTOMER, KEY_CONFIG
    };

    /** 表头扫描：前 10 行（1-based 行号 1~10） */
    public static final int HEADER_SCAN_MAX_ROWS = 10;

    /**
     * 四键表头扫描列上限。项目信息改版后「配置」已到 K 列（下标 10），
     * 须覆盖整段固定列，不能再锁死 A~J。
     */
    public static final int HEADER_SCAN_MAX_KEY_COLS = 40;

    private final String sheetName;
    private final int headerRow0;
    private final int lastDataRow0;
    private final Map<String, Integer> keyColByHeader;
    private final Map<String, Integer> monthColByLabel;
    private final Map<String, Integer> optionalColByHeader;

    public ModelProdSalesSheetLayout(String sheetName, int headerRow0,
                                     Map<String, Integer> keyColByHeader,
                                     Map<String, Integer> monthColByLabel) {
        this(sheetName, headerRow0, keyColByHeader, monthColByLabel, headerRow0, Collections.emptyMap());
    }

    public ModelProdSalesSheetLayout(String sheetName, int headerRow0,
                                     Map<String, Integer> keyColByHeader,
                                     Map<String, Integer> monthColByLabel,
                                     int lastDataRow0) {
        this(sheetName, headerRow0, keyColByHeader, monthColByLabel, lastDataRow0, Collections.emptyMap());
    }

    public ModelProdSalesSheetLayout(String sheetName, int headerRow0,
                                     Map<String, Integer> keyColByHeader,
                                     Map<String, Integer> monthColByLabel,
                                     int lastDataRow0,
                                     Map<String, Integer> optionalColByHeader) {
        this.sheetName = sheetName;
        this.headerRow0 = headerRow0;
        this.lastDataRow0 = Math.max(lastDataRow0, headerRow0);
        this.keyColByHeader = Collections.unmodifiableMap(new LinkedHashMap<>(keyColByHeader));
        this.monthColByLabel = Collections.unmodifiableMap(new LinkedHashMap<>(monthColByLabel));
        this.optionalColByHeader = Collections.unmodifiableMap(new LinkedHashMap<>(optionalColByHeader));
    }

    public ModelProdSalesSheetLayout withLastDataRow0(int row0) {
        return new ModelProdSalesSheetLayout(sheetName, headerRow0, keyColByHeader, monthColByLabel, row0,
                optionalColByHeader);
    }

    public String getSheetName() {
        return sheetName;
    }

    public int getHeaderRow0() {
        return headerRow0;
    }

    public int getDataStartRow0() {
        return headerRow0 + 1;
    }

    public int getLastDataRow0() {
        return lastDataRow0;
    }

    /**
     * 若集成扫描尚未回填末行，则按需计算一次（独立调用 scan 的测试/工具路径）。
     */
    public int resolveLastDataRow0(org.apache.poi.ss.usermodel.Sheet sheet) {
        if (lastDataRow0 >= getDataStartRow0()) {
            return lastDataRow0;
        }
        return ModelProdSalesSheetDataBounds.computeLastDataRow0(sheet, headerRow0, keyColByHeader);
    }

    public int getDataStartExcelRow() {
        return getDataStartRow0() + 1;
    }

    public int getLastDataExcelRow() {
        int end0 = lastDataRow0 + ModelProdSalesSheetDataBounds.FORMULA_ROW_BUFFER;
        return Math.max(getDataStartExcelRow(), end0 + 1);
    }

    public Map<String, Integer> getKeyColByHeader() {
        return keyColByHeader;
    }

    public Map<String, Integer> getMonthColByLabel() {
        return monthColByLabel;
    }

    public Integer optionalCol(String header) {
        return optionalColByHeader.get(header);
    }

    public Map<String, Integer> getOptionalColByHeader() {
        return optionalColByHeader;
    }

    public int keyCol(String header) {
        Integer col = keyColByHeader.get(header);
        if (col == null) {
            throw new IllegalArgumentException("Sheet「" + sheetName + "」缺少表头列：" + header);
        }
        return col;
    }

    public Integer monthCol(String monthLabel) {
        return monthColByLabel.get(monthLabel);
    }

    public String keyColLetter(String header) {
        return ModelProdSalesExcelUtils.colLetterFromIndex(keyCol(header));
    }

    public String monthColLetter(String monthLabel) {
        Integer col = monthCol(monthLabel);
        return col == null ? null : ModelProdSalesExcelUtils.colLetterFromIndex(col);
    }

    public String quotedSheetName() {
        return "'" + sheetName.replace("'", "''") + "'";
    }

    public static Map<String, Integer> summaryKeyColIndex() {
        Map<String, Integer> map = new LinkedHashMap<>();
        map.put(KEY_MAJOR_MODEL, ModelProdSalesLayout.colMajorModel());
        map.put(KEY_MODEL_DP_MRP, ModelProdSalesLayout.colModel());
        map.put(KEY_CUSTOMER, ModelProdSalesLayout.colCustomer());
        map.put(KEY_CONFIG, ModelProdSalesLayout.colConfig());
        return map;
    }
}
