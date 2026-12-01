package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesHeaderNames;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 拆分要能读到还没被 Excel 算过的项目信息公式。
 */
class ModelProdSalesRollupPcSplitTest {

    @Test
    void splitFollowsProjectFormulaAndKeepsSummaryHidden() throws Exception {
        byte[] source;
        int first = ModelProdSalesLayout.rowDataStart() - 1;
        int second = first + ModelProdSalesLayout.ROWS_PER_BLOCK;
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet project = wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            Row projectHead = project.createRow(0);
            projectHead.createCell(4).setCellValue(ModelProdSalesRollupPcSplit.PC_HEADER);
            project.createRow(14).createCell(4).setCellValue("张三");
            project.createRow(22).createCell(4).setCellValue("李四");

            writePlantLike(wb, ModelProdSalesConstants.SUMMARY_SHEET_NAME, first, second);
            writePlantLike(wb, "1000", first, second);
            wb.setSheetHidden(wb.getSheetIndex(ModelProdSalesConstants.SUMMARY_SHEET_NAME), true);
            wb.write(bos);
            source = bos.toByteArray();
        }

        List<ModelProdSalesRollupPcSplit.Piece> pieces = ModelProdSalesRollupPcSplit.split(source);
        assertEquals(2, pieces.size(), pieces.stream().map(p -> p.pc + ":" + p.blocks)
                .reduce("", (a, b) -> a + " " + b));
        assertEquals("张三", pieces.get(0).pc);
        assertEquals(2, pieces.get(0).blocks);
        assertEquals("李四", pieces.get(1).pc);
        assertEquals(2, pieces.get(1).blocks);

        try (XSSFWorkbook out = new XSSFWorkbook(new ByteArrayInputStream(pieces.get(0).bytes))) {
            assertTrue(out.isSheetHidden(out.getSheetIndex(ModelProdSalesConstants.SUMMARY_SHEET_NAME)));
            Sheet summary = out.getSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME);
            assertFalse(summary.getRow(first).getZeroHeight());
            assertTrue(summary.getRow(second).getZeroHeight());
            Sheet plant = out.getSheet("1000");
            assertFalse(plant.getRow(first).getZeroHeight());
            assertTrue(plant.getRow(second).getZeroHeight());
        }
    }

    @Test
    void splitFindsRenamedPcColumnAfterItMoves() throws Exception {
        Map<String, String> former = new LinkedHashMap<String, String>();
        former.put("RD/智禾 PC", "负责PC");
        former.put("部门", "单位");
        ModelProdSalesHeaderNames.install(former);
        try {
            byte[] source;
            int header = 5;
            int first = header + 1;
            try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
                Sheet project = wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
                project.createRow(14).createCell(7).setCellValue("张三");

                Sheet sheet = wb.createSheet("1000");
                Row head = sheet.createRow(header);
                head.createCell(0).setCellValue("单位");
                head.createCell(2).setCellValue("类别");
                head.createCell(7).setCellValue("负责PC");
                int end = first + ModelProdSalesLayout.ROWS_PER_BLOCK - 1;
                for (int r = first; r <= end; r++) {
                    Row row = sheet.createRow(r);
                    if (r == first) {
                        row.createCell(2).setCellValue("销售预测");
                        row.createCell(7).setCellFormula("'项目'!H15");
                    }
                }
                wb.write(bos);
                source = bos.toByteArray();
            }
            List<ModelProdSalesRollupPcSplit.Piece> pieces = ModelProdSalesRollupPcSplit.split(source);
            assertEquals(1, pieces.size());
            assertEquals("张三", pieces.get(0).pc);
        } finally {
            ModelProdSalesHeaderNames.install(null);
        }
    }

    private static void writePlantLike(XSSFWorkbook wb, String name, int first, int second) {
        Sheet sheet = wb.createSheet(name);
        int header = ModelProdSalesLayout.rowHeader() - 1;
        Row head = sheet.createRow(header);
        for (int c = 0; c < ModelProdSalesLayout.FIXED_HEADERS.length; c++) {
            head.createCell(c).setCellValue(ModelProdSalesLayout.FIXED_HEADERS[c]);
        }
        writeSuite(sheet, first, "'项目'!E15");
        writeSuite(sheet, second, "'项目'!E23");
    }

    private static void writeSuite(Sheet sheet, int start, String formula) {
        for (int i = 0; i < ModelProdSalesLayout.ROWS_PER_BLOCK; i++) {
            Row row = sheet.createRow(start + i);
            if (i == 0) {
                row.createCell(ModelProdSalesLayout.COL_ITEM).setCellValue("销售预测");
                row.createCell(4).setCellFormula(formula);
            }
        }
    }
}
