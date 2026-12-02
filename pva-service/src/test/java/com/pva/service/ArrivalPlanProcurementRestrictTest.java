package com.pva.service;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 采购侧业务限制：
 * <ol>
 *   <li>不允许新增到料计划行（只能管理员加）—— 必须拦下并在 blockedInserts 里带出
 *       SHEET 名与料号；</li>
 *   <li>只能改「到料计划」后面的编号，不能改成别的名字 —— 拦下并进 blockedModelEdits。</li>
 * </ol>
 */
class ArrivalPlanProcurementRestrictTest {

    private static final String SHEET = "测试表";

    /**
     * 造表（模仿真实版式）：
     * 表头 row0：类型 / 采购 / 料号 / 机种 / 备注
     * 数据：张三两行（同一料号 283-0142-31，第 2 行料号空 —— 与真实表一致），李四一行。
     */
    private static byte[] master() throws Exception {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet s = wb.createSheet(SHEET);
            Row h = s.createRow(0);
            h.createCell(0).setCellValue("类型");
            h.createCell(1).setCellValue("采购");
            h.createCell(2).setCellValue("料号");
            h.createCell(3).setCellValue("机种");
            h.createCell(4).setCellValue("备注");

            row(s, 1, "到料", "张三", "283-0142-31", "到料计划", "第一行");
            row(s, 2, "到料", "张三", "", "到料计划", "第二行");
            row(s, 3, "到料", "李四", "140-1748", "到料计划", "李四的行");
            return bytes(wb);
        }
    }

    private static void row(Sheet s, int r, String type, String owner,
                            String part, String model, String note) {
        Row row = s.createRow(r);
        row.createCell(0).setCellValue(type);
        row.createCell(1).setCellValue(owner);
        row.createCell(2).setCellValue(part);
        row.createCell(3).setCellValue(model);
        row.createCell(4).setCellValue(note);
    }

    private static byte[] bytes(Workbook wb) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        wb.write(out);
        return out.toByteArray();
    }

    /** 采购新增行：不允许，必须拦下并带出 SHEET + 料号。 */
    @Test
    void procurement_cannotInsertRow_andReportsSheetAndPartNo() throws Exception {
        byte[] master = master();
        byte[] edited;
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(master))) {
            Sheet s = wb.getSheet(SHEET);
            // 张三在自己那组末尾插一行（只填状态，不填料号 —— 真实场景）
            s.shiftRows(3, s.getLastRowNum(), 1, true, true);
            row(s, 3, "到料", "张三", "", "到料计划", "我加的新行");
            edited = bytes(wb);
        }

        // 只要行数变动 → 直接抛异常，整次保存取消（不是「跳过并继续」）
        com.pva.service.ArrivalPlanRowCountChangedException ex =
                org.junit.jupiter.api.Assertions.assertThrows(
                        com.pva.service.ArrivalPlanRowCountChangedException.class,
                        () -> new ArrivalPlanImportService().merge(master, edited, "张三", false),
                        "采购新增行必须直接报错");
        assertEquals(1, ex.getBlockedInserts().size(), "应记录 1 条被拦截的新增行");
        Map<String, Object> hit = ex.getBlockedInserts().get(0);
        assertEquals(SHEET, hit.get("sheet"), "必须带出 sheet 名");
        assertEquals("283-0142-31", hit.get("partNo"),
                "必须带出该组的第一个料号（新增行本身没填料号，要往上找）");
        String msg = ex.getMessage();
        assertTrue(msg.contains("料号283-0142-31"), "提示文案：" + msg);
        assertTrue(msg.contains("禁止新增到料行"), "提示文案：" + msg);
        assertTrue(msg.contains("请联系管理员添加"), "提示文案：" + msg);

        // 硬失败的关键语义：抛异常时**没有产出任何新文件**，
        // 所以主文件一个字节都不会被改（不会出现「保存成功但少了几行」）。
        assertTrue(ex.getBlockedInserts().size() > 0, "必须是非空的被拒明细");
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(master))) {
            Sheet s = wb.getSheet(SHEET);
            assertEquals("李四", s.getRow(3).getCell(1).getStringCellValue(),
                    "原表李四的行原封不动");
        }
    }

    /** 管理员路径：允许插行。 */
    @Test
    void admin_canInsertRow() throws Exception {
        byte[] master = master();
        byte[] edited;
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(master))) {
            Sheet s = wb.getSheet(SHEET);
            s.shiftRows(3, s.getLastRowNum(), 1, true, true);
            row(s, 3, "到料", "张三", "", "到料计划", "管理员加的行");
            edited = bytes(wb);
        }

        ArrivalPlanImportService.ImportResult r =
                new ArrivalPlanImportService().merge(master, edited, "张三", true);

        assertEquals(1, r.insertedRows, "管理员允许插行");
        assertTrue(r.blockedInserts.isEmpty(), "管理员不应被拦截");
    }

    /** 机种格改成别的名字：拦下并带出 sheet + 料号 + 新旧值。 */
    @Test
    void modelCell_cannotRenameToOther() throws Exception {
        byte[] master = master();
        byte[] edited;
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(master))) {
            wb.getSheet(SHEET).getRow(1).getCell(3).setCellValue("停产");
            edited = bytes(wb);
        }

        ArrivalPlanImportService.ImportResult r =
                new ArrivalPlanImportService().merge(master, edited, "张三", false);

        assertEquals(1, r.blockedModelEdits.size(), "应记录 1 条被拦截的机种改动");
        Map<String, Object> hit = r.blockedModelEdits.get(0);
        assertEquals(SHEET, hit.get("sheet"));
        assertEquals("283-0142-31", hit.get("partNo"));
        assertEquals("到料计划", hit.get("oldValue"));
        assertEquals("停产", hit.get("newValue"));

        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(r.bytes))) {
            assertEquals("到料计划", wb.getSheet(SHEET).getRow(1).getCell(3).getStringCellValue(),
                    "被拒绝的改动不能落盘");
        }
    }

    /** 需求原话：到料计划 → 到料计划&C8 是可以的。 */
    @Test
    void modelCell_canAppendPartNo() throws Exception {
        byte[] master = master();
        byte[] edited;
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(master))) {
            wb.getSheet(SHEET).getRow(1).getCell(3).setCellValue("到料计划&C8");
            edited = bytes(wb);
        }

        ArrivalPlanImportService.ImportResult r =
                new ArrivalPlanImportService().merge(master, edited, "张三", false);

        assertTrue(r.blockedModelEdits.isEmpty(), "追加料号后缀不应被拦");
        assertEquals(1, r.changedCells, "应写入 1 格");
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(r.bytes))) {
            assertEquals("到料计划&C8",
                    wb.getSheet(SHEET).getRow(1).getCell(3).getStringCellValue());
        }
    }

    /** 到料计划180-2223 → 180-2224：改后面的数字也要允许。 */
    @Test
    void modelCell_canChangeTrailingNumber() throws Exception {
        byte[] master = master();
        byte[] edited;
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(master))) {
            wb.getSheet(SHEET).getRow(1).getCell(3).setCellValue("到料计划180-2223");
            edited = bytes(wb);
        }
        ArrivalPlanImportService.ImportResult r1 =
                new ArrivalPlanImportService().merge(master, edited, "张三", false);
        assertTrue(r1.blockedModelEdits.isEmpty(), "追加编号允许");

        byte[] master2 = r1.bytes;
        byte[] edited2;
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(master2))) {
            wb.getSheet(SHEET).getRow(1).getCell(3).setCellValue("到料计划180-2224");
            edited2 = bytes(wb);
        }
        ArrivalPlanImportService.ImportResult r2 =
                new ArrivalPlanImportService().merge(master2, edited2, "张三", false);
        assertTrue(r2.blockedModelEdits.isEmpty(), "改后面的数字允许");
    }

    /**
     * 插行但未填机种：应报「禁止新增」，不能误报「机种格清空」。
     * （末行号未变时，行号对齐仍会逐格 diff。）
     */
    @Test
    void insertRow_emptyModel_reportsBlockedInsert_notModelClear() throws Exception {
        byte[] master = master();
        byte[] edited;
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(master))) {
            Sheet s = wb.getSheet(SHEET);
            s.shiftRows(2, s.getLastRowNum(), 1, true, true);
            // 新行：有采购和料号，机种故意留空（常见插行）
            row(s, 2, "到料", "张三", "140-1729", "", "新插的行");
            edited = bytes(wb);
        }
        ArrivalPlanRowCountChangedException ex =
                org.junit.jupiter.api.Assertions.assertThrows(
                        ArrivalPlanRowCountChangedException.class,
                        () -> new ArrivalPlanImportService().merge(master, edited, "张三", false));
        assertTrue(ex.getBlockedInserts().size() >= 1, "应报禁止新增");
        assertTrue(ex.getMessage().contains("料号140-1729"));
        assertTrue(ex.getMessage().contains("请联系管理员添加"));
        assertTrue(ex.getBlockedInserts().stream()
                .anyMatch(h -> "140-1729".equals(h.get("partNo"))
                        || ex.getMessage().contains("140-1729")),
                "应带出新行料号");
    }

    /**
     * 在已有到料行上方插空行：末行号 +1，且下移后曾误报「机种 到料计划→空」。
     */
    @Test
    void insertBlankRowAbove_shiftsDown_notModelClear() throws Exception {
        byte[] master = master();
        byte[] edited;
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(master))) {
            Sheet s = wb.getSheet(SHEET);
            s.shiftRows(1, s.getLastRowNum(), 1, true, true);
            row(s, 1, "到料", "张三", "", "", "仅插空行"); // 新机种空
            edited = bytes(wb);
        }
        ArrivalPlanRowCountChangedException ex =
                org.junit.jupiter.api.Assertions.assertThrows(
                        ArrivalPlanRowCountChangedException.class,
                        () -> new ArrivalPlanImportService().merge(master, edited, "张三", false));
        assertTrue(ex.getMessage().contains("请联系管理员添加"),
                "应是禁止新增，不是机种格：" + ex.getMessage());
        assertTrue(!ex.getMessage().contains("机种格只允许"),
                "不能误报机种格规则：" + ex.getMessage());
    }

    /** 清空机种格：拦下（否则这行下次打开就消失）。 */
    @Test
    void modelCell_cannotBeCleared() throws Exception {
        byte[] master = master();
        byte[] edited;
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(master))) {
            wb.getSheet(SHEET).getRow(1).getCell(3).setBlank();
            edited = bytes(wb);
        }
        ArrivalPlanImportService.ImportResult r =
                new ArrivalPlanImportService().merge(master, edited, "张三", false);
        assertEquals(1, r.blockedModelEdits.size(), "清空必须被拦");
    }

    /** 料号列按表头找：料号不在第 3 列时也要能定位。 */
    @Test
    void findPartCol_byHeaderNotByPosition() throws Exception {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet s = wb.createSheet("S");
            Row h = s.createRow(0);
            h.createCell(0).setCellValue("类型");
            h.createCell(1).setCellValue("采购");
            h.createCell(2).setCellValue("制程");
            h.createCell(3).setCellValue("料号");
            h.createCell(4).setCellValue("版本");
            org.apache.poi.ss.usermodel.DataFormatter fmt =
                    new org.apache.poi.ss.usermodel.DataFormatter();
            assertEquals(3, ArrivalPlanImportService.findPartCol(s, 0, fmt));
        }
    }

    /** 机种列按表头找，且不能被「机种类型」误命中。 */
    @Test
    void findModelCol_ignoresModelTypeColumn() throws Exception {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet s = wb.createSheet("S");
            Row h = s.createRow(0);
            h.createCell(0).setCellValue("机种类型（量产/RD/智禾）");
            h.createCell(1).setCellValue("机种");
            org.apache.poi.ss.usermodel.DataFormatter fmt =
                    new org.apache.poi.ss.usermodel.DataFormatter();
            assertEquals(1, ArrivalPlanImportService.findModelCol(s, 0, fmt),
                    "必须命中「机种」而不是「机种类型」");
        }
    }

    /**
     * 关键回归：ONLYOFFICE 保存后**隐藏属性被重置**，只改值不能被误判成新增行。
     *
     * <p>线上真实故障：采购只改了一个格子的值，却报「24 处新增行」并整次保存失败。
     * 原因是旧判据用「非隐藏 + 采购列空」认新增行，而 ONLYOFFICE 回传的文件里
     * 别人的行不再隐藏、采购列又被清空过 —— 于是一大片行被当成采购新增的。
     * 现在判据改成「整表最后行号」，与隐藏属性无关。</p>
     */
    @Test
    void changeValueOnly_withHiddenFlagsLost_isNotTreatedAsInsert() throws Exception {
        // 造一张「带机种列」的表，采购列在 C(2)、机种在 D(3)、料号在 B(1)
        byte[] master;
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet s = wb.createSheet(SHEET);
            Row h = s.createRow(0);
            h.createCell(0).setCellValue("类型");
            h.createCell(1).setCellValue("料号");
            h.createCell(2).setCellValue("采购");
            h.createCell(3).setCellValue("机种");
            h.createCell(4).setCellValue("备注");
            // 张三 1 行到料 + 1 行非到料（总需求）；李四 2 行
            row4(s, 1, "到料", "283-0001", "张三", "到料计划", "甲的到料行");
            row4(s, 2, "总需求", "283-0001", "张三", "", "甲的总需求行");
            row4(s, 3, "到料", "140-0002", "李四", "到料计划", "乙的行");
            row4(s, 4, "到料", "140-0003", "李四", "到料计划", "乙的第二行");
            master = bytes(wb);
        }

        // 模拟 ONLYOFFICE 回传：别人的行采购列被清空、且**隐藏属性丢失**（未 setZeroHeight）
        byte[] edited;
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(master))) {
            Sheet s = wb.getSheet(SHEET);
            // 张三只改自己那行的备注（行数完全没变）
            s.getRow(1).getCell(4).setCellValue("我改的备注");
            // 别人的行：采购列清空（个人视图本来就这样），但不设 zeroHeight
            s.getRow(3).getCell(2).setBlank();
            s.getRow(4).getCell(2).setBlank();
            edited = bytes(wb);
        }

        ArrivalPlanImportService.ImportResult r =
                new ArrivalPlanImportService().merge(master, edited, "张三", false);

        assertEquals(0, r.insertedRows, "行数没变，不能判为新增");
        assertTrue(r.blockedInserts.isEmpty(),
                "隐藏属性丢失不能导致误判新增，实际=" + r.blockedInserts);
        assertEquals(1, r.changedCells, "只改 1 格就要写入 1 格");

        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(r.bytes))) {
            Sheet s = wb.getSheet(SHEET);
            assertEquals("我改的备注", s.getRow(1).getCell(4).getStringCellValue());
            // 非到料行（总需求行）绝不能被写
            assertEquals("甲的总需求行", s.getRow(2).getCell(4).getStringCellValue(),
                    "非到料行不能被改");
        }
    }

    /** 非到料行（机种为空/总需求）即使采购改了也不写回。 */
    @Test
    void nonArrivalRow_isNeverWritten() throws Exception {
        byte[] master;
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet s = wb.createSheet(SHEET);
            Row h = s.createRow(0);
            h.createCell(0).setCellValue("类型");
            h.createCell(1).setCellValue("料号");
            h.createCell(2).setCellValue("采购");
            h.createCell(3).setCellValue("机种");
            h.createCell(4).setCellValue("备注");
            row4(s, 1, "总需求", "283-0001", "张三", "", "总需求行");
            master = bytes(wb);
        }

        byte[] edited;
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(master))) {
            // 把「机种」格改坏（不是到料计划 → 改成别的名字），
            // 这才是真正需要提示的越界改动。
            wb.getSheet(SHEET).getRow(1).getCell(3).setCellValue("停产");
            edited = bytes(wb);
        }

        // 非到料行不写、也不弹错。唯一要立刻提示的是「新增行」。
        ArrivalPlanImportService.ImportResult r =
                new ArrivalPlanImportService().merge(master, edited, "张三", false);
        assertEquals(0, r.changedCells, "非到料行不允许写");
        assertTrue(r.blockedInserts.isEmpty(), "改非到料行不是新增行");

        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(r.bytes))) {
            assertEquals("", wb.getSheet(SHEET).getRow(1).getCell(3).getStringCellValue(),
                    "非到料行的机种格原值必须保持不变");
        }
    }

    /** 同一张表里改到料行，旁边非到料行即使机种格变了，也不能挡住到料行写入。 */
    @Test
    void arrivalRow_writesByRowNumber_evenIfNeighborModelChanged() throws Exception {
        byte[] master;
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet s = wb.createSheet(SHEET);
            Row h = s.createRow(0);
            h.createCell(0).setCellValue("类型");
            h.createCell(1).setCellValue("料号");
            h.createCell(2).setCellValue("采购");
            h.createCell(3).setCellValue("机种");
            h.createCell(4).setCellValue("备注");
            row4(s, 1, "总需求", "160-2384", "张三", "PCIe7", "上一组");
            row4(s, 2, "到料", "160-2297", "张三", "到料计划160-2297", "原备注");
            master = bytes(wb);
        }
        byte[] edited;
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(master))) {
            Sheet s = wb.getSheet(SHEET);
            s.getRow(1).getCell(3).setCellValue("被改过的机种");
            s.getRow(2).getCell(4).setCellValue("U31这一格");
            edited = bytes(wb);
        }
        ArrivalPlanImportService.ImportResult r =
                new ArrivalPlanImportService().merge(master, edited, "张三", false);
        assertTrue(r.blockedInserts.isEmpty());
        assertEquals(1, r.changedCells, "只写入到料行那一格");
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(r.bytes))) {
            Sheet s = wb.getSheet(SHEET);
            assertEquals("PCIe7", s.getRow(1).getCell(3).getStringCellValue(),
                    "非到料行不写回");
            assertEquals("U31这一格", s.getRow(2).getCell(4).getStringCellValue(),
                    "到料行按行号写回主表");
        }
    }

    /** 5 列版本的行写入（含机种列）。 */
    private static void row4(Sheet s, int r, String type, String part,
                             String owner, String model, String note) {
        Row row = s.createRow(r);
        row.createCell(0).setCellValue(type);
        row.createCell(1).setCellValue(part);
        row.createCell(2).setCellValue(owner);
        row.createCell(3).setCellValue(model);
        row.createCell(4).setCellValue(note);
    }
}