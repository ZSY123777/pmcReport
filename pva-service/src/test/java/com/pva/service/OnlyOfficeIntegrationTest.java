package com.pva.service;

import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ONLYOFFICE 接入回归测试，守住三条底线：
 * 1) 个人视图只隐藏+清空别人行，行号不变、行折叠/列折叠不丢；
 * 2) 回写只改自己那几行，别人的数据不被清空；
 * 3) 签名 token 能挡越权（换 id、改载荷、过期都失效）。
 */
class OnlyOfficeIntegrationTest {

    /** 造两 sheet 测试表：第 1 行表头（C 列=采购），4 行数据，含行/列折叠与底色。 */
    private static byte[] sample() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            for (String name : new String[]{"SheetA", "SheetB"}) {
                Sheet s = wb.createSheet(name);
                Row h = s.createRow(0);
                h.createCell(0).setCellValue("项目");
                h.createCell(1).setCellValue("料号");
                h.createCell(2).setCellValue("采购");
                h.createCell(3).setCellValue("数量");

                CellStyle yellow = wb.createCellStyle();
                yellow.setFillForegroundColor(IndexedColors.YELLOW.getIndex());
                yellow.setFillPattern(FillPatternType.SOLID_FOREGROUND);

                String[][] rows = {
                        {"P1", "A-1", "张三", "10"},
                        {"P2", "A-2", "李四", "20"},
                        {"P3", "A-3", "张三", "30"},
                        {"P4", "A-4", "王五", "40"},
                };
                for (int i = 0; i < rows.length; i++) {
                    Row r = s.createRow(i + 1);
                    for (int c = 0; c < 4; c++) {
                        r.createCell(c).setCellValue(rows[i][c]);
                        r.getCell(c).setCellStyle(yellow);
                    }
                }
                // 行折叠：第 2~3 行归到第 1 层（POI 5.x 通过底层 CTRow 设置）
                ((org.apache.poi.xssf.usermodel.XSSFRow) s.getRow(2)).getCTRow().setOutlineLevel((short) 1);
                ((org.apache.poi.xssf.usermodel.XSSFRow) s.getRow(3)).getCTRow().setOutlineLevel((short) 1);
                // 列折叠：D 列（通过底层 CTCol 设置）
                org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCol ctCol =
                        ((org.apache.poi.xssf.usermodel.XSSFSheet) s).getCTWorksheet()
                                .getColsArray(0).addNewCol();
                ctCol.setMin(4);
                ctCol.setMax(4);
                ctCol.setOutlineLevel((short) 1);
                ctCol.setWidth(12);
                s.addMergedRegion(new org.apache.poi.ss.util.CellRangeAddress(1, 2, 0, 0));
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            wb.write(out);
            return out.toByteArray();
        }
    }

    private static String cellText(org.apache.poi.ss.usermodel.Cell c) {
        if (c == null) {
            return "";
        }
        return new org.apache.poi.ss.usermodel.DataFormatter().formatCellValue(c).trim();
    }

    @Test
    public void 个人视图保留行号与折叠且看不到别人的数据() throws Exception {
        byte[] src = sample();
        ArrivalPlanEditorPrepService.Prep p =
                new ArrivalPlanEditorPrepService().prepare(src, "张三", false);

        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(p.data))) {
            Sheet s = wb.getSheet("SheetA");
            // 行数不变：保证行号与 Excel 完全一致，回写无需映射
            assertEquals(4, s.getLastRowNum(), "行数必须保持不变（不能删行）");

            // 本人行内容原样保留
            assertEquals("张三", s.getRow(1).getCell(2).getStringCellValue(), "本人行采购名");
            assertEquals("A-1", s.getRow(1).getCell(1).getStringCellValue(), "本人行料号");
            assertEquals("张三", s.getRow(3).getCell(2).getStringCellValue(), "第二行本人数据");

            // 别人的行被隐藏 + 内容清空
            assertTrue(s.getRow(2).getZeroHeight(), "李四的行应被隐藏");
            assertEquals("", cellText(s.getRow(2).getCell(2)), "李四的名称必须被清空");

            // 样式仍在
            assertNotNull(s.getRow(2).getCell(1).getCellStyle(), "样式必须保留");

            // 折叠不丢：行折叠看底层 CTRow 的 outlineLevel
            assertEquals(1, ((org.apache.poi.xssf.usermodel.XSSFRow) s.getRow(2))
                    .getCTRow().getOutlineLevel(), "行折叠层级必须保留");
            // 列折叠看底层 CTCol 的 outlineLevel
            int colOutline = 0;
            org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCols cols =
                    ((org.apache.poi.xssf.usermodel.XSSFSheet) s).getCTWorksheet().getColsArray(0);
            for (org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCol c : cols.getColArray()) {
                if (c.getMin() <= 4 && c.getMax() >= 4) {
                    colOutline = c.getOutlineLevel();
                }
            }
            assertEquals(1, colOutline, "列折叠层级必须保留");

            assertEquals(Integer.valueOf(2), p.visibleRows.get("SheetA"), "可见行数");
            assertEquals(Integer.valueOf(2), p.hiddenRows.get("SheetA"), "隐藏行数");
        }
    }

    @Test
    public void 回写只改自己的行不动别人数据() throws Exception {
        byte[] main = sample();
        byte[] personal = new ArrivalPlanEditorPrepService().prepare(main, "张三", false).data;

        // 模拟张三把第 1 行数量 10 改成 99
        byte[] edited;
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(personal))) {
            wb.getSheet("SheetA").getRow(1).getCell(3).setCellValue("99");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            wb.write(out);
            edited = out.toByteArray();
        }

        ArrivalPlanEditorMergeService.MergeResult mr =
                new ArrivalPlanEditorMergeService().merge(main, edited, "张三");
        assertTrue(mr.written > 0, "应写入至少 1 个单元格");

        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(mr.bytes))) {
            Sheet s = wb.getSheet("SheetA");
            assertEquals("99", cellText(s.getRow(1).getCell(3)), "自己的改动要生效");
            // 最关键：别人的数据不能因为「个人视图里被清空」而丢失
            assertEquals("李四", s.getRow(2).getCell(2).getStringCellValue(), "别人行采购名不能丢");
            assertEquals("A-2", s.getRow(2).getCell(1).getStringCellValue(), "别人行料号不能丢");
            assertEquals("王五", s.getRow(4).getCell(2).getStringCellValue(), "第四行不能丢");
            assertFalse(s.getRow(2).getZeroHeight(), "主文件的别人行不应被隐藏");
        }
    }

    @Test
    public void 管理员看全部行不隐藏任何人() throws Exception {
        byte[] src = sample();
        ArrivalPlanEditorPrepService.Prep p =
                new ArrivalPlanEditorPrepService().prepare(src, "赵永晓", true);
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(p.data))) {
            Sheet s = wb.getSheet("SheetA");
            for (int r = 1; r <= 4; r++) {
                assertFalse(s.getRow(r).getZeroHeight(), "管理员视图不应隐藏任何行 r=" + r);
            }
            assertEquals("李四", s.getRow(2).getCell(2).getStringCellValue(), "管理员能看到全部");
        }
    }

    @Test
    public void 签名令牌能挡住越权与过期() {
        OnlyOfficeTokenService tokens = new OnlyOfficeTokenService();
        String id = "0123456789abcdef0123456789abcdef";
        String token = tokens.sign(id, "张三", tokens.nextExpiry());

        assertEquals("张三", tokens.verify(token, id), "正常校验应通过");
        assertNull(tokens.verify(token, "ffffffffffffffffffffffffffffffff"), "换存档 id 必须失效");
        assertNull(tokens.verify("", id), "空 token 必须失效");
        assertNull(tokens.verify(token + "x", id), "篡改签名必须失效");

        String expired = tokens.sign(id, "张三", System.currentTimeMillis() - 1000);
        assertNull(tokens.verify(expired, id), "过期 token 必须失效");

        // 把用户名那段的 base64 改掉，签名就对不上
        String payload = token.split("\\.")[0];
        String forgedPayload = payload.replace(payload.split("\\|")[1], "YWJj");
        String forged = forgedPayload + "." + token.split("\\.")[1];
        assertNull(tokens.verify(forged, id), "篡改载荷必须失效");
    }
}