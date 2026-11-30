package com.poi.modelprodsales.integrate;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 下载用的新文件：先保留原表各页，有差异的格子标红，末尾另加「校验」页。
 * 只在内存里组这份新文件，不写回原文件，也不入库。
 */
public final class ModelProdSalesCheckWorkbookSupport {

    public static final String SHEET_NAME = "校验";

    private static final String[] HEADERS = {
            "位置", "表", "套", "类别", "列", "对照值", "当前值", "差额", "说明"
    };

    private ModelProdSalesCheckWorkbookSupport() {
    }

    public static byte[] toBytes(Workbook source, Map<String, Object> result) throws java.io.IOException {
        String kind = result == null ? "" : text(result.get("kind"));
        List<?> rows = result != null && result.get("rows") instanceof List
                ? (List<?>) result.get("rows") : null;
        markDiffs(source, rows);
        int existing = source.getSheetIndex(SHEET_NAME);
        if (existing >= 0) {
            source.removeSheetAt(existing);
        }
        Sheet sheet = source.createSheet(SHEET_NAME);
        writeReport(source, sheet, kind, result == null ? "" : text(result.get("summary")), rows);
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        com.poi.modelprodsales.ModelProdSalesWorkbookFinish.write(source, bos);
        return bos.toByteArray();
    }

    private static void markDiffs(Workbook wb, List<?> rows) {
        if (wb == null || rows == null) {
            return;
        }
        Map<Short, CellStyle> redByStyle = new HashMap<Short, CellStyle>();
        for (int i = 0; i < rows.size(); i++) {
            if (!(rows.get(i) instanceof Map)) {
                continue;
            }
            Map<?, ?> row = (Map<?, ?>) rows.get(i);
            String sheetName = text(row.get("sheet"));
            int row1 = number(row.get("excel_row"));
            int col = number(row.get("excel_col"));
            if (sheetName.isEmpty() || row1 <= 0 || col < 0) {
                continue;
            }
            Sheet sheet = wb.getSheet(sheetName);
            if (sheet == null) {
                continue;
            }
            int row0 = row1 - 1;
            paintRed(wb, sheet, row0, col, redByStyle);
            CellRangeAddress merged = mergedRegion(sheet, row0, col);
            if (merged != null && (merged.getFirstRow() != row0 || merged.getFirstColumn() != col)) {
                paintRed(wb, sheet, merged.getFirstRow(), merged.getFirstColumn(), redByStyle);
            }
        }
    }

    private static void paintRed(Workbook wb, Sheet sheet, int row0, int col, Map<Short, CellStyle> cache) {
        Row row = sheet.getRow(row0);
        if (row == null) {
            row = sheet.createRow(row0);
        }
        Cell cell = row.getCell(col);
        if (cell == null) {
            cell = row.createCell(col);
        }
        short key = cell.getCellStyle() == null ? 0 : cell.getCellStyle().getIndex();
        CellStyle red = cache.get(Short.valueOf(key));
        if (red == null) {
            red = wb.createCellStyle();
            if (cell.getCellStyle() != null) {
                red.cloneStyleFrom(cell.getCellStyle());
            }
            red.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            if (red instanceof XSSFCellStyle) {
                ((XSSFCellStyle) red).setFillForegroundColor(
                        new XSSFColor(new byte[]{(byte) 0xFF, (byte) 0x4D, (byte) 0x4F}, null));
            } else {
                red.setFillForegroundColor(IndexedColors.RED.getIndex());
            }
            cache.put(Short.valueOf(key), red);
        }
        cell.setCellStyle(red);
    }

    private static CellRangeAddress mergedRegion(Sheet sheet, int row0, int col) {
        int n = sheet.getNumMergedRegions();
        for (int i = 0; i < n; i++) {
            CellRangeAddress region = sheet.getMergedRegion(i);
            if (region != null && region.isInRange(row0, col)) {
                return region;
            }
        }
        return null;
    }

    private static void writeReport(Workbook wb, Sheet sheet, String kind, String summary, List<?> rows) {
        CellStyle titleStyle = wb.createCellStyle();
        Font titleFont = wb.createFont();
        titleFont.setBold(true);
        titleFont.setFontHeightInPoints((short) 14);
        titleStyle.setFont(titleFont);

        CellStyle noteStyle = wb.createCellStyle();
        Font noteFont = wb.createFont();
        noteFont.setColor(IndexedColors.GREY_50_PERCENT.getIndex());
        noteStyle.setFont(noteFont);

        CellStyle headStyle = wb.createCellStyle();
        Font headFont = wb.createFont();
        headFont.setBold(true);
        headStyle.setFont(headFont);
        ((XSSFCellStyle) headStyle).setFillForegroundColor(new XSSFColor(
                new byte[]{(byte) 0xE7, (byte) 0xF0, (byte) 0xF8}, null));
        headStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);

