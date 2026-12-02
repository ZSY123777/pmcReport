package com.poi.modelprodsales;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.SheetVisibility;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.util.List;

/** 把当前排序映射写成工作簿最后一张可见表。每次生成都按配置重写。 */
public final class ModelProdSalesSortSheetSupport {

    private ModelProdSalesSortSheetSupport() {
    }

    public static void write(XSSFWorkbook wb) {
        if (wb == null) {
            return;
        }
        int existing = wb.getSheetIndex(ModelProdSalesConstants.SHEET_SORT_MAP);
        if (existing >= 0) {
            wb.removeSheetAt(existing);
        }
        XSSFSheet sheet = wb.createSheet(ModelProdSalesConstants.SHEET_SORT_MAP);
        XSSFCellStyle header = headerStyle(wb);
        XSSFCellStyle body = bodyStyle(wb);
        XSSFRow head = sheet.createRow(0);
        head.setHeightInPoints(22);
        writeCell(head, 0, "部门", header);
        writeCell(head, 1, "速率", header);
        List<String[]> rows = ModelProdSalesSortMapSupport.currentRows();
        for (int i = 0; i < rows.size(); i++) {
            XSSFRow row = sheet.createRow(i + 1);
            row.setHeightInPoints(18);
            writeCell(row, 0, rows.get(i)[0], body);
            writeCell(row, 1, rows.get(i)[1], body);
        }
        sheet.setColumnWidth(0, 18 * 256);
        sheet.setColumnWidth(1, 16 * 256);
        sheet.createFreezePane(0, 1);
        sheet.setTabColor(new XSSFColor(new byte[]{(byte) 0xB8, (byte) 0x95, (byte) 0x6A}, null));
        int index = wb.getSheetIndex(ModelProdSalesConstants.SHEET_SORT_MAP);
        wb.setSheetOrder(ModelProdSalesConstants.SHEET_SORT_MAP, wb.getNumberOfSheets() - 1);
        index = wb.getSheetIndex(ModelProdSalesConstants.SHEET_SORT_MAP);
        if (wb.getActiveSheetIndex() == index && wb.getNumberOfSheets() > 1) {
            wb.setActiveSheet(0);
        }
        wb.setSheetVisibility(index, SheetVisibility.VERY_HIDDEN);
    }

    private static void writeCell(XSSFRow row, int col, String text, XSSFCellStyle style) {
        XSSFCell cell = row.createCell(col);
        cell.setCellValue(text == null ? "" : text);
        cell.setCellStyle(style);
    }

    private static XSSFCellStyle headerStyle(XSSFWorkbook wb) {
        XSSFCellStyle style = wb.createCellStyle();
        XSSFFont font = wb.createFont();
        font.setBold(true);
        font.setFontName("微软雅黑");
        font.setFontHeightInPoints((short) 11);
        style.setFont(font);
        style.setAlignment(HorizontalAlignment.CENTER);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        style.setFillForegroundColor(new XSSFColor(new byte[]{(byte) 0xF4, (byte) 0xED, (byte) 0xE3}, null));
        thin(style);
        return style;
    }

    private static XSSFCellStyle bodyStyle(XSSFWorkbook wb) {
        XSSFCellStyle style = wb.createCellStyle();
        XSSFFont font = wb.createFont();
        font.setFontName("微软雅黑");
        font.setFontHeightInPoints((short) 11);
        style.setFont(font);
        style.setAlignment(HorizontalAlignment.CENTER);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        thin(style);
        return style;
    }

    private static void thin(XSSFCellStyle style) {
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
    }
}
