package com.pva.service;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCol;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTRow;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * MC 并发填写与合并顺序：
 * <ul>
 *   <li>个人视图互相看不到对方的新增行；</li>
 *   <li>合并视图先交的人在上、后交的人接在下面，空白行也占位，不串行；</li>
 *   <li>最后生成的采购视图是两人的合集，不会被第二次重建冲掉。</li>
 * </ul>
 */
class ArrivalPlanMcConcurrencyTest {

    private static final String ID = "0123456789abcdef0123456789abcdef";
    private static final String SHEET = "RD瓶颈（汇总)";
    private static final String BUYER = "张三";

    @Test
    void concurrentMcSavesStayIsolatedAndProcurementViewKeepsBoth() throws Exception {
        Path dir = Files.createTempDirectory("mc-concurrency-");
        try {
            Fixture f = new Fixture(dir, workbookWithBase());
            byte[] editA = appendRow(f.mc.personalView(ID, "MC_A"), "A");
            byte[] editB = appendRow(f.mc.personalView(ID, "MC_B"), "B");

            ExecutorService pool = Executors.newFixedThreadPool(2);
            Future<?> fa = pool.submit(() -> {
                saveLikeController(f, "MC_A", editA);
                return null;
            });
            Future<?> fb = pool.submit(() -> {
                saveLikeController(f, "MC_B", editB);
                return null;
            });
            fa.get(60, TimeUnit.SECONDS);
            fb.get(60, TimeUnit.SECONDS);
            pool.shutdown();

            Map<String, String> aRows = rowsByPart(f.mc.personalView(ID, "MC_A"));
            Map<String, String> bRows = rowsByPart(f.mc.personalView(ID, "MC_B"));
            assertEquals("MC_A", aRows.get("A"));
            assertFalse(aRows.containsKey("B"), "MC_A 不应看到 MC_B 的行");
            assertEquals("MC_B", bRows.get("B"));
            assertFalse(bRows.containsKey("A"), "MC_B 不应看到 MC_A 的行");

            Map<String, String> merged = rowsByPart(f.mc.mergedView(ID));
            assertEquals("MC_A", merged.get("A"));
            assertEquals("MC_B", merged.get("B"));

            byte[] buyerView = f.cache.getOwnerView(ID, BUYER);
            assertNotNull(buyerView, "同一采购的视图应已生成");
            Map<String, String> buyerRows = rowsByPart(buyerView);
            assertEquals("MC_A", buyerRows.get("A"), "采购视图不能丢第一个 MC 的行");
            assertEquals("MC_B", buyerRows.get("B"), "第二次重建不能把第一个人的行冲掉");
        } finally {
            deleteRecursive(dir);
        }
    }

    /**
     * 空模板：只有 4 行表头，后面铺到第 500 行空白样式。
     * 甲填 Excel 5~100 行，乙填 5~200 行；合并后应为 5~296 行连续堆叠。
     */
    @Test
    void emptyTemplateStacksRowsInFirstSubmitOrder() throws Exception {
        Path dir = Files.createTempDirectory("mc-empty-template-");
        try {
            Fixture f = new Fixture(dir, workbookWithBlankTemplate(500));
            String first = "张三";
            String second = "李四";

            byte[] editFirst = fillBlock(f.mc.personalView(ID, first), 4, 99, "A");
            byte[] editSecond = fillBlock(f.mc.personalView(ID, second), 4, 199, "B");
            // 故意先保存张三、再保存李四；按名字排序会反过来，必须按首次提交顺序。
            saveLikeController(f, first, editFirst);
            saveLikeController(f, second, editSecond);

            Map<Integer, String> merged = contentByRow(f.mc.mergedView(ID));
            // 基表内容末行 = 0-based 3（Excel 第 4 行），甲从 0-based 4 开始。
            assertEquals("A-5", merged.get(4));
            assertEquals("A-100", merged.get(99));
            assertEquals("B-5", merged.get(100), "乙必须接在甲之后，不能覆盖甲");
            assertEquals("B-200", merged.get(295));
            assertFalse(merged.containsKey(296), "两人数据之后不应再有串行内容");

            Map<Integer, String> firstView = contentByRow(f.mc.personalView(ID, first));
            assertEquals("A-5", firstView.get(4));
            assertEquals("A-100", firstView.get(99));
            assertFalse(firstView.containsKey(100), "甲不应看到乙的数据");

            byte[] buyerView = f.cache.getOwnerView(ID, BUYER);
            assertNotNull(buyerView);
            Map<Integer, String> buyerRows = contentByRow(buyerView);
            assertEquals("A-5", buyerRows.get(4));
            assertEquals("B-200", buyerRows.get(295));
        } finally {
            deleteRecursive(dir);
        }
    }

