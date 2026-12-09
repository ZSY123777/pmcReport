package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;
import com.poi.modelprodsales.ModelProdSalesProdSalesDataSupport;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.time.YearMonth;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesFinalRollupGroupSummarySupportTest {

    @Test
    void build_followsProjectSuiteOrder_andLinksEveryRowToProject() throws Exception {
        YearMonth period = YearMonth.of(2027, 2);
        YearMonth prev = ModelProdSalesLayout.periodAnchor();
        ModelProdSalesLayout.setPeriodAnchor(period);
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet project = wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            int header0 = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            Row header = project.createRow(header0);
            String[] fill = ModelProdSalesHeaderCatalog.fillTemplateHeaders();
            for (int c = 0; c < fill.length; c++) {
                header.createCell(c).setCellValue(fill[c]);
            }
            int bizCol = fill.length - 1;
            for (int c = 0; c < fill.length; c++) {
                if ("业务分类".equals(fill[c]) || "类别".equals(fill[c])) {
                    bizCol = c;
                    break;
                }
            }
            String[] cats = ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES;
            // 两套：A / B
            writeProjectSuite(project, header0 + 1, cats, bizCol, "A", fill);
            writeProjectSuite(project, header0 + 1 + cats.length, cats, bizCol, "B", fill);

            Sheet plant = wb.createSheet("1000");
            int plantHeader = ModelProdSalesLayout.rowHeader() - 1;
            Row ph = plant.createRow(plantHeader);
            String[] plantHeaders = ModelProdSalesHeaderCatalog.plantFixedHeaders();
            for (int c = 0; c < plantHeaders.length; c++) {
                ph.createCell(c).setCellValue(plantHeaders[c]);
            }
            List<Integer> years = ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(period);
            ModelProdSalesColumnMap cols = new ModelProdSalesColumnMap(years, period);
            int monthCol = cols.monthCol(0, 1);
            ph.createCell(monthCol).setCellValue(ModelProdSalesLayout.monthHeaderText(years.get(0), 1));
            int plantData = ModelProdSalesLayout.rowDataStart() - 1;
            writePlantSuite(plant, plantData, plantHeaders, "A", monthCol, 10);
            writePlantSuite(plant, plantData + ModelProdSalesLayout.ROWS_PER_BLOCK, plantHeaders, "B", monthCol, 20);

            int suites = ModelProdSalesFinalRollupGroupSummarySupport.build(wb, period);
            assertEquals(2, suites);
            Sheet group = wb.getSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME);
            assertNotNull(group);

            int dataStart = ModelProdSalesLayout.groupSummaryDataStartRow0();
            int catCol = ModelProdSalesHeaderCatalog.plantCategoryColIndex();
            assertEquals("销售预测", text(group, dataStart, catCol));
            assertEquals(ModelProdSalesLayout.ITEM_LABEL_OPTICAL_DIFF,
                    text(group, dataStart + ModelProdSalesLayout.GROUP_SUITE_OPTICAL_DIFF, catCol));

            // 套内每一行都引用项目（不是只有首行）
            int deptCol = 0;
            for (int r = 0; r < ModelProdSalesLayout.GROUP_ROWS_PER_BLOCK; r++) {
                Cell cell = group.getRow(dataStart + r).getCell(deptCol);
                assertNotNull(cell);
                assertEquals(CellType.FORMULA, cell.getCellType());
                String f = cell.getCellFormula();
                assertTrue(f.contains(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME), f);
                assertFalse(f.contains("$"), f);
            }
            // 第二套项目起始行应不同
            Cell second = group.getRow(dataStart + ModelProdSalesLayout.GROUP_ROWS_PER_BLOCK).getCell(deptCol);
            assertEquals(CellType.FORMULA, second.getCellType());
            assertTrue(second.getCellFormula().contains(String.valueOf(header0 + 1 + cats.length + 1)),
                    second.getCellFormula());

            Cell optical = group.getRow(dataStart + ModelProdSalesLayout.GROUP_SUITE_OPTICAL_DIFF)
                    .getCell(monthCol);
            assertEquals(CellType.FORMULA, optical.getCellType());
            assertFalse(optical.getCellFormula().contains("$"), optical.getCellFormula());
        } finally {
            if (prev != null) {
                ModelProdSalesLayout.setPeriodAnchor(prev);
            } else {
                ModelProdSalesLayout.clearPeriodAnchor();
            }
        }
    }

    private static void writeProjectSuite(Sheet sheet, int start, String[] cats, int bizCol,
                                          String mark, String[] fill) {
        for (int i = 0; i < cats.length; i++) {
            Row row = sheet.createRow(start + i);
            for (int c = 0; c < fill.length; c++) {
                if (c == bizCol) {
                    row.createCell(c).setCellValue(cats[i]);
                } else if ("部门".equals(fill[c])) {
                    row.createCell(c).setCellValue("RD-" + mark);
                } else if ("项目号".equals(fill[c]) || "项目代码".equals(fill[c])) {
                    row.createCell(c).setCellValue("P-" + mark);
                } else if ("大机种".equals(fill[c]) || "小机种".equals(fill[c])) {
                    row.createCell(c).setCellValue("M-" + mark);
                } else if ("机种-DP/MRP".equals(fill[c])) {
                    row.createCell(c).setCellValue("DP-" + mark);
                } else if ("客户".equals(fill[c])) {
                    row.createCell(c).setCellValue("C-" + mark);
                } else if ("配置".equals(fill[c])) {
                    row.createCell(c).setCellValue("CFG-" + mark);
                }
            }
        }
    }

    private static void writePlantSuite(Sheet sheet, int start, String[] headers, String mark,
                                        int monthCol, double value) {
        int catCol = headers.length - 1;
        for (int c = 0; c < headers.length; c++) {
            if ("类别".equals(headers[c]) || "业务分类".equals(headers[c])) {
                catCol = c;
                break;
            }
        }
        String[] labels = ModelProdSalesLayout.PLANT_SUITE_LABELS;
        for (int i = 0; i < labels.length; i++) {
            Row row = sheet.createRow(start + i);
            for (int c = 0; c < headers.length; c++) {
                if (c == catCol) {
                    row.createCell(c).setCellValue(labels[i]);
                } else if ("部门".equals(headers[c])) {
                    row.createCell(c).setCellValue("RD-" + mark);
                } else if ("项目号".equals(headers[c])) {
                    row.createCell(c).setCellValue("P-" + mark);
                } else if ("大机种".equals(headers[c])) {
                    row.createCell(c).setCellValue("M-" + mark);
                } else if ("机种-DP/MRP".equals(headers[c])) {
                    row.createCell(c).setCellValue("DP-" + mark);
                } else if ("客户".equals(headers[c])) {
                    row.createCell(c).setCellValue("C-" + mark);
                } else if ("配置".equals(headers[c])) {
                    row.createCell(c).setCellValue("CFG-" + mark);
                }
            }
            row.createCell(monthCol).setCellValue(value);
        }
    }

    private static String text(Sheet sheet, int row, int col) {
        Row r = sheet.getRow(row);
        if (r == null || r.getCell(col) == null) {
            return "";
        }
        return r.getCell(col).getStringCellValue();
    }
}
