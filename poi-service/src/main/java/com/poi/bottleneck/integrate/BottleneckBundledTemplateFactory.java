package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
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
import org.apache.poi.xssf.usermodel.DefaultIndexedColorMap;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/**
 * 生成服务端内置「用户端模板」BA 内嵌区 xlsx（含单元格样式、行高列宽）。
 * 落盘文件见 {@code src/main/resources/bottleneck/bundled-user-layout.xlsx}。
 */
public final class BottleneckBundledTemplateFactory {

    private static final byte[] HDR_FILL = { (byte) 217, (byte) 217, (byte) 217 };
    private static final byte[] LABEL_FILL = { (byte) 242, (byte) 242, (byte) 242 };
    private static final byte[] ORD_GAP_FILL = { (byte) 255, (byte) 242, (byte) 204 };
    /** 制程组头黄底（对齐用户端 PCBA 行） */
    private static final byte[] PCBA_FILL = { (byte) 255, (byte) 255, (byte) 0 };

    private BottleneckBundledTemplateFactory() {
    }

    public static Workbook create() {
        XSSFWorkbook wb = new XSSFWorkbook();
        Sheet sh = wb.createSheet(BottleneckConstants.USER_SHEET_NAME);
        StyleSet styles = new StyleSet(wb);
        writeMarkers(sh);
        writeHeaders(sh, styles);
        writeBlock(sh, styles);
        applyColumnWidths(sh);
        applyRowHeights(sh);
        return wb;
    }

    private static void writeMarkers(Sheet sh) {
        BottleneckExcelUtils.setCellString(sh, 0, 25, BottleneckConstants.USER_CLIENT_MARKER);
        BottleneckExcelUtils.setCellString(sh, 1, 25, BottleneckConstants.MARKER_LAYOUT_EMBED);
    }

    private static void writeHeaders(Sheet sh, StyleSet styles) {
        set(sh, BottleneckConstants.ROW_LT_DAYS, BottleneckConstants.COL_RD_OPEN, "天数", styles.header);
        set(sh, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_PROD_RISK, "投产风险", styles.header);
        set(sh, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_ORD_RISK, "订单风险", styles.header);
        set(sh, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_REMARK, "备注", styles.header);
        set(sh, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_SHARED, "公用/专用", styles.header);
        set(sh, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_CATEGORY, "品类", styles.header);
        set(sh, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_RD_STK_M5000, "RD库存-5000/5001", styles.header);
        set(sh, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_RD_STK_M2000, "RD库存-2000/2002", styles.header);
        set(sh, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_MFG_STK_M5000, "MFG库存-5000/5001", styles.header);
        set(sh, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_MFG_STK_M2000, "MFG库存-2000/2002", styles.header);
        set(sh, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_MFG_STK_M1000, "MFG库存-1000", styles.header);
        set(sh, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_BUY, "采购", styles.header);
        set(sh, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_PN, "BOM料号", styles.header);
        set(sh, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_VER, "版本", styles.header);
        set(sh, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_DESC, "描述", styles.header);
        set(sh, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_SUPP, "供应商", styles.header);
        set(sh, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_LT, "L/T", styles.header);
        set(sh, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_OVER_ISSUE, "超领", styles.header);
        set(sh, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_RD_STK, "RD库存-1000", styles.header);
        set(sh, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_RD_OPEN, "RD未清-总", styles.header);
        set(sh, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_RD_OPR, "RD OPO-总", styles.header);
        set(sh, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_ITEM, "项目", styles.header);
        set(sh, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_QTY, "用量", styles.header);
        set(sh, BottleneckConstants.ROW_PLAN_SUM, BottleneckConstants.COL_REMARK, "备注投产计划", styles.label);
        set(sh, BottleneckConstants.ROW_PLAN_SUM, BottleneckConstants.COL_ITEM, "投产计划", styles.label);
        set(sh, BottleneckConstants.ROW_PCBA, BottleneckConstants.COL_REMARK, "备注投产计划", styles.label);
        set(sh, BottleneckConstants.ROW_PCBA, BottleneckConstants.COL_ITEM, "PCBA", styles.label);
        paintRowStyle(sh, BottleneckConstants.ROW_PCBA, 1, BottleneckConstants.COL_TAIL_END, styles.pcbaRow);
        set(sh, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_TAIL_START, BottleneckTailHeaders.GAP_DAYS,
                styles.header);
        set(sh, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_TAIL_START + 1, BottleneckTailHeaders.MOQ_LEGACY,
                styles.header);
        set(sh, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_TAIL_START + 2, BottleneckTailHeaders.PROJ_LT,
                styles.header);
        set(sh, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_TAIL_START + 3, BottleneckTailHeaders.TOTAL_LT,
                styles.header);
        set(sh, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_TAIL_START + 4, BottleneckTailHeaders.PROJ_REPL,
                styles.header);
        set(sh, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_TAIL_START + 5, BottleneckTailHeaders.TOTAL_REPL,
                styles.header);
        set(sh, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_TAIL_START + 6, BottleneckTailHeaders.REPLEN_QTY,
                styles.header);
        set(sh, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_TAIL_START + 7, BottleneckTailHeaders.STOCK_KIT,
                styles.header);
        set(sh, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_TAIL_START + 8, BottleneckTailHeaders.LT_RATIO,
                styles.header);
        set(sh, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_TAIL_START + 9, BottleneckTailHeaders.ORDER_NOTE,
                styles.header);
        paintRowStyle(sh, BottleneckConstants.ROW_HDR, 1, BottleneckConstants.COL_TAIL_END, styles.header);
        paintRowStyle(sh, BottleneckConstants.ROW_LT_DAYS, 1, BottleneckConstants.COL_WEEK_START - 1, styles.header);
    }

