package com.pva.service;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class XlsxLastRowProbeTest {

    @Test
    void lastContentRowIgnoresEmptyTailAndSeesInsert() throws Exception {
        byte[] master;
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet s = wb.createSheet("RD瓶颈（汇总)");
            Row h = s.createRow(0);
            h.createCell(0).setCellValue("机种");
            Row r1 = s.createRow(1);
            r1.createCell(0).setCellValue("到料计划160-2297");
            s.createRow(2);
            master = bytes(wb);
        }
        assertEquals(2, XlsxLastRowProbe.lastContentRow(master, "RD瓶颈（汇总)"),
                "空行不算内容行");

        byte[] edited;
        try (XSSFWorkbook wb = new XSSFWorkbook(
                new java.io.ByteArrayInputStream(master))) {
            Sheet s = wb.getSheet("RD瓶颈（汇总)");
            s.createRow(3).createCell(0).setCellValue("新行");
            edited = bytes(wb);
        }
        int editedLast = XlsxLastRowProbe.lastContentRow(edited, "RD瓶颈（汇总)");
        assertTrue(editedLast > 2, "新增行应让末行变大，实际=" + editedLast);
    }

    private static byte[] bytes(XSSFWorkbook wb) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        wb.write(out);
        return out.toByteArray();
    }
}
