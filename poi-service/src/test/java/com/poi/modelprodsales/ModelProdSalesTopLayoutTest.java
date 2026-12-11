package com.poi.modelprodsales;

import com.poi.modelprodsales.integrate.ModelProdSalesLayout;
import com.poi.modelprodsales.integrate.ModelProdSalesSheetTopTotalSupport;
import com.poi.modelprodsales.integrate.ModelProdSalesStyles;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ModelProdSalesTopLayoutTest {

    @AfterEach
    void reset() {
        ModelProdSalesTopLayout.useForTest(null);
    }

    @Test
    void defaultsKeepTheCurrentRows() {
        ModelProdSalesTopLayout layout = ModelProdSalesTopLayout.defaults();
        assertEquals(38, layout.reconcileExcel());
        assertEquals(40, layout.headerExcel());
        assertEquals(41, layout.dataStartExcel());
        assertEquals(38, ModelProdSalesLayout.rowReconcile());
        assertEquals(41, ModelProdSalesLayout.rowDataStart());
    }

    @Test
    void fewerBlocksMoveTheDataStart() {
        ModelProdSalesTopLayout layout = ModelProdSalesTopLayout.normalize(
                Arrays.asList("模块产出", "销售预测"),
                Arrays.asList("试制"));
        assertEquals("销售预测", layout.groupLabels()[0]);
        assertEquals("模块产出", layout.groupLabels()[1]);
        assertEquals(14, layout.reconcileExcel());
        assertEquals(16, layout.headerExcel());
        assertEquals(17, layout.dataStartExcel());
        ModelProdSalesTopLayout.useForTest(layout);
        assertEquals(17, ModelProdSalesLayout.rowDataStart());
    }

    @Test
    void departmentCategoriesAlsoChangeTheRowCount() {
        ModelProdSalesTopLayout layout = ModelProdSalesTopLayout.normalize(
                Arrays.asList("销售预测"),
                Arrays.asList("试制"),
                Arrays.asList("模块产出", "销售预测"));
        assertEquals("销售预测", layout.deptLabels()[0]);
        assertEquals("模块产出", layout.deptLabels()[1]);
        assertEquals(5, layout.reconcileExcel());
        assertEquals(8, layout.dataStartExcel());
    }

    @Test
    void rejectsADepartmentNamedGroup() {
        assertThrows(IllegalArgumentException.class, () -> ModelProdSalesTopLayout.normalize(
                Arrays.asList("销售预测"),
                Arrays.asList("集团")));
    }

    @Test
    void writeFollowsTheConfiguredStartRow() throws Exception {
        ModelProdSalesTopLayout.useForTest(ModelProdSalesTopLayout.normalize(
                Arrays.asList("销售预测"),
                Arrays.asList("试制")));
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            XSSFSheet sheet = wb.createSheet("1000");
            ModelProdSalesStyles styles = new ModelProdSalesStyles(wb);
            com.poi.modelprodsales.integrate.ModelProdSalesColumnMap cols =
                    new com.poi.modelprodsales.integrate.ModelProdSalesColumnMap(java.util.List.of(2026));
            ModelProdSalesSheetTopTotalSupport.writeTopTotal(sheet, cols, styles, 20, "1000");
            assertEquals("集团", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("销售预测", sheet.getRow(1).getCell(ModelProdSalesLayout.COL_ITEM).getStringCellValue());
            assertEquals("试制", sheet.getRow(2).getCell(0).getStringCellValue());
            assertEquals(13, ModelProdSalesLayout.rowReconcile());
        }
    }

    @Test
    void bothCategorySetsAreWrittenOnTheirOwnRows() throws Exception {
        ModelProdSalesTopLayout layout = ModelProdSalesTopLayout.normalize(
                Arrays.asList("模块产出", "销售预测"),
                Arrays.asList("量产", "RD"),
                Arrays.asList("瓶颈投产-产能", "销售预测"));
        assertEquals(8, layout.reconcileExcel());
        assertEquals(10, layout.headerExcel());
        assertEquals(11, layout.dataStartExcel());
        ModelProdSalesTopLayout.useForTest(layout);
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            XSSFSheet sheet = wb.createSheet("1000");
            ModelProdSalesStyles styles = new ModelProdSalesStyles(wb);
            com.poi.modelprodsales.integrate.ModelProdSalesColumnMap cols =
                    new com.poi.modelprodsales.integrate.ModelProdSalesColumnMap(java.util.List.of(2026));
            ModelProdSalesSheetTopTotalSupport.writeTopTotal(sheet, cols, styles, 20, "1000");
            int cat = ModelProdSalesLayout.COL_ITEM;
            assertEquals("集团", text(sheet, 1, 0));
            assertEquals("销售预测", text(sheet, 1, cat));
            assertEquals("模块产出", text(sheet, 2, cat));
            assertEquals("量产", text(sheet, 3, 0));
            assertEquals("销售预测", text(sheet, 3, cat));
            assertEquals("瓶颈投产-产能", text(sheet, 4, cat));
            assertEquals("RD", text(sheet, 5, 0));
            assertEquals("销售预测", text(sheet, 5, cat));
            assertEquals("瓶颈投产-产能", text(sheet, 6, cat));
            assertEquals("", text(sheet, 7, cat));
            String sales = formula(sheet, 1, cols.monthStart());
            String output = formula(sheet, 2, cols.monthStart());
            String letter = com.poi.modelprodsales.ModelProdSalesExcelUtils.colLetterFromIndex(cols.monthStart());
            String catLetter = com.poi.modelprodsales.ModelProdSalesExcelUtils.colLetterFromIndex(
                    ModelProdSalesLayout.COL_ITEM);
            assertEquals("SUMIF(" + catLetter + "4:" + catLetter + "7," + catLetter + "2,"
                    + letter + "4:" + letter + "7)", sales);
            assertEquals("SUMIF(" + catLetter + "4:" + catLetter + "7," + catLetter + "3,"
                    + letter + "4:" + letter + "7)", output);
            assertEquals(8, ModelProdSalesLayout.rowReconcile());
            assertEquals(11, ModelProdSalesLayout.rowDataStart());
        }
    }

    @Test
    void eachDepartmentKeepsItsOwnCategories() throws Exception {
        ModelProdSalesTopLayout layout = ModelProdSalesTopLayout.normalizeEach(
                Arrays.asList("销售预测"),
                Arrays.asList("量产", "RD"),
                Arrays.asList(
                        Arrays.asList("模块产出", "销售预测"),
                        Arrays.asList("瓶颈投产-物料")));
        assertEquals(2, layout.rowsForDept(0));
        assertEquals(1, layout.rowsForDept(1));
        assertEquals(6, layout.reconcileExcel());
        ModelProdSalesTopLayout.useForTest(layout);
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            XSSFSheet sheet = wb.createSheet("1000");
            ModelProdSalesStyles styles = new ModelProdSalesStyles(wb);
            com.poi.modelprodsales.integrate.ModelProdSalesColumnMap cols =
                    new com.poi.modelprodsales.integrate.ModelProdSalesColumnMap(java.util.List.of(2026));
            ModelProdSalesSheetTopTotalSupport.writeTopTotal(sheet, cols, styles, 20, "1000");
            int cat = ModelProdSalesLayout.COL_ITEM;
            assertEquals("量产", text(sheet, 2, 0));
            assertEquals("销售预测", text(sheet, 2, cat));
            assertEquals("模块产出", text(sheet, 3, cat));
            assertEquals("RD", text(sheet, 4, 0));
            assertEquals("瓶颈投产-物料", text(sheet, 4, cat));
            assertEquals(6, ModelProdSalesLayout.rowReconcile());
        }
    }

    private static String text(XSSFSheet sheet, int row0, int col) {
        if (sheet.getRow(row0) == null || sheet.getRow(row0).getCell(col) == null) {
            return "";
        }
        return sheet.getRow(row0).getCell(col).getStringCellValue();
    }

    private static String formula(XSSFSheet sheet, int row0, int col) {
        return sheet.getRow(row0).getCell(col).getCellFormula();
    }
}
