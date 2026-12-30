package com.pva.mrp;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 按库存数据模板的四行表头、颜色、筛选和列折叠导出。 */
public final class MrpInvExcelExport {

    private MrpInvExcelExport() {
    }

    public static byte[] write(List<Map<String, Object>> rows) throws Exception {
        List<MrpInvColumns.Col> cols = MrpInvColumns.all();
        String[][] heads = MrpInvColumns.headerRows();
        XSSFWorkbook wb = new XSSFWorkbook();
        try {
            Sheet sheet = wb.createSheet("库存数据模板");
            sheet.setDisplayGridlines(false);
            Map<String, CellStyle> styles = new HashMap<String, CellStyle>();
            CellStyle dataStyle = dataStyle(wb);
            short[] heights = new short[] {24 * 20, (short) (15 * 20), (short) (15 * 20), (short) (65 * 20)};
            for (int r = 0; r < 4; r++) {
                Row excel = sheet.createRow(r);
                excel.setHeight(heights[r]);
                for (int c = 0; c < cols.size(); c++) {
                    Cell cell = excel.createCell(c);
                    String text = heads[r][c] == null ? "" : heads[r][c];
                    cell.setCellValue(text);
                    cell.setCellStyle(headerStyle(wb, styles, cols.get(c), r));
                    sheet.setColumnWidth(c, widthOf(cols.get(c)));
                }
            }
            mergeSame(sheet, heads[0], 0);
            applyTemplateColumnGroups(sheet);
            hideCollapsedColumns(sheet);
            int excelRow = 4;
            for (Map<String, Object> row : rows) {
                Row excel = sheet.createRow(excelRow++);
                excel.setHeight((short) (18 * 20));
                for (int c = 0; c < cols.size(); c++) {
                    Cell cell = excel.createCell(c);
                    setCell(cell, row.get(cols.get(c).key));
                    cell.setCellStyle(dataStyle);
                }
            }
            int lastRow = Math.max(3, excelRow - 1);
            sheet.setAutoFilter(new CellRangeAddress(3, lastRow, 0, cols.size() - 1));
            sheet.createFreezePane(1, 4);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            wb.write(out);
            return out.toByteArray();
        } finally {
            wb.close();
        }
    }

    private static int widthOf(MrpInvColumns.Col c) {
        if ("materialNo".equals(c.key)) {
            return 16 * 256;
        }
        if (c.plant != null) {
            return 10 * 256;
        }
        return 13 * 256;
    }

    private static void applyTemplateColumnGroups(Sheet sheet) {
        sheet.setRowSumsRight(true);
        group(sheet, 33, 38, true);
        group(sheet, 44, 54, false);
        group(sheet, 56, 80, true);
    }

    private static void group(Sheet sheet, int from, int to, boolean collapsed) {
        sheet.groupColumn(from, to);
        sheet.setColumnGroupCollapsed(from, collapsed);
    }

    private static void hideCollapsedColumns(Sheet sheet) {
        hideRange(sheet, 33, 38);
        hideRange(sheet, 56, 80);
    }

    private static void hideRange(Sheet sheet, int from, int to) {
        for (int c = from; c <= to; c++) {
            sheet.setColumnHidden(c, true);
        }
    }

    private static void mergeSame(Sheet sheet, String[] labels, int row) {
        int start = 0;
        for (int i = 1; i <= labels.length; i++) {
            boolean end = i == labels.length || !eq(labels[start], labels[i]);
            if (end) {
                if (i - start > 1 && labels[start] != null && !labels[start].isEmpty()) {
                    sheet.addMergedRegion(new CellRangeAddress(row, row, start, i - 1));
                }
                start = i;
            }
        }
    }

    private static boolean eq(String a, String b) {
        String x = a == null ? "" : a;
        String y = b == null ? "" : b;
        return x.equals(y);
    }

    private static CellStyle headerStyle(XSSFWorkbook wb, Map<String, CellStyle> cache,
            MrpInvColumns.Col col, int row) {
        String tone = MrpInvColumns.tone(col);
        String key = tone + "|" + row;
        CellStyle hit = cache.get(key);
        if (hit != null) {
            return hit;
        }
        XSSFCellStyle style = wb.createCellStyle();
        XSSFFont font = wb.createFont();
        font.setFontName("微软雅黑");
        font.setBold(true);
        font.setFontHeightInPoints((short) (row == 3 ? 9 : 10));
        byte[] fill = fillOf(tone, row);
        byte[] color = fontOf(tone, row);
        font.setColor(new XSSFColor(color, null));
        style.setFont(font);
        style.setFillForegroundColor(new XSSFColor(fill, null));
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        style.setAlignment(HorizontalAlignment.CENTER);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        style.setWrapText(true);
        applyBorder(style);
        cache.put(key, style);
        return style;
    }

    private static byte[] fillOf(String tone, int row) {
        if (row < 3) {
            if ("rd".equals(tone) || "site".equals(tone)) {
                return rgb(0xE2, 0xEF, 0xDA);
            }
            if ("block".equals(tone) || "yellow".equals(tone)) {
                return rgb(0xFF, 0xFF, 0x00);
            }
            if ("wh".equals(tone)) {
                return rgb(0xD9, 0xD9, 0xD9);
            }
            return rgb(0xDD, 0xEB, 0xF7);
        }
        if ("rd".equals(tone)) {
            return rgb(0x70, 0xAD, 0x47);
        }
        if ("opr".equals(tone) || "pic".equals(tone)) {
            return rgb(0x00, 0xB0, 0xF0);
        }
        if ("pix".equals(tone)) {
            return rgb(0x2E, 0x75, 0xB6);
        }
        if ("yellow".equals(tone)) {
            return rgb(0xFF, 0xFF, 0x00);
        }
        if ("block".equals(tone)) {
            return rgb(0xC6, 0xE0, 0xB4);
        }
        if ("site".equals(tone)) {
            return rgb(0xFF, 0xF2, 0xCC);
        }
        if ("wh".equals(tone) || "gray".equals(tone)) {
            return rgb(0xD9, 0xD9, 0xD9);
        }
        return rgb(0xBD, 0xD7, 0xEE);
    }

    private static byte[] fontOf(String tone, int row) {
        if (row == 3 && ("rd".equals(tone) || "opr".equals(tone) || "pix".equals(tone))) {
            return rgb(0xFF, 0xFF, 0x00);
        }
        if ("block".equals(tone) || "site".equals(tone) || "gray".equals(tone)) {
            return rgb(0xFF, 0x00, 0x00);
        }
        return rgb(0x00, 0x00, 0x00);
    }

    private static byte[] rgb(int r, int g, int b) {
        return new byte[] {(byte) r, (byte) g, (byte) b};
    }

    private static CellStyle dataStyle(XSSFWorkbook wb) {
        CellStyle style = wb.createCellStyle();
        Font font = wb.createFont();
        font.setFontName("微软雅黑");
        font.setFontHeightInPoints((short) 9);
        style.setFont(font);
        style.setAlignment(HorizontalAlignment.CENTER);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        applyBorder(style);
        return style;
    }

    private static void applyBorder(CellStyle style) {
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
    }

    private static void setCell(Cell cell, Object value) {
        if (value == null) {
            cell.setCellValue("");
            return;
        }
        if (value instanceof Number) {
            cell.setCellValue(((Number) value).doubleValue());
            return;
        }
        if (value instanceof BigDecimal) {
            cell.setCellValue(((BigDecimal) value).doubleValue());
            return;
        }
        cell.setCellValue(String.valueOf(value));
    }
}
