package com.poi.modelprodsales.integrate;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ModelProdSalesSheetTopTotalSupportTest {

    @Test
    void totalLabel_plantUsesSuffix() {
        assertEquals("Total-1000", ModelProdSalesSheetTopTotalSupport.totalLabel("1000"));
        assertEquals("Total-深圳厂", ModelProdSalesSheetTopTotalSupport.totalLabel("深圳厂"));
        assertEquals("Total", ModelProdSalesSheetTopTotalSupport.totalLabel("汇总"));
        assertEquals("Total", ModelProdSalesSheetTopTotalSupport.totalLabel("集团汇总"));
        assertEquals("Total", ModelProdSalesSheetTopTotalSupport.totalLabel("项目"));
        assertEquals("Total", ModelProdSalesSheetTopTotalSupport.totalLabel(null));
    }

    @Test
    void writeTopTotal_headerAndSumIfByCategory() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            XSSFSheet sheet = wb.createSheet("1000");
            ModelProdSalesStyles styles = new ModelProdSalesStyles(wb);
            ModelProdSalesColumnMap cols = new ModelProdSalesColumnMap(List.of(2026));

            ModelProdSalesSheetBuilder.writeHeaders(sheet, List.of(2026), cols, styles);

            int cat = ModelProdSalesLayout.COL_ITEM;
            int dataStart = ModelProdSalesLayout.ROW_DATA_START - 1;
            // 两套项目：销售预测行写入 10 / 20；部门写 RD
            for (int block = 0; block < 2; block++) {
                int blockStart = dataStart + block * ModelProdSalesLayout.ROWS_PER_BLOCK;
                for (int i = 0; i < ModelProdSalesLayout.ITEM_LABELS.length; i++) {
                    XSSFRow row = sheet.createRow(blockStart + i);
                    if (i == 0) {
                        row.createCell(ModelProdSalesLayout.COL_DEPT).setCellValue("RD");
                    }
                    row.createCell(cat).setCellValue(ModelProdSalesLayout.ITEM_LABELS[i]);
                    if (i == ModelProdSalesLayout.ITEM_SALES_FORECAST) {
                        row.createCell(cols.monthStart()).setCellValue(block == 0 ? 10 : 20);
                    }
                }
            }
            int lastData = dataStart + 2 * ModelProdSalesLayout.ROWS_PER_BLOCK - 1;

            ModelProdSalesSheetTopTotalSupport.writeTopTotal(sheet, cols, styles, lastData, "1000");
            assertTrue(sheet.getRow(1).getCell(0).getCellStyle().getWrapText(),
                    "类别左侧项目信息应自动换行");

            XSSFRow topHeader = sheet.getRow(0);
            XSSFRow mainHeader = sheet.getRow(ModelProdSalesLayout.ROW_HEADER - 1);
            assertEquals(mainHeader.getCell(0).getStringCellValue(),
                    topHeader.getCell(0).getStringCellValue());
            assertEquals("类别", topHeader.getCell(cat).getStringCellValue());

            // A 列部门、B 列 Total 逐行重复，不 Merge Cells，也不把 Total 涂进右侧列
            assertEquals("RD", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("RD", sheet.getRow(8).getCell(0).getStringCellValue());
            assertEquals("Total-1000", sheet.getRow(1).getCell(1).getStringCellValue());
            assertEquals("Total-1000", sheet.getRow(8).getCell(1).getStringCellValue());
            boolean foundTotalMerge = false;
            boolean foundDeptMerge = false;
            boolean deptCrossColMerge = false;
            for (int i = 0; i < sheet.getNumMergedRegions(); i++) {
                CellRangeAddress a = sheet.getMergedRegion(i);
                if (a.getFirstRow() == 1 && a.getLastRow() == 8
                        && a.getFirstColumn() == 0 && a.getLastColumn() == 0) {
                    foundDeptMerge = true;
                }
                if (a.getFirstRow() >= 1 && a.getLastRow() <= 8
                        && a.getFirstColumn() == 0 && a.getLastColumn() > 0) {
                    deptCrossColMerge = true;
                }
                if (a.getFirstRow() == 1 && a.getLastRow() == 8
                        && a.getFirstColumn() == 1 && a.getLastColumn() == cat - 1) {
                    foundTotalMerge = true;
                }
            }
            assertTrue(foundDeptMerge, "A 列部门应列内纵向合并");
            assertFalse(deptCrossColMerge, "A 列部门不应与其它列横合");
            assertTrue(foundTotalMerge, "B 列至类别前应整块合并");

            assertEquals("销售预测", sheet.getRow(1).getCell(cat).getStringCellValue());
            assertEquals("模块产出", sheet.getRow(8).getCell(cat).getStringCellValue());

            String formula = sheet.getRow(1).getCell(cols.monthStart()).getCellFormula();
            assertTrue(formula.startsWith("SUMIF("), formula);
            assertTrue(formula.contains("销售预测") || formula.contains("S2") || formula.contains("$S$"),
                    formula);
            assertEquals(CellType.FORMULA,
                    sheet.getRow(1).getCell(cols.monthStart()).getCellType());
            Cell remark = sheet.getRow(1).getCell(cols.bridgeEnd());
            assertTrue(remark == null || remark.getCellType() == CellType.BLANK,
                    "顶部备注列应留空");
        }
    }
}
