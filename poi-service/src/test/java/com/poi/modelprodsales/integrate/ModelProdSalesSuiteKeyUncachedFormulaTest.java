package com.poi.modelprodsales.integrate;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class ModelProdSalesSuiteKeyUncachedFormulaTest {

    @Test
    void uncachedProjectFormulaIsNotZeroAndMatchesTheText() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet project = wb.createSheet("项目");
            Row src = project.createRow(1);
            src.createCell(0).setCellValue("RD");
            src.createCell(8).setCellValue("1.6T OSFP");

            Sheet plant = wb.createSheet("1000");
            Row head = plant.createRow(0);
            head.createCell(0).setCellValue("部门");
            head.createCell(8).setCellValue("机种-DP/MRP");
            head.createCell(19).setCellValue("类别");
            Row suite = plant.createRow(1);
            suite.createCell(0).setCellFormula("项目!A2");
            suite.createCell(8).setCellFormula("项目!I2");
            suite.createCell(19).setCellValue("销售预测");

            assertEquals("", ModelProdSalesCellReader.read(plant, 1, 8));
            assertFalse("0".equals(ModelProdSalesCellReader.read(plant, 1, 8)));

            Sheet group = wb.createSheet("集团汇总");
            Row groupHead = group.createRow(0);
            groupHead.createCell(0).setCellValue("部门");
            groupHead.createCell(8).setCellValue("机种-DP/MRP");
            groupHead.createCell(19).setCellValue("类别");
            Row groupSuite = group.createRow(1);
            groupSuite.createCell(0).setCellValue("RD");
            groupSuite.createCell(8).setCellValue("1.6T OSFP");
            groupSuite.createCell(19).setCellValue("销售预测");

            assertEquals(
                    ModelProdSalesSummaryModuleRollupSupport.suiteKeyAt(group, 1),
                    ModelProdSalesSummaryModuleRollupSupport.suiteKeyAt(plant, 1));

            plant.getRow(1).getCell(8).setCellFormula("项目!I2");
            plant.getRow(1).createCell(16).setCellFormula("项目!Q2");
            project.getRow(1).createCell(16).setCellValue("92%");
            group.getRow(1).createCell(16).setCellValue("0%");
            assertEquals(
                    ModelProdSalesSummaryModuleRollupSupport.suiteKeyAt(group, 1),
                    ModelProdSalesSummaryModuleRollupSupport.suiteKeyAt(plant, 1));
        }
    }
}
