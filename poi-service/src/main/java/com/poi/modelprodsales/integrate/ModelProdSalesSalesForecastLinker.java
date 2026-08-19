package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesExcelUtils;
import org.apache.poi.ss.usermodel.Sheet;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 汇总 Sheet「销售预测」/「PMC回复出货」行：集成时在 Java 侧按四键定位源行，公式仅做单格/多格引用（不用 SUMIFS）。
 */
public final class ModelProdSalesSalesForecastLinker {

    private ModelProdSalesSalesForecastLinker() {
    }

    public static String monthFormula(ModelProdSalesSheetLayout source, String monthLabel,
                                      ModelProdSalesRecord record, Sheet salesForecastSheet) {
        return monthFormula(source, monthLabel, record, salesForecastSheet, null, null, null);
    }

    public static String monthFormula(ModelProdSalesSheetLayout source, String monthLabel,
                                      ModelProdSalesRecord record, Sheet salesForecastSheet,
                                      ModelProdSalesSalesForecastIndex index,
                                      List<Integer> cachedMatchRows) {
        return monthFormula(source, monthLabel, record, salesForecastSheet, index, cachedMatchRows, null);
    }

    public static String monthFormula(ModelProdSalesSheetLayout source, String monthLabel,
                                      ModelProdSalesRecord record, Sheet salesForecastSheet,
                                      ModelProdSalesSalesForecastIndex index,
                                      List<Integer> cachedMatchRows,
                                      String bizCategoryRequired) {
        if (source == null || record == null || salesForecastSheet == null) {
            return null;
        }
        String monthCol = source.monthColLetter(monthLabel);
        if (monthCol == null) {
            return null;
        }

        List<Integer> matchRows = cachedMatchRows != null
                ? cachedMatchRows
                : findMatchingRows(salesForecastSheet, source, record, index,
                bizCategoryRequired, null);
        if (matchRows.isEmpty()) {
            return null;
        }

        String sheet = source.quotedSheetName();
        if (matchRows.size() == 1) {
            return directCellFormula(sheet, monthCol, matchRows.get(0) + 1);
        }

        String[] refs = new String[matchRows.size()];
        for (int i = 0; i < matchRows.size(); i++) {
            refs[i] = ModelProdSalesExcelUtils.sheetCellRef(sheet, monthCol, matchRows.get(i) + 1);
        }
        return ModelProdSalesExcelFormula.ifSumZero(ModelProdSalesExcelFormula.sumRefs(refs));
    }

    public static List<Integer> resolveMatchRows(Sheet salesForecastSheet,
                                                 ModelProdSalesSheetLayout source,
                                                 ModelProdSalesRecord record,
                                                 ModelProdSalesSalesForecastIndex index) {
        return resolveSalesForecastMatchRows(salesForecastSheet, source, record, index);
    }

    /** 销售预测项：同四键，但排除业务分类=计划回复 的行 */
    public static List<Integer> resolveSalesForecastMatchRows(Sheet salesForecastSheet,
                                                              ModelProdSalesSheetLayout source,
                                                              ModelProdSalesRecord record,
                                                              ModelProdSalesSalesForecastIndex index) {
        return findMatchingRows(salesForecastSheet, source, record, index,
                null, ModelProdSalesConstants.BIZ_CATEGORY_PLAN_REPLY);
    }

    /** PMC回复出货：销售预测 Sheet 中业务分类=计划回复 的行 */
    public static List<Integer> resolvePmcMatchRows(Sheet salesForecastSheet,
                                                    ModelProdSalesSheetLayout source,
                                                    ModelProdSalesRecord record,
                                                    ModelProdSalesSalesForecastIndex index) {
        return findMatchingRows(salesForecastSheet, source, record, index,
                ModelProdSalesConstants.BIZ_CATEGORY_PLAN_REPLY, null);
    }

    private static String directCellFormula(String sheet, String monthCol, int excelRow) {
        return ModelProdSalesExcelFormula.ifEmptyOrZero(
                ModelProdSalesExcelUtils.sheetCellRef(sheet, monthCol, excelRow));
    }

    public static List<Integer> findMatchingRows(Sheet sheet, ModelProdSalesSheetLayout source,
                                                 ModelProdSalesRecord record) {
        return findMatchingRows(sheet, source, record, null, null, null);
    }

    public static List<Integer> findMatchingRows(Sheet sheet, ModelProdSalesSheetLayout source,
                                                 ModelProdSalesRecord record,
                                                 ModelProdSalesSalesForecastIndex index) {
        return findMatchingRows(sheet, source, record, index, null, null);
    }

    public static List<Integer> findMatchingRows(Sheet sheet, ModelProdSalesSheetLayout source,
                                                 ModelProdSalesRecord record,
                                                 ModelProdSalesSalesForecastIndex index,
                                                 String bizCategoryRequired) {
        return findMatchingRows(sheet, source, record, index, bizCategoryRequired, null);
    }

