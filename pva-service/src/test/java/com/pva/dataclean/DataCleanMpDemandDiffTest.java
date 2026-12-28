package com.pva.dataclean;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCol;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCols;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTSheetFormatPr;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTWorksheet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DataCleanMpDemandDiffTest {

    @TempDir
    Path tmp;

    @Test
    void changeSheetClonesColumnOutlineFromDemand() throws Exception {
        Path prev = tmp.resolve("prev-outline.xlsx");
        Path cur = tmp.resolve("cur-outline.xlsx");
        writeMiniDemand(prev, 100, true);
        writeMiniDemand(cur, 100, true);

        DataCleanMpDemandDiffService svc = new DataCleanMpDemandDiffService();
        setField(svc, "enabled", Boolean.TRUE);
        setField(svc, "maxSheetMb", Integer.valueOf(96));
        setField(svc, "configuredPreviousPath", prev.toString());
        DataCleanXlsxService.Stats st = new DataCleanXlsxService.Stats();

        svc.appendChangeSheet(cur, "tester", "RD物料总需求.xlsx", st);

        try (XSSFWorkbook wb = new XSSFWorkbook(Files.newInputStream(cur))) {
            XSSFSheet change = wb.getSheet(DataCleanMpDemandDiffService.CHANGE_SHEET);
            assertNotNull(change);
            CTWorksheet ct = change.getCTWorksheet();
            assertTrue(ct.isSetSheetFormatPr());
            CTSheetFormatPr fmt = ct.getSheetFormatPr();
            assertTrue(fmt.isSetOutlineLevelCol() && fmt.getOutlineLevelCol() > 0);
            assertTrue(ct.sizeOfColsArray() > 0);
            boolean outlined = false;
            for (CTCol col : ct.getColsArray(0).getColArray()) {
                if (col.isSetOutlineLevel() && col.getOutlineLevel() > 0) {
                    outlined = true;
                    break;
                }
            }
            assertTrue(outlined);
        }
    }

    @Test
    void skipsDiffWithoutErrorWhenNoPreviousArchive() throws Exception {
        Path cur = tmp.resolve("first-upload.xlsx");
        writeMiniDemand(cur, 100, false);

        DataCleanArchiveStore store = new DataCleanArchiveStore();
        setField(store, "directory", tmp.resolve("empty-archive").toString());

        DataCleanMpDemandDiffService svc = new DataCleanMpDemandDiffService();
        setField(svc, "enabled", Boolean.TRUE);
        setField(svc, "maxSheetMb", Integer.valueOf(96));
        setField(svc, "configuredPreviousPath", "");
        setField(svc, "archiveStore", store);
        DataCleanXlsxService.Stats st = new DataCleanXlsxService.Stats();

        java.util.Map<String, Object> out = svc.appendChangeSheet(
                cur, "tester", "RD物料总需求.xlsx", st);
        assertNotNull(out);
        assertFalse(Boolean.TRUE.equals(out.get("compared")));
        assertEquals("no_previous", out.get("reason"));
        try (XSSFWorkbook wb = new XSSFWorkbook(Files.newInputStream(cur))) {
            assertTrue(wb.getSheet(DataCleanMpDemandDiffService.CHANGE_SHEET) == null);
        }
    }

    @Test
    void diffHighlightsQtyChange() throws Exception {
        Path prev = tmp.resolve("prev.xlsx");
        Path cur = tmp.resolve("cur.xlsx");
        writeMiniDemand(prev, 100, false);
        writeMiniDemand(cur, 150, false);

        DataCleanMpDemandDiffService svc = new DataCleanMpDemandDiffService();
        setField(svc, "enabled", Boolean.TRUE);
        setField(svc, "maxSheetMb", Integer.valueOf(96));
        setField(svc, "configuredPreviousPath", prev.toString());
        DataCleanXlsxService.Stats st = new DataCleanXlsxService.Stats();

        java.util.Map<String, Object> out = svc.appendChangeSheet(cur, "tester", "RD物料总需求.xlsx", st);
        assertNotNull(out);
        assertTrue(Boolean.TRUE.equals(out.get("compared")));
        assertTrue(((Number) out.get("diffCells")).intValue() >= 1);

        try (XSSFWorkbook wb = new XSSFWorkbook(Files.newInputStream(cur))) {
            Sheet sheet = wb.getSheet(DataCleanMpDemandDiffService.CHANGE_SHEET);
            assertNotNull(sheet);
            Row r = sheet.getRow(4);
            assertNotNull(r);
            Cell c = r.getCell(8);
            assertNotNull(c);
            assertNotNull(c.getCellComment());
            assertTrue(c.getCellComment().getString().getString().contains("增加"));
        }
    }

    @Test
    void deletedRowKeepsPrevIdentityAndMarksFactoryDeleted() throws Exception {
        Path prev = tmp.resolve("prev-del.xlsx");
        Path cur = tmp.resolve("cur-del.xlsx");
        writeMiniDemand(prev, 100, false);
        writeMiniDemand(cur, 100, false);
        try (XSSFWorkbook wb = new XSSFWorkbook(Files.newInputStream(prev))) {
            Sheet sh = wb.getSheet("光学投产汇总");
            Row extra = sh.createRow(5);
            extra.createCell(1).setCellValue("M-OLD");
            extra.createCell(2).setCellValue("P-1");
            extra.createCell(3).setCellValue("PM甲");
            extra.createCell(4).setCellValue("MC乙");
            extra.createCell(5).setCellValue("苏州");
            extra.createCell(6).setCellValue("PIC丙");
            extra.createCell(7).setCellValue("销售预测");
            extra.createCell(8).setCellValue(80);
            try (java.io.OutputStream os = Files.newOutputStream(prev)) {
                wb.write(os);
            }
        }

        DataCleanMpDemandDiffService svc = new DataCleanMpDemandDiffService();
        setField(svc, "enabled", Boolean.TRUE);
        setField(svc, "maxSheetMb", Integer.valueOf(96));
        setField(svc, "configuredPreviousPath", prev.toString());
        DataCleanXlsxService.Stats st = new DataCleanXlsxService.Stats();
        svc.appendChangeSheet(cur, "tester", "RD物料总需求.xlsx", st);

        try (XSSFWorkbook wb = new XSSFWorkbook(Files.newInputStream(cur))) {
            Sheet sheet = wb.getSheet(DataCleanMpDemandDiffService.CHANGE_SHEET);
            assertNotNull(sheet);
            Row deleted = null;
            for (int r = 4; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row != null && row.getCell(1) != null
                        && "M-OLD".equals(row.getCell(1).getStringCellValue())) {
                    deleted = row;
                    break;
                }
            }
            assertNotNull(deleted);
            assertEquals("PM甲", deleted.getCell(3).getStringCellValue());
            assertEquals("MC乙", deleted.getCell(4).getStringCellValue());
            assertEquals("已删除", deleted.getCell(5).getStringCellValue());
            assertEquals("PIC丙", deleted.getCell(6).getStringCellValue());
            assertEquals("销售预测", deleted.getCell(7).getStringCellValue());
        }
    }

    private static void writeMiniDemand(Path path, double qty, boolean columnOutline) throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            XSSFSheet sh = wb.createSheet("光学投产汇总");
            Row r2 = sh.createRow(1);
            r2.createCell(8).setCellValue("12/1`12/7");
            Row r3 = sh.createRow(2);
            r3.createCell(8).setCellValue("wk");
            Row r4 = sh.createRow(3);
            r4.createCell(1).setCellValue("机种");
            r4.createCell(7).setCellValue("类型");
            r4.createCell(8).setCellValue("Dec-26");
            Row data = sh.createRow(4);
            data.createCell(1).setCellValue("M1");
            data.createCell(7).setCellValue("销售预测");
            data.createCell(8).setCellValue(qty);
            if (columnOutline) {
                CTWorksheet ct = sh.getCTWorksheet();
                CTSheetFormatPr fmt = ct.isSetSheetFormatPr()
                        ? ct.getSheetFormatPr() : ct.addNewSheetFormatPr();
                fmt.setOutlineLevelCol((short) 1);
                CTCols cols = ct.addNewCols();
                CTCol hidden = cols.addNewCol();
                hidden.setMin(1);
                hidden.setMax(1);
                hidden.setOutlineLevel((short) 1);
                hidden.setHidden(true);
                hidden.setWidth(10);
                hidden.setCustomWidth(true);
                CTCol collapse = cols.addNewCol();
                collapse.setMin(2);
                collapse.setMax(2);
                collapse.setCollapsed(true);
                collapse.setWidth(10);
                collapse.setCustomWidth(true);
                sh.setDisplayGuts(true);
            }
            try (java.io.OutputStream os = Files.newOutputStream(path)) {
                wb.write(os);
            }
        }
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        java.lang.reflect.Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        f.set(target, value);
    }
}