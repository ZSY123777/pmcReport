package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;
import com.poi.modelprodsales.rollup.ModelProdSalesRollupHeaderValidator;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.time.YearMonth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesHeaderLayoutMigratorTest {

    @Test
    void oldSheetFollowsCurrentHeadersAndKeepsNumbers() {
        String[] headers = ModelProdSalesHeaderCatalog.plantFixedHeaders();
        int projectCol = indexOf(headers, "项目号");
        int monthCol = headers.length;
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("1000");
            Row head = sheet.createRow(0);
            head.createCell(0).setCellValue("项目代码");
            head.createCell(1).setCellValue("部门");
            head.createCell(2).setCellValue("2026-01");
            Row data = sheet.createRow(1);
            data.createCell(0).setCellValue(42d);
            data.createCell(1).setCellFormula("A2");

            assertEquals(1, ModelProdSalesHeaderLayoutMigrator.apply(wb));

            assertEquals("部门", sheet.getRow(0).getCell(0).getStringCellValue());
            assertEquals("项目号", sheet.getRow(0).getCell(projectCol).getStringCellValue());
            assertEquals("2026-01", sheet.getRow(0).getCell(monthCol).getStringCellValue());
            assertEquals(42d, sheet.getRow(1).getCell(projectCol).getNumericCellValue(), 0d);
            assertEquals(CellType.FORMULA, sheet.getRow(1).getCell(0).getCellType());
            assertEquals(CellReference.convertNumToColString(projectCol) + "2",
                    sheet.getRow(1).getCell(0).getCellFormula());
            assertNull(sheet.getRow(1).getCell(1));
        } catch (Exception ex) {
            throw new RuntimeException(ex);
        }
    }

    @Test
    void freshDecemberProjectSheetKeepsBizCategory() {
        YearMonth period = YearMonth.of(2026, 12);
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet project = wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            String[] fixed = ModelProdSalesHeaderCatalog.fillFixedHeaders();
            Row header = project.createRow(ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1);
            int col = 0;
            for (int i = 0; i < fixed.length; i++) {
                header.createCell(col++).setCellValue(fixed[i]);
            }
            for (int month = 1; month < period.getMonthValue(); month++) {
                for (int week = 0; week < ModelProdSalesLayout.WEEKS_PER_MONTH; week++) {
                    header.createCell(col++).setCellValue(
                            ModelProdSalesLayout.weekHeaderText(period.getYear(), month, week));
                }
            }
            for (int i = 0; i < 24; i++) {
                YearMonth ym = period.plusMonths(i);
                for (int week = 0; week < ModelProdSalesLayout.WEEKS_PER_MONTH; week++) {
                    header.createCell(col++).setCellValue(
                            ModelProdSalesLayout.weekHeaderText(ym.getYear(), ym.getMonthValue(), week));
                }
            }

            Sheet plant = wb.createSheet("1000");
            Row plantHeader = plant.createRow(ModelProdSalesLayout.rowHeader() - 1);
            java.util.List<String> plantHeaders =
                    ModelProdSalesRollupHeaderValidator.expectedPlantHeaders(period);
            for (int i = 0; i < plantHeaders.size(); i++) {
                plantHeader.createCell(i).setCellValue(plantHeaders.get(i));
            }

            assertEquals(0, ModelProdSalesHeaderLayoutMigrator.apply(wb));
            assertEquals("业务分类", header.getCell(fixed.length - 1).getStringCellValue());
            assertTrue(ModelProdSalesRollupHeaderValidator.validate(
                    wb, "产销_公式_12月.xlsm", period).isEmpty());
        } catch (Exception ex) {
            throw new RuntimeException(ex);
        }
    }

    private static int indexOf(String[] headers, String name) {
        for (int i = 0; i < headers.length; i++) {
            if (name.equals(headers[i])) {
                return i;
            }
        }
        return -1;
    }
}