    public static List<Integer> findMatchingRows(Sheet sheet, ModelProdSalesSheetLayout source,
                                                 ModelProdSalesRecord record,
                                                 ModelProdSalesSalesForecastIndex index,
                                                 String bizCategoryRequired,
                                                 String bizCategoryExcluded) {
        if (sheet == null || source == null || record == null) {
            return Collections.emptyList();
        }
        int majorCol = source.keyCol(ModelProdSalesSheetLayout.KEY_MAJOR_MODEL);
        int modelCol = source.keyCol(ModelProdSalesSheetLayout.KEY_MODEL_DP_MRP);
        int customerCol = source.keyCol(ModelProdSalesSheetLayout.KEY_CUSTOMER);
        int configCol = source.keyCol(ModelProdSalesSheetLayout.KEY_CONFIG);
        Integer bizCol = source.optionalCol(ModelProdSalesConstants.COL_BIZ_CATEGORY);

        if (bizCategoryRequired == null && bizCategoryExcluded == null
                && index != null && !index.isEmpty()) {
            ModelProdSalesSalesForecastIndex.SheetKeyContext ctx =
                    new ModelProdSalesSalesForecastIndex.SheetKeyContext(sheet, source);
            return index.rowsFor(ctx, record);
        }

        if (bizCategoryRequired == null && bizCategoryExcluded == null) {
            Integer stored = record.getSalesForecastSourceRow0();
            if (stored != null && rowMatches(sheet, stored, majorCol, modelCol, customerCol, configCol,
                    bizCol, null, null, record)) {
                return Collections.singletonList(stored);
            }
        }

        List<Integer> rows = new ArrayList<>();
        int lastRow = source.resolveLastDataRow0(sheet);
        for (int r = source.getDataStartRow0(); r <= lastRow; r++) {
            if (rowMatches(sheet, r, majorCol, modelCol, customerCol, configCol,
                    bizCol, bizCategoryRequired, bizCategoryExcluded, record)) {
                rows.add(r);
            }
        }
        return rows;
    }

    public static double monthValue(Sheet sourceSheet, ModelProdSalesSheetLayout source,
                                    ModelProdSalesRecord record, String monthLabel) {
        return monthValue(sourceSheet, source, record, monthLabel, null, null, null);
    }

    public static double monthValue(Sheet sourceSheet, ModelProdSalesSheetLayout source,
                                    ModelProdSalesRecord record, String monthLabel,
                                    ModelProdSalesSalesForecastIndex index,
                                    List<Integer> cachedMatchRows) {
        return monthValue(sourceSheet, source, record, monthLabel, index, cachedMatchRows, null);
    }

    public static double monthValue(Sheet sourceSheet, ModelProdSalesSheetLayout source,
                                    ModelProdSalesRecord record, String monthLabel,
                                    ModelProdSalesSalesForecastIndex index,
                                    List<Integer> cachedMatchRows,
                                    String bizCategoryRequired) {
        Integer monthCol = source.monthCol(monthLabel);
        if (monthCol == null) {
            return Double.NaN;
        }
        List<Integer> matchRows = cachedMatchRows != null
                ? cachedMatchRows
                : findMatchingRows(sourceSheet, source, record, index, bizCategoryRequired, null);
        if (matchRows.isEmpty()) {
            return Double.NaN;
        }
        double sum = 0;
        boolean found = false;
        for (int row0 : matchRows) {
            double v = readNumeric(sourceSheet, row0, monthCol);
            if (!Double.isNaN(v)) {
                sum += v;
                found = true;
            }
        }
        return found ? sum : Double.NaN;
    }

    static boolean rowMatches(Sheet sheet, int row0, int majorCol, int modelCol,
                              int customerCol, int configCol, ModelProdSalesRecord record) {
        return rowMatches(sheet, row0, majorCol, modelCol, customerCol, configCol,
                null, null, null, record);
    }

    static boolean rowMatches(Sheet sheet, int row0, int majorCol, int modelCol,
                              int customerCol, int configCol, Integer bizCol,
                              String bizCategoryRequired, ModelProdSalesRecord record) {
        return rowMatches(sheet, row0, majorCol, modelCol, customerCol, configCol,
                bizCol, bizCategoryRequired, null, record);
    }

    static boolean rowMatches(Sheet sheet, int row0, int majorCol, int modelCol,
                              int customerCol, int configCol, Integer bizCol,
                              String bizCategoryRequired, String bizCategoryExcluded,
                              ModelProdSalesRecord record) {
        if (!ModelProdSalesKeyNormalizer.equals(record.getMajorModel(),
                ModelProdSalesCellReader.read(sheet, row0, majorCol))
                || !ModelProdSalesKeyNormalizer.equals(record.getModelDpMrp(),
                ModelProdSalesCellReader.read(sheet, row0, modelCol))
                || !ModelProdSalesKeyNormalizer.equals(record.getCustomer(),
                ModelProdSalesCellReader.read(sheet, row0, customerCol))
                || !ModelProdSalesKeyNormalizer.equals(record.getConfig(),
                ModelProdSalesCellReader.read(sheet, row0, configCol))) {
            return false;
        }
        if (bizCol == null) {
            return bizCategoryRequired == null || bizCategoryRequired.isEmpty();
        }
        String biz = ModelProdSalesCellReader.read(sheet, row0, bizCol);
        if (bizCategoryExcluded != null && !bizCategoryExcluded.isEmpty()
                && ModelProdSalesKeyNormalizer.equals(bizCategoryExcluded, biz)) {
            return false;
        }
        if (bizCategoryRequired == null || bizCategoryRequired.isEmpty()) {
            return true;
        }
        return ModelProdSalesKeyNormalizer.equals(bizCategoryRequired, biz);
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
        try {
            return Double.parseDouble(text.replace(",", ""));
        } catch (NumberFormatException ex) {
            return Double.NaN;
        }
    }
}
