package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.apache.poi.xssf.usermodel.DefaultIndexedColorMap;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/**
 * 瓶颈明细导出样式（与标准瓶颈表一致，全部在代码内定义，不依赖 xlsx 模板）。
 */
public final class BnExportStyles {

    /** 数量列：千分位整数，负数红色 */
    static final String FMT_QTY = "#,##0_ ;[Red]\\-#,##0\\ ";

    /** 月份表头：单元格值为日期，显示 Dec-26，编辑栏 2026/12/1 */
    static final String FMT_MONTH_HEADER = "[$-409]mmm\\-yy;@";

    public final CellStyle fixedHeader;
    public final CellStyle periodHeader;
    public final CellStyle periodMonthHeader;
    public final CellStyle groupHeader;
    public final CellStyle subHeader;
    public final CellStyle text;
    public final CellStyle qty;

    private BnExportStyles(CellStyle fixedHeader, CellStyle periodHeader, CellStyle periodMonthHeader,
                           CellStyle groupHeader, CellStyle subHeader, CellStyle text, CellStyle qty) {
        this.fixedHeader = fixedHeader;
        this.periodHeader = periodHeader;
        this.periodMonthHeader = periodMonthHeader;
        this.groupHeader = groupHeader;
        this.subHeader = subHeader;
        this.text = text;
        this.qty = qty;
    }

    public static BnExportStyles create(Workbook workbook) {
        XSSFWorkbook xssf = workbook instanceof SXSSFWorkbook
                ? ((SXSSFWorkbook) workbook).getXSSFWorkbook()
                : (XSSFWorkbook) workbook;

        XSSFFont headerFont = font(xssf, 10, true, false);
        XSSFFont periodFont = font(xssf, 10, true, true);
        XSSFFont dataFont = font(xssf, 10, false, false);

        CellStyle fixedHeader = headerStyle(xssf, headerFont, 146, 208, 80);
        CellStyle periodHeader = headerStyle(xssf, periodFont, 25, 107, 91);
        CellStyle periodMonthHeader = headerStyle(xssf, periodFont, 25, 107, 91, FMT_MONTH_HEADER);
        CellStyle groupHeader = headerStyle(xssf, periodFont, 25, 107, 91);
        CellStyle subHeader = headerStyle(xssf, headerFont, 146, 208, 80);

        CellStyle text = dataStyle(xssf, dataFont, HorizontalAlignment.LEFT, null);
        CellStyle qty = dataStyle(xssf, dataFont, HorizontalAlignment.RIGHT, FMT_QTY);

        return new BnExportStyles(fixedHeader, periodHeader, periodMonthHeader, groupHeader, subHeader, text, qty);
    }

    private static CellStyle headerStyle(XSSFWorkbook xssf, Font font, int r, int g, int b) {
        return headerStyle(xssf, font, r, g, b, null);
    }

    private static CellStyle headerStyle(XSSFWorkbook xssf, Font font, int r, int g, int b, String format) {
        XSSFCellStyle style = xssf.createCellStyle();
        fill(style, r, g, b);
        borders(style);
        style.setAlignment(HorizontalAlignment.CENTER);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        style.setWrapText(true);
        style.setFont(font);
        if (format != null) {
            style.setDataFormat(xssf.createDataFormat().getFormat(format));
        }
        return style;
    }

    private static CellStyle dataStyle(XSSFWorkbook xssf, Font font, HorizontalAlignment align, String format) {
        XSSFCellStyle style = xssf.createCellStyle();
        fill(style, 255, 255, 255);
        borders(style);
        style.setAlignment(align);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        style.setFont(font);
        if (format != null) {
            style.setDataFormat(xssf.createDataFormat().getFormat(format));
        }
        return style;
    }

    private static XSSFFont font(XSSFWorkbook xssf, int size, boolean bold, boolean white) {
        XSSFFont font = xssf.createFont();
        font.setFontName("Microsoft YaHei");
        font.setFontHeightInPoints((short) size);
        font.setBold(bold);
        if (white) {
            font.setColor(IndexedColors.WHITE.getIndex());
        } else {
            font.setColor(new XSSFColor(new byte[]{31, 42, 55}, new DefaultIndexedColorMap()));
        }
        return font;
    }

    private static void fill(CellStyle style, int r, int g, int b) {
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        if (style instanceof XSSFCellStyle) {
            ((XSSFCellStyle) style).setFillForegroundColor(
                    new XSSFColor(new byte[]{(byte) r, (byte) g, (byte) b}, new DefaultIndexedColorMap()));
        }
    }

    private static void borders(CellStyle style) {
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
        short color = IndexedColors.GREY_40_PERCENT.getIndex();
        style.setTopBorderColor(color);
        style.setBottomBorderColor(color);
        style.setLeftBorderColor(color);
        style.setRightBorderColor(color);
    }
}
