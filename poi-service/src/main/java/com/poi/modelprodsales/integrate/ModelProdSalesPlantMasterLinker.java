package com.poi.modelprodsales.integrate;

import org.apache.poi.ss.usermodel.Sheet;

/**
 * 产销 Sheet「瓶颈投产-物料」行：引用「投产厂区」四键 + 比例（+ 可选厂区）行的周/月格。
 */
public final class ModelProdSalesPlantMasterLinker {

    private ModelProdSalesPlantMasterLinker() {
    }

    public static String monthFormula(ModelProdSalesPlantMasterLayout source, String monthLabel,
                                      ModelProdSalesRecord record, Sheet plantSheet,
                                      ModelProdSalesPlantMasterIndex index) {
        return cellFormula(source, monthLabel, true, record, plantSheet, index);
    }

    public static String weekFormula(ModelProdSalesPlantMasterLayout source, String weekLabel,
                                     ModelProdSalesRecord record, Sheet plantSheet,
                                     ModelProdSalesPlantMasterIndex index) {
        return cellFormula(source, weekLabel, false, record, plantSheet, index);
    }

    public static double monthValue(ModelProdSalesPlantMasterLayout source, String monthLabel,
                                    ModelProdSalesRecord record, Sheet plantSheet,
                                    ModelProdSalesPlantMasterIndex index) {
        return cellValue(source, monthLabel, true, record, plantSheet, index);
    }

    public static double weekValue(ModelProdSalesPlantMasterLayout source, String weekLabel,
                                   ModelProdSalesRecord record, Sheet plantSheet,
                                   ModelProdSalesPlantMasterIndex index) {
        return cellValue(source, weekLabel, false, record, plantSheet, index);
    }

    /** 投产厂区可选列绝对引用，如光学良率/模块良率 */
    public static String optionalAbsoluteCellRef(ModelProdSalesPlantMasterLayout source, String header,
                                                 ModelProdSalesRecord record, Sheet plantSheet,
                                                 ModelProdSalesPlantMasterIndex index) {
        if (source == null || record == null || plantSheet == null || !record.hasPlantRatio()) {
            return null;
        }
        Integer col = source.optionalCol(header);
        if (col == null) {
            return null;
        }
        Integer row0 = resolveRow(source, record, plantSheet, index);
        if (row0 == null) {
            return null;
        }
        String colLetter = com.poi.modelprodsales.ModelProdSalesExcelUtils.colLetterFromIndex(col);
        return source.quotedSheetName() + "!$" + colLetter + "$" + (row0 + 1);
    }

    private static String cellFormula(ModelProdSalesPlantMasterLayout source, String label,
                                      boolean month, ModelProdSalesRecord record, Sheet plantSheet,
                                      ModelProdSalesPlantMasterIndex index) {
        if (source == null || record == null || plantSheet == null || !record.hasPlantRatio()) {
            return null;
        }
        String col = month ? source.monthColLetter(label) : source.weekColLetter(label);
        if (col == null) {
            return null;
        }
        Integer row0 = resolveRow(source, record, plantSheet, index);
        if (row0 == null) {
            return null;
        }
        String sheet = source.quotedSheetName();
        String cellRef = sheet + "!$" + col + "$" + (row0 + 1);
        return ModelProdSalesExcelFormula.ifEmptyOrZero(cellRef);
    }

    private static double cellValue(ModelProdSalesPlantMasterLayout source, String label,
                                    boolean month, ModelProdSalesRecord record, Sheet plantSheet,
                                    ModelProdSalesPlantMasterIndex index) {
        Integer row0 = resolveRow(source, record, plantSheet, index);
        if (row0 == null) {
            return Double.NaN;
        }
        Integer col = month ? source.monthCol(label) : source.weekCol(label);
        if (col == null) {
            return Double.NaN;
        }
        return readNumeric(plantSheet, row0, col);
    }

    private static Integer resolveRow(ModelProdSalesPlantMasterLayout source,
                                    ModelProdSalesRecord record, Sheet plantSheet,
                                    ModelProdSalesPlantMasterIndex index) {
        if (index != null && !index.isEmpty()) {
            Integer row = index.rowFor(record);
            if (row != null && rowMatches(plantSheet, source, row, record)) {
                return row;
            }
        }
        int last = source.resolveLastDataRow0(plantSheet);
        for (int r = source.getDataStartRow0(); r <= last; r++) {
            if (rowMatches(plantSheet, source, r, record)) {
                return r;
            }
        }
        return null;
    }

    static boolean rowMatches(Sheet sheet, ModelProdSalesPlantMasterLayout layout, int row0,
                              ModelProdSalesRecord record) {
        int majorCol = layout.keyCol(ModelProdSalesSheetLayout.KEY_MAJOR_MODEL);
        int modelCol = layout.keyCol(ModelProdSalesSheetLayout.KEY_MODEL_DP_MRP);
        int customerCol = layout.keyCol(ModelProdSalesSheetLayout.KEY_CUSTOMER);
        int configCol = layout.keyCol(ModelProdSalesSheetLayout.KEY_CONFIG);
        if (!ModelProdSalesSalesForecastLinker.rowMatches(
                sheet, row0, majorCol, modelCol, customerCol, configCol, record)) {
            return false;
        }
        String ratio = ModelProdSalesCellReader.read(sheet, row0, layout.ratioCol());
        if (!ModelProdSalesKeyNormalizer.equals(record.getRatio(), ratio)) {
            return false;
        }
        Integer plantCol = layout.plantCol();
        if (plantCol != null && record.hasPlantRatio()) {
            String plant = ModelProdSalesCellReader.read(sheet, row0, plantCol);
            return ModelProdSalesKeyNormalizer.equals(record.getRatio(), plant);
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
        try {
            return Double.parseDouble(text.replace(",", ""));
        } catch (NumberFormatException ex) {
            return Double.NaN;
        }
    }
}
