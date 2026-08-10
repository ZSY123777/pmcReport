package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesExcelUtils;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 「投产厂区」Sheet 表头：四键 + 比例 + 可选厂区 + 周/月动态列。
 */
public final class ModelProdSalesPlantMasterLayout {

    private final ModelProdSalesSheetLayout base;
    private final int ratioCol;
    private final Integer plantCol;
    private final Map<String, Integer> weekColByLabel;
    private final Map<String, Integer> optionalColByHeader;

    public ModelProdSalesPlantMasterLayout(ModelProdSalesSheetLayout base, int ratioCol,
                                           Map<String, Integer> weekColByLabel) {
        this(base, ratioCol, null, weekColByLabel, Collections.emptyMap());
    }

    public ModelProdSalesPlantMasterLayout(ModelProdSalesSheetLayout base, int ratioCol,
                                           Map<String, Integer> weekColByLabel,
                                           Map<String, Integer> optionalColByHeader) {
        this(base, ratioCol, null, weekColByLabel, optionalColByHeader);
    }

    public ModelProdSalesPlantMasterLayout(ModelProdSalesSheetLayout base, int ratioCol,
                                           Integer plantCol,
                                           Map<String, Integer> weekColByLabel,
                                           Map<String, Integer> optionalColByHeader) {
        this.base = base;
        this.ratioCol = ratioCol;
        this.plantCol = plantCol;
        this.weekColByLabel = Collections.unmodifiableMap(new LinkedHashMap<>(weekColByLabel));
        this.optionalColByHeader = Collections.unmodifiableMap(new LinkedHashMap<>(optionalColByHeader));
    }

    public ModelProdSalesSheetLayout getBase() {
        return base;
    }

    public String getSheetName() {
        return base.getSheetName();
    }

    public int getHeaderRow0() {
        return base.getHeaderRow0();
    }

    public int getDataStartRow0() {
        return base.getDataStartRow0();
    }

    public int getLastDataRow0() {
        return base.getLastDataRow0();
    }

    public ModelProdSalesPlantMasterLayout withLastDataRow0(int row0) {
        return new ModelProdSalesPlantMasterLayout(
                base.withLastDataRow0(row0), ratioCol, plantCol, weekColByLabel, optionalColByHeader);
    }

    public int ratioCol() {
        return ratioCol;
    }

    public Integer plantCol() {
        return plantCol;
    }

    public int keyCol(String header) {
        return base.keyCol(header);
    }

    public Integer monthCol(String monthLabel) {
        return base.monthCol(monthLabel);
    }

    public Integer weekCol(String weekLabel) {
        return weekColByLabel.get(weekLabel);
    }

    public String monthColLetter(String monthLabel) {
        return base.monthColLetter(monthLabel);
    }

    public String weekColLetter(String weekLabel) {
        Integer col = weekCol(weekLabel);
        return col == null ? null : ModelProdSalesExcelUtils.colLetterFromIndex(col);
    }

    public String quotedSheetName() {
        return base.quotedSheetName();
    }

    public Map<String, Integer> getWeekColByLabel() {
        return weekColByLabel;
    }

    public Map<String, Integer> getMonthColByLabel() {
        return base.getMonthColByLabel();
    }

    public Integer optionalCol(String header) {
        return optionalColByHeader.get(header);
    }

    public Map<String, Integer> getOptionalColByHeader() {
        return optionalColByHeader;
    }

    public int resolveLastDataRow0(org.apache.poi.ss.usermodel.Sheet sheet) {
        return base.resolveLastDataRow0(sheet);
    }
}
