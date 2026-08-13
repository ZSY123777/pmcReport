package com.poi.arriveplanfill;

import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArrivePlanFillServiceTest {

    private final ArrivePlanFillService service = new ArrivePlanFillService();

    @Test
    void expand_completeSuite_fullRemainderAndNarrow() throws Exception {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet board = wb.createSheet("瓶颈+订单看板");

            Row hdr = board.createRow(0);
            hdr.createCell(0).setCellValue("物料号");
            hdr.createCell(1).setCellValue("替代组");
            hdr.createCell(2).setCellValue("项目");
            hdr.createCell(3).setCellValue("8/1-8/7");

            writeItem(board, 1, "PN-A", "D1", "量产需求", 10);
            writeItem(board, 2, "PN-B", null, "研发需求", 20);
            writeItem(board, 3, null, null, "到料计划", 30);
            writeItem(board, 4, null, null, "库存缺口", 40);
            writeItem(board, 5, null, null, "订单缺口", 50);
            writeItem(board, 6, "PN-X", "", "到料计划", 99);

            ArrivePlanFillService.ExpandStats stats = service.expandArrivePlanSheet(wb);
            assertEquals(1, stats.suiteCount);
            assertEquals(5, stats.stackedRows);
            assertEquals(2, stats.narrowRows);
            assertEquals(1, stats.remainderRows);

            Sheet full = wb.getSheet("到料计划-整");
            assertNotNull(full);
            assertEquals("量产需求", full.getRow(1).getCell(2).getStringCellValue());
            assertEquals(30d, full.getRow(3).getCell(3).getNumericCellValue(), 0.001);

            Sheet rem = wb.getSheet("到料计划-非整");
            assertNotNull(rem);
            // 表头 + 压缩空行 + PN-X（不再保原行号 6）
            assertEquals("物料号", rem.getRow(0).getCell(0).getStringCellValue());
            assertEquals("PN-X", rem.getRow(2).getCell(0).getStringCellValue());
            assertEquals(99d, rem.getRow(2).getCell(3).getNumericCellValue(), 0.001);

            Sheet narrow = wb.getSheet("到料计划");
            assertNotNull(narrow);
            assertEquals("料号", narrow.getRow(0).getCell(0).getStringCellValue());
            assertEquals("替代组", narrow.getRow(0).getCell(1).getStringCellValue());
            assertEquals("PN-A", narrow.getRow(1).getCell(0).getStringCellValue());
            assertEquals("D1", narrow.getRow(1).getCell(1).getStringCellValue());
            assertEquals(30d, narrow.getRow(1).getCell(2).getNumericCellValue(), 0.001);
            assertEquals("PN-B", narrow.getRow(2).getCell(0).getStringCellValue());
            assertEquals("D1", narrow.getRow(2).getCell(1).getStringCellValue());
            assertEquals(30d, narrow.getRow(2).getCell(2).getNumericCellValue(), 0.001);
        }
    }

    @Test
    void expand_emptyAlt_getsVirtualAA() throws Exception {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet board = wb.createSheet("瓶颈+订单看板");
            Row hdr = board.createRow(0);
            hdr.createCell(0).setCellValue("物料号");
            hdr.createCell(1).setCellValue("替代组");
            hdr.createCell(2).setCellValue("项目");
            hdr.createCell(3).setCellValue("8/1-8/7");

            writeItem(board, 1, "PN-1", "", "量产需求", 1);
            writeItem(board, 2, null, null, "研发需求", 2);
            writeItem(board, 3, null, null, "到料计划", 9);
            writeItem(board, 4, null, null, "库存缺口", 4);
            writeItem(board, 5, null, null, "订单缺口", 5);

            writeItem(board, 6, "PN-2", "", "量产需求", 1);
            writeItem(board, 7, null, null, "研发需求", 2);
            writeItem(board, 8, null, null, "到料计划", 8);
            writeItem(board, 9, null, null, "库存缺口", 4);
            writeItem(board, 10, null, null, "订单缺口", 5);

            service.expandArrivePlanSheet(wb);
            Sheet narrow = wb.getSheet("到料计划");
            assertEquals("AA1", narrow.getRow(1).getCell(1).getStringCellValue());
            assertEquals(9d, narrow.getRow(1).getCell(2).getNumericCellValue(), 0.001);
            assertEquals("AA2", narrow.getRow(2).getCell(1).getStringCellValue());
            assertEquals(8d, narrow.getRow(2).getCell(2).getNumericCellValue(), 0.001);
        }
    }

    @Test
    void expand_formulaCopiedAsCachedValue() throws Exception {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet board = wb.createSheet("瓶颈+订单看板");
            Row hdr = board.createRow(0);
            hdr.createCell(0).setCellValue("物料号");
            hdr.createCell(1).setCellValue("替代组");
            hdr.createCell(2).setCellValue("项目");
            hdr.createCell(3).setCellValue("8/1-8/7");

            writeItem(board, 1, "PN-A", "D1", "量产需求", 10);
            writeItem(board, 2, null, null, "研发需求", 20);
            Row arrive = board.createRow(3);
            arrive.createCell(2).setCellValue("到料计划");
            arrive.createCell(3).setCellFormula("10+20");
            wb.getCreationHelper().createFormulaEvaluator().evaluateFormulaCell(arrive.getCell(3));
            writeItem(board, 4, null, null, "库存缺口", 40);
            writeItem(board, 5, null, null, "订单缺口", 50);

            service.expandArrivePlanSheet(wb);
            Sheet full = wb.getSheet("到料计划-整");
            assertEquals(CellType.NUMERIC, full.getRow(3).getCell(3).getCellType());
            assertEquals(30d, full.getRow(3).getCell(3).getNumericCellValue(), 0.001);

            Sheet narrow = wb.getSheet("到料计划");
            assertEquals(30d, narrow.getRow(1).getCell(2).getNumericCellValue(), 0.001);
        }
    }

    @Test
    void expand_mergedAltGroup_writtenOnEveryStackedRow() throws Exception {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet board = wb.createSheet("瓶颈+订单看板");
            Row hdr = board.createRow(0);
            hdr.createCell(0).setCellValue("物料号");
            hdr.createCell(1).setCellValue("替代组");
            hdr.createCell(2).setCellValue("项目");
            hdr.createCell(3).setCellValue("8/1-8/7");

            writeItem(board, 1, "110-1009", "D95", "量产需求", 1);
            writeItem(board, 2, null, null, "研发需求", 2);
            writeItem(board, 3, null, null, "到料计划", 3);
            writeItem(board, 4, null, null, "库存缺口", 4);
            writeItem(board, 5, null, null, "订单缺口", 5);
            board.addMergedRegion(new CellRangeAddress(1, 5, 1, 1));

            service.expandArrivePlanSheet(wb);
            Sheet full = wb.getSheet("到料计划-整");
            for (int r = 1; r <= 5; r++) {
                assertEquals("D95", full.getRow(r).getCell(1).getStringCellValue());
            }
            Sheet narrow = wb.getSheet("到料计划");
            assertEquals("D95", narrow.getRow(1).getCell(1).getStringCellValue());
        }
    }

    @Test
    void expand_wrongOrder_goesToRemainderOnly() throws Exception {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet board = wb.createSheet("瓶颈+订单看板");
            Row hdr = board.createRow(0);
            hdr.createCell(0).setCellValue("物料号");
            hdr.createCell(2).setCellValue("项目");
            hdr.createCell(3).setCellValue("8/1-8/7");

            writeItem(board, 1, "A", "D1", "库存缺口", 1);
            writeItem(board, 2, null, null, "订单缺口", 2);
            writeItem(board, 3, null, null, "到料计划", 3);
            writeItem(board, 4, null, null, "量产需求", 4);
            writeItem(board, 5, null, null, "研发需求", 5);

            ArrivePlanFillService.ExpandStats stats = service.expandArrivePlanSheet(wb);
            assertEquals(0, stats.suiteCount);
            assertEquals(0, stats.narrowRows);
            assertTrue(stats.remainderRows >= 5);

            assertNull(wb.getSheet("到料计划-整").getRow(1));
            Sheet rem = wb.getSheet("到料计划-非整");
            assertEquals("库存缺口", rem.getRow(1).getCell(2).getStringCellValue());
        }
    }

    @Test
    void expand_emptyItemRowsAfterSuite_includedInSuite() throws Exception {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet board = wb.createSheet("瓶颈+订单看板");
            Row hdr = board.createRow(0);
            hdr.createCell(0).setCellValue("物料号");
            hdr.createCell(1).setCellValue("替代组");
            hdr.createCell(2).setCellValue("项目");
            hdr.createCell(3).setCellValue("8/1-8/7");

            writeSuite(board, 1, 10);
            Row trail1 = board.createRow(6);
            trail1.createCell(3).setCellValue(66);
            Row trail2 = board.createRow(7);
            trail2.createCell(3).setCellValue(77);
            writeSuite(board, 8, 1);

            ArrivePlanFillService.ExpandStats stats = service.expandArrivePlanSheet(wb);
            assertEquals(2, stats.suiteCount);
            assertEquals(12, stats.stackedRows);

            Sheet full = wb.getSheet("到料计划-整");
            assertEquals(66d, full.getRow(6).getCell(3).getNumericCellValue(), 0.001);
            assertEquals(77d, full.getRow(7).getCell(3).getNumericCellValue(), 0.001);
        }
    }

    @Test
    void expand_trailingRowWithNonLabelItem_stillInSuite() throws Exception {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet board = wb.createSheet("瓶颈+订单看板");
            Row hdr = board.createRow(0);
            hdr.createCell(0).setCellValue("物料号");
            hdr.createCell(1).setCellValue("替代组");
            hdr.createCell(2).setCellValue("项目");
            hdr.createCell(3).setCellValue("8/1-8/7");

            writeItem(board, 1, "120-0121", "D20", "量产需求", 1);
            writeItem(board, 2, "120-0100", "D20", "研发需求", 2);
            writeItem(board, 3, "120-0254", "D20", "到料计划", 3);
            writeItem(board, 4, "120-0354", "D20", "库存缺口", 4);
            writeItem(board, 5, "120-0307", "D20", "订单缺口", 5);
            // 模拟红底行：项目格误读成 "0"（非已知标签）—— 仍应并入成套
            Row trail = board.createRow(6);
            trail.createCell(0).setCellValue("120-0400");
            trail.createCell(1).setCellValue("D20");
            trail.createCell(2).setCellValue("0");
            trail.createCell(3).setCellValue(0);

            ArrivePlanFillService.ExpandStats stats = service.expandArrivePlanSheet(wb);
            assertEquals(1, stats.suiteCount);
            assertEquals(6, stats.stackedRows);

            Sheet full = wb.getSheet("到料计划-整");
            assertEquals("120-0400", full.getRow(6).getCell(0).getStringCellValue());

            Sheet rem = wb.getSheet("到料计划-非整");
            assertNull(rem.getRow(2));

            Sheet narrow = wb.getSheet("到料计划");
            assertEquals(6, stats.narrowRows);
            assertEquals("120-0400", narrow.getRow(6).getCell(0).getStringCellValue());
            assertEquals("D20", narrow.getRow(6).getCell(1).getStringCellValue());
            assertEquals(3d, narrow.getRow(6).getCell(2).getNumericCellValue(), 0.001);
        }
    }

    @Test
    void expand_remainderCompressesConsecutiveEmptyRows() throws Exception {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet board = wb.createSheet("瓶颈+订单看板");
            Row hdr = board.createRow(0);
            hdr.createCell(0).setCellValue("物料号");
            hdr.createCell(1).setCellValue("替代组");
            hdr.createCell(2).setCellValue("项目");
            hdr.createCell(3).setCellValue("8/1-8/7");

            // 非整数据块
            writeItem(board, 1, "A1", "X", "客户需求", 1);
            writeItem(board, 2, "A2", "X", "客户需求", 2);
            // 多行空
            board.createRow(3);
            board.createRow(4);
            board.createRow(5);
            writeItem(board, 6, "B1", "Y", "客户需求", 3);
            board.createRow(7);
            board.createRow(8);
            writeItem(board, 9, "C1", "Z", "客户需求", 4);

            service.expandArrivePlanSheet(wb);
            Sheet rem = wb.getSheet("到料计划-非整");
            // 0 表头, 1-2 数据, 3 空行, 4 B1, 5 空行, 6 C1
            assertEquals("物料号", rem.getRow(0).getCell(0).getStringCellValue());
            assertEquals("A1", rem.getRow(1).getCell(0).getStringCellValue());
            assertEquals("A2", rem.getRow(2).getCell(0).getStringCellValue());
            assertNull(rem.getRow(3).getCell(0));
            assertEquals("B1", rem.getRow(4).getCell(0).getStringCellValue());
            assertNull(rem.getRow(5).getCell(0));
            assertEquals("C1", rem.getRow(6).getCell(0).getStringCellValue());
            assertNull(rem.getRow(7));
        }
    }

    private static void writeSuite(Sheet board, int startRow, double baseVal) {
        writeItem(board, startRow, "PN", "D", "量产需求", baseVal);
        writeItem(board, startRow + 1, null, null, "研发需求", baseVal + 1);
        writeItem(board, startRow + 2, null, null, "到料计划", baseVal + 2);
        writeItem(board, startRow + 3, null, null, "库存缺口", baseVal + 3);
        writeItem(board, startRow + 4, null, null, "订单缺口", baseVal + 4);
    }

    private static void writeItem(Sheet board, int rowIdx, String pn, String alt, String item, double week) {
        Row row = board.getRow(rowIdx);
        if (row == null) {
            row = board.createRow(rowIdx);
        }
        if (pn != null) {
            row.createCell(0).setCellValue(pn);
        }
        if (alt != null) {
            row.createCell(1).setCellValue(alt);
        }
        row.createCell(2).setCellValue(item);
        row.createCell(3).setCellValue(week);
    }
}
