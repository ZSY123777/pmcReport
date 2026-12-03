package com.pva.materialplan;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 「光学投产汇总」整包导出：按参考文件 {@code RD物料总需求--2026.xlsx} 的版式铺多张 Sheet。
 *
 * <p>版式要点：</p>
 * <ul>
 *   <li>表头在第 <b>4</b> 行（前 3 行是说明/辅助/日期序号），数据从第 <b>5</b> 行起；</li>
 *   <li>表头：深墨绿 {@code 196B5B} 底 + 白色粗体微软雅黑 9pt；</li>
 *   <li>数据行：微软雅黑 9pt、居中、浅灰细边框；</li>
 *   <li><b>组内细虚线、组间粗实线</b>：同一「机种+项目号」为一组。</li>
 * </ul>
 */
final class MpDemandWorkbookBuilder {

    /** 组内行间：细虚线。 */
    static final BorderStyle INNER_STYLE = BorderStyle.DASHED;
    /** 组间：粗实线。 */
    static final BorderStyle GROUP_STYLE = BorderStyle.MEDIUM;

    private final SXSSFWorkbook wb;
    private final Styles styles;
    private final Map<String, CellStyle> styleCache = new HashMap<String, CellStyle>();

    MpDemandWorkbookBuilder() {
        this.wb = new SXSSFWorkbook(300);
        this.wb.setCompressTempFiles(true);
        this.styles = new Styles(wb);
    }

    Styles styles() {
        return styles;
    }

    SXSSFWorkbook workbook() {
        return wb;
    }

    /**
     * 按参考文件版式写一张 Sheet：第 1~3 行说明区，第 4 行表头，第 5 行起数据。
     *
     * @param headers    表头（第 4 行），从第 0 列开始
     * @param rows       数据行（String[]，按 headers 顺序）
     * @param groupSizes 每组行数（每组 3 行 → [3,3,3,...]）；null 不画分组线
     * @param notes      第 1~3 行说明文字（可为 null）
     */
    Sheet writeHeader4Sheet(String sheetName, String[][] headers, List<String[]> rows,
                            List<Integer> groupSizes, List<String[]> notes) {
        Sheet sheet = wb.createSheet(sheetName);
        int cols = headers.length;

        // 第 1~3 行：说明区（白底、无边框）
        for (int r = 0; r < 3; r++) {
            Row noteRow = sheet.createRow(r);
            noteRow.setHeightInPoints(18);
            String[] cells = notes != null && r < notes.size() ? notes.get(r) : null;
            for (int c = 0; c < cols; c++) {
                Cell cell = noteRow.createCell(c);
                if (cells != null && c < cells.length && cells[c] != null && !cells[c].isEmpty()) {
                    cell.setCellValue(cells[c]);
                    cell.setCellStyle(styles.note);
                } else {
                    cell.setCellStyle(styles.blank);
                }
            }
        }

        // 第 4 行：表头
        int headerRow0 = MpDemandExportSheets.DEMAND_HEADER_ROW - 1;
        Row headerRow = sheet.createRow(headerRow0);
        headerRow.setHeightInPoints(22);
        for (int c = 0; c < cols; c++) {
            Cell cell = headerRow.createCell(c);
            cell.setCellValue(headers[c][1]);
            cell.setCellStyle(styles.header);
        }

        // 第 5 行起：数据（组内虚线、组间粗线）
        int data0 = MpDemandExportSheets.DEMAND_FIRST_DATA_ROW - 1;
        int total = rows == null ? 0 : rows.size();
        boolean[] isGroupEnd = new boolean[total];
        boolean[] isGroupStart = new boolean[total];
        if (groupSizes != null && !groupSizes.isEmpty()) {
            int at = 0;
            for (Integer size : groupSizes) {
                int n = size == null ? 0 : size.intValue();
                if (n <= 0 || at >= total) {
                    continue;
                }
                isGroupStart[at] = true;
                int end = Math.min(at + n - 1, total - 1);
                isGroupEnd[end] = true;
                at = end + 1;
            }
        }

        for (int i = 0; i < total; i++) {
            Row line = sheet.createRow(data0 + i);
            line.setHeightInPoints(18);
            String[] values = rows.get(i);
            boolean gEnd = isGroupEnd[i];
            for (int c = 0; c < cols; c++) {
                Cell cell = line.createCell(c);
                String v = values != null && c < values.length ? values[c] : null;
                BigDecimal num = decimalOf(v);
                if (num != null) {
                    cell.setCellValue(num.doubleValue());
                    cell.setCellStyle(dataStyle(styles.qtyBase, isGroupStart[i], gEnd, true));
                } else {
                    cell.setCellValue(v == null ? "" : v);
                    cell.setCellStyle(dataStyle(styles.textBase, isGroupStart[i], gEnd, false));
                }
            }
        }

        sheet.createFreezePane(Math.min(2, cols), data0);
        for (int c = 0; c < cols; c++) {
            sheet.setColumnWidth(c, Math.min(widthOf(headers[c][1]), 40) * 256);
        }
        return sheet;
    }

