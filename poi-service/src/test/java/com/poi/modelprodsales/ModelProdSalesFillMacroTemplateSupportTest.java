package com.poi.modelprodsales;

import com.poi.modelprodsales.integrate.ModelProdSalesLayout;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.time.YearMonth;
import java.util.Collections;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesFillMacroTemplateSupportTest {

    @Test
    void januaryPayloadCovers2026Through2028WithoutStyles() throws Exception {
        byte[] bytes = ModelProdSalesFillMacroTemplateSupport.writePayload(
                YearMonth.of(2027, 1), Collections.emptyList(), null);
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            Sheet note = wb.getSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            assertTrue(note.getRow(0).getCell(0).getStringCellValue().contains("启用宏"));

            ModelProdSalesPersonalDateTemplateSupport.DateCols cols =
                    ModelProdSalesPersonalDateTemplateSupport.DateCols.of(YearMonth.of(2027, 1));
            Sheet values = wb.getSheet(ModelProdSalesFillMacroTemplateSupport.SHEET_VALUES);
            Row header = values.getRow(1);
            Cell first = header.getCell(cols.historyStart);
            Cell last = header.getCell(cols.totalCols - 1);
            assertEquals(ModelProdSalesLayout.weekHeaderText(2026, 1, 0), first.getStringCellValue());
            assertEquals(ModelProdSalesLayout.weekHeaderText(2028, 12, 3), last.getStringCellValue());
            assertEquals(0, first.getCellStyle().getIndex());
            assertEquals(0, last.getCellStyle().getDataFormat());

            Sheet params = wb.getSheet(ModelProdSalesFillMacroTemplateSupport.SHEET_PARAMS);
            assertEquals(String.valueOf(cols.totalCols), params.getRow(3).getCell(1).getStringCellValue());
            assertEquals("14", params.getRow(8).getCell(1).getStringCellValue());
        }
    }

    @Test
    void buildEmbedsFillMacro() throws Exception {
        byte[] bytes = ModelProdSalesFillMacroTemplateSupport.build(
                YearMonth.of(2027, 1), Collections.emptyList(), null);
        boolean found = false;
        boolean macroMain = false;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if ("xl/vbaProject.bin".equals(entry.getName())) {
                    found = true;
                }
                if ("[Content_Types].xml".equals(entry.getName())) {
                    byte[] xml = zip.readAllBytes();
                    String text = new String(xml, java.nio.charset.StandardCharsets.UTF_8);
                    macroMain = text.contains("macroEnabled.main+xml");
                }
            }
        }
        assertTrue(found);
        assertTrue(macroMain);
    }
}
