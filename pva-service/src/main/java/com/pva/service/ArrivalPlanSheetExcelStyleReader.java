package com.pva.service;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 飞书 Open API 不返回单元格样式；通过「导出 xlsx + POI 解析」还原与在线表一致的底色/边框/字体。
 */
final class ArrivalPlanSheetExcelStyleReader {

    private ArrivalPlanSheetExcelStyleReader() {
    }

    static StylePack read(byte[] xlsx, String sheetTitleHint, int headerRow1, int lastRow1, int colCount) {
        StylePack pack = new StylePack();
        pack.source = "export";
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(xlsx))) {
            Sheet sheet = pickSheet(wb, sheetTitleHint);
            if (sheet == null) {
                pack.source = "heuristic";
                pack.warn = "导出 xlsx 中未找到目标工作表";
                return pack;
            }
            List<Map<String, Object>> styleMap = new ArrayList<>();
            Map<String, Integer> styleIds = new HashMap<>();
            List<Map<String, Object>> cells = new ArrayList<>();
            int endRow0 = Math.max(0, lastRow1 - 1);
            int endCol0 = Math.max(0, colCount - 1);
            for (int r = 0; r <= endRow0; r++) {
                Row row = sheet.getRow(r);
                if (row == null) {
                    continue;
                }
                for (int c = 0; c <= endCol0; c++) {
                    Cell cell = row.getCell(c);
                    if (cell == null) {
                        continue;
                    }
                    int sid = styleId(wb, cell, styleMap, styleIds);
                    if (sid <= 0) {
                        continue;
                    }
                    Map<String, Object> one = new LinkedHashMap<>();
                    one.put("r", r + 1);
                    one.put("c", c);
                    one.put("style", "s" + sid);
                    cells.add(one);
                }
            }
            Map<String, Object> catalog = new LinkedHashMap<>();
            for (int i = 0; i < styleMap.size(); i++) {
                catalog.put("s" + (i + 1), styleMap.get(i));
            }
            pack.catalog = catalog;
            pack.cells = cells;
            return pack;
        } catch (Exception ex) {
            pack.source = "heuristic";
            pack.warn = ex.getMessage();
            return pack;
        }
    }

    static List<Map<String, Object>> filterCellsForRows(
            List<Map<String, Object>> cells, Set<Integer> visibleRows1) {
        if (cells == null || cells.isEmpty() || visibleRows1 == null || visibleRows1.isEmpty()) {
            return List.of();
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> cell : cells) {
            int r = toInt(cell.get("r"));
            if (visibleRows1.contains(r)) {
                out.add(cell);
            }
        }
        return out;
    }

    static final class StylePack {
        Map<String, Object> catalog = new LinkedHashMap<>();
        List<Map<String, Object>> cells = new ArrayList<>();
        String source = "heuristic";
        String warn;
    }

    private static Sheet pickSheet(Workbook wb, String hint) {
        if (hint != null && !hint.isEmpty()) {
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                if (hint.equals(wb.getSheetName(i))) {
                    return wb.getSheetAt(i);
                }
            }
        }
        return wb.getNumberOfSheets() > 0 ? wb.getSheetAt(0) : null;
    }

    private static int styleId(Workbook wb, Cell cell, List<Map<String, Object>> styleMap,
                               Map<String, Integer> known) {
        Map<String, Object> style = readStyle(wb, cell);
        if (style == null) {
            return 0;
        }
        String key = String.valueOf(style.get("bg")) + "|" + style.get("color") + "|" + style.get("bold")
                + "|" + style.get("size") + "|" + style.get("font") + "|" + style.get("align")
                + "|" + style.get("border");
        Integer id = known.get(key);
        if (id != null) {
            return id;
        }
        styleMap.add(style);
        id = styleMap.size();
        known.put(key, id);
        return id;
    }

    private static Map<String, Object> readStyle(Workbook wb, Cell cell) {
        CellStyle cs = cell.getCellStyle();
        if (cs == null) {
            return null;
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("border", true);
        String bg = fillHex(cs);
        if (bg != null && !"FFFFFF".equalsIgnoreCase(bg)) {
            out.put("bg", "#" + bg);
        }
        Font font = wb.getFontAt(cs.getFontIndex());
        if (font != null) {
            if (font.getBold()) {
                out.put("bold", Boolean.TRUE);
            }
            String color = fontHex(font);
            if (color != null && !"000000".equalsIgnoreCase(color)) {
                out.put("color", "#" + color);
            }
            short points = font.getFontHeightInPoints();
            if (points > 0 && points != 11) {
                out.put("size", (int) points);
            }
            String name = font.getFontName();
            if (name != null && !name.isEmpty()) {
                out.put("font", name);
            }
        }
        HorizontalAlignment align = cs.getAlignment();
        if (align == HorizontalAlignment.CENTER) {
            out.put("align", "center");
        } else if (align == HorizontalAlignment.RIGHT) {
            out.put("align", "right");
        }
        return out.isEmpty() ? null : out;
    }

    private static String fillHex(CellStyle style) {
        if (!(style instanceof XSSFCellStyle) || style.getFillPattern() != FillPatternType.SOLID_FOREGROUND) {
            return null;
        }
        return xssfHex(((XSSFCellStyle) style).getFillForegroundColorColor());
    }

    private static String fontHex(Font font) {
        if (!(font instanceof XSSFFont)) {
            return null;
        }
        return xssfHex(((XSSFFont) font).getXSSFColor());
    }

    private static String xssfHex(XSSFColor color) {
        if (color == null) {
            return null;
        }
        byte[] rgb = color.getRGB();
        if (rgb == null || rgb.length < 3) {
            return null;
        }
        return String.format("%02X%02X%02X", rgb[0] & 0xff, rgb[1] & 0xff, rgb[2] & 0xff);
    }

    private static int toInt(Object o) {
        if (o instanceof Number) {
            return ((Number) o).intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(o));
        } catch (NumberFormatException ex) {
            return 0;
        }
    }
}