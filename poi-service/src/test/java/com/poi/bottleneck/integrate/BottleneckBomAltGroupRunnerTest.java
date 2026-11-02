package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BottleneckBomAltGroupRunnerTest {

    @Test
    void sameModelSameAlt_differentProc_getDifferentGroupNumbers() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet bom = wb.createSheet("BOM");
            Row hdr = bom.createRow(0);
            hdr.createCell(0).setCellValue("机种");
            hdr.createCell(1).setCellValue("Top PN");
            hdr.createCell(2).setCellValue("Parent PN");
            hdr.createCell(3).setCellValue("料号");
            hdr.createCell(4).setCellValue("制程端/PCBA料号");
            hdr.createCell(5).setCellValue("AlternateGroup");
            hdr.createCell(6).setCellValue("Priority");

            // 同机种、同 AlternateGroup，不同制程端 → 应分到不同组号
            writeData(bom, 1, "M1", "TOP1", "P1", "PN-A", "504-111", "ALT1", "1");
            writeData(bom, 2, "M1", "TOP1", "P1", "PN-B", "504-222", "ALT1", "2");
            // 同机种、同制程端、同 AlternateGroup、同 Top/Parent → 同组号
            writeData(bom, 3, "M1", "TOP1", "P1", "PN-C", "504-111", "ALT1", "3");
            // 同机种、同制程端、不同 AlternateGroup → 另一组号
            writeData(bom, 4, "M1", "TOP1", "P1", "PN-D", "504-111", "ALT2", "1");
            // 同制程+ALT+Top，不同 Parent → Excel 集成组号仍按制程+ALT（Top/Parent 在 PVA 分机种）
            writeData(bom, 5, "M1", "TOP1", "P2", "PN-E", "504-111", "ALT1", "1");

            int[] stats = new int[3];
            String err = BottleneckBomAltGroupRunner.run(bom, stats);
            assertEquals("", err);
            assertEquals(5, stats[0]);
            assertEquals(5, stats[1]);

            int colGroup = stats[2];
            String g1 = BottleneckExcelUtils.cellString(bom, 1, colGroup - 1);
            String g2 = BottleneckExcelUtils.cellString(bom, 2, colGroup - 1);
            String g3 = BottleneckExcelUtils.cellString(bom, 3, colGroup - 1);
            String g4 = BottleneckExcelUtils.cellString(bom, 4, colGroup - 1);
            String g5 = BottleneckExcelUtils.cellString(bom, 5, colGroup - 1);

            assertEquals("A1", g1);
            assertEquals("A2", g2);
            assertEquals("A1", g3);
            assertEquals("A3", g4);
            assertEquals("A1", g5);
            assertTrue(!g1.equals(g2), "不同制程端不应同组号");
            assertEquals(g1, g5, "Excel 组号不含 Top/Parent，同制程+ALT 应同组");
        }
    }

    @Test
    void missingProcHeader_returnsError() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet bom = wb.createSheet("BOM");
            Row hdr = bom.createRow(0);
            hdr.createCell(0).setCellValue("机种");
            hdr.createCell(1).setCellValue("Parent PN");
            hdr.createCell(2).setCellValue("料号");
            hdr.createCell(3).setCellValue("AlternateGroup");
            hdr.createCell(4).setCellValue("Priority");

            int[] stats = new int[3];
            String err = BottleneckBomAltGroupRunner.run(bom, stats);
            assertTrue(err.contains("制程端"));
        }
    }

    private static void writeData(Sheet bom, int excelRow, String model, String top, String parent, String part,
                                   String proc, String alt, String priority) {
        Row row = bom.createRow(excelRow);
        row.createCell(0).setCellValue(model);
        row.createCell(1).setCellValue(top);
        row.createCell(2).setCellValue(parent);
        row.createCell(3).setCellValue(part);
        row.createCell(4).setCellValue(proc);
        row.createCell(5).setCellValue(alt);
        row.createCell(6).setCellValue(priority);
    }
}
