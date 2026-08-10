package com.poi.modelprodsales;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;

/**
 * 下载模板单元格格式：标识类列统一文本 {@code @}，避免 Excel 把「1-2」「3/4」等项目代码当成日期。
 */
final class ModelProdSalesTemplateFormats {

    /** 空模板预置可填行数（配合列默认样式，保证点选区域也是文本） */
    static final int EMPTY_TEMPLATE_DATA_ROWS = 200;

    /** 空模板固定列表头：极淡绿（勿用鲜艳绿） */
    static final byte[] EMPTY_TEMPLATE_HEADER_FILL = {(byte) 0xE8, (byte) 0xF5, (byte) 0xE9};

    private ModelProdSalesTemplateFormats() {
    }

    /** 空模板表头：居中加粗 + 淡绿底 */
    static CellStyle emptyTemplateHeader(Workbook wb) {
        CellStyle st = wb.createCellStyle();
        st.setAlignment(HorizontalAlignment.CENTER);
        st.setVerticalAlignment(VerticalAlignment.CENTER);
        Font headerFont = wb.createFont();
        headerFont.setBold(true);
        st.setFont(headerFont);
        applyEmptyTemplateHeaderFill(st);
        return st;
    }

    /** 给已有样式套淡绿底（产销填写模板表头等） */
    static void applyEmptyTemplateHeaderFill(CellStyle st) {
        if (st == null) {
            return;
        }
        if (st instanceof XSSFCellStyle) {
            ((XSSFCellStyle) st).setFillForegroundColor(new XSSFColor(EMPTY_TEMPLATE_HEADER_FILL, null));
        } else {
            st.setFillForegroundColor(IndexedColors.LIGHT_GREEN.getIndex());
        }
        st.setFillPattern(FillPatternType.SOLID_FOREGROUND);
    }

    /** 文本格式（{@code @}），居中 */
    static CellStyle textCenter(Workbook wb) {
        CellStyle st = wb.createCellStyle();
        st.setDataFormat(wb.createDataFormat().getFormat("@"));
        st.setAlignment(HorizontalAlignment.CENTER);
        st.setVerticalAlignment(VerticalAlignment.CENTER);
        return st;
    }

    /** 仅文本格式（不改对齐），用于列默认样式 */
    static CellStyle text(Workbook wb) {
        CellStyle st = wb.createCellStyle();
        st.setDataFormat(wb.createDataFormat().getFormat("@"));
        return st;
    }

    /**
     * 给连续列设置默认文本样式，并预填空白数据行（显式单元格样式），
     * 避免用户键入含 {@code /} {@code -} 的编码被 Excel 自动转日期。
     */
    static void applyTextEntryArea(Sheet sheet, int colCount, int dataRows) {
        if (sheet == null || colCount <= 0) {
            return;
        }
        Workbook wb = sheet.getWorkbook();
        CellStyle colDefault = text(wb);
        CellStyle cellText = textCenter(wb);
        for (int c = 0; c < colCount; c++) {
            sheet.setDefaultColumnStyle(c, colDefault);
        }
        int rows = Math.max(0, dataRows);
        for (int r = 1; r <= rows; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                row = sheet.createRow(r);
            }
            for (int c = 0; c < colCount; c++) {
                Cell cell = row.getCell(c);
                if (cell == null) {
                    cell = row.createCell(c);
                }
                cell.setBlank();
                cell.setCellStyle(cellText);
            }
        }
    }

    /** 仅设列默认文本样式（已有数据行时用，不覆盖已写样式） */
    static void applyTextColumnDefaults(Sheet sheet, int fromColInclusive, int toColExclusive) {
        if (sheet == null || fromColInclusive >= toColExclusive) {
            return;
        }
        CellStyle colDefault = text(sheet.getWorkbook());
        for (int c = fromColInclusive; c < toColExclusive; c++) {
            sheet.setDefaultColumnStyle(c, colDefault);
        }
    }
}
