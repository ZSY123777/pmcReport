package com.pva.service;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * ONLYOFFICE 在线保存的合并：必须支持「插入行」，且绝不能覆盖别人的行。
 *
 * <p>这是回归测试 —— 之前 {@code ArrivalPlanEditorMergeService} 自己实现了
 * 一份「按行号硬拷」的合并，采购插行后整组向下覆盖，最后一行数据直接丢失。
 * 现已委托给 {@link ArrivalPlanImportService}，本测试锁住行为。</p>
 */
class ArrivalPlanEditorMergeServiceTest {

    /** 主表：表头第 0 行，C 列(2)采购。张三 2 行、李四 1 行、张三再 1 行。 */
    private static byte[] master() throws Exception {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet s = wb.createSheet("测试表");
            Row h = s.createRow(0);
            h.createCell(0).setCellValue("项目");
            h.createCell(1).setCellValue("类型");
            h.createCell(2).setCellValue("采购");
            h.createCell(3).setCellValue("备注");

            row(s, 1, "P0", "到料", "张三", "张三0");
            row(s, 2, "P1", "到料", "张三", "张三1");
            row(s, 3, "P2", "到料", "李四", "李四0");
            row(s, 4, "P3", "到料", "张三", "张三3");
            return bytes(wb);
        }
    }

    private static void row(Sheet s, int r, String a, String b, String owner, String note) {
        Row row = s.createRow(r);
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

    private static ArrivalPlanEditorMergeService service() {
        return new ArrivalPlanEditorMergeService(new ArrivalPlanImportService());
    }

    /** 只改自己一行的值：正常写入，别人的行不动。 */
    @Test
    void merge_updatesOwnRowOnly() throws Exception {
        byte[] main = master();
        byte[] edited;
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(main))) {
            wb.getSheet("测试表").getRow(1).getCell(3).setCellValue("张三改过");
            edited = bytes(wb);
        }

        ArrivalPlanEditorMergeService.MergeResult r =
                service().merge(main, edited, "Eva 张三");

        assertEquals(1, r.written, "只写 1 格");
        assertEquals(0, r.insertedRows, "没有新增行");
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(r.bytes))) {
            Sheet s = wb.getSheet("测试表");
            assertEquals("张三改过", s.getRow(1).getCell(3).getStringCellValue());
            assertEquals("李四0", s.getRow(3).getCell(3).getStringCellValue(), "李四的行不能动");
            assertEquals("张三3", s.getRow(4).getCell(3).getStringCellValue());
        }
    }

    /**
     * 核心回归：**管理员**在自己那组插一行，后面的行必须下移，绝不能覆盖。
     *
     * <p>业务规则：只有管理员/上传人能新增到料行，采购不能（采购侧由
     * {@link ArrivalPlanProcurementRestrictTest} 覆盖）。</p>
     */
    @Test
    void merge_insertsRowAndShiftsDownWithoutOverwriting() throws Exception {
        byte[] main = master();
        // 模拟编辑器里：在第 2 行（张三1）下面插一行新的张三行
        byte[] edited;
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(main))) {
            Sheet s = wb.getSheet("测试表");
            s.shiftRows(3, s.getLastRowNum(), 1, true, false);
            row(s, 3, "P-NEW", "到料", "张三", "张三新增");
            edited = bytes(wb);
        }

        // allowInsertRows=true 表示管理员路径
        ArrivalPlanEditorMergeService.MergeResult r =
                service().merge(main, edited, "张三", true);

        assertEquals(1, r.insertedRows, "应识别出 1 个新增行");
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(r.bytes))) {
            Sheet s = wb.getSheet("测试表");
            // 新增行插在第 3 行，采购列必须是本人
            assertEquals("P-NEW", s.getRow(3).getCell(0).getStringCellValue(), "新增行位置");
            assertEquals("张三", s.getRow(3).getCell(2).getStringCellValue(), "采购列=本人");
            // 关键断言：原来的李四行被推到第 4 行，内容必须完好
            assertEquals("P2", s.getRow(4).getCell(0).getStringCellValue(), "李四行应下移");
            assertEquals("李四", s.getRow(4).getCell(2).getStringCellValue());
            assertEquals("李四0", s.getRow(4).getCell(3).getStringCellValue(), "李四内容不能被覆盖");
            // 张三最后一行被推到第 5 行，也不能丢
            assertEquals("P3", s.getRow(5).getCell(0).getStringCellValue(), "末行不能丢");
            assertEquals("张三3", s.getRow(5).getCell(3).getStringCellValue());
        }
    }

    /** 试图改别人的行：必须跳过。 */
    @Test
    void merge_ignoresOtherOwnersRow() throws Exception {
        byte[] main = master();
        byte[] edited;
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(main))) {
            wb.getSheet("测试表").getRow(3).getCell(3).setCellValue("张三越权改李四");
            edited = bytes(wb);
        }

        ArrivalPlanEditorMergeService.MergeResult r =
                service().merge(main, edited, "张三");

        assertEquals(0, r.written, "不能改别人的行");
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(r.bytes))) {
            assertEquals("李四0", wb.getSheet("测试表").getRow(3).getCell(3).getStringCellValue());
        }
    }
}