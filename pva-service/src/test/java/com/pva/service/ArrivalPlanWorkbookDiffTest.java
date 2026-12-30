package com.pva.service;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArrivalPlanWorkbookDiffTest {

    private static byte[] book(String u92) throws Exception {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("RD瓶颈（汇总)");
            Row header = sheet.createRow(7);
            header.createCell(0).setCellValue("项目");
            header.createCell(2).setCellValue("采购");
            header.createCell(4).setCellValue("料号");
            header.createCell(20).setCellValue("12/22-12/31");
            Row row = sheet.createRow(91);
            row.createCell(0).setCellValue("12.8T TRO&VM8");
            row.createCell(2).setCellValue("唐莹");
            row.createCell(4).setCellValue("160-2280");
            row.createCell(20).setCellValue(u92);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            wb.write(out);
            return out.toByteArray();
        }
    }

    @Test
    void diff_findsChangedCell() throws Exception {
        List<Map<String, Object>> changes = ArrivalPlanWorkbookDiff.diff(book("0"), book("9999"));
        assertEquals(1, changes.size());
        assertEquals(92, changes.get(0).get("rowNo"));
        assertEquals("U92", changes.get(0).get("cell"));
        assertEquals("0", String.valueOf(changes.get(0).get("oldValue")));
        assertEquals("9999", String.valueOf(changes.get(0).get("newValue")));
    }

    @Test
    void applyAdminEdits_keepsProcurementChangeAdminDidNotTouch() throws Exception {
        byte[] opened = book("0");
        byte[] masterAfterProcurement = book("9999");
        byte[] adminEdited = book("0");
        ArrivalPlanWorkbookDiff.ApplyResult r =
                ArrivalPlanWorkbookDiff.applyAdminEdits(masterAfterProcurement, opened, adminEdited);
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(r.bytes))) {
            org.apache.poi.ss.usermodel.Cell cell = wb.getSheetAt(0).getRow(91).getCell(20);
            String v = cell.getCellType() == org.apache.poi.ss.usermodel.CellType.NUMERIC
                    ? String.valueOf((long) cell.getNumericCellValue())
                    : cell.getStringCellValue();
            assertEquals("9999", v);
        }
        assertTrue(r.changes.isEmpty());
    }
}