    @Test
    void mcSavedRowsStayAtOriginalRowIndexWithFormula() throws Exception {
        Path dir = Files.createTempDirectory("mc-row-align-");
        try {
            Fixture f = new Fixture(dir, workbookWithBlankTemplate(120));
            byte[] edited;
            try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(
                    f.mc.personalView(ID, "MC_A")))) {
                Sheet sh = wb.getSheet(SHEET);
                Row row = sh.createRow(99);
                row.createCell(1).setCellValue("ROW100");
                row.createCell(2).setCellFormula("B100");
                row.createCell(24).setCellFormula("X100");
                edited = write(wb);
            }
            saveLikeController(f, "MC_A", edited);
            try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(
                    f.mc.personalView(ID, "MC_A")))) {
                Sheet sh = wb.getSheet(SHEET);
                assertEquals("ROW100",
                        new DataFormatter().formatCellValue(sh.getRow(99).getCell(1)));
                assertFalse(new DataFormatter().formatCellValue(
                        sh.getRow(4) == null ? null : sh.getRow(4).getCell(1)).contains("ROW100"),
                        "不能把高位行压到基表后面造成串行");
                assertEquals(CellType.FORMULA, sh.getRow(99).getCell(24).getCellType());
                assertEquals("X100", sh.getRow(99).getCell(24).getCellFormula());
            }
        } finally {
            deleteRecursive(dir);
        }
    }

    @Test
    void mcImportExcelPreservesFormulasByRowNumber() throws Exception {
        Path dir = Files.createTempDirectory("mc-import-formula-");
        try {
            Fixture f = new Fixture(dir, workbookWithBlankTemplate(120));
            byte[] upload;
            try (Workbook wb = new XSSFWorkbook()) {
                Sheet sh = wb.createSheet(SHEET);
                Row h = sh.createRow(3);
                h.createCell(0).setCellValue("采购");
                Row row = sh.createRow(99);
                row.createCell(0).setCellValue(BUYER);
                row.createCell(1).setCellValue("IMP");
                row.createCell(24).setCellFormula("X100");
                row.createCell(25).setCellFormula("$X$100");
                upload = write(wb);
            }
            f.mc.importPastedWorkbook(ID, "MC_A", upload, null);
            try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(
                    f.mc.personalView(ID, "MC_A")))) {
                Row row = wb.getSheet(SHEET).getRow(99);
                assertNotNull(row);
                assertEquals(CellType.FORMULA, row.getCell(24).getCellType());
                assertEquals("X100", row.getCell(24).getCellFormula());
                assertEquals("$X$100", row.getCell(25).getCellFormula());
            }
        } finally {
            deleteRecursive(dir);
        }
    }

    @Test
    void mcImportCompactBlockShiftsRelativeFormulaToPasteRow() throws Exception {
        Path dir = Files.createTempDirectory("mc-import-compact-");
        try {
            Fixture f = new Fixture(dir, workbookWithBlankTemplate(120));
            byte[] upload;
            try (Workbook wb = new XSSFWorkbook()) {
                Sheet sh = wb.createSheet("片段");
                Row row = sh.createRow(0);
                row.createCell(0).setCellValue(BUYER);
                row.createCell(24).setCellFormula("X100");
                upload = write(wb);
            }
            // 粘贴块落到 Excel 第 100 行（0-based 99）
            f.mc.importPastedWorkbook(ID, "MC_A", upload, 100);
            try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(
                    f.mc.personalView(ID, "MC_A")))) {
                Row row = wb.getSheet(SHEET).getRow(99);
                assertNotNull(row);
                assertEquals(CellType.FORMULA, row.getCell(24).getCellType());
                assertEquals("X199", row.getCell(24).getCellFormula());
            }
        } finally {
            deleteRecursive(dir);
        }
    }

    /** 模拟 ONLYOFFICE 内贴一行后 forcesave：公式应原样留在同一行。 */
    @Test
    void mcPastedRowFormulaSurvivesSaveRoundTrip() throws Exception {
        Path dir = Files.createTempDirectory("mc-paste-formula-");
        try {
            Fixture f = new Fixture(dir, workbookWithBlankTemplate(120));
            byte[] edited;
            try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(
                    f.mc.personalView(ID, "MC_A")))) {
                Sheet sh = wb.getSheet(SHEET);
                Row row = sh.createRow(99);
                row.createCell(0).setCellValue(BUYER);
                row.createCell(1).setCellValue("PASTE");
                row.createCell(24).setCellFormula("X100");
                row.createCell(25).setCellFormula("$X$100");
                edited = write(wb);
            }
            saveLikeController(f, "MC_A", edited);
            try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(
                    f.mc.personalView(ID, "MC_A")))) {
                Row row = wb.getSheet(SHEET).getRow(99);
                assertNotNull(row);
                assertEquals(CellType.FORMULA, row.getCell(24).getCellType());
                assertEquals("X100", row.getCell(24).getCellFormula());
                assertEquals("$X$100", row.getCell(25).getCellFormula());
            }
        } finally {
            deleteRecursive(dir);
        }
    }

    @Test
    void mcAddedSheetAndAppendedRowsKeepFormulas() throws Exception {
        Path dir = Files.createTempDirectory("mc-formula-keep-");
        try {
            Fixture f = new Fixture(dir, workbookWithBase());
            byte[] edited;
            try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(
                    f.mc.personalView(ID, "MC_A")))) {
                Sheet extra = wb.createSheet("我的公式");
                Row r200 = extra.createRow(199);
                r200.createCell(23).setCellValue(42);
                r200.createCell(24).setCellFormula("X200");
                extra.createRow(200).createCell(24).setCellFormula("'我的公式'!X201");

                Sheet summary = wb.getSheet(SHEET);
                int r = summary.getLastRowNum() + 1;
                Row row = summary.createRow(r);
                row.createCell(0).setCellValue(BUYER);
                row.createCell(1).setCellValue("F");
                row.createCell(2).setCellValue("MC_A");
                row.createCell(5).setCellFormula("B" + (r + 1));
                edited = write(wb);
            }
            saveLikeController(f, "MC_A", edited);

            for (byte[] bytes : new byte[][]{
                    f.mc.personalView(ID, "MC_A"), f.mc.mergedView(ID)}) {
                try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
                    Sheet extra = wb.getSheet("我的公式");
                    assertNotNull(extra, "MC 新增 Sheet 不能丢");
                    assertEquals(CellType.FORMULA, extra.getRow(199).getCell(24).getCellType(),
                            "MC 新增 Sheet 的公式不能被转成值");
                    assertEquals("X200", extra.getRow(199).getCell(24).getCellFormula());
                    assertTrue(extra.getRow(200).getCell(24).getCellFormula().contains("X201"));

                    Sheet summary = wb.getSheet(SHEET);
                    assertEquals(CellType.FORMULA, summary.getRow(2).getCell(5).getCellType());
                    assertEquals("B3", summary.getRow(2).getCell(5).getCellFormula());
                }
            }
        } finally {
            deleteRecursive(dir);
        }
    }

    @Test
    void mcFormulaFollowsOwnRowWhenAnotherMcStacksAbove() throws Exception {
        Path dir = Files.createTempDirectory("mc-formula-shift-");
        try {
            Fixture f = new Fixture(dir, workbookWithBlankTemplate(500));
            byte[] editFirst = fillBlock(f.mc.personalView(ID, "MC_A"), 4, 103, "A");
            saveLikeController(f, "MC_A", editFirst);

            byte[] editSecond;
            try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(
                    f.mc.personalView(ID, "MC_B")))) {
                Sheet sheet = wb.getSheet(SHEET);
                Row row = sheet.getRow(199);
                if (row == null) {
                    row = sheet.createRow(199);
                }
                row.createCell(23).setCellValue(42);
                row.createCell(24).setCellFormula("X200");
                row.createCell(25).setCellFormula("$X$200");
                row.createCell(26).setCellFormula("$X200");
                row.createCell(27).setCellFormula("X$200");
                editSecond = write(wb);
            }
            saveLikeController(f, "MC_B", editSecond);

            // 乙在自己视图里贴到 Excel 第 200 行；甲有 100 行排在前面，
            // 合并后乙到第 300 行，同行相对引用必须跟着到 X300。
            try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(f.mc.mergedView(ID)))) {
                Row row = wb.getSheet(SHEET).getRow(299);
                assertNotNull(row);
                assertEquals(CellType.FORMULA, row.getCell(24).getCellType());
                assertEquals("X300", row.getCell(24).getCellFormula());
                assertEquals("$X$200", row.getCell(25).getCellFormula());
                assertEquals("$X300", row.getCell(26).getCellFormula());
                assertEquals("X$200", row.getCell(27).getCellFormula());
            }
            // 回到本人视图，仍然是在自己的第 200 行，引用也应回到 X200。
            try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(
                    f.mc.personalView(ID, "MC_B")))) {
                Row row = wb.getSheet(SHEET).getRow(199);
                assertEquals("X200", row.getCell(24).getCellFormula());
            }
        } finally {
            deleteRecursive(dir);
        }
    }

    @Test
    void mcPersonalAndMergedViewsPreserveActualOutlineState() throws Exception {
        Path dir = Files.createTempDirectory("mc-outline-preserve-");
        try {
            Fixture f = new Fixture(dir, workbookWithCollapsedBase());
            assertOutlinePreserved(f.mc.personalView(ID, "MC_A"));

            byte[] edited = appendRow(f.mc.personalView(ID, "MC_A"), "A");
            saveLikeController(f, "MC_A", edited);
            assertOutlinePreserved(f.mc.personalView(ID, "MC_A"));
            assertOutlinePreserved(f.mc.mergedView(ID));
        } finally {
            deleteRecursive(dir);
        }
    }

    private static byte[] workbookWithCollapsedBase() throws Exception {
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(workbookWithBase()))) {
            Sheet sheet = wb.getSheet(SHEET);
            CTRow row = ((org.apache.poi.xssf.usermodel.XSSFRow) sheet.getRow(1)).getCTRow();
            row.setOutlineLevel((short) 1);
            row.setHidden(true);
            row.setCollapsed(true);
            CTCol col = ((org.apache.poi.xssf.usermodel.XSSFSheet) sheet)
                    .getCTWorksheet().addNewCols().addNewCol();
            col.setMin(4);
            col.setMax(4);
            col.setOutlineLevel((short) 1);
            col.setHidden(true);
            col.setCollapsed(true);
            return write(wb);
        }
    }

    private static void assertOutlinePreserved(byte[] bytes) throws Exception {
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            Sheet sheet = wb.getSheet(SHEET);
            CTRow row = ((org.apache.poi.xssf.usermodel.XSSFRow) sheet.getRow(1)).getCTRow();
            assertTrue(row.getHidden(), "基表折叠行必须保持实际隐藏状态");
            assertTrue(row.getCollapsed());
            assertEquals(1, row.getOutlineLevel(), "分组层级不能丢");
            CTCol col = ((org.apache.poi.xssf.usermodel.XSSFSheet) sheet)
                    .getCTWorksheet().getColsArray(0).getColArray(0);
            assertTrue(col.getHidden(), "基表折叠列必须保持实际隐藏状态");
            assertTrue(col.getCollapsed());
            assertEquals(1, col.getOutlineLevel());
        }
    }

    private static void saveLikeController(Fixture f, String who, byte[] edited) throws Exception {
        ReentrantLock lock = f.store.writeLock(ID);
        lock.lock();
        try {
            byte[] baseline = f.mc.personalView(ID, who);
            f.mc.saveFromEditor(ID, who, edited, baseline);
            f.ownerViews.refreshAfterMcSave(ID, who);
        } finally {
            lock.unlock();
        }
    }

    private static ArrivalPlanArchiveStore.ArchiveFile archiveFile(byte[] data) {
        ArrivalPlanArchiveStore.ArchiveFile f = new ArrivalPlanArchiveStore.ArchiveFile();
        f.setData(data);
        f.setFileName("TOP7.xlsx");
        return f;
    }

    private static byte[] workbookWithBase() throws Exception {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet(SHEET);
            Row h = sh.createRow(0);
            h.createCell(0).setCellValue("采购");
            h.createCell(1).setCellValue("料号");
            h.createCell(2).setCellValue("填写人");
            Row base = sh.createRow(1);
            base.createCell(0).setCellValue(BUYER);
            base.createCell(1).setCellValue("BASE");
            base.createCell(2).setCellValue("BASE");
            return write(wb);
        }
    }

    /** 4 行表头 + 大量只有样式的空白行，模拟「看起来是空表」的模板。 */
    private static byte[] workbookWithBlankTemplate(int blankToRow) throws Exception {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet(SHEET);
            Row h = sh.createRow(3);
            h.createCell(0).setCellValue("采购");
            h.createCell(1).setCellValue("料号");
            h.createCell(2).setCellValue("填写人");
            CellStyle blankStyle = wb.createCellStyle();
            blankStyle.setFillBackgroundColor((short) 64);
            for (int r = 4; r <= blankToRow; r++) {
                Row row = sh.createRow(r);
                row.createCell(0).setCellStyle(blankStyle);
            }
            return write(wb);
        }
    }

    private static byte[] appendRow(byte[] view, String partNo) throws Exception {
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(view))) {
            Sheet sh = wb.getSheet(SHEET);
            Row row = sh.createRow(sh.getLastRowNum() + 1);
            row.createCell(0).setCellValue(BUYER);
            row.createCell(1).setCellValue(partNo);
            row.createCell(2).setCellValue("MC_" + partNo);
            return write(wb);
        }
    }

    /** 在 0-based [fromRow,toRow] 每行写唯一值，模拟 MC 填满一块区域。 */
    private static byte[] fillBlock(byte[] view, int fromRow, int toRow, String prefix) throws Exception {
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(view))) {
            Sheet sh = wb.getSheet(SHEET);
            for (int r = fromRow; r <= toRow; r++) {
                Row row = sh.getRow(r);
                if (row == null) {
                    row = sh.createRow(r);
                }
                row.createCell(0).setCellValue(BUYER);
                row.createCell(1).setCellValue(prefix + "-" + (r + 1));
                row.createCell(2).setCellValue(prefix + "-MC");
            }
            return write(wb);
        }
    }

    private static byte[] write(Workbook wb) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        wb.write(out);
        return out.toByteArray();
    }

    /** 料号 -> 填写人；只统计有内容的数据行。 */
    private static Map<String, String> rowsByPart(byte[] xlsx) throws Exception {
        Map<String, String> out = new LinkedHashMap<String, String>();
        DataFormatter fmt = new DataFormatter();
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(xlsx))) {
            Sheet sh = wb.getSheet(SHEET);
            for (int r = 0; r <= sh.getLastRowNum(); r++) {
                Row row = sh.getRow(r);
                if (row == null) {
                    continue;
                }
                String part = text(row.getCell(1), fmt);
                if (part.isEmpty()) {
                    continue;
                }
                out.put(part, text(row.getCell(2), fmt));
            }
        }
        return out;
    }

    /** 行号 -> 料号，用于检查是否串行/丢行。 */
    private static Map<Integer, String> contentByRow(byte[] xlsx) throws Exception {
        Map<Integer, String> out = new LinkedHashMap<Integer, String>();
        DataFormatter fmt = new DataFormatter();
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(xlsx))) {
            Sheet sh = wb.getSheet(SHEET);
            for (int r = 0; r <= sh.getLastRowNum(); r++) {
                Row row = sh.getRow(r);
                if (row == null) {
                    continue;
                }
                String part = text(row.getCell(1), fmt);
                if (!part.isEmpty()) {
                    out.put(r, part);
                }
            }
        }
        return out;
    }

    private static String text(Cell cell, DataFormatter fmt) {
        return cell == null ? "" : fmt.formatCellValue(cell).trim();
    }

    private static void deleteRecursive(Path dir) {
        if (dir == null || !Files.exists(dir)) {
            return;
        }
        try (Stream<Path> s = Files.walk(dir)) {
            List<Path> all = new ArrayList<Path>();
            s.forEach(all::add);
            all.sort((a, b) -> b.compareTo(a));
            for (Path p : all) {
                Files.deleteIfExists(p);
            }
        } catch (Exception ignore) {
            // 临时目录清理失败不影响测试结果
        }
    }

    private static final class Fixture {
        final ArrivalPlanMcMergeService mc;
        final ArrivalPlanOwnerViewService ownerViews;
        final ArrivalPlanArchiveStore store;
        final ArrivalPlanSheetCacheStore cache;

        Fixture(Path dir, byte[] master) throws Exception {
            store = mock(ArrivalPlanArchiveStore.class);
            ReentrantLock archiveLock = new ReentrantLock(true);
            when(store.writeLock(ID)).thenReturn(archiveLock);
            when(store.masterLastModifiedMs(ID)).thenReturn(1L);
            when(store.read(ID)).thenAnswer(inv -> archiveFile(master));
            Map<String, Object> entry = new LinkedHashMap<String, Object>();
            entry.put("sheetNames", java.util.Collections.singletonList(SHEET));
            entry.put("owners", java.util.Collections.singletonList(BUYER));
            entry.put("uploadedBy", "admin");
            when(store.findRaw(ID)).thenReturn(entry);

            ArrivalPlanMcOverlayStore overlays = new ArrivalPlanMcOverlayStore();
            ReflectionTestUtils.setField(overlays, "directory", dir.toString());
            cache = new ArrivalPlanSheetCacheStore();
            ReflectionTestUtils.setField(cache, "directory", dir.toString());
            ArrivalPlanFastViewService fastView = new ArrivalPlanFastViewService();
            ArrivalPlanEditorPrepService prep = new ArrivalPlanEditorPrepService();
            ReflectionTestUtils.setField(prep, "fastViewService", fastView);

            mc = new ArrivalPlanMcMergeService();
            ReflectionTestUtils.setField(mc, "directory", dir.toString());
            ReflectionTestUtils.setField(mc, "store", store);
            ReflectionTestUtils.setField(mc, "overlayStore", overlays);
            ReflectionTestUtils.setField(mc, "sheetCache", cache);

            ownerViews = new ArrivalPlanOwnerViewService();
            ReflectionTestUtils.setField(ownerViews, "store", store);
            ReflectionTestUtils.setField(ownerViews, "sheetCache", cache);
            ReflectionTestUtils.setField(ownerViews, "fastViewService", fastView);
            ReflectionTestUtils.setField(ownerViews, "prepService", prep);
            ReflectionTestUtils.setField(ownerViews, "styleCompactor", new XlsxStyleCompactor());
            ReflectionTestUtils.setField(ownerViews, "mcMerge", mc);
            ReflectionTestUtils.setField(mc, "ownerViewService", ownerViews);
        }
    }
}