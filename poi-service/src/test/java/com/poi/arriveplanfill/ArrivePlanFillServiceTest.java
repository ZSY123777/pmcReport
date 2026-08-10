package com.poi.arriveplanfill;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class ArrivePlanFillServiceTest {

    private final ArrivePlanFillService service = new ArrivePlanFillService();

    @Test
    void expand_altGroupBeforeArrive_thenNoAltNotInherited() throws Exception {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet board = wb.createSheet("瓶颈+订单看板");

            Row hdr = board.createRow(1);
            hdr.createCell(0).setCellValue("物料号");
            hdr.createCell(1).setCellValue("替代组");
            hdr.createCell(2).setCellValue("项目");
            hdr.createCell(3).setCellValue("8/1-8/7");
            hdr.createCell(4).setCellValue("11月");

            // D90：两料号在到料计划之前，第三行到料计划无料号（续行继承）
            Row r0 = board.createRow(2);
            r0.createCell(0).setCellValue("110-0609");
            r0.createCell(1).setCellValue("D90");
            r0.createCell(2).setCellValue("库存缺口");

            Row r1 = board.createRow(3);
            r1.createCell(0).setCellValue("110-1009-1");
            r1.createCell(2).setCellValue("订单缺口");

            Row r2 = board.createRow(4);
            r2.createCell(2).setCellValue("到料计划");
            r2.createCell(3).setCellValue(9000);
            r2.createCell(4).setCellValue(100);

            // 到料计划之后：空替代组新物料号，不得继承 D90
            Row r3 = board.createRow(5);
            r3.createCell(0).setCellValue("220-0001");
            r3.createCell(2).setCellValue("到料计划");
            r3.createCell(3).setCellValue(11);
            r3.createCell(4).setCellValue(33);

            // 空替代组且本行无物料号的到料计划 → 不取值
            Row r4 = board.createRow(6);
            r4.createCell(2).setCellValue("到料计划");
            r4.createCell(3).setCellValue(99);
            r4.createCell(4).setCellValue(88);

            ArrivePlanFillService.ExpandStats stats = service.expandArrivePlanSheet(wb);
            assertEquals(1, stats.groupCount);
            assertEquals(2, stats.outputRows);
            assertEquals(1, stats.outputRowsNoAlt);

            Sheet out1 = wb.getSheet("到料计划");
            assertNotNull(out1);
            assertEquals("物料号", out1.getRow(0).getCell(0).getStringCellValue());
            assertEquals("110-0609", out1.getRow(1).getCell(0).getStringCellValue());
            assertEquals("D90", out1.getRow(1).getCell(1).getStringCellValue());
            assertEquals(9000d, out1.getRow(1).getCell(2).getNumericCellValue(), 0.001);
            assertEquals("110-1009-1", out1.getRow(2).getCell(0).getStringCellValue());
            assertEquals("D90", out1.getRow(2).getCell(1).getStringCellValue());
            assertNull(out1.getRow(3));

            Sheet out2 = wb.getSheet("到料计划2");
            assertNotNull(out2);
            assertEquals("220-0001", out2.getRow(1).getCell(0).getStringCellValue());
            assertEquals("", out2.getRow(1).getCell(1).getStringCellValue());
            assertEquals(11d, out2.getRow(1).getCell(2).getNumericCellValue(), 0.001);
            assertNull(out2.getRow(2));
        }
    }

    @Test
    void expand_mergedAltAppliesToWholeBlock() throws Exception {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet board = wb.createSheet("瓶颈+订单看板");

            Row hdr = board.createRow(0);
            hdr.createCell(0).setCellValue("物料号");
            hdr.createCell(1).setCellValue("替代组");
            hdr.createCell(2).setCellValue("项目");
            hdr.createCell(3).setCellValue("8/1-8/7");

            Row r0 = board.createRow(1);
            r0.createCell(0).setCellValue("A-1");
            r0.createCell(1).setCellValue("D1");
            r0.createCell(2).setCellValue("库存缺口");

            Row r1 = board.createRow(2);
            r1.createCell(0).setCellValue("A-2");
            r1.createCell(2).setCellValue("到料计划");
            r1.createCell(3).setCellValue(7);

            // 合并替代组列覆盖两行
            board.addMergedRegion(new CellRangeAddress(1, 2, 1, 1));

            ArrivePlanFillService.ExpandStats stats = service.expandArrivePlanSheet(wb);
            assertEquals(1, stats.groupCount);
            assertEquals(2, stats.outputRows);
            assertEquals(0, stats.outputRowsNoAlt);

            Sheet out1 = wb.getSheet("到料计划");
            assertEquals("A-1", out1.getRow(1).getCell(0).getStringCellValue());
            assertEquals("D1", out1.getRow(1).getCell(1).getStringCellValue());
            assertEquals("A-2", out1.getRow(2).getCell(0).getStringCellValue());
            assertEquals(7d, out1.getRow(2).getCell(2).getNumericCellValue(), 0.001);
        }
    }
}