    private static void writeBlock(Sheet sh, StyleSet styles) {
        set(sh, BottleneckConstants.ROW_DATA_START, BottleneckConstants.COL_ITEM, "机型", styles.label);
        set(sh, BottleneckConstants.ROW_DATA_START + 1, BottleneckConstants.COL_ITEM, "其他机种", styles.label);
        set(sh, BottleneckConstants.ROW_DATA_START + 2, BottleneckConstants.COL_ITEM, "到料计划", styles.label);
        set(sh, BottleneckConstants.ROW_DATA_START + 3, BottleneckConstants.COL_ITEM, "投产缺口", styles.label);
        set(sh, BottleneckConstants.ROW_DATA_START + 4, BottleneckConstants.COL_ITEM, "订单缺口", styles.label);
        int blockEnd = BottleneckConstants.ROW_DATA_START + BottleneckConstants.BLOCK_SIZE - 1;
        for (int r = BottleneckConstants.ROW_DATA_START; r <= blockEnd; r++) {
            CellStyle rowStyle = r == blockEnd ? styles.ordGapRow : styles.data;
            paintRowStyle(sh, r, 1, BottleneckConstants.COL_TAIL_END, rowStyle);
            set(sh, r, BottleneckConstants.COL_ITEM, cellText(sh, r, BottleneckConstants.COL_ITEM), styles.label);
        }
        paintWeekCols(sh, BottleneckConstants.ROW_DATA_START, blockEnd, styles.week);
        paintStockNumCols(sh, BottleneckConstants.ROW_DATA_START, blockEnd, styles.stockNum);
        mergeBlockIdentityCols(sh, BottleneckConstants.ROW_DATA_START, blockEnd);
    }

    private static void mergeBlockIdentityCols(Sheet sh, int row1, int row2) {
        int r1 = BottleneckExcelUtils.layoutRow(row1) - 1;
        int r2 = BottleneckExcelUtils.layoutRow(row2) - 1;
        int buy = BottleneckExcelUtils.layoutCol(BottleneckConstants.COL_BUY) - 1;
        int pn = BottleneckExcelUtils.layoutCol(BottleneckConstants.COL_PN) - 1;
        sh.addMergedRegion(new CellRangeAddress(r1, r2, buy, buy));
        sh.addMergedRegion(new CellRangeAddress(r1, r2, pn, pn));
    }

    private static void paintStockNumCols(Sheet sh, int row1, int row2, CellStyle stockNum) {
        int[] cols = {
                BottleneckConstants.COL_RD_STK_M5000,
                BottleneckConstants.COL_RD_STK_M2000,
                BottleneckConstants.COL_MFG_STK_M5000,
                BottleneckConstants.COL_MFG_STK_M2000,
                BottleneckConstants.COL_MFG_STK_M1000,
                BottleneckConstants.COL_RD_OPR,
                BottleneckConstants.COL_RD_STK,
                BottleneckConstants.COL_RD_OPEN
        };
        for (int r = row1; r <= row2; r++) {
            for (int c : cols) {
                ensureCell(sh, r, c).setCellStyle(stockNum);
            }
        }
    }

    private static void paintWeekCols(Sheet sh, int row1, int row2, CellStyle weekStyle) {
        for (int r = row1; r <= row2; r++) {
            for (int c = BottleneckConstants.COL_WEEK_START; c <= BottleneckConstants.COL_TAIL_START - 1; c++) {
                Cell cell = ensureCell(sh, r, c);
                if (cell.getStringCellValue().isEmpty()) {
                    cell.setCellStyle(weekStyle);
                }
            }
        }
    }

    private static void paintRowStyle(Sheet sh, int layoutRow, int col1, int col2, CellStyle style) {
        for (int c = col1; c <= col2; c++) {
            ensureCell(sh, layoutRow, c).setCellStyle(style);
        }
    }

    private static String cellText(Sheet sh, int layoutRow, int layoutCol) {
        return BottleneckExcelUtils.cellString(sh,
                BottleneckExcelUtils.layoutRow(layoutRow) - 1,
                BottleneckExcelUtils.layoutCol(layoutCol) - 1);
    }

