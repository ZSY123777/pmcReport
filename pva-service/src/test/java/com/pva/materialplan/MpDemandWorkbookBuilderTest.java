package com.pva.materialplan;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 整包导出（多 Sheet）单测：确认版式对齐参考文件 RD物料总需求--2026.xlsx。
 */
class MpDemandWorkbookBuilderTest {

    @Test
    void writesAllMainSheetsInReferenceOrder() {
        MpDemandWorkbookBuilder b = new MpDemandWorkbookBuilder();
        b.writeHeader4Sheet(MpDemandExportSheets.DEMAND, headers("辅助列", "机种"),
                rows("a", "b"), Arrays.asList(Integer.valueOf(3), Integer.valueOf(3)), null);
        b.writeHeader4Sheet(MpDemandExportSheets.PCBA, MpDemandExportSheets.PCBA_FIXED,
                new ArrayList<String[]>(), null, null);
        b.writeHeader4Sheet(MpDemandExportSheets.INVENTORY, MpDemandExportSheets.INVENTORY_FIXED,
                new ArrayList<String[]>(), null, null);
        b.writeHeader4Sheet(MpDemandExportSheets.PIC_DEMAND, MpDemandExportSheets.PIC_DEMAND_FIXED,
                new ArrayList<String[]>(), null, null);
        b.writeHeader4Sheet(MpDemandExportSheets.PIVOT_DP2, headers("说明"),
                new ArrayList<String[]>(), null, null);
        b.writeHeader4Sheet(MpDemandExportSheets.PIVOT_DP1, headers("说明"),
                new ArrayList<String[]>(), null, null);
        b.writeHeader4Sheet(MpDemandExportSheets.BOM_DEMAND, MpDemandExportSheets.BOM_DEMAND_FIXED,
                new ArrayList<String[]>(), null, null);
        b.writeHeader4Sheet(MpDemandExportSheets.ALT_GROUP, MpDemandExportSheets.ALT_GROUP_FIXED,
                new ArrayList<String[]>(), null, null);
        b.writeHeader4Sheet(MpDemandExportSheets.PROCESS, MpDemandExportSheets.PROCESS_FIXED,
                new ArrayList<String[]>(), null, null);

        SXSSFWorkbook wb = b.workbook();
        assertEquals(9, wb.getNumberOfSheets(), "9 张主要 Sheet 都要在");
        for (int i = 0; i < MpDemandExportSheets.ORDER.size(); i++) {
            assertEquals(MpDemandExportSheets.ORDER.get(i), wb.getSheetName(i), "Sheet 顺序");
        }
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            String n = wb.getSheetName(i);
            assertTrue(!"Sheet1".equals(n) && !"Sheet2".equals(n) && !"Sheet3".equals(n),
                    "不应包含临时 Sheet: " + n);
        }
    }

    @Test
    void headerIsOnRow4AndDataStartsRow5() {
        MpDemandWorkbookBuilder b = new MpDemandWorkbookBuilder();
        b.writeHeader4Sheet(MpDemandExportSheets.DEMAND, headers("辅助列", "机种"),
                rows("a|X", "b|Y"), null, null);
        Sheet sh = b.workbook().getSheet(MpDemandExportSheets.DEMAND);

        // 参考文件：第 4 行才是表头
        assertEquals("辅助列", sh.getRow(3).getCell(0).getStringCellValue(), "表头在第 4 行");
        assertEquals("机种", sh.getRow(3).getCell(1).getStringCellValue());
        // 第 5 行起才是数据
        assertNotNull(sh.getRow(4), "数据从第 5 行开始");
        assertEquals("a|X", sh.getRow(4).getCell(0).getStringCellValue());
    }

    @Test
    void headerUsesReferenceGreenFillWhiteBoldYahei9() {
        MpDemandWorkbookBuilder b = new MpDemandWorkbookBuilder();
        b.writeHeader4Sheet(MpDemandExportSheets.DEMAND, headers("辅助列", "机种"),
                rows("a", "b"), null, null);
        Sheet sh = b.workbook().getSheet(MpDemandExportSheets.DEMAND);

        XSSFCellStyle hdr = (XSSFCellStyle) sh.getRow(3).getCell(0).getCellStyle();
        assertEquals("196B5B", hdr.getFillForegroundXSSFColor().getARGBHex().substring(2),
                "表头底色 = 参考文件的深墨绿");
        assertEquals(FillPatternType.SOLID_FOREGROUND, hdr.getFillPattern());
        XSSFFont f = (XSSFFont) b.workbook().getFontAt(hdr.getFontIndex());
        assertEquals("微软雅黑", f.getFontName());
        assertEquals(9, f.getFontHeightInPoints());
        assertTrue(f.getBold(), "表头粗体");
        assertEquals("FFFFFFFF", f.getXSSFColor().getARGBHex(), "表头白字");
    }

    @Test
    void groupInnerDashedOuterMedium() {
        MpDemandWorkbookBuilder b = new MpDemandWorkbookBuilder();
        // 两组，每组 3 行
        b.writeHeader4Sheet(MpDemandExportSheets.DEMAND, headers("辅助列", "机种"),
                rows("r1", "r2", "r3", "r4", "r5", "r6"),
                Arrays.asList(Integer.valueOf(3), Integer.valueOf(3)), null);
        Sheet sh = b.workbook().getSheet(MpDemandExportSheets.DEMAND);

        // 数据从第 5 行起（0-based 4）
        XSSFCellStyle row1 = (XSSFCellStyle) sh.getRow(4).getCell(1).getCellStyle();
        XSSFCellStyle row2 = (XSSFCellStyle) sh.getRow(5).getCell(1).getCellStyle();
        XSSFCellStyle row3 = (XSSFCellStyle) sh.getRow(6).getCell(1).getCellStyle();
        XSSFCellStyle row4 = (XSSFCellStyle) sh.getRow(7).getCell(1).getCellStyle();

        assertEquals(BorderStyle.MEDIUM, row1.getBorderTop(), "组首行顶边 = 粗实线");
        assertEquals(BorderStyle.DASHED, row1.getBorderBottom(), "组内行底边 = 细虚线");
        assertEquals(BorderStyle.DASHED, row2.getBorderBottom(), "组内行底边 = 细虚线");
        assertEquals(BorderStyle.MEDIUM, row3.getBorderBottom(), "组末行底边 = 粗实线");
        assertEquals(BorderStyle.MEDIUM, row4.getBorderTop(), "下一组首行顶边 = 粗实线");
    }

    // ------------------------------------------------------------------ 造数

    private static String[][] headers(String... labels) {
        String[][] out = new String[labels.length][];
        for (int i = 0; i < labels.length; i++) {
            out[i] = new String[]{"c" + i, labels[i]};
        }
        return out;
    }

    private static List<String[]> rows(String... values) {
        List<String[]> out = new ArrayList<String[]>();
        for (String v : values) {
            out.add(new String[]{v, v});
        }
        return out;
    }
}