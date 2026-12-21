package com.pva.dataclean;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** PIC需求 表：自闭合格 + 公式格须能透传清洗。 */
class DataCleanPicPassthroughTest {

    @Test
    void picSheetKeepsFormulas() throws Exception {
        Path src = Files.createTempFile("dc-pic-in-", ".xlsx");
        Path out = Files.createTempFile("dc-pic-out-", ".xlsx");
        try {
            try (XSSFWorkbook wb = new XSSFWorkbook()) {
                Sheet pic = wb.createSheet("PIC需求");
                Row r1 = pic.createRow(0);
                r1.createCell(0); // 空
                XSSFCell c = (XSSFCell) r1.createCell(1);
                c.setCellFormula("光学投产汇总!B5");
                Sheet other = wb.createSheet("光学投产汇总");
                other.createRow(4).createCell(1).setCellValue(42);
                try (java.io.OutputStream os = Files.newOutputStream(src)) {
                    wb.write(os);
                }
            }
            DataCleanXlsxService svc = new DataCleanXlsxService();
            svc.cleanToFile(src, out);
            boolean picHasFormula = false;
            try (ZipFile zf = new ZipFile(out.toFile())) {
                ZipEntry e = zf.getEntry("xl/workbook.xml");
                assertTrue(e != null);
            }
            try (XSSFWorkbook wb = new XSSFWorkbook(Files.newInputStream(out))) {
                Sheet pic = wb.getSheet("PIC需求");
                assertTrue(pic != null);
                XSSFCell cell = (XSSFCell) pic.getRow(0).getCell(1);
                picHasFormula = cell.getCellType() == org.apache.poi.ss.usermodel.CellType.FORMULA
                        || (cell.getCellType() == org.apache.poi.ss.usermodel.CellType.NUMERIC
                        && cell.getCachedFormulaResultType() != null);
            }
            assertTrue(picHasFormula, "PIC需求 公式应保留");
        } finally {
            Files.deleteIfExists(src);
            Files.deleteIfExists(out);
        }
    }
}