    private static void set(Sheet sh, int layoutRow, int layoutCol, String value, CellStyle style) {
        Cell cell = ensureCell(sh, layoutRow, layoutCol);
        cell.setCellValue(value);
        cell.setCellStyle(style);
    }

    private static Cell ensureCell(Sheet sh, int layoutRow, int layoutCol) {
        int r = BottleneckExcelUtils.layoutRow(layoutRow) - 1;
        int c = BottleneckExcelUtils.layoutCol(layoutCol) - 1;
        Row row = sh.getRow(r);
        if (row == null) {
            row = sh.createRow(r);
        }
        Cell cell = row.getCell(c);
        if (cell == null) {
            cell = row.createCell(c);
        }
        return cell;
    }

    private static void applyColumnWidths(Sheet sh) {
        int[] widths = {
                1, 2800, 3200, 3200, 3200, 3600, 3600, 3600, 2800, 4200,
                2800, 5200, 3600, 2800, 2800, 3600, 3600, 3200, 2800
        };
        for (int i = 0; i < widths.length; i++) {
            sh.setColumnWidth(BottleneckExcelUtils.layoutCol(i + 1) - 1, widths[i]);
        }
        for (int c = BottleneckConstants.COL_WEEK_START; c <= BottleneckConstants.COL_TAIL_END; c++) {
            sh.setColumnWidth(BottleneckExcelUtils.layoutCol(c) - 1, 3000);
        }
    }

    private static void applyRowHeights(Sheet sh) {
        setHeight(sh, BottleneckConstants.ROW_LT_DAYS, 420);
        setHeight(sh, BottleneckConstants.ROW_HDR, 480);
        for (int r = BottleneckConstants.ROW_DATA_START; r < BottleneckConstants.ROW_DATA_START
                + BottleneckConstants.BLOCK_SIZE; r++) {
            setHeight(sh, r, 360);
        }
        setHeight(sh, BottleneckConstants.ROW_PCBA, 360);
        setHeight(sh, BottleneckConstants.ROW_PLAN_SUM, 360);
    }

    private static void setHeight(Sheet sh, int layoutRow, int twips) {
        Row row = sh.getRow(BottleneckExcelUtils.layoutRow(layoutRow) - 1);
        if (row != null) {
            row.setHeight((short) twips);
        }
    }

    private static final class StyleSet {
        final CellStyle header;
        final CellStyle label;
        final CellStyle data;
        final CellStyle stockNum;
        final CellStyle ordGapRow;
        final CellStyle week;
        final CellStyle pcbaRow;

        StyleSet(XSSFWorkbook wb) {
            header = bordered(wb, HDR_FILL, true, HorizontalAlignment.CENTER);
            label = bordered(wb, LABEL_FILL, true, HorizontalAlignment.LEFT);
            data = bordered(wb, null, false, HorizontalAlignment.GENERAL);
            stockNum = bordered(wb, null, false, HorizontalAlignment.GENERAL);
            stockNum.setDataFormat(wb.createDataFormat().getFormat(BottleneckConstants.NUM_FMT_STOCK_THOUSAND));
            ordGapRow = bordered(wb, ORD_GAP_FILL, true, HorizontalAlignment.GENERAL);
            week = bordered(wb, null, false, HorizontalAlignment.CENTER);
            pcbaRow = bordered(wb, PCBA_FILL, true, HorizontalAlignment.GENERAL);
        }

        private static CellStyle bordered(XSSFWorkbook wb, byte[] fillRgb, boolean bold,
                HorizontalAlignment align) {
            XSSFCellStyle st = wb.createCellStyle();
            Font font = wb.createFont();
            font.setFontHeightInPoints((short) 10);
            font.setFontName("微软雅黑");
            if (bold) {
                font.setBold(true);
            }
            st.setFont(font);
            st.setAlignment(align);
            st.setVerticalAlignment(VerticalAlignment.CENTER);
            st.setWrapText(true);
            st.setBorderTop(BorderStyle.THIN);
            st.setBorderBottom(BorderStyle.THIN);
            st.setBorderLeft(BorderStyle.THIN);
            st.setBorderRight(BorderStyle.THIN);
            st.setTopBorderColor(IndexedColors.GREY_50_PERCENT.getIndex());
            st.setBottomBorderColor(IndexedColors.GREY_50_PERCENT.getIndex());
            st.setLeftBorderColor(IndexedColors.GREY_50_PERCENT.getIndex());
            st.setRightBorderColor(IndexedColors.GREY_50_PERCENT.getIndex());
            if (fillRgb != null) {
                st.setFillPattern(FillPatternType.SOLID_FOREGROUND);
                st.setFillForegroundColor(new XSSFColor(fillRgb, new DefaultIndexedColorMap()));
            }
            return st;
        }
    }
}
