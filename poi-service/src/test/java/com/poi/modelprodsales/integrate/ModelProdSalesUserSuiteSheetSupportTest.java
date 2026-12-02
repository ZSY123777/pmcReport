package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.time.YearMonth;
import java.util.LinkedHashMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesUserSuiteSheetSupportTest {

    @Test
    void applyUpdatesProjectInfoAndLeavesPastMonth() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet project = wb.createSheet("项目");
            Row head = project.createRow(0);
            head.createCell(0).setCellValue("部门");
            head.createCell(1).setCellValue("项目号");
            head.createCell(2).setCellValue("机种-DP/MRP");
            head.createCell(3).setCellValue("业务分类");
            head.createCell(4).setCellValue("2026-10");
            Row data = project.createRow(1);
            data.createCell(0).setCellValue("RD");
            data.createCell(1).setCellValue("500");
            data.createCell(2).setCellValue("2777");
            data.createCell(3).setCellValue("销售预测（需填写厂别）");
            data.createCell(4).setCellValue(9);

            ModelProdSalesUserSuiteSheetSupport.Suite suite = new ModelProdSalesUserSuiteSheetSupport.Suite();
            suite.uid = "u1";
            suite.fields.put("部门", "QC");
            suite.fields.put("项目号", "500");
            suite.fields.put("机种-DP/MRP", "2777");
            suite.origin = new LinkedHashMap<String, String>(suite.fields);
            suite.origin.put("部门", "RD");

            java.util.List<ModelProdSalesUserSuiteSheetSupport.Suite> rows =
                    new java.util.ArrayList<ModelProdSalesUserSuiteSheetSupport.Suite>();
            rows.add(suite);
            ModelProdSalesUserSuiteSheetSupport.ApplyCount count =
                    ModelProdSalesUserSuiteSheetSupport.apply(wb, rows, YearMonth.of(2026, 11));

            assertEquals(1, count.updated);
            assertEquals(0, count.appended);
            assertEquals("QC", project.getRow(1).getCell(0).getStringCellValue());
            assertEquals(9d, project.getRow(1).getCell(4).getNumericCellValue(), 0.001);
            Cell past = project.getRow(1).getCell(4);
            assertTrue(past.getCellStyle().getLocked());
            assertTrue(past.getCellStyle() instanceof XSSFCellStyle);

            Sheet keys = wb.getSheet(ModelProdSalesUserSuiteSheetSupport.KEY_SHEET);
            assertEquals("u1", keys.getRow(1).getCell(0).getStringCellValue());
            assertEquals(2d, keys.getRow(1).getCell(1).getNumericCellValue(), 0.001);
        }
    }

    @Test
    void editFileRewritesProjectSuiteAndDropsRemovedProject() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet project = wb.createSheet("项目");
            Row head = project.createRow(0);
            head.createCell(0).setCellValue("项目号");
            head.createCell(1).setCellValue("部门");
            head.createCell(2).setCellValue("业务分类");
            project.createRow(1).createCell(0).setCellValue("P100");
            project.getRow(1).createCell(1).setCellValue("RD");
            project.getRow(1).createCell(2).setCellValue("销售预测（需填写厂别）");
            project.createRow(2).createCell(0).setCellValue("P200");
            project.getRow(2).createCell(1).setCellValue("RD");
            project.getRow(2).createCell(2).setCellValue("销售预测（需填写厂别）");

            fillSalesBlock(wb.createSheet("1000"), "P100", "P200");
            fillSalesBlock(wb.createSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME), "P100", "P200");

            ModelProdSalesUserSuiteSheetSupport.Suite keep = new ModelProdSalesUserSuiteSheetSupport.Suite();
            keep.uid = "keep-p100";
            keep.fields.put("项目号", "P100");
            keep.fields.put("部门", "QC");
            java.util.List<ModelProdSalesUserSuiteSheetSupport.Suite> incoming =
                    new java.util.ArrayList<ModelProdSalesUserSuiteSheetSupport.Suite>();
            incoming.add(keep);

            ModelProdSalesUserSuiteSheetSupport.ApplyCount count =
                    ModelProdSalesUserSuiteSheetSupport.editFile(wb, incoming, YearMonth.of(2026, 12));

            assertEquals(1, count.updated);
            assertEquals(1, count.deleted);
            assertEquals(0, count.appended);
            assertTrue(wb.getSheet("1000") != null);
            assertTrue(wb.getSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME) != null);
            assertFalse(containsText(wb, "P200"), "减少的项目应从分厂和集团汇总去掉");
            assertEquals("P100", project.getRow(1).getCell(0).getStringCellValue());
            assertEquals("QC", project.getRow(1).getCell(1).getStringCellValue());
            Cell below = project.getRow(2).getCell(0);
            assertEquals(org.apache.poi.ss.usermodel.CellType.FORMULA, below.getCellType());
            assertEquals("A2", below.getCellFormula());
            assertFalse(below.getCellFormula().contains("$"));
        }
    }

    @Test
    void editFileKeepsPlantAndGroupFormulasPointingAtProject() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet project = wb.createSheet("项目");
            Row head = project.createRow(0);
            head.createCell(0).setCellValue("项目号");
            head.createCell(1).setCellValue("部门");
            head.createCell(2).setCellValue("业务分类");
            Row first = project.createRow(1);
            first.createCell(0).setCellValue("P100");
            first.createCell(1).setCellValue("RD");
            first.createCell(2).setCellValue("销售预测");
            Row second = project.createRow(2);
            second.createCell(0).setCellFormula("A2");
            second.createCell(2).setCellValue("瓶颈物料");
            project.getRow(1).createCell(3).setCellFormula("1+1");

            Sheet plant = wb.createSheet("1000");
            Row plantHead = plant.createRow(0);
            plantHead.createCell(0).setCellValue("类别");
            plantHead.createCell(1).setCellValue("部门");
            plantHead.createCell(2).setCellValue("项目号");
            plantHead.createCell(3).setCellValue("2026-12");
            Row plantRow = plant.createRow(1);
            plantRow.createCell(0).setCellValue("销售预测");
            plantRow.createCell(2).setCellValue("P100");
            plantRow.createCell(1).setCellFormula("项目!B2");
            plantRow.createCell(3).setCellFormula("项目!A2");

            Sheet group = wb.createSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME);
            Row groupHead = group.createRow(0);
            groupHead.createCell(0).setCellValue("类别");
            groupHead.createCell(1).setCellValue("部门");
            groupHead.createCell(2).setCellValue("项目号");
            groupHead.createCell(3).setCellValue("2026-12");
            Row groupRow = group.createRow(1);
            groupRow.createCell(0).setCellValue("销售预测");
            groupRow.createCell(2).setCellValue("P100");
            groupRow.createCell(3).setCellFormula("项目!A2");

            ModelProdSalesUserSuiteSheetSupport.Suite keep = new ModelProdSalesUserSuiteSheetSupport.Suite();
            keep.uid = "p100";
            keep.sheetRow0 = 1;
            keep.fields.put("项目号", "P100");
            keep.fields.put("部门", "QC");
            java.util.List<ModelProdSalesUserSuiteSheetSupport.Suite> incoming =
                    new java.util.ArrayList<ModelProdSalesUserSuiteSheetSupport.Suite>();
            incoming.add(keep);

            ModelProdSalesUserSuiteSheetSupport.editFile(wb, incoming, YearMonth.of(2026, 12));

            assertEquals("QC", project.getRow(1).getCell(1).getStringCellValue());
            assertEquals("A2", project.getRow(2).getCell(0).getCellFormula());
            assertEquals("1+1", project.getRow(1).getCell(3).getCellFormula());
            String dept = plant.getRow(1).getCell(1).getCellFormula();
            String qty = plant.getRow(1).getCell(3).getCellFormula();
            String groupQty = group.getRow(1).getCell(3).getCellFormula();
            assertFalse(dept.contains("REF"), dept);
            assertTrue(dept.contains("项目!B2"), dept);
            assertFalse(qty.contains("REF"), qty);
            assertTrue(qty.contains("项目!A2"), qty);
            assertFalse(groupQty.contains("REF"), groupQty);
            assertTrue(groupQty.contains("项目!A2"), groupQty);
        }
    }

    @Test
    void groupCheckSumsEveryPlantOfTheSameSuite() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            int catCol = ModelProdSalesHeaderCatalog.plantCategoryColIndex();
            int noCol = 3;
            int totalCol = catCol + 1;
            int monthCol = catCol + 2;
            fillPlant(wb.createSheet("1000"), catCol, noCol, totalCol, monthCol);
            fillPlant(wb.createSheet("5000"), catCol, noCol, totalCol, monthCol);

            XSSFSheet group = wb.createSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME);
            Row groupHead = group.createRow(11);
            groupHead.createCell(catCol).setCellValue("类别");
            groupHead.createCell(totalCol).setCellValue("Total");
            groupHead.createCell(monthCol).setCellValue("2026-11");
            Row groupRow = group.createRow(12);
            groupRow.createCell(catCol).setCellValue("销售预测");
            groupRow.createCell(noCol).setCellValue("500");
            groupRow.createCell(totalCol).setCellValue(20);
            groupRow.createCell(monthCol).setCellValue(8);

            ModelProdSalesGroupCheckColumnSupport.apply(wb, YearMonth.of(2026, 11));

            int monthDiff = -1;
            int weekDiff = -1;
            int totalDiff = -1;
            short last = group.getRow(11).getLastCellNum();
            for (int c = 0; c < last; c++) {
                Cell cell = group.getRow(11).getCell(c);
                if (cell == null) {
                    continue;
                }
                String text = cell.getStringCellValue();
                if ("月差异".equals(text)) {
                    monthDiff = c;
                } else if ("周差异".equals(text)) {
                    weekDiff = c;
                } else if ("Total差异".equals(text)) {
                    totalDiff = c;
                }
            }
            assertTrue(monthDiff >= 0 && weekDiff >= 0 && totalDiff >= 0);
            assertEquals("月差异", group.getRow(0).getCell(monthDiff).getStringCellValue());
            int reconcile0 = ModelProdSalesLayout.rowReconcile() - 1;
            String monthFormula = group.getRow(reconcile0).getCell(monthDiff).getCellFormula();
            String weekFormula = group.getRow(reconcile0).getCell(weekDiff).getCellFormula();
            String totalFormula = group.getRow(reconcile0).getCell(totalDiff).getCellFormula();
            assertTrue(monthFormula.contains("'1000'!"), monthFormula);
            assertTrue(monthFormula.contains("'5000'!"), monthFormula);
            assertTrue(monthFormula.contains("10"), monthFormula);
            assertFalse(monthFormula.contains("2:"), monthFormula);
            assertTrue(weekFormula.contains("'1000'!"), weekFormula);
            assertTrue(weekFormula.contains("10"), weekFormula);
            assertTrue(totalFormula.contains("'1000'!"), totalFormula);
            assertTrue(totalFormula.contains("'5000'!"), totalFormula);
            assertTrue(totalFormula.contains("10"), totalFormula);
            assertTrue(group.getProtect());
        }
    }

    @Test
    void plantReconcileSumsOnlyThisSheetTop() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet project = wb.createSheet("项目");
            Row projectHead = project.createRow(13);
            projectHead.createCell(0).setCellValue("业务分类");
            projectHead.createCell(4).setCellValue("2026-11");
            project.createRow(14).createCell(4).setCellValue(3);
            project.createRow(16).createCell(4).setCellValue(4);

            Sheet plant = wb.createSheet("1000");
            Row head = plant.createRow(ModelProdSalesLayout.rowHeader() - 1);
            head.createCell(0).setCellValue("类别");
            head.createCell(4).setCellValue("2026-11");

            ModelProdSalesSheetBalanceSupport.writeReconcile(plant);
            String formula = plant.getRow(ModelProdSalesLayout.rowReconcile() - 1).getCell(4).getCellFormula();
            assertEquals("SUM(E2:E7)", formula);
        }
    }

    @Test
    void groupReconcileSubtractsEachPlantTopOfTheSameHeader() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet plant1000 = wb.createSheet("1000");
            Row head1000 = plant1000.createRow(11);
            head1000.createCell(0).setCellValue("类别");
            head1000.createCell(1).setCellValue("部门");
            head1000.createCell(6).setCellValue("2026-12");

            Sheet plant5000 = wb.createSheet("5000");
            Row head5000 = plant5000.createRow(11);
            head5000.createCell(0).setCellValue("类别");
            head5000.createCell(1).setCellValue("部门");
            head5000.createCell(8).setCellValue("2026-12");

            Sheet group = wb.createSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME);
            Row head = group.createRow(11);
            head.createCell(0).setCellValue("类别");
            head.createCell(1).setCellValue("部门");
            head.createCell(4).setCellValue("2026-12");

            ModelProdSalesSheetBalanceSupport.writeReconcile(group);
            String formula = group.getRow(ModelProdSalesLayout.rowReconcile() - 1).getCell(4).getCellFormula();
            assertTrue(formula.startsWith("SUM(E2:E7)-SUM("), formula);
            assertTrue(formula.contains("'1000'!G2:G7"), formula);
            assertTrue(formula.contains("'5000'!I2:I7"), formula);
            assertFalse(formula.contains("SUBTOTAL"), formula);
        }
    }

    private static void fillSalesBlock(Sheet sheet, String firstNo, String secondNo) {
        Row head = sheet.createRow(0);
        head.createCell(0).setCellValue("类别");
        head.createCell(1).setCellValue("部门");
        head.createCell(2).setCellValue("项目号");
        sheet.createRow(1).createCell(0).setCellValue("销售预测");
        sheet.getRow(1).createCell(2).setCellValue(firstNo);
        sheet.createRow(11).createCell(0).setCellValue("销售预测");
        sheet.getRow(11).createCell(2).setCellValue(secondNo);
    }

    private static boolean containsText(XSSFWorkbook wb, String text) {
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            for (int r = 0; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null) {
                    continue;
                }
                short last = row.getLastCellNum();
                for (int c = 0; c < last; c++) {
                    Cell cell = row.getCell(c);
                    if (cell != null && cell.getCellType() == org.apache.poi.ss.usermodel.CellType.STRING
                            && text.equals(cell.getStringCellValue())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static void fillPlant(Sheet plant, int catCol, int noCol, int totalCol, int monthCol) {
        Row head = plant.createRow(11);
        head.createCell(catCol).setCellValue("类别");
        head.createCell(totalCol).setCellValue("Total");
        head.createCell(monthCol).setCellValue("2026-11");
        Row row = plant.createRow(12);
        row.createCell(catCol).setCellValue("销售预测");
        row.createCell(noCol).setCellValue("500");
        row.createCell(totalCol).setCellValue(10);
        row.createCell(monthCol).setCellValue(4);
    }
}
