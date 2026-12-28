package com.pva.bottleneck;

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
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

/** 查询页导出：按当前筛选结果写 xlsx，带日期文件名、表头颜色、框线和筛选。 */
public final class BnQueryExcelExport {

    private static final ZoneId BEIJING = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter DAY = DateTimeFormatter.BASIC_ISO_DATE;

    private BnQueryExcelExport() {
    }

    public static String datedFileName(String prefix) {
        return prefix + LocalDate.now(BEIJING).format(DAY) + ".xlsx";
    }

    public static byte[] write(String sheetName, String[] headers, String[] keys, List<Map<String, Object>> rows)
            throws Exception {
        SXSSFWorkbook wb = new SXSSFWorkbook(200);
        try {
            Sheet sheet = wb.createSheet(sheetName);
            CellStyle headStyle = headerStyle(wb);
            CellStyle dataStyle = dataStyle(wb);
            Row head = sheet.createRow(0);
            for (int c = 0; c < headers.length; c++) {
                Cell cell = head.createCell(c);
                cell.setCellValue(headers[c]);
                cell.setCellStyle(headStyle);
                sheet.setColumnWidth(c, 14 * 256);
            }
            int r = 1;
            for (Map<String, Object> row : rows) {
                Row excel = sheet.createRow(r++);
                for (int c = 0; c < keys.length; c++) {
                    Cell cell = excel.createCell(c);
                    setCell(cell, row.get(keys[c]));
                    cell.setCellStyle(dataStyle);
                }
            }
            int lastRow = Math.max(0, r - 1);
            sheet.setAutoFilter(new CellRangeAddress(0, lastRow, 0, headers.length - 1));
            sheet.createFreezePane(0, 1);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            wb.write(out);
            return out.toByteArray();
        } finally {
            wb.dispose();
            wb.close();
        }
    }

    private static CellStyle headerStyle(SXSSFWorkbook wb) {
        XSSFCellStyle style = (XSSFCellStyle) wb.createCellStyle();
        Font font = wb.createFont();
        font.setBold(true);
        font.setColor(IndexedColors.WHITE.getIndex());
        style.setFont(font);
        style.setFillForegroundColor(new XSSFColor(new byte[]{(byte) 46, (byte) 116, (byte) 168}, null));
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        applyCenterBorder(style);
        return style;
    }

    private static CellStyle dataStyle(SXSSFWorkbook wb) {
        CellStyle style = wb.createCellStyle();
        applyCenterBorder(style);
        return style;
    }

    private static void applyCenterBorder(CellStyle style) {
        style.setAlignment(HorizontalAlignment.CENTER);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
        style.setWrapText(false);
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
