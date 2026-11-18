package com.poi.modelprodsales.rollup;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.integrate.ModelProdSalesLayout;

/**
 * 按「套」划分行：项目按 DATE_TEMPLATE_BIZ_CATEGORIES 行/套，产销xxxx 8 行/套，集团汇总 10 行/套。
 * 同一来源文件内，第 k 套项目汇总与第 k 套产销表通过行映射互指，叠加时整套平移。
 */
public final class ModelProdSalesRollupSuiteSupport {
    private ModelProdSalesRollupSuiteSupport() {
    }

    public static int rowsPerSuite(String sheetName) {
        if (ModelProdSalesConstants.isProjectSummarySheetName(sheetName)) {
            return ModelProdSalesConstants.activeDateTemplateBizCategories().length;
        }
        if (ModelProdSalesConstants.isGroupSummarySheetName(sheetName)) {
            return ModelProdSalesLayout.GROUP_ROWS_PER_BLOCK;
        }
        return ModelProdSalesLayout.ROWS_PER_BLOCK;
    }

    /** 数据区起始行（1-based Excel） */
    public static int dataStartRow1(String sheetName) {
        if (ModelProdSalesConstants.isProjectSummarySheetName(sheetName)) {
            return ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW + 1;
        }
        if (ModelProdSalesConstants.isGroupSummarySheetName(sheetName)) {
            // 顶部 Total 多 2 行差异后，周分组/表头/数据整体下移
            return ModelProdSalesLayout.groupSummaryDataStartRow0() + 1;
        }
        return ModelProdSalesLayout.ROW_DATA_START;
    }

    /**
     * 某旧行属于第几套（0-based）；不在数据区返回 -1。
     */
    public static int suiteIndexOfRow(String sheetName, int row1Based) {
        int start = dataStartRow1(sheetName);
        int size = rowsPerSuite(sheetName);
        if (row1Based < start || size <= 0) {
            return -1;
        }
        return (row1Based - start) / size;
    }

    /** 套内偏移（0..size-1） */
    public static int offsetInSuite(String sheetName, int row1Based) {
        int start = dataStartRow1(sheetName);
        int size = rowsPerSuite(sheetName);
        if (row1Based < start || size <= 0) {
            return -1;
        }
        return (row1Based - start) % size;
    }
}
