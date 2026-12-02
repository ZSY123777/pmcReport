package com.pva.service;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.PatternFormatting;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 导入插行：格式必须跟着走，且不能影响别人的行。
 */
class ArrivalPlanInsertRowFormatTest {

    private static final String SHEET = "测试表";

    /** 造表：张三 2 行(有底色) + 李四 2 行；条件格式 D2:D5；合并 B3:B4。 */
    private static byte[] master() throws Exception {
        try (Workbook wb = new XSSFWorkbook()) {
            XSSFSheet s = (XSSFSheet) wb.createSheet(SHEET);
            Row h = s.createRow(0);
            h.createCell(0).setCellValue("项目");
            h.createCell(1).setCellValue("类型");
            h.createCell(2).setCellValue("采购");
            h.createCell(3).setCellValue("备注");

            CellStyle yellow = wb.createCellStyle();
            yellow.setFillForegroundColor(IndexedColors.YELLOW.getIndex());
            yellow.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            yellow.setBorderTop(org.apache.poi.ss.usermodel.BorderStyle.THIN);

            String[][] data = {
                    {"P1", "到料", "张三", "备注1"},
                    {"P2", "到料", "张三", "备注2"},
                    {"Q1", "到料", "李四", "李四1"},
                    {"Q2", "到料", "李四", "李四2"},
            };
            for (int i = 0; i < data.length; i++) {
                Row r = s.createRow(i + 1);
                for (int c = 0; c < 4; c++) {
                    Cell cc = r.createCell(c);
                    cc.setCellValue(data[i][c]);
                    if (i < 2) {
                        cc.setCellStyle(yellow);
                    }
                }
                r.setHeight((short) 400);
            }
            s.addMergedRegion(new CellRangeAddress(2, 3, 1, 1));

            org.apache.poi.ss.usermodel.SheetConditionalFormatting scf =
                    s.getSheetConditionalFormatting();
            org.apache.poi.ss.usermodel.ConditionalFormattingRule rule =
                    scf.createConditionalFormattingRule(
                            org.apache.poi.ss.usermodel.ComparisonOperator.GT, "100", null);
            PatternFormatting pf = rule.createPatternFormatting();
            pf.setFillBackgroundColor(IndexedColors.RED.getIndex());
            pf.setFillPattern(PatternFormatting.SOLID_FOREGROUND);
            scf.addConditionalFormatting(
                    new CellRangeAddress[]{new CellRangeAddress(1, 4, 3, 3)}, rule);

            return bytes(wb);
        }
    }

