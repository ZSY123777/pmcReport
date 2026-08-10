package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesExcelUtils;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 「产销汇总」销售预测行定位：产销xxxx 的投产计划-DP 直链此表销售预测周格。
 * 按套实例（同源行）定位，同唯一键多套各链各的，不合并。
 */
public final class ModelProdSalesSummarySalesIndex {

    private final String sheetName;
    private final Map<String, Integer> salesExcelRowBySuite;

    private ModelProdSalesSummarySalesIndex(String sheetName,
                                            Map<String, Integer> salesExcelRowBySuite) {
        this.sheetName = sheetName == null ? "" : sheetName;
        this.salesExcelRowBySuite = salesExcelRowBySuite == null
                ? Collections.<String, Integer>emptyMap()
                : salesExcelRowBySuite;
    }

    public static ModelProdSalesSummarySalesIndex empty() {
        return new ModelProdSalesSummarySalesIndex("", Collections.<String, Integer>emptyMap());
    }

    /**
     * 按写出顺序：第 i 个项目套 → 销售预测 Excel 行号（套实例键，同唯一键不覆盖）。
     */
    public static ModelProdSalesSummarySalesIndex fromProjectRecords(
            List<ModelProdSalesRecord> projectRecords) {
        if (projectRecords == null || projectRecords.isEmpty()) {
            return empty();
        }
        Map<String, Integer> map = new LinkedHashMap<String, Integer>();
        for (int i = 0; i < projectRecords.size(); i++) {
            ModelProdSalesRecord r = projectRecords.get(i);
            if (r == null) {
                continue;
            }
            int blockStart = ModelProdSalesLayout.ROW_DATA_START - 1
                    + i * ModelProdSalesLayout.ROWS_PER_BLOCK;
            int salesExcelRow = blockStart + ModelProdSalesLayout.ITEM_SALES_FORECAST + 1;
            map.put(r.suiteInstanceId(), Integer.valueOf(salesExcelRow));
        }
        return new ModelProdSalesSummarySalesIndex(
                ModelProdSalesConstants.SUMMARY_SHEET_NAME, map);
    }

    public boolean isEmpty() {
        return sheetName.isEmpty() || salesExcelRowBySuite.isEmpty();
    }

    public String sheetName() {
        return sheetName;
    }

    /**
     * 产销汇总上该产品销售预测周格绝对引用；找不到返回 null。
     */
    public String salesWeekAbsRef(ModelProdSalesRecord record, int weekCol0) {
        if (record == null || isEmpty() || weekCol0 < 0) {
            return null;
        }
        Integer excelRow = salesExcelRowBySuite.get(record.suiteInstanceId());
        if (excelRow == null) {
            return null;
        }
        String sheet = "'" + sheetName.replace("'", "''") + "'";
        return sheet + "!" + ModelProdSalesExcelUtils.cellRef(weekCol0, excelRow);
    }
}
