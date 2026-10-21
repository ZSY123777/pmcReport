package com.pva.proddemand;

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
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.RegionUtil;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import java.awt.Color;
import java.util.List;
import java.util.Map;

/** 投产明细 Sheet：PC 分色、边框、列宽行高。 */
public final class PpDetailSheetPresenter {

    private static final Color[] PC_BAND = {
            new Color(232, 245, 255),
            new Color(255, 243, 224),
            new Color(237, 233, 254),
            new Color(236, 253, 245)
    };

    private PpDetailSheetPresenter() {
    }

    public static void apply(Sheet sheet, Workbook wb, PpSheetLayout layout, int dataStartRow1, int dataEndRow1,
                             List<Map<String, Object>> rowMetaInOrder) {
        if (sheet == null || wb == null || layout == null || rowMetaInOrder == null || rowMetaInOrder.isEmpty()) {
            return;
        }
        CellStyle textBand = null;
        CellStyle numBand = null;
        CellStyle itemEmphasis = null;
        String lastPc = null;
        int bandIdx = -1;
        int lastCol = Math.max(layout.itemCol + 1, 20);
        for (int i = 0; i < rowMetaInOrder.size(); i++) {
            int excelRow1 = dataStartRow1 + i;
            Row row = sheet.getRow(excelRow1 - 1);
            if (row == null) {
                continue;
            }
            Map<String, Object> meta = rowMetaInOrder.get(i);
            String pc = PpDetailExportOrder.pcKey(meta);
            if (!pc.equals(lastPc)) {
                bandIdx = (bandIdx + 1) % PC_BAND.length;
                lastPc = pc;
                textBand = bandStyle(wb, PC_BAND[bandIdx], false);
                numBand = bandStyle(wb, PC_BAND[bandIdx], true);
                itemEmphasis = itemStyle(wb, PC_BAND[bandIdx]);
            }
            row.setHeightInPoints(18f);
            for (int c = 0; c <= lastCol; c++) {
                Cell cell = row.getCell(c);
                if (cell == null) {
                    continue;
                }
                if (c == layout.itemCol) {
                    cell.setCellStyle(itemEmphasis);
                } else if (c >= layout.joinColStart && c <= layout.itemCol) {
                    cell.setCellStyle(textBand);
                } else {
                    cell.setCellStyle(numBand);
                }
            }
        }
        autoSizeMetaColumns(sheet, layout);
    }

    private static CellStyle bandStyle(Workbook wb, Color fill, boolean numeric) {
        XSSFCellStyle st = (XSSFCellStyle) wb.createCellStyle();
        st.setFillForegroundColor(new XSSFColor(fill, null));
        st.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        st.setBorderTop(BorderStyle.THIN);
        st.setBorderBottom(BorderStyle.THIN);
        st.setBorderLeft(BorderStyle.THIN);
        st.setBorderRight(BorderStyle.THIN);
        st.setTopBorderColor(IndexedColors.GREY_50_PERCENT.getIndex());
        st.setBottomBorderColor(IndexedColors.GREY_50_PERCENT.getIndex());
        st.setLeftBorderColor(IndexedColors.GREY_50_PERCENT.getIndex());
        st.setRightBorderColor(IndexedColors.GREY_50_PERCENT.getIndex());
        st.setVerticalAlignment(VerticalAlignment.CENTER);
        st.setAlignment(numeric ? HorizontalAlignment.CENTER : HorizontalAlignment.LEFT);
        st.setWrapText(!numeric);
        return st;
    }

    private static CellStyle itemStyle(Workbook wb, Color fill) {
        XSSFCellStyle st = (XSSFCellStyle) bandStyle(wb, fill, false);
        Font font = wb.createFont();
        font.setBold(true);
        st.setFont(font);
        return st;
    }

    private static void autoSizeMetaColumns(Sheet sheet, PpSheetLayout layout) {
        for (int c = layout.joinColStart; c <= layout.itemCol; c++) {
            try {
                sheet.autoSizeColumn(c);
                int w = sheet.getColumnWidth(c);
                sheet.setColumnWidth(c, Math.min(12000, Math.max(w, 2400)));
            } catch (Exception ignored) {
                /* ignore */
            }
        }
    }

    public static void outlinePcBlocks(Sheet sheet, int dataStartRow1, List<Map<String, Object>> rowMetaInOrder) {
        if (rowMetaInOrder == null || rowMetaInOrder.size() < 2) {
            return;
        }
        String pc = PpDetailExportOrder.pcKey(rowMetaInOrder.get(0));
        int blockStart = 0;
        for (int i = 1; i <= rowMetaInOrder.size(); i++) {
            String next = i < rowMetaInOrder.size() ? PpDetailExportOrder.pcKey(rowMetaInOrder.get(i)) : "\u0000";
            if (!next.equals(pc)) {
                int r0 = dataStartRow1 + blockStart;
                int r1 = dataStartRow1 + i - 1;
                if (r1 > r0) {
                    CellRangeAddress box = new CellRangeAddress(r0 - 1, r1 - 1, 0, 0);
                    RegionUtil.setBorderBottom(BorderStyle.MEDIUM, box, sheet);
                }
                blockStart = i;
                pc = next;
            }
        }
    }
}