    /** 取/建「组内虚线 + 组间粗线」组合样式（同组合复用，避免样式表爆掉）。 */
    private CellStyle dataStyle(CellStyle base, boolean groupStart, boolean groupEnd, boolean numeric) {
        String key = (numeric ? "n" : "t") + (groupStart ? "T" : "") + (groupEnd ? "B" : "");
        CellStyle cached = styleCache.get(key);
        if (cached != null) {
            return cached;
        }
        CellStyle s = wb.createCellStyle();
        s.cloneStyleFrom(base);
        if (s instanceof XSSFCellStyle) {
            XSSFCellStyle xs = (XSSFCellStyle) s;
            xs.setBorderTop(groupStart ? GROUP_STYLE : INNER_STYLE);
            xs.setTopBorderColor(new XSSFColor(hexToBytes(
                    groupStart ? Styles.GROUP_LINE_RGB : Styles.INNER_LINE_RGB), null));
            xs.setBorderBottom(groupEnd ? GROUP_STYLE : INNER_STYLE);
            xs.setBottomBorderColor(new XSSFColor(hexToBytes(
                    groupEnd ? Styles.GROUP_LINE_RGB : Styles.INNER_LINE_RGB), null));
        }
        styleCache.put(key, s);
        return s;
    }

    static byte[] hexToBytes(String argb) {
        String rgb = argb != null && argb.length() == 8 ? argb.substring(2) : argb;
        if (rgb == null || rgb.length() != 6) {
            return new byte[]{(byte) 0xFF, (byte) 0xFF, (byte) 0xFF};
        }
        return new byte[]{
                (byte) Integer.parseInt(rgb.substring(0, 2), 16),
                (byte) Integer.parseInt(rgb.substring(2, 4), 16),
                (byte) Integer.parseInt(rgb.substring(4, 6), 16)};
    }

    /** 估算列宽（中文按 2 个字符宽）。 */
    static int widthOf(String text) {
        if (text == null) {
            return 10;
        }
        int w = 0;
        for (int i = 0; i < text.length(); i++) {
            w += text.charAt(i) > 0x2E80 ? 2 : 1;
        }
        return Math.max(w + 2, 10);
    }

    byte[] toBytes() throws Exception {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            wb.write(out);
            wb.dispose();
            return out.toByteArray();
        }
    }

    // ------------------------------------------------------------------ 样式

    /** 全套样式（对齐参考文件 RD物料总需求--2026.xlsx）。 */
    static final class Styles {
        /** 表头底色：深墨绿。 */
        static final String HDR_BG = "196B5B";
        /** 组间粗实线。 */
        static final String GROUP_LINE_RGB = "000000";
        /** 组内细虚线。 */
        static final String INNER_LINE_RGB = "9E9E9E";
        /** 普通细边框。 */
        static final String BORDER_RGB = "D9D9D9";
        static final String FONT_NAME = "微软雅黑";

        final CellStyle header;
        final CellStyle note;
        final CellStyle blank;
        final CellStyle textBase;
        final CellStyle qtyBase;

        Styles(SXSSFWorkbook wb) {
            header = make(wb, HDR_BG, true, HorizontalAlignment.CENTER, null, false);
            note = make(wb, null, false, HorizontalAlignment.LEFT, null, false);
            blank = make(wb, null, false, HorizontalAlignment.LEFT, null, false);
            textBase = make(wb, null, false, HorizontalAlignment.CENTER, null, true);
            qtyBase = make(wb, null, false, HorizontalAlignment.CENTER, "#,##0;[Red]-#,##0;\"-\"", true);
        }

        private static CellStyle make(SXSSFWorkbook wb, String bgRgb, boolean bold,
                                      HorizontalAlignment align, String numFmt, boolean withBorder) {
            CellStyle s = wb.createCellStyle();
            Font f = wb.createFont();
            f.setFontName(FONT_NAME);
            f.setFontHeightInPoints((short) 9);
            f.setBold(bold);
            f.setColor(bgRgb != null ? IndexedColors.WHITE.getIndex() : IndexedColors.BLACK.getIndex());
            s.setFont(f);
            if (bgRgb != null) {
                s.setFillForegroundColor(new XSSFColor(hexToBytes(bgRgb), null));
                s.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            }
            s.setAlignment(align);
            s.setVerticalAlignment(VerticalAlignment.CENTER);
            if (numFmt != null) {
                s.setDataFormat(wb.createDataFormat().getFormat(numFmt));
            }
            if (withBorder && s instanceof XSSFCellStyle) {
                XSSFCellStyle xs = (XSSFCellStyle) s;
                XSSFColor thin = new XSSFColor(hexToBytes(BORDER_RGB), null);
                xs.setBorderTop(BorderStyle.THIN);
                xs.setBorderBottom(BorderStyle.THIN);
                xs.setBorderLeft(BorderStyle.THIN);
                xs.setBorderRight(BorderStyle.THIN);
                xs.setTopBorderColor(thin);
                xs.setBottomBorderColor(thin);
                xs.setLeftBorderColor(thin);
                xs.setRightBorderColor(thin);
            }
            return s;
        }
    }

    // ------------------------------------------------------------------ 工具

    static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    static BigDecimal decimalOf(Object o) {
        if (o == null) {
            return null;
        }
        if (o instanceof BigDecimal) {
            return (BigDecimal) o;
        }
        if (o instanceof Number) {
            return BigDecimal.valueOf(((Number) o).doubleValue());
        }
        String s = String.valueOf(o).replace(",", "").trim();
        if (s.isEmpty() || "-".equals(s) || "NA".equalsIgnoreCase(s)) {
            return null;
        }
        try {
            return new BigDecimal(s);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    static int intOf(Object o) {
        if (o instanceof Number) {
            return ((Number) o).intValue();
        }
        try {
            return Integer.parseInt(str(o));
        } catch (NumberFormatException ex) {
            return 0;
        }
    }
}