        Row title = sheet.createRow(0);
        Cell titleCell = title.createCell(0);
        titleCell.setCellValue(summary == null || summary.isEmpty() ? "校验完成" : summary);
        titleCell.setCellStyle(titleStyle);

        Row note = sheet.createRow(1);
        Cell noteCell = note.createCell(0);
        noteCell.setCellValue("原表各页在前面，有差异的格子已标红。这是下载的新文件，原文件没有被改，也没有另存进系统。");
        noteCell.setCellStyle(noteStyle);

        Row head = sheet.createRow(2);
        String[] headers = headersFor(kind);
        for (int c = 0; c < headers.length; c++) {
            Cell cell = head.createCell(c);
            cell.setCellValue(headers[c]);
            cell.setCellStyle(headStyle);
        }

        int written = 0;
        if (rows != null) {
            for (int i = 0; i < rows.size(); i++) {
                if (!(rows.get(i) instanceof Map)) {
                    continue;
                }
                Map<?, ?> row = (Map<?, ?>) rows.get(i);
                Row excel = sheet.createRow(3 + written);
                writeDataRow(excel, kind, row);
                written++;
            }
        }
        if (written == 0) {
            Row empty = sheet.createRow(3);
            empty.createCell(0).setCellValue("没有不一致的格子");
        }
        if (written > 0) {
            sheet.setAutoFilter(new org.apache.poi.ss.util.CellRangeAddress(2, 2 + written, 0, headers.length - 1));
        }
        sheet.createFreezePane(0, 3);
        int[] widths = {18, 14, 28, 18, 16, 16, 16, 12, 28};
        for (int c = 0; c < widths.length && c < headers.length; c++) {
            sheet.setColumnWidth(c, widths[c] * 256);
        }
        sheet.setColumnWidth(0, 22 * 256);
    }

    private static String[] headersFor(String kind) {
        if ("group".equals(kind)) {
            return new String[]{"位置", "表", "套", "类别", "列", "集团汇总", "分厂合计", "差额", "说明"};
        }
        if ("review".equals(kind)) {
            return new String[]{"位置", "表", "套", "类别", "列", "原始汇总", "定版", "差额", "说明"};
        }
        return HEADERS;
    }

    private static void writeDataRow(Row excel, String kind, Map<?, ?> row) {
        String sheetName = text(row.get("sheet"));
        int row1 = number(row.get("excel_row"));
        int col = number(row.get("excel_col"));
        String address = "";
        if (!sheetName.isEmpty() && row1 > 0 && col >= 0) {
            address = sheetName + "!" + new CellReference(row1 - 1, col).formatAsString();
        } else if (!sheetName.isEmpty() && row1 > 0) {
            address = sheetName + "!第" + row1 + "行";
        }
        Cell pos = excel.createCell(0);
        pos.setCellValue(address.isEmpty() ? sheetName : address);
        excel.createCell(1).setCellValue(firstText(row.get("plant"), sheetName));
        excel.createCell(2).setCellValue(text(row.get("suite")));
        excel.createCell(3).setCellValue(text(row.get("item")));
        excel.createCell(4).setCellValue(text(row.get("column")));
        if ("project".equals(kind)) {
            excel.createCell(5).setCellValue(text(row.get("project_value")));
            excel.createCell(6).setCellValue(text(row.get("plant_value")));
            excel.createCell(7).setCellValue("");
            excel.createCell(8).setCellValue(text(row.get("note")));
        } else {
            excel.createCell(5).setCellValue(text(row.get("group_value")));
            excel.createCell(6).setCellValue(text(row.get("plant_sum")));
            excel.createCell(7).setCellValue(text(row.get("delta")));
            excel.createCell(8).setCellValue(text(row.get("note")));
        }
    }

    private static String firstText(Object preferred, String fallback) {
        String text = text(preferred);
        return text.isEmpty() ? fallback : text;
    }

    private static String text(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private static int number(Object value) {
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        if (value == null) {
            return -1;
        }
        try {
            return Integer.parseInt(String.valueOf(value).trim());
        } catch (NumberFormatException ex) {
            return -1;
        }
    }
}
