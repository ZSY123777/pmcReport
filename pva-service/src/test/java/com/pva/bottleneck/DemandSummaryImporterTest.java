package com.pva.bottleneck;

import com.pva.excel.CellValues;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DemandSummaryImporterTest {

    @Test
    void skipUnusedPeriodHeaders() throws Exception {
        Method m = DemandSummaryImporter.class.getDeclaredMethod("skipPeriodHeader", String.class, String.class);
        m.setAccessible(true);
        assertTrue((Boolean) m.invoke(null, "光学投产-DP", "6个月总需求"));
        assertTrue((Boolean) m.invoke(null, "光学投产-DP", "总需求"));
        assertTrue((Boolean) m.invoke(null, "光学投产-DP", "NA"));
        assertTrue((Boolean) m.invoke(null, "", "9/1`9/7"));
        assertTrue((Boolean) m.invoke(null, "光学投产-DP", "光学投产-DP 周》"));
        assertEquals(false, m.invoke(null, "光学投产-DP", "9/1`9/7"));
        assertEquals(false, m.invoke(null, "瓶颈分配-物料", "10月-26"));
    }

    @Test
    void keepsSmallDecimalRawValueDespiteIntegerDisplayFormat() throws Exception {
        XSSFWorkbook wb = new XSSFWorkbook();
        Row row = wb.createSheet("t").createRow(0);
        Cell cell = row.createCell(0);
        cell.setCellValue(0.024897);
        CellStyle style = wb.createCellStyle();
        style.setDataFormat(wb.createDataFormat().getFormat("0"));
        cell.setCellStyle(style);
        assertEquals("0", CellValues.displayCellText(cell));
        assertEquals(new BigDecimal("0.024897"), DemandSummaryQty.fromCell(row, 1, null));
        cell.setCellValue(0.05);
        assertEquals(new BigDecimal("0.05"), DemandSummaryQty.fromCell(row, 1, null));
        wb.close();
    }

    @Test
    void exportsWholeNumberWithoutDoubleArtifact() throws Exception {
        XSSFWorkbook wb = new XSSFWorkbook();
        Sheet sheet = wb.createSheet("t");
        org.apache.poi.ss.usermodel.CellStyle qtyStyle = wb.createCellStyle();
        qtyStyle.setDataFormat(wb.createDataFormat().getFormat(BnExportStyles.FMT_QTY));
        DemandSummaryQty.writeCell(sheet, 1, 1, new BigDecimal("51"), qtyStyle);
        Cell out = sheet.getRow(0).getCell(0);
        assertEquals(org.apache.poi.ss.usermodel.CellType.NUMERIC, out.getCellType());
        assertEquals(51L, (long) out.getNumericCellValue());
        wb.close();
    }

    @Test
    void parsesDbDoubleAsExactDecimal() {
        assertEquals(new BigDecimal("51"), DemandSummaryQty.fromDb(51.0d));
        assertNull(DemandSummaryQty.parse("-"));
    }

    @Test
    void readsPeriodLayoutFromWorkbook() throws Exception {
        byte[] bytes = buildSampleWorkbook();
        XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes));
        Sheet sheet = wb.getSheet(DemandSummaryLayout.UPLOAD_SHEET_RD_BOM);
        DemandSummaryImporter importer = new DemandSummaryImporter(null);
        org.apache.poi.ss.usermodel.Row header = sheet.getRow(DemandSummaryLayout.HEADER_ROW - 1);
        DemandSummaryFixedLayout fixed = DemandSummaryFixedLayout.parse(header, null);
        Method m = DemandSummaryImporter.class.getDeclaredMethod(
                "readPeriodLayout",
                Sheet.class,
                org.apache.poi.ss.usermodel.Row.class,
                org.apache.poi.ss.usermodel.Row.class,
                DemandSummaryFixedLayout.class,
                org.apache.poi.ss.usermodel.FormulaEvaluator.class,
                Set.class);
        m.setAccessible(true);
        Object layout = m.invoke(importer,
                sheet,
                sheet.getRow(DemandSummaryLayout.GROUP_ROW - 1),
                header,
                fixed,
                null,
                Collections.emptySet());
        Field periodsField = layout.getClass().getDeclaredField("periods");
        periodsField.setAccessible(true);
        assertEquals(2, ((java.util.List<?>) periodsField.get(layout)).size());
        wb.close();
    }

    @Test
    void skipsNaColumnsWithoutMeta() throws Exception {
        XSSFWorkbook wb = new XSSFWorkbook();
        Sheet sheet = wb.createSheet(DemandSummaryLayout.UPLOAD_SHEET_RD_BOM);
        Row g1 = sheet.createRow(DemandSummaryLayout.GROUP_ROW - 1);
        g1.createCell(25).setCellValue("光学投产-DP");
        g1.createCell(26).setCellValue("光学投产-DP");
        g1.createCell(27).setCellValue("光学投产-DP");
        Row h2 = sheet.createRow(DemandSummaryLayout.HEADER_ROW - 1);
        h2.createCell(25).setCellValue("2026-09-01");
        h2.createCell(26).setCellValue("NA");
        h2.createCell(27).setCellValue("9/1`9/7");
        DemandSummaryImporter importer = new DemandSummaryImporter(null);
        h2.createCell(11).setCellValue("BOM料号");
        h2.createCell(24).setCellValue("需求用量");
        DemandSummaryFixedLayout fixed = DemandSummaryFixedLayout.parse(h2, null);
        Method m = DemandSummaryImporter.class.getDeclaredMethod(
                "readPeriodLayout", Sheet.class, org.apache.poi.ss.usermodel.Row.class,
                org.apache.poi.ss.usermodel.Row.class, DemandSummaryFixedLayout.class,
                org.apache.poi.ss.usermodel.FormulaEvaluator.class, Set.class);
        m.setAccessible(true);
        Object layout = m.invoke(importer, sheet, g1, h2, fixed, null, Collections.emptySet());
        Field columnsField = layout.getClass().getDeclaredField("columns");
        columnsField.setAccessible(true);
        List<?> columns = (List<?>) columnsField.get(layout);
        assertEquals(2, columns.size());
        for (Object meta : columns) {
            Field labelField = meta.getClass().getDeclaredField("label");
            labelField.setAccessible(true);
            assertTrue(!"NA".equalsIgnoreCase(String.valueOf(labelField.get(meta))));
        }
        wb.close();
    }

    private static byte[] buildSampleWorkbook() throws Exception {
        XSSFWorkbook wb = new XSSFWorkbook();
        Sheet sheet = wb.createSheet(DemandSummaryLayout.UPLOAD_SHEET_RD_BOM);
        Row g1 = sheet.createRow(DemandSummaryLayout.GROUP_ROW - 1);
        g1.createCell(25).setCellValue("光学投产-DP");
        g1.createCell(26).setCellValue("光学投产-DP");
        g1.createCell(27).setCellValue("光学投产-DP");
        g1.createCell(28).setCellValue("光学投产-DP");
        Row h2 = sheet.createRow(DemandSummaryLayout.HEADER_ROW - 1);
        h2.createCell(11).setCellValue("BOM料号");
        h2.createCell(24).setCellValue("需求用量");
        h2.createCell(25).setCellValue("2026-09-01");
        h2.createCell(26).setCellValue("9/1`9/7");
        h2.createCell(27).setCellValue("总需求");
        h2.createCell(28).setCellValue("MC");
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        wb.write(bos);
        wb.close();
        return bos.toByteArray();
    }
}