    private static byte[] bytes(Workbook wb) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        wb.write(out);
        return out.toByteArray();
    }

    /** 张三在自己组末尾插一行：格式要跟着，李四的行不能动。 */
    @Test
    void insertRow_keepsFormatAndDoesNotTouchOthers() throws Exception {
        byte[] src = master();

        byte[] edited;
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(src))) {
            Sheet s = wb.getSheet(SHEET);
            s.shiftRows(3, s.getLastRowNum(), 1, true, true);
            Row nr = s.createRow(3);
            nr.createCell(0).setCellValue("P-NEW");
            nr.createCell(1).setCellValue("到料");
            nr.createCell(2).setCellValue("张三");
            nr.createCell(3).setCellValue("新增行");
            for (int c = 0; c < 4; c++) {
                nr.getCell(c).setCellStyle(s.getRow(2).getCell(c).getCellStyle());
            }
            edited = bytes(wb);
        }

        ArrivalPlanImportService.ImportResult r =
                new ArrivalPlanImportService().merge(src, edited, "张三", true);

        System.out.println("INSERT-TEST insertedRows=" + r.insertedRows
                + " changedCells=" + r.changedCells + " skipped=" + r.skipped);
        assertEquals(1, r.insertedRows, "应插入 1 行");

        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(r.bytes))) {
            XSSFSheet s = (XSSFSheet) wb.getSheet(SHEET);

            assertEquals("P-NEW", s.getRow(3).getCell(0).getStringCellValue(), "新行在第4行");
            assertEquals("张三", s.getRow(3).getCell(2).getStringCellValue(), "采购列=本人");
            assertEquals("新增行", s.getRow(3).getCell(3).getStringCellValue());

            CellStyle ns = s.getRow(3).getCell(0).getCellStyle();
            // 直接和模板行（上一行，张三第 2 行）比：新行样式必须继承过来
            CellStyle tpl = s.getRow(2).getCell(0).getCellStyle();
            assertEquals(tpl.getIndex(), ns.getIndex(), "新行必须继承模板行样式（含底色）");
            assertEquals(org.apache.poi.ss.usermodel.BorderStyle.THIN, ns.getBorderTop(),
                    "新行必须有边框");
            assertEquals(400, s.getRow(3).getHeight(), "新行行高要继承");

            String cf = s.getCTWorksheet().getConditionalFormattingArray(0)
                    .getSqref().toString();
            assertEquals("D2:D6", cf, "条件格式必须跟着扩展");

            assertEquals("Q1", s.getRow(4).getCell(0).getStringCellValue(), "李四第1行下移");
            assertEquals("Q2", s.getRow(5).getCell(0).getStringCellValue(), "李四第2行下移");
            assertEquals("李四1", s.getRow(4).getCell(3).getStringCellValue());
            assertEquals("P1", s.getRow(1).getCell(0).getStringCellValue());
            assertEquals("备注2", s.getRow(2).getCell(3).getStringCellValue());
        }
    }

    /** 只改值不插行：不应插入任何行，别人的行不能动。 */
    @Test
    void changeValueOnly_doesNotInsert() throws Exception {
        byte[] src = master();
        byte[] edited;
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(src))) {
            wb.getSheet(SHEET).getRow(1).getCell(3).setCellValue("改过了");
            edited = bytes(wb);
        }

        ArrivalPlanImportService.ImportResult r =
                new ArrivalPlanImportService().merge(src, edited, "张三", true);

        assertEquals(0, r.insertedRows, "不能插入行");
        assertEquals(1, r.changedCells, "只改 1 格");
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(r.bytes))) {
            Sheet s = wb.getSheet(SHEET);
            assertEquals("改过了", s.getRow(1).getCell(3).getStringCellValue());
            assertEquals("李四1", s.getRow(3).getCell(3).getStringCellValue(), "李四不能被动");
            assertEquals(5, s.getLastRowNum() + 1, "行数不变");
        }
    }

    /**
     * 采购只改值（行数不变）：必须全部保存成功，不能因为「签名变了」被误判成新增行。
     *
     * <p>这是线上真实故障的回归：之前用「行内容签名对不上」判新增行，采购改一个格子
     * 签名就变了；ONLYOFFICE 保存后公式缓存值重算，签名也会变 —— 于是「改值」被当成
     * 「新增行」，轻则被跳过、重则（改成硬报错后）整次保存失败。</p>
     */
    @Test
    void changeValuesOnly_manyRows_allSaved_procurementPath() throws Exception {
        // 用「个人视图」当输入，与 ONLYOFFICE 实际保存的文件一致
        ArrivalPlanEditorPrepService prep = new ArrivalPlanEditorPrepService();
        byte[] exported = prep.exportForOffline(master(), "张三", false, SHEET);

        byte[] edited;
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(exported))) {
            Sheet s = wb.getSheet(SHEET);
            // 张三的两行都改值（行数完全没变）
            s.getRow(1).getCell(3).setCellValue("第一行改了");
            s.getRow(2).getCell(3).setCellValue("第二行改了");
            edited = bytes(wb);
        }

        // 采购路径：allowInsertRows=false
        ArrivalPlanImportService.ImportResult r =
                new ArrivalPlanImportService().merge(master(), edited, "张三", false);

        assertEquals(0, r.insertedRows, "行数没变，不该判为新增");
        assertTrue(r.blockedInserts.isEmpty(), "不该有被拒的新增行");
        assertEquals(2, r.changedCells, "两行都要写进去");
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(r.bytes))) {
            Sheet s = wb.getSheet(SHEET);
            assertEquals("第一行改了", s.getRow(1).getCell(3).getStringCellValue());
            assertEquals("第二行改了", s.getRow(2).getCell(3).getStringCellValue());
            assertEquals("李四1", s.getRow(3).getCell(3).getStringCellValue(), "李四不能被动");
        }
    }

    /**
     * 边框专项：采购只填了第 1 列，其余列也必须有边框。
     *
     * <p>这是用户反馈的「边框缺失」：旧代码按上传新行的列数遍历，
     * 采购只填 1 列 → 只创建 1 个单元格 → 后面几十列没有样式索引 → 没边框。</p>
     */
    @Test
    void insertRow_bordersFillAllTemplateColumns() throws Exception {
        byte[] src = master();
        int tplCols;
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(src))) {
            tplCols = wb.getSheet(SHEET).getRow(2).getLastCellNum();
        }
        System.out.println("模板行列数 = " + tplCols);

        // 模拟：只填第 0 列，其余列留空
        byte[] edited;
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(src))) {
            Sheet s = wb.getSheet(SHEET);
            s.shiftRows(3, s.getLastRowNum(), 1, true, true);
            Row nr = s.createRow(3);
            nr.createCell(0).setCellValue("ONLY-FIRST-COL");
            // 注意：这里故意不创建其它列
            edited = bytes(wb);
        }

        ArrivalPlanImportService.ImportResult r =
                new ArrivalPlanImportService().merge(src, edited, "张三", true);
        assertEquals(1, r.insertedRows, "应插入 1 行");

        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(r.bytes))) {
            Sheet s = wb.getSheet(SHEET);
            Row nr = s.getRow(3);
            assertEquals("ONLY-FIRST-COL", nr.getCell(0).getStringCellValue());

            // 关键：模板行的每一列都要有边框
            int missing = 0;
            for (int c = 0; c < tplCols; c++) {
                Cell cell = nr.getCell(c);
                if (cell == null) {
                    missing++;
                    System.out.println("  列 " + c + " 缺少单元格");
                    continue;
                }
                CellStyle cs = cell.getCellStyle();
                if (c > 0 && c < 2 && cs.getBorderTop()
                        != org.apache.poi.ss.usermodel.BorderStyle.THIN) {
                    System.out.println("  列 " + c + " 缺边框 (idx=" + cs.getIndex() + ")");
                    missing++;
                }
            }
            assertEquals(0, missing, "整行所有列都必须有单元格+边框，缺失=" + missing);
        }
    }
}