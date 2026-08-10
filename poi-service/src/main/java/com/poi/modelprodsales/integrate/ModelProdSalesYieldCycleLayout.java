package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesExcelUtils;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 「良率+生产周期」Sheet：四键 + Item + 可选厂区 + 可选制程/制程周期 + 可选 AVG + 周列。
 */
public final class ModelProdSalesYieldCycleLayout {

    private final String sheetName;
    private final int headerRow0;
    private final int lastDataRow0;
    private final Map<String, Integer> keyColByHeader;
    private final int itemCol;
    private final Integer plantCol;
    private final Integer processCol;
    private final Integer processCycleCol;
    private final Integer avgCol;
    private final Map<String, Integer> weekColByLabel;

    public ModelProdSalesYieldCycleLayout(String sheetName, int headerRow0,
                                          Map<String, Integer> keyColByHeader,
                                          int itemCol, Integer plantCol, Integer processCol,
                                          Integer processCycleCol, Integer avgCol,
                                          Map<String, Integer> weekColByLabel,
                                          int lastDataRow0) {
        this.sheetName = sheetName;
        this.headerRow0 = headerRow0;
        this.lastDataRow0 = Math.max(lastDataRow0, headerRow0);
        this.keyColByHeader = Collections.unmodifiableMap(new LinkedHashMap<>(keyColByHeader));
        this.itemCol = itemCol;
        this.plantCol = plantCol;
        this.processCol = processCol;
        this.processCycleCol = processCycleCol;
        this.avgCol = avgCol;
        this.weekColByLabel = Collections.unmodifiableMap(new LinkedHashMap<>(weekColByLabel));
    }

    public ModelProdSalesYieldCycleLayout withLastDataRow0(int row0) {
        return new ModelProdSalesYieldCycleLayout(sheetName, headerRow0, keyColByHeader,
                itemCol, plantCol, processCol, processCycleCol, avgCol, weekColByLabel, row0);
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

    public int itemCol() {
        return itemCol;
    }

    public Integer plantCol() {
        return plantCol;
    }

    public Integer processCol() {
        return processCol;
    }

    public Integer processCycleCol() {
        return processCycleCol;
    }

    public String processCycleColLetter() {
        return processCycleCol == null ? null
                : ModelProdSalesExcelUtils.colLetterFromIndex(processCycleCol);
    }

    public Integer avgCol() {
        return avgCol;
    }

    public String avgColLetter() {
        return avgCol == null ? null : ModelProdSalesExcelUtils.colLetterFromIndex(avgCol);
    }

    public int keyCol(String header) {
        Integer col = keyColByHeader.get(header);
        if (col == null) {
            throw new IllegalArgumentException("Sheet「" + sheetName + "」缺少表头列：" + header);
        }
        return col;
    }

    public Integer weekCol(String weekLabel) {
        return weekColByLabel.get(weekLabel);
    }

    public String weekColLetter(String weekLabel) {
        Integer col = weekCol(weekLabel);
        return col == null ? null : ModelProdSalesExcelUtils.colLetterFromIndex(col);
    }

    public String quotedSheetName() {
        return "'" + sheetName.replace("'", "''") + "'";
    }

    public Map<String, Integer> getWeekColByLabel() {
        return weekColByLabel;
    }

    public Map<String, Integer> getKeyColByHeader() {
        return keyColByHeader;
    }

    public int resolveLastDataRow0(org.apache.poi.ss.usermodel.Sheet sheet) {
        if (lastDataRow0 >= getDataStartRow0()) {
            return lastDataRow0;
        }
        return ModelProdSalesSheetDataBounds.computeLastDataRow0(sheet, headerRow0, keyColByHeader);
    }
}
