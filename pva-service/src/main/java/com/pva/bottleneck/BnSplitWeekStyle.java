package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.DefaultIndexedColorMap;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.util.Map;
import java.util.WeakHashMap;

/** 拆月成周四周列：琥珀底醒目标记（对齐 poi BottleneckExcelUtils）。 */
final class BnSplitWeekStyle {

    private static final Map<Workbook, CellStyle> CACHE = new WeakHashMap<>();

    private BnSplitWeekStyle() {
    }

    static CellStyle getOrCreate(Workbook wb) {
        if (wb == null) {
            return null;
        }
        synchronized (CACHE) {
            CellStyle cached = CACHE.get(wb);
            if (cached != null) {
                return cached;
            }
            CellStyle created = build(wb);
            CACHE.put(wb, created);
            return created;
        }
    }

    private static CellStyle build(Workbook wb) {
        CellStyle base = wb.createCellStyle();
        Font font = wb.createFont();
        font.setFontName("微软雅黑");
        font.setFontHeightInPoints((short) 10);
        font.setBold(true);
        if (wb instanceof XSSFWorkbook) {
            XSSFCellStyle xs = (XSSFCellStyle) base;
            xs.setAlignment(HorizontalAlignment.CENTER);
            xs.setVerticalAlignment(VerticalAlignment.CENTER);
            xs.setWrapText(true);
            xs.setBorderTop(BorderStyle.THIN);
            xs.setBorderBottom(BorderStyle.THIN);
            xs.setBorderLeft(BorderStyle.THIN);
            xs.setBorderRight(BorderStyle.THIN);
            xs.setTopBorderColor(IndexedColors.GREY_50_PERCENT.getIndex());
            xs.setBottomBorderColor(IndexedColors.GREY_50_PERCENT.getIndex());
            xs.setLeftBorderColor(IndexedColors.GREY_50_PERCENT.getIndex());
            xs.setRightBorderColor(IndexedColors.GREY_50_PERCENT.getIndex());
            xs.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            xs.setFillForegroundColor(new XSSFColor(new byte[]{(byte) 255, (byte) 193, (byte) 7},
                    new DefaultIndexedColorMap()));
            XSSFFont xf = (XSSFFont) font;
            xf.setColor(new XSSFColor(new byte[]{(byte) 33, (byte) 37, (byte) 41}, new DefaultIndexedColorMap()));
            xs.setFont(xf);
            xs.setDataFormat((short) 49);
            return xs;
        }
        base.setAlignment(HorizontalAlignment.CENTER);
        base.setFont(font);
        return base;
    }
}
