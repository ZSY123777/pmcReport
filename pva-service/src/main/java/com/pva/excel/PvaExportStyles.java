package com.pva.excel;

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
 * PVA 报表导出统一样式：标题、表头、数据/数值/日期单元格。
 * band: 0 白底、1 间隔行、2 一级汇总（深黄）、3 二级汇总（浅黄）。
 */
public final class PvaExportStyles {

    public static final float SHEET_TITLE_HEIGHT = 28f;
    public static final float SECTION_TITLE_HEIGHT = 24f;
    public static final float HEADER_HEIGHT = 22f;
    public static final float DATA_HEIGHT = 18f;

    public static final int BAND_WHITE = 0;
    public static final int BAND_ALT = 1;
    public static final int BAND_LEVEL1 = 2;
    public static final int BAND_LEVEL2 = 3;

    private static final String FMT_NUMBER = "#,##0.00;[Red]-#,##0.00";
    private static final String FMT_INTEGER = "#,##0;[Red]-#,##0";
    /** 预算使用率等：显示整数四舍五入（86.5%→87%） */
    private static final String FMT_PERCENT = "0%;[Red]-0%";
    private static final String FMT_DATE = "yyyy-mm-dd";

    public final CellStyle sheetTitle;
    public final CellStyle sectionTitle;
    public final CellStyle header;
    public final CellStyle headerChild;
    public final CellStyle text;
    public final CellStyle textAlt;
    public final CellStyle number;
    public final CellStyle numberAlt;
    public final CellStyle integer;
    public final CellStyle integerAlt;
    public final CellStyle date;
    public final CellStyle dateAlt;
    /** 库存明细导出：可编辑列表头 */
    public final CellStyle editableHeader;
    /** 库存明细导出：可编辑列文本 */
    public final CellStyle editableText;
    /** 库存明细导出：可编辑列数值 */
    public final CellStyle editableNumber;
    /** 库存明细导出：可编辑列整数 */
    public final CellStyle editableInteger;

    private final CellStyle[] texts;
    private final CellStyle[] numbers;
    private final CellStyle[] integers;
    private final CellStyle[] percents;
    private final CellStyle[] dates;

    private PvaExportStyles(CellStyle sheetTitle, CellStyle sectionTitle,
                            CellStyle header, CellStyle headerChild,
                            CellStyle[] texts, CellStyle[] numbers, CellStyle[] integers,
                            CellStyle[] percents, CellStyle[] dates,
                            CellStyle editableHeader, CellStyle editableText,
                            CellStyle editableNumber, CellStyle editableInteger) {
        this.sheetTitle = sheetTitle;
        this.sectionTitle = sectionTitle;
        this.header = header;
        this.headerChild = headerChild;
        this.texts = texts;
        this.numbers = numbers;
        this.integers = integers;
        this.percents = percents;
        this.dates = dates;
        this.text = texts[BAND_WHITE];
        this.textAlt = texts[BAND_ALT];
        this.number = numbers[BAND_WHITE];
        this.numberAlt = numbers[BAND_ALT];
        this.integer = integers[BAND_WHITE];
        this.integerAlt = integers[BAND_ALT];
        this.date = dates[BAND_WHITE];
        this.dateAlt = dates[BAND_ALT];
        this.editableHeader = editableHeader;
        this.editableText = editableText;
        this.editableNumber = editableNumber;
        this.editableInteger = editableInteger;
    }

    public static PvaExportStyles create(Workbook workbook) {
        XSSFWorkbook xssf = workbook instanceof SXSSFWorkbook
                ? ((SXSSFWorkbook) workbook).getXSSFWorkbook()
                : (XSSFWorkbook) workbook;

        XSSFFont titleFont = font(xssf, 14, true, true);
        XSSFFont sectionFont = font(xssf, 12, true, false);
        XSSFFont headerFont = font(xssf, 10, true, true);
        XSSFFont dataFont = font(xssf, 10, false, false);
        XSSFFont boldFont = font(xssf, 10, true, false);

        CellStyle sheetTitle = xssf.createCellStyle();
        fill(sheetTitle, 27, 60, 107);
        borders(sheetTitle);
        sheetTitle.setAlignment(HorizontalAlignment.LEFT);
        sheetTitle.setVerticalAlignment(VerticalAlignment.CENTER);
        sheetTitle.setIndention((short) 1);
        sheetTitle.setFont(titleFont);

        CellStyle sectionTitle = xssf.createCellStyle();
        fill(sectionTitle, 232, 240, 249);
        borders(sectionTitle);
        sectionTitle.setAlignment(HorizontalAlignment.LEFT);
        sectionTitle.setVerticalAlignment(VerticalAlignment.CENTER);
        sectionTitle.setIndention((short) 1);
        sectionTitle.setFont(sectionFont);

        CellStyle header = headerStyle(xssf, headerFont, 31, 78, 121);
        CellStyle headerChild = headerStyle(xssf, headerFont, 123, 163, 201);

        CellStyle[] texts = new CellStyle[4];
        CellStyle[] numbers = new CellStyle[4];
        CellStyle[] integers = new CellStyle[4];
        CellStyle[] percents = new CellStyle[4];
        CellStyle[] dates = new CellStyle[4];
        for (int band = 0; band < 4; band++) {
            Font rowFont = band == BAND_LEVEL1 ? boldFont : dataFont;
            texts[band] = data(xssf, rowFont, band, HorizontalAlignment.LEFT, null);
            numbers[band] = data(xssf, rowFont, band, HorizontalAlignment.RIGHT, FMT_NUMBER);
            integers[band] = data(xssf, rowFont, band, HorizontalAlignment.RIGHT, FMT_INTEGER);
            percents[band] = data(xssf, rowFont, band, HorizontalAlignment.RIGHT, FMT_PERCENT);
            dates[band] = data(xssf, rowFont, band, HorizontalAlignment.CENTER, FMT_DATE);
        }

        XSSFFont editableHeaderFont = font(xssf, 10, true, false);
        CellStyle editableHeader = headerStyle(xssf, editableHeaderFont, 255, 217, 102);
        CellStyle editableText = data(xssf, dataFont, 255, 255, 153, HorizontalAlignment.LEFT, null);
        CellStyle editableNumber = data(xssf, dataFont, 255, 255, 153, HorizontalAlignment.RIGHT, FMT_NUMBER);
        CellStyle editableInteger = data(xssf, dataFont, 255, 255, 153, HorizontalAlignment.RIGHT, FMT_INTEGER);

        return new PvaExportStyles(sheetTitle, sectionTitle, header, headerChild,
                texts, numbers, integers, percents, dates,
                editableHeader, editableText, editableNumber, editableInteger);
    }

    public CellStyle header(boolean child) {
        return child ? headerChild : header;
    }

    public CellStyle text(boolean alt) {
        return text(alt ? BAND_ALT : BAND_WHITE);
    }

    public CellStyle text(int band) {
        return texts[clamp(band)];
    }

    public CellStyle number(boolean alt) {
        return number(alt ? BAND_ALT : BAND_WHITE);
    }

    public CellStyle number(int band) {
        return numbers[clamp(band)];
    }

    public CellStyle integer(boolean alt) {
        return integer(alt ? BAND_ALT : BAND_WHITE);
    }

    public CellStyle integer(int band) {
        return integers[clamp(band)];
    }

    public CellStyle percent(int band) {
        return percents[clamp(band)];
    }

    public CellStyle date(boolean alt) {
        return date(alt ? BAND_ALT : BAND_WHITE);
    }

    public CellStyle date(int band) {
        return dates[clamp(band)];
    }

    private static int clamp(int band) {
        if (band < 0 || band > BAND_LEVEL2) {
            return BAND_WHITE;
        }
        return band;
    }

    private static CellStyle headerStyle(XSSFWorkbook xssf, Font font, int r, int g, int b) {
        CellStyle style = xssf.createCellStyle();
        fill(style, r, g, b);
        borders(style);
        style.setAlignment(HorizontalAlignment.CENTER);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        style.setWrapText(true);
        style.setFont(font);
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

    private static CellStyle data(XSSFWorkbook xssf, Font font, int band,
                                  HorizontalAlignment align, String format) {
        XSSFCellStyle style = xssf.createCellStyle();
        fillBand(style, band);
        borders(style);
        style.setAlignment(align);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        style.setFont(font);
        if (format != null) {
            style.setDataFormat(xssf.createDataFormat().getFormat(format));
        }
        return style;
    }

    private static CellStyle data(XSSFWorkbook xssf, Font font, int r, int g, int b,
                                  HorizontalAlignment align, String format) {
        XSSFCellStyle style = xssf.createCellStyle();
        fill(style, r, g, b);
        borders(style);
        style.setAlignment(align);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        style.setFont(font);
        if (format != null) {
            style.setDataFormat(xssf.createDataFormat().getFormat(format));
        }
        return style;
    }

    private static void fillBand(CellStyle style, int band) {
        if (band == BAND_LEVEL1) {
            fill(style, 240, 192, 64);
        } else if (band == BAND_LEVEL2) {
            fill(style, 255, 243, 196);
        } else if (band == BAND_ALT) {
            fill(style, 241, 246, 252);
        } else {
            fill(style, 255, 255, 255);
        }
    }

    private static void fill(CellStyle style, int r, int g, int b) {
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        if (style instanceof XSSFCellStyle) {
            ((XSSFCellStyle) style).setFillForegroundColor(
                    new XSSFColor(new byte[]{(byte) r, (byte) g, (byte) b}, new DefaultIndexedColorMap()));
        } else {
            style.setFillForegroundColor(IndexedColors.PALE_BLUE.getIndex());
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
