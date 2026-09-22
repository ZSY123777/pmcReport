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

 * 瓶颈明细导出样式（与 20260906 标准瓶颈表一致，全部写死在代码中）。

 */

public final class BnExportStyles {



    static final String FMT_QTY = "#,##0_ ;[Red]\\-#,##0\\ ";

    static final String FMT_MONTH_HEADER = "[$-409]mmm\\-yy;@";

    /** Excel 文本格式，避免工厂/评估范围/报废率等出现「以文本形式存储的数字」绿标。 */
    static final String FMT_TEXT = "@";



    public final CellStyle altGroupHeader;

    public final CellStyle prodFixedHeader;

    public final CellStyle periodHeader;

    public final CellStyle periodMonthHeader;

    public final CellStyle groupHeader;

    public final CellStyle groupLabelPlain;

    public final CellStyle prodPeriodRangeHeader;

    public final CellStyle prodPeriodPreAllocHeader;

    public final CellStyle prodPeriodDpYellowHeader;

    public final CellStyle prodPeriodDpBlueHeader;

    public final CellStyle rdFixedHeader;

    public final CellStyle rdPeriodRangeHeader;

    /** 周区间表头：与 {@link #rdPeriodRangeHeader} 同色同字体，但强制文本格式以保留 `。 */
    public final CellStyle rdPeriodRangeHeaderText;

    public final CellStyle rdPeriodPreAllocHeader;

    public final CellStyle rdPeriodDpHeader;

    public final CellStyle bomTealHeader;

    public final CellStyle bomTealHeaderWhite;

    public final CellStyle bomCyanHeader;

    public final CellStyle bomPlainHeader;

    public final CellStyle materialGrayHeader;

    public final CellStyle plainHeader;
    public final CellStyle plainMonthHeader;

    public final CellStyle dengxianHeader;

    public final CellStyle yaheiHeader10;

    public final CellStyle arrivalMaterialHeader;

    public final CellStyle arrivalPeriodHeader;

    public final CellStyle arrivalPeriodMonthHeader;

    public final CellStyle inventoryGreenHeader;
    public final CellStyle inventoryBlockGrayHeader;
    public final CellStyle arrivalMaterialGrayHeader;
    public final CellStyle arrivalGrayHeader;
    public final CellStyle arrivalGrayMonthHeader;

    public final CellStyle dengxianData;

    public final CellStyle dengxianDataGroupEnd;

    public final CellStyle formula;
    public final CellStyle formulaGroupEnd;

    public final CellStyle yaheiData9;

    public final CellStyle yaheiData9Borderless;

    public final CellStyle yaheiData10;

    public final CellStyle yaheiData10Borderless;

    public final CellStyle text;

    public final CellStyle qty;

    public final CellStyle qtyGroupEnd;

    public final CellStyle textAt;

    public final CellStyle textAtGroupEnd;

    public final CellStyle textAtYahei9Borderless;

    public final CellStyle textAtYahei10;

    public final CellStyle textAtYahei10Borderless;



    private BnExportStyles(CellStyle altGroupHeader, CellStyle prodFixedHeader, CellStyle periodHeader,

                           CellStyle periodMonthHeader, CellStyle groupHeader, CellStyle groupLabelPlain,

                           CellStyle prodPeriodRangeHeader, CellStyle prodPeriodPreAllocHeader,

                           CellStyle prodPeriodDpYellowHeader, CellStyle prodPeriodDpBlueHeader,

                           CellStyle rdFixedHeader, CellStyle rdPeriodRangeHeader,
                           CellStyle rdPeriodRangeHeaderText, CellStyle rdPeriodPreAllocHeader,

                           CellStyle rdPeriodDpHeader, CellStyle bomTealHeader, CellStyle bomTealHeaderWhite,

                           CellStyle bomCyanHeader, CellStyle bomPlainHeader, CellStyle materialGrayHeader,

                           CellStyle plainHeader, CellStyle plainMonthHeader, CellStyle dengxianHeader,
                           CellStyle yaheiHeader10,

                           CellStyle arrivalMaterialHeader, CellStyle arrivalPeriodHeader,

                           CellStyle arrivalPeriodMonthHeader, CellStyle inventoryGreenHeader,
                           CellStyle inventoryBlockGrayHeader, CellStyle arrivalMaterialGrayHeader,
                           CellStyle arrivalGrayHeader, CellStyle arrivalGrayMonthHeader,

                           CellStyle dengxianData, CellStyle dengxianDataGroupEnd, CellStyle formula,
                           CellStyle formulaGroupEnd,

                           CellStyle yaheiData9, CellStyle yaheiData9Borderless, CellStyle yaheiData10,
                           CellStyle yaheiData10Borderless, CellStyle text, CellStyle qty,

                           CellStyle qtyGroupEnd, CellStyle textAt, CellStyle textAtGroupEnd,
                           CellStyle textAtYahei9Borderless, CellStyle textAtYahei10,
                           CellStyle textAtYahei10Borderless) {

        this.altGroupHeader = altGroupHeader;

        this.prodFixedHeader = prodFixedHeader;

        this.periodHeader = periodHeader;

        this.periodMonthHeader = periodMonthHeader;

        this.groupHeader = groupHeader;

        this.groupLabelPlain = groupLabelPlain;

        this.prodPeriodRangeHeader = prodPeriodRangeHeader;

        this.prodPeriodPreAllocHeader = prodPeriodPreAllocHeader;

        this.prodPeriodDpYellowHeader = prodPeriodDpYellowHeader;

        this.prodPeriodDpBlueHeader = prodPeriodDpBlueHeader;

        this.rdFixedHeader = rdFixedHeader;

        this.rdPeriodRangeHeader = rdPeriodRangeHeader;

        this.rdPeriodRangeHeaderText = rdPeriodRangeHeaderText;

        this.rdPeriodPreAllocHeader = rdPeriodPreAllocHeader;

        this.rdPeriodDpHeader = rdPeriodDpHeader;

        this.bomTealHeader = bomTealHeader;

        this.bomTealHeaderWhite = bomTealHeaderWhite;

        this.bomCyanHeader = bomCyanHeader;

        this.bomPlainHeader = bomPlainHeader;

        this.materialGrayHeader = materialGrayHeader;

        this.plainHeader = plainHeader;
        this.plainMonthHeader = plainMonthHeader;

        this.dengxianHeader = dengxianHeader;

        this.yaheiHeader10 = yaheiHeader10;

        this.arrivalMaterialHeader = arrivalMaterialHeader;

        this.arrivalPeriodHeader = arrivalPeriodHeader;

        this.arrivalPeriodMonthHeader = arrivalPeriodMonthHeader;

        this.inventoryGreenHeader = inventoryGreenHeader;
        this.inventoryBlockGrayHeader = inventoryBlockGrayHeader;
        this.arrivalMaterialGrayHeader = arrivalMaterialGrayHeader;
        this.arrivalGrayHeader = arrivalGrayHeader;
        this.arrivalGrayMonthHeader = arrivalGrayMonthHeader;

        this.dengxianData = dengxianData;

        this.dengxianDataGroupEnd = dengxianDataGroupEnd;

        this.formula = formula;
        this.formulaGroupEnd = formulaGroupEnd;

        this.yaheiData9 = yaheiData9;

        this.yaheiData9Borderless = yaheiData9Borderless;

        this.yaheiData10 = yaheiData10;

        this.yaheiData10Borderless = yaheiData10Borderless;

        this.text = text;

        this.qty = qty;

        this.qtyGroupEnd = qtyGroupEnd;

        this.textAt = textAt;

        this.textAtGroupEnd = textAtGroupEnd;

        this.textAtYahei9Borderless = textAtYahei9Borderless;

        this.textAtYahei10 = textAtYahei10;

        this.textAtYahei10Borderless = textAtYahei10Borderless;

    }

    /** 与 {@link #dengxianData} 等数据样式对应、但强制为 Excel 文本格式（@）的样式。 */
    public CellStyle textAtFor(CellStyle base) {
        if (base == dengxianDataGroupEnd) {
            return textAtGroupEnd;
        }
        if (base == yaheiData9Borderless) {
            return textAtYahei9Borderless;
        }
        if (base == yaheiData10) {
            return textAtYahei10;
        }
        if (base == yaheiData10Borderless) {
            return textAtYahei10Borderless;
        }
        if (base == rdPeriodRangeHeader) {
            return rdPeriodRangeHeaderText;
        }
        return textAt;
    }



    public static BnExportStyles create(Workbook workbook) {

        XSSFWorkbook xssf = workbook instanceof SXSSFWorkbook

                ? ((SXSSFWorkbook) workbook).getXSSFWorkbook()

                : (XSSFWorkbook) workbook;



        XSSFFont yahei9BoldWhite = font(xssf, "Microsoft YaHei", 9, true, true);

        XSSFFont yahei10BoldWhite = font(xssf, "Microsoft YaHei", 10, true, true);

        XSSFFont yahei10BoldBlack = font(xssf, "Microsoft YaHei", 10, true, false);

        XSSFFont yahei12BoldBlack = font(xssf, "Microsoft YaHei", 12, true, false);

        XSSFFont yahei10 = font(xssf, "Microsoft YaHei", 10, false, false);

        XSSFFont yahei9 = font(xssf, "Microsoft YaHei", 9, false, false);

        XSSFFont yahei12 = font(xssf, "Microsoft YaHei", 12, false, true);

        XSSFFont dengxian11 = font(xssf, "DengXian", 11, false, false);

        XSSFFont dengxian9 = font(xssf, "DengXian", 9, false, false);

        XSSFFont calibri10 = font(xssf, "Calibri", 10, false, false);

        XSSFFont arial10 = font(xssf, "Arial", 10, false, false);



        CellStyle altGroupHeader = headerStyle(xssf, yahei9BoldWhite, 25, 107, 91,

                HorizontalAlignment.CENTER, null);

        CellStyle prodFixedHeader = headerStyle(xssf, dengxian11, 146, 208, 80,

                HorizontalAlignment.LEFT, null);

        CellStyle periodHeader = headerStyle(xssf, yahei10BoldWhite, 25, 107, 91,

                HorizontalAlignment.CENTER, null);

        CellStyle periodMonthHeader = headerStyle(xssf, yahei10BoldWhite, 25, 107, 91,

                HorizontalAlignment.CENTER, FMT_MONTH_HEADER);

        CellStyle groupHeader = headerStyle(xssf, yahei12, 25, 107, 91,

                HorizontalAlignment.CENTER, null);

        CellStyle groupLabelPlain = headerStyle(xssf, dengxian11, 255, 255, 255,

                HorizontalAlignment.CENTER, null);

        CellStyle prodPeriodRangeHeader = headerStyle(xssf, yahei10BoldWhite, 91, 155, 213,

                HorizontalAlignment.CENTER, null);

        CellStyle prodPeriodPreAllocHeader = headerStyle(xssf, yahei9BoldWhite, 25, 107, 91,

                HorizontalAlignment.CENTER, FMT_MONTH_HEADER);

        CellStyle prodPeriodDpYellowHeader = headerStyle(xssf, yahei12BoldBlack, 255, 230, 153,

                HorizontalAlignment.CENTER, FMT_MONTH_HEADER);

        CellStyle prodPeriodDpBlueHeader = headerStyle(xssf, yahei12BoldBlack, 157, 195, 230,

                HorizontalAlignment.CENTER, FMT_MONTH_HEADER);

        CellStyle rdFixedHeader = headerStyle(xssf, dengxian11, 157, 195, 230,

                HorizontalAlignment.LEFT, null);

        CellStyle rdPeriodRangeHeader = headerStyle(xssf, yahei12, 25, 107, 91,

                HorizontalAlignment.CENTER, null);

        CellStyle rdPeriodRangeHeaderText = headerStyle(xssf, yahei12, 25, 107, 91,

                HorizontalAlignment.CENTER, FMT_TEXT);

        CellStyle rdPeriodPreAllocHeader = headerStyle(xssf, yahei12, 178, 94, 37,

                HorizontalAlignment.CENTER, FMT_MONTH_HEADER);

        CellStyle rdPeriodDpHeader = headerStyle(xssf, yahei12, 68, 116, 160,

                HorizontalAlignment.CENTER, FMT_MONTH_HEADER);

        CellStyle bomTealHeader = headerStyle(xssf, calibri10, 25, 107, 91,

                HorizontalAlignment.CENTER, null);

        CellStyle bomTealHeaderWhite = headerStyle(xssf, calibri10White(xssf), 25, 107, 91,

                HorizontalAlignment.CENTER, null);

        CellStyle bomCyanHeader = headerStyle(xssf, arial10, 51, 204, 204,

                HorizontalAlignment.CENTER, null);

        CellStyle bomPlainHeader = headerStyle(xssf, arial10, 255, 255, 255,

                HorizontalAlignment.CENTER, null);

        CellStyle materialGrayHeader = headerStyle(xssf, dengxian11, 192, 192, 192,

                HorizontalAlignment.LEFT, null);

        CellStyle plainHeader = headerStyle(xssf, dengxian11, 255, 255, 255,

                HorizontalAlignment.LEFT, null);

        CellStyle plainMonthHeader = headerStyle(xssf, yahei9, 255, 255, 255,

                HorizontalAlignment.CENTER, FMT_MONTH_HEADER);

        CellStyle dengxianHeader = headerStyle(xssf, dengxian11, 255, 255, 255,

                HorizontalAlignment.LEFT, null);

        CellStyle yaheiHeader10 = headerStyle(xssf, yahei10BoldBlack, 255, 255, 255,

                HorizontalAlignment.CENTER, null);

        CellStyle arrivalMaterialHeader = headerStyle(xssf, arial10, 255, 255, 255,

                HorizontalAlignment.LEFT, null);

        CellStyle arrivalPeriodHeader = headerStyle(xssf, yahei9, 255, 255, 255,

                HorizontalAlignment.CENTER, null);

        CellStyle arrivalPeriodMonthHeader = headerStyle(xssf, yahei9, 255, 255, 255,

                HorizontalAlignment.CENTER, FMT_MONTH_HEADER);

        CellStyle inventoryGreenHeader = headerStyle(xssf, yahei9, 146, 208, 80,

                HorizontalAlignment.LEFT, null);

        CellStyle inventoryBlockGrayHeader = headerStyle(xssf, yahei10BoldBlack, 192, 192, 192,

                HorizontalAlignment.CENTER, null);

        CellStyle arrivalMaterialGrayHeader = headerStyle(xssf, yahei9, 231, 230, 230,

                HorizontalAlignment.LEFT, null);

        CellStyle arrivalGrayHeader = headerStyle(xssf, yahei9, 231, 230, 230,

                HorizontalAlignment.CENTER, null);

        CellStyle arrivalGrayMonthHeader = headerStyle(xssf, yahei9, 231, 230, 230,

                HorizontalAlignment.CENTER, FMT_MONTH_HEADER);



        CellStyle dengxianData = dataStyle(xssf, dengxian9, HorizontalAlignment.LEFT, null, BorderStyle.THIN);

        CellStyle dengxianDataGroupEnd = dataStyle(xssf, dengxian9, HorizontalAlignment.LEFT, null, BorderStyle.DOUBLE);

        CellStyle formula = dataStyle(xssf, dengxian9, HorizontalAlignment.LEFT, null, BorderStyle.THIN);
        CellStyle formulaGroupEnd = dataStyle(xssf, dengxian9, HorizontalAlignment.LEFT, null, BorderStyle.DOUBLE);

        CellStyle yaheiData9 = dataStyle(xssf, yahei9, HorizontalAlignment.CENTER, null, BorderStyle.THIN);

        CellStyle yaheiData9Borderless = dataStyleNoBorder(xssf, yahei9, HorizontalAlignment.CENTER, null);

        CellStyle yaheiData10 = dataStyle(xssf, yahei10, HorizontalAlignment.LEFT, null, BorderStyle.THIN);

        CellStyle yaheiData10Borderless = dataStyleNoBorder(xssf, yahei10, HorizontalAlignment.LEFT, null);

        CellStyle text = dengxianData;

        CellStyle qty = dataStyle(xssf, dengxian9, HorizontalAlignment.RIGHT, FMT_QTY, BorderStyle.THIN);

        CellStyle qtyGroupEnd = dataStyle(xssf, dengxian9, HorizontalAlignment.RIGHT, FMT_QTY, BorderStyle.DOUBLE);

        CellStyle textAt = dataStyle(xssf, dengxian9, HorizontalAlignment.LEFT, FMT_TEXT, BorderStyle.THIN);

        CellStyle textAtGroupEnd = dataStyle(xssf, dengxian9, HorizontalAlignment.LEFT, FMT_TEXT, BorderStyle.DOUBLE);

        CellStyle textAtYahei9Borderless = dataStyleNoBorder(xssf, yahei9, HorizontalAlignment.CENTER, FMT_TEXT);

        CellStyle textAtYahei10 = dataStyle(xssf, yahei10, HorizontalAlignment.LEFT, FMT_TEXT, BorderStyle.THIN);

        CellStyle textAtYahei10Borderless = dataStyleNoBorder(xssf, yahei10, HorizontalAlignment.LEFT, FMT_TEXT);



        return new BnExportStyles(altGroupHeader, prodFixedHeader, periodHeader, periodMonthHeader,

                groupHeader, groupLabelPlain, prodPeriodRangeHeader, prodPeriodPreAllocHeader,

                prodPeriodDpYellowHeader, prodPeriodDpBlueHeader, rdFixedHeader, rdPeriodRangeHeader,
                rdPeriodRangeHeaderText,

                rdPeriodPreAllocHeader, rdPeriodDpHeader, bomTealHeader, bomTealHeaderWhite, bomCyanHeader,

                bomPlainHeader, materialGrayHeader, plainHeader, plainMonthHeader, dengxianHeader, yaheiHeader10,

                arrivalMaterialHeader, arrivalPeriodHeader, arrivalPeriodMonthHeader, inventoryGreenHeader,
                inventoryBlockGrayHeader, arrivalMaterialGrayHeader, arrivalGrayHeader, arrivalGrayMonthHeader,

                dengxianData, dengxianDataGroupEnd, formula, formulaGroupEnd, yaheiData9, yaheiData9Borderless,
                yaheiData10, yaheiData10Borderless, text, qty, qtyGroupEnd, textAt, textAtGroupEnd,
                textAtYahei9Borderless, textAtYahei10, textAtYahei10Borderless);

    }



    private static XSSFFont calibri10White(XSSFWorkbook xssf) {

        XSSFFont font = xssf.createFont();

        font.setFontName("Calibri");

        font.setFontHeightInPoints((short) 10);

        font.setBold(false);

        font.setColor(IndexedColors.WHITE.getIndex());

        return font;

    }



    private static CellStyle headerStyle(XSSFWorkbook xssf, Font font, int r, int g, int b,

                                         HorizontalAlignment align, String format) {

        XSSFCellStyle style = xssf.createCellStyle();

        fill(style, r, g, b);

        borders(style);

        style.setAlignment(align);

        style.setVerticalAlignment(VerticalAlignment.CENTER);

        style.setWrapText(true);

        style.setFont(font);

        if (format != null) {

            style.setDataFormat(xssf.createDataFormat().getFormat(format));

        }

        return style;

    }



    private static CellStyle dataStyle(XSSFWorkbook xssf, Font font, HorizontalAlignment align, String format,

                                       BorderStyle bottom) {

        XSSFCellStyle style = xssf.createCellStyle();

        fill(style, 255, 255, 255);

        borders(style);

        style.setBorderBottom(bottom);

        style.setAlignment(align);

        style.setVerticalAlignment(VerticalAlignment.CENTER);

        style.setFont(font);

        if (format != null) {

            style.setDataFormat(xssf.createDataFormat().getFormat(format));

        }

        return style;

    }

    private static CellStyle dataStyleNoBorder(XSSFWorkbook xssf, Font font, HorizontalAlignment align, String format) {
        XSSFCellStyle style = xssf.createCellStyle();
        fill(style, 255, 255, 255);
        style.setBorderTop(BorderStyle.NONE);
        style.setBorderBottom(BorderStyle.NONE);
        style.setBorderLeft(BorderStyle.NONE);
        style.setBorderRight(BorderStyle.NONE);
        style.setAlignment(align);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        style.setFont(font);
        if (format != null) {
            style.setDataFormat(xssf.createDataFormat().getFormat(format));
        }
        return style;
    }



    private static XSSFFont font(XSSFWorkbook xssf, String name, int size, boolean bold, boolean white) {

        XSSFFont font = xssf.createFont();

        font.setFontName(name);

        font.setFontHeightInPoints((short) size);

        font.setBold(bold);

        if (white) {

            font.setColor(IndexedColors.WHITE.getIndex());

        } else {

            font.setColor(new XSSFColor(new byte[]{0, 0, 0}, new DefaultIndexedColorMap()));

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


