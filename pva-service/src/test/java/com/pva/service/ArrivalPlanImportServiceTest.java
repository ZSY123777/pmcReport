package com.pva.service;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 线下回流：导出 -> 改 -> 导入，合并回总表。
 *
 * <p>业务规则：新增到料行只允许管理员做，所以这些验证插行算法的用例都走
 * {@code allowInsertRows=true}（管理员路径）。采购侧禁止插行由
 * {@link ArrivalPlanProcurementRestrictTest} 覆盖。</p>
 */
class ArrivalPlanImportServiceTest {

    /** 造表：表头在第 0 行，C 列(2)是采购。张三 2 行、李四 1 行。 */
    private static byte[] master() throws Exception {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("测试表");
            Row header = sheet.createRow(0);
            header.createCell(0).setCellValue("项目");
            header.createCell(1).setCellValue("类型");
            header.createCell(2).setCellValue("采购");
            header.createCell(3).setCellValue("备注");

            row(sheet, 1, "P0", "到料", "张三", "张三备注0");
            row(sheet, 2, "P1", "到料", "李四", "李四备注");
            row(sheet, 3, "P2", "到料", "张三", "张三备注2");
            return bytes(wb);
        }
    }

    private static void row(Sheet sheet, int r, String a, String b, String owner, String note) {
        Row row = sheet.createRow(r);
        row.createCell(0).setCellValue(a);
        row.createCell(1).setCellValue(b);
        row.createCell(2).setCellValue(owner);
        row.createCell(3).setCellValue(note);
    }

    private static byte[] bytes(Workbook wb) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        wb.write(out);
        return out.toByteArray();
    }

    /** 采购只改了自己那行的备注：只写这一格，别人的行不动。 */
    @Test
    void import_updatesOnlyOwnRows() throws Exception {
        byte[] master = master();
        byte[] edited;
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(master))) {
            wb.getSheet("测试表").getRow(1).getCell(3).setCellValue("张三改过了");
            edited = bytes(wb);
        }

        ArrivalPlanImportService.ImportResult r =
                new ArrivalPlanImportService().merge(master, edited, "Eva 张三", true);

        assertEquals(1, r.changedCells, "只应写入 1 格");
        assertEquals(0, r.insertedRows, "没有新增行");
        assertEquals(1, r.cellChanges.size(), "提交记录应留下这一格");
        assertEquals("张三改过了", String.valueOf(r.cellChanges.get(0).get("newValue")));
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(r.bytes))) {
            Sheet s = wb.getSheet("测试表");
            assertEquals("张三改过了", s.getRow(1).getCell(3).getStringCellValue());
            assertEquals("李四备注", s.getRow(2).getCell(3).getStringCellValue(), "李四的行不能被动");
            assertEquals("张三备注2", s.getRow(3).getCell(3).getStringCellValue());
        }
    }

    /** 采购改了别人的行：必须被忽略。 */
    @Test
    void import_ignoresOtherOwnersRows() throws Exception {
        byte[] master = master();
        byte[] edited;
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(master))) {
            wb.getSheet("测试表").getRow(2).getCell(3).setCellValue("张三越权");
            edited = bytes(wb);
        }

        ArrivalPlanImportService.ImportResult r =
                new ArrivalPlanImportService().merge(master, edited, "张三", true);

        assertEquals(0, r.changedCells, "不能改别人的行");
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(r.bytes))) {
            assertEquals("李四备注",
                    wb.getSheet("测试表").getRow(2).getCell(3).getStringCellValue());
        }
    }

    /** 管理员在自己那组插一行：应插入、别人不受影响。 */
    @Test
    void import_insertsNewRowAndShiftsDown() throws Exception {
        byte[] master = master();
        byte[] edited;
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(master))) {
            Sheet s = wb.getSheet("测试表");
            s.shiftRows(2, s.getLastRowNum(), 1, true, true);
            row(s, 2, "P-NEW", "到料", "张三", "张三新增行");
            edited = bytes(wb);
        }

        ArrivalPlanImportService.ImportResult r =
                new ArrivalPlanImportService().merge(master, edited, "张三", true);

        assertEquals(1, r.insertedRows, "应插入 1 行");
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(r.bytes))) {
            Sheet s = wb.getSheet("测试表");
            assertEquals("P-NEW", s.getRow(2).getCell(0).getStringCellValue(), "新行位置");
            assertEquals("张三", s.getRow(2).getCell(2).getStringCellValue(), "采购列=本人");
            assertEquals("P1", s.getRow(3).getCell(0).getStringCellValue(), "李四行下移");
            assertEquals("李四备注", s.getRow(3).getCell(3).getStringCellValue());
        }
    }

    /** 采购列本身不允许被改。 */
    @Test
    void import_rejectsOwnerColumnChange() throws Exception {
        byte[] master = master();
        byte[] edited;
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(master))) {
            wb.getSheet("测试表").getRow(1).getCell(2).setCellValue("李四");
            edited = bytes(wb);
        }

        ArrivalPlanImportService.ImportResult r =
                new ArrivalPlanImportService().merge(master, edited, "张三", true);

        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(r.bytes))) {
            assertEquals("张三", wb.getSheet("测试表").getRow(1).getCell(2).getStringCellValue(),
                    "采购列不能被改");
        }
    }

    /** 完全没改动：不应产生写入。 */
    @Test
    void import_noChangeWritesNothing() throws Exception {
        byte[] master = master();
        ArrivalPlanImportService.ImportResult r =
                new ArrivalPlanImportService().merge(master, master(), "张三", true);
        assertEquals(0, r.changedCells);
        assertEquals(0, r.insertedRows);
        assertTrue(r.skipped.isEmpty());
    }

    /** 采购列为空的新行：也要插入，采购列自动补成本人。 */
    @Test
    void import_insertsNewRowWithEmptyOwner() throws Exception {
        byte[] master = master();
        byte[] edited;
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(master))) {
            Sheet s = wb.getSheet("测试表");
            s.shiftRows(2, s.getLastRowNum(), 1, true, true);
            row(s, 2, "P-NEW", "到料", "", "张三新增行");
            edited = bytes(wb);
        }

        ArrivalPlanImportService.ImportResult r =
                new ArrivalPlanImportService().merge(master, edited, "张三", true);

        assertEquals(1, r.insertedRows, "采购列为空的新行也要插入");
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(r.bytes))) {
            Sheet s = wb.getSheet("测试表");
            assertEquals("P-NEW", s.getRow(2).getCell(0).getStringCellValue(), "新行位置");
            assertEquals("张三", s.getRow(2).getCell(2).getStringCellValue(), "采购列补本人");
            assertEquals("P1", s.getRow(3).getCell(0).getStringCellValue(), "李四行下移");
            assertEquals("李四备注", s.getRow(3).getCell(3).getStringCellValue());
        }
    }

    /** 复制上面一整行再插入：也要识别为新增行，并插入到正确位置。 */
    @Test
    void import_insertsRowCopiedFromAbove() throws Exception {
        byte[] master;
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("测试表");
            Row header = sheet.createRow(0);
            header.createCell(0).setCellValue("项目");
            header.createCell(1).setCellValue("类型");
            header.createCell(2).setCellValue("采购");
            header.createCell(3).setCellValue("备注");
            row(sheet, 1, "A1", "到料", "张三", "第一行");
            row(sheet, 2, "A2", "到料", "张三", "第二行");
            row(sheet, 3, "A3", "到料", "张三", "第三行");
            row(sheet, 4, "B1", "到料", "李四", "李四的行");
            master = bytes(wb);
        }

        byte[] edited;
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(master))) {
            Sheet s = wb.getSheet("测试表");
            s.shiftRows(3, s.getLastRowNum(), 1, true, true);
            row(s, 3, "A2", "到料", "张三", "第二行");
            edited = bytes(wb);
        }

        ArrivalPlanImportService.ImportResult r =
                new ArrivalPlanImportService().merge(master, edited, "张三", true);

        assertEquals(1, r.insertedRows, "复制上面一行插入，要识别为新增行");
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(r.bytes))) {
            Sheet s = wb.getSheet("测试表");
            assertEquals("A1", s.getRow(1).getCell(0).getStringCellValue());
            assertEquals("A2", s.getRow(2).getCell(0).getStringCellValue());
            assertEquals("A2", s.getRow(3).getCell(0).getStringCellValue(), "新增行在这里");
            assertEquals("A3", s.getRow(4).getCell(0).getStringCellValue(), "原第三行下移");
            assertEquals("B1", s.getRow(5).getCell(0).getStringCellValue(), "李四的下移");
            assertEquals("李四的行", s.getRow(5).getCell(3).getStringCellValue());
        }
    }

    /** 在本人那组末尾追加一行：也要插入。 */
    @Test
    void import_appendsRowAtEndOfOwnGroup() throws Exception {
        byte[] master;
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("测试表");
            Row header = sheet.createRow(0);
            header.createCell(0).setCellValue("项目");
            header.createCell(1).setCellValue("类型");
            header.createCell(2).setCellValue("采购");
            header.createCell(3).setCellValue("备注");
            row(sheet, 1, "A1", "到料", "张三", "第一行");
            row(sheet, 2, "A2", "到料", "张三", "第二行");
            row(sheet, 3, "B1", "到料", "李四", "李四的行");
            master = bytes(wb);
        }

        byte[] edited;
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(master))) {
            Sheet s = wb.getSheet("测试表");
            s.shiftRows(3, s.getLastRowNum(), 1, true, true);
            row(s, 3, "A3", "到料", "", "末尾追加");
            edited = bytes(wb);
        }

        ArrivalPlanImportService.ImportResult r =
                new ArrivalPlanImportService().merge(master, edited, "张三", true);

        assertEquals(1, r.insertedRows, "组末尾追加要识别为新增行");
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(r.bytes))) {
            Sheet s = wb.getSheet("测试表");
            assertEquals("A3", s.getRow(3).getCell(0).getStringCellValue(), "追加行位置");
            assertEquals("张三", s.getRow(3).getCell(2).getStringCellValue(), "采购列补本人");
            assertEquals("B1", s.getRow(4).getCell(0).getStringCellValue(), "李四行下移");
        }
    }

    /**
     * 安全护栏：别人的行在个人视图里一定是隐藏的，
     * 所以「可见 + 采购列空」只可能是本人新插入的行。
     */
    @Test
    void import_visibleRowWithEmptyOwnerBelongsToMe_onlyWhenNotHidden() throws Exception {
        byte[] master;
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("测试表");
            Row header = sheet.createRow(0);
            header.createCell(0).setCellValue("项目");
            header.createCell(1).setCellValue("类型");
            header.createCell(2).setCellValue("采购");
            header.createCell(3).setCellValue("备注");
            row(sheet, 1, "A1", "到料", "张三", "我的行");
            row(sheet, 2, "B1", "到料", "李四", "李四的行");
            master = bytes(wb);
        }

        byte[] edited;
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(master))) {
            Sheet s = wb.getSheet("测试表");
            Row other = s.getRow(2);
            other.getCell(2).setBlank();
            other.setZeroHeight(true);
            s.getRow(1).getCell(3).setCellValue("我改了自己的");
            edited = bytes(wb);
        }

        ArrivalPlanImportService.ImportResult r =
                new ArrivalPlanImportService().merge(master, edited, "张三", true);

        assertEquals(1, r.changedCells, "只应改自己那格");
        assertEquals(0, r.insertedRows, "隐藏的空采购行不能被当成新增行");
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(r.bytes))) {
            Sheet s = wb.getSheet("测试表");
            assertEquals("李四", s.getRow(2).getCell(2).getStringCellValue(),
                    "别人行的采购列不能被写成本人");
            assertEquals("李四的行", s.getRow(2).getCell(3).getStringCellValue(),
                    "别人行的内容不能被改动");
        }
    }

    /** 端到端：用「个人视图导出」的字节去导入，等同于「下载→改→交回」。 */
    @Test
    void exportThenImport_roundTrip() throws Exception {
        byte[] master = master();
        ArrivalPlanEditorPrepService prep = new ArrivalPlanEditorPrepService();
        org.springframework.test.util.ReflectionTestUtils.setField(
                prep, "fastViewService", new ArrivalPlanFastViewService());
        byte[] exported = prep.exportForOffline(master, "Eva 张三", false, "测试表");
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(exported))) {
            Sheet s = wb.getSheet("测试表");
            assertTrue(s.getRow(2).getZeroHeight(), "李四的行必须被隐藏");
            assertEquals("张三备注0", s.getRow(1).getCell(3).getStringCellValue());
        }
        byte[] edited;
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(exported))) {
            wb.getSheet("测试表").getRow(1).getCell(3).setCellValue("线下改好了");
            edited = bytes(wb);
        }
        ArrivalPlanImportService.ImportResult r =
                new ArrivalPlanImportService().merge(master, edited, "Eva 张三", true);
        assertEquals(1, r.changedCells);
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(r.bytes))) {
            Sheet s = wb.getSheet("测试表");
            assertEquals("线下改好了", s.getRow(1).getCell(3).getStringCellValue());
            assertEquals("李四备注", s.getRow(2).getCell(3).getStringCellValue(), "李四不能被影响");
        }
    }

    /** 公式行里插入新行：公式必须保留成公式，不能被降级成死值。 */
    @Test
    void import_insertsRowAmongFormulaRows() throws Exception {
        byte[] master;
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("测试表");
            Row header = sheet.createRow(0);
            header.createCell(0).setCellValue("项目");
            header.createCell(1).setCellValue("数量");
            header.createCell(2).setCellValue("采购");
            header.createCell(3).setCellValue("总缺口");

            Row r1 = sheet.createRow(1);
            r1.createCell(0).setCellValue("A1");
            r1.createCell(1).setCellValue(100);
            r1.createCell(2).setCellValue("张三");
            r1.createCell(3).setCellFormula("SUM(B2:B2)-SUM(B2:B2)+10010");

            Row r2 = sheet.createRow(2);
            r2.createCell(0).setCellValue("A2");
            r2.createCell(1).setCellValue(50);
            r2.createCell(2).setCellValue("张三");
            r2.createCell(3).setCellFormula("SUM(B2:B2)-SUM(B2:B2)+3237");

            row(sheet, 3, "B1", "到料", "李四", "李四的行");
            master = bytes(wb);
        }

        byte[] edited;
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(master))) {
            Sheet s = wb.getSheet("测试表");
            s.shiftRows(3, s.getLastRowNum(), 1, true, false);
            Row nr = s.createRow(3);
            nr.createCell(0).setCellValue("A2-NEW");
            nr.createCell(1).setCellValue(999);
            nr.createCell(2).setCellValue("张三");
            nr.createCell(3).setCellFormula("SUM(B2:B2)-SUM(B2:B2)+3237");
            edited = bytes(wb);
        }

        ArrivalPlanImportService.ImportResult r =
                new ArrivalPlanImportService().merge(master, edited, "Eva 张三", true);

        assertEquals(1, r.insertedRows, "公式行里插入，要识别为新增行");
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(r.bytes))) {
            Sheet s = wb.getSheet("测试表");
            assertEquals("A2-NEW", s.getRow(3).getCell(0).getStringCellValue(), "新行在这里");
            assertEquals("B1", s.getRow(4).getCell(0).getStringCellValue(), "李四行下移");

            org.apache.poi.ss.usermodel.Cell f1 = s.getRow(1).getCell(3);
            assertEquals(org.apache.poi.ss.usermodel.CellType.FORMULA, f1.getCellType(),
                    "第 1 行的公式必须保留");
            org.apache.poi.ss.usermodel.Cell f2 = s.getRow(2).getCell(3);
            assertEquals(org.apache.poi.ss.usermodel.CellType.FORMULA, f2.getCellType(),
                    "第 2 行的公式必须保留");
        }
    }

    /** 只改值、公式不变时，不应该被判定为改动（缓存值差异不算）。 */
    @Test
    void import_ignoresFormulaCacheValueDrift() throws Exception {
        byte[] master;
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("测试表");
            Row header = sheet.createRow(0);
            header.createCell(0).setCellValue("项目");
            header.createCell(1).setCellValue("数量");
            header.createCell(2).setCellValue("采购");
            header.createCell(3).setCellValue("合计");

            Row r1 = sheet.createRow(1);
            r1.createCell(0).setCellValue("A1");
            r1.createCell(1).setCellValue(100);
            r1.createCell(2).setCellValue("张三");
            r1.createCell(3).setCellFormula("SUM(B2:B2)");
            master = bytes(wb);
        }

        byte[] edited;
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(master))) {
            wb.getSheet("测试表").getRow(1).getCell(3).setCellFormula("SUM(B2:B2)");
            edited = bytes(wb);
        }

        ArrivalPlanImportService.ImportResult r =
                new ArrivalPlanImportService().merge(master, edited, "张三", true);
        assertEquals(0, r.changedCells, "公式没变就不该算改动");
    }
}