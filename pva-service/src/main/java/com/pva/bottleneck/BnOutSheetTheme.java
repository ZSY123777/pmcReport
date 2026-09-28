package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.apache.poi.xssf.usermodel.DefaultIndexedColorMap;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 瓶颈汇总/机种输出表版式（对齐用户端模板灰底表头、橙底订单缺口行）。 */
public final class BnOutSheetTheme {

    /** 负数用减号并标红，不用会计括号。 */
    static final String FMT_STOCK = "#,##0;[Red]-#,##0;\"-\"";
    static final String FMT_PERCENT = "0%";
    /** 项目需求/总需求 L/T：百分号后保留两位（如 0.04%）。 */
    static final String FMT_LT_RATIO = "0.00%";

    public final CellStyle header;
    public final CellStyle monthHeader;
    public final CellStyle label;
    public final CellStyle data;
    public final CellStyle metaText;
    public final CellStyle metaQty;
    public final CellStyle metaGapDays;
    public final CellStyle metaLtRatio;
    public final CellStyle metaPct;
    public final CellStyle metaMergeTop;
    public final CellStyle metaMergeTopQty;
    public final CellStyle metaMergeTopGapDays;
    public final CellStyle metaMergeTopLtRatio;
    public final CellStyle weekFormula;
    public final CellStyle weekGap;
    /** 订单缺口行标签列（橙底）。 */
    public final CellStyle weekOrdGap;
    /** 订单缺口周列：L/T 范围内。 */
    public final CellStyle weekOrdGapLt;
    /** 订单缺口周列：L/T 范围外。 */
    public final CellStyle weekOrdGapBeyondLt;
    public final CellStyle pcbaRow;

    private final BnRiskTheme riskTheme;
    private final XSSFWorkbook workbook;
    private final XSSFFont yahei10;
    private final CellStyle[][] identityBorderCache = new CellStyle[2][16];
    private final Map<Long, CellStyle> blockBorderFromBaseCache = new HashMap<>();

    private BnOutSheetTheme(XSSFWorkbook workbook, XSSFFont yahei10, BnRiskTheme riskTheme,
                            CellStyle header, CellStyle monthHeader, CellStyle label, CellStyle data,
                            CellStyle metaText, CellStyle metaQty, CellStyle metaGapDays, CellStyle metaLtRatio,
                            CellStyle metaPct, CellStyle metaMergeTop,
                            CellStyle metaMergeTopQty, CellStyle metaMergeTopGapDays,
                            CellStyle metaMergeTopLtRatio, CellStyle weekFormula, CellStyle weekGap,
                            CellStyle weekOrdGap, CellStyle weekOrdGapLt, CellStyle weekOrdGapBeyondLt,
                            CellStyle pcbaRow) {
        this.workbook = workbook;
        this.yahei10 = yahei10;
        this.riskTheme = riskTheme;
        this.header = header;
        this.monthHeader = monthHeader;
        this.label = label;
        this.data = data;
        this.metaText = metaText;
        this.metaQty = metaQty;
        this.metaGapDays = metaGapDays;
        this.metaLtRatio = metaLtRatio;
        this.metaPct = metaPct;
        this.metaMergeTop = metaMergeTop;
        this.metaMergeTopQty = metaMergeTopQty;
        this.metaMergeTopGapDays = metaMergeTopGapDays;
        this.metaMergeTopLtRatio = metaMergeTopLtRatio;
        this.weekFormula = weekFormula;
        this.weekGap = weekGap;
        this.weekOrdGap = weekOrdGap;
        this.weekOrdGapLt = weekOrdGapLt;
        this.weekOrdGapBeyondLt = weekOrdGapBeyondLt;
        this.pcbaRow = pcbaRow;
    }

    public CellStyle weekOrdGapWeekCell(int weekIndex, int ltDays, java.util.List<String> periodLabels) {
        return BnOrdGapWeekStyle.withinLt(weekIndex, ltDays, periodLabels, java.time.LocalDate.now())
                ? weekOrdGapLt : weekOrdGapBeyondLt;
    }

    CellStyle remarkBorder(int edges) {
        return riskTheme.remarkBorder(edges);
    }

    CellStyle riskRemarkBorder(String risk, int edges) {
        return riskTheme.riskRemarkBorder(risk, edges);
    }

    /** 周列/项目列：保留原单元格底色与格式，块内行无内横线。 */
    CellStyle cellWithBlockBorder(CellStyle base, int edges) {
        if (!(base instanceof XSSFCellStyle)) {
            return base;
        }
        XSSFCellStyle xbase = (XSSFCellStyle) base;
        int idx = edges & 0xF;
        long key = ((long) xbase.getIndex() << 4) | idx;
        CellStyle cached = blockBorderFromBaseCache.get(key);
        if (cached != null) {
            return cached;
        }
        CellStyle st = BnSummaryBorderSupport.cellWithVerticalBlockBorders(workbook, xbase, edges);
        blockBorderFromBaseCache.put(key, st);
        return st;
    }

    CellStyle weekBlockBorder(int blockLine, int weekOneBased, int edges, int ltDays, List<String> periodLabels) {
        CellStyle base = weekFormula;
        if (blockLine == 3) {
            base = weekGap;
        } else if (blockLine == 4) {
            base = weekOrdGapWeekCell(weekOneBased - 1, ltDays, periodLabels);
        }
        return cellWithBlockBorder(base, edges);
    }

    CellStyle labelBlockBorder(int edges) {
        return cellWithBlockBorder(label, edges);
    }

    CellStyle identityBorder(boolean qty, int edges) {
        int idx = edges & 0xF;
        int slot = qty ? 1 : 0;
        CellStyle cached = identityBorderCache[slot][idx];
        if (cached != null) {
            return cached;
        }
        String fmt = qty ? FMT_STOCK : null;
        XSSFCellStyle st = mergeBorderCell(workbook, yahei10, 255, 255, 255, fmt);
        BnSummaryBorderSupport.applyVerticalColumnBorders(st, edges);
        identityBorderCache[slot][idx] = st;
        return st;
    }

    public static BnOutSheetTheme create(Workbook wb) {
        XSSFWorkbook xssf = wb instanceof SXSSFWorkbook
                ? ((SXSSFWorkbook) wb).getXSSFWorkbook()
                : (XSSFWorkbook) wb;
        XSSFFont yahei10 = font(xssf, "微软雅黑", 10, false);
        XSSFFont yahei10Bold = font(xssf, "微软雅黑", 10, true);
        BnRiskTheme riskTheme = new BnRiskTheme(xssf, yahei10);
        return new BnOutSheetTheme(
                xssf,
                yahei10,
                riskTheme,
                cell(xssf, yahei10Bold, 217, 217, 217, HorizontalAlignment.CENTER, null, BorderStyle.THIN,
                        VerticalAlignment.CENTER),
                cell(xssf, yahei10Bold, 217, 217, 217, HorizontalAlignment.CENTER,
                        BnSummarySheetTheme.FMT_MONTH, BorderStyle.THIN, VerticalAlignment.CENTER),
                cell(xssf, yahei10, 242, 242, 242, HorizontalAlignment.LEFT, null, BorderStyle.THIN,
                        VerticalAlignment.CENTER),
                cell(xssf, yahei10, 255, 255, 255, HorizontalAlignment.GENERAL, null, BorderStyle.THIN,
                        VerticalAlignment.CENTER),
                cell(xssf, yahei10, 255, 255, 255, HorizontalAlignment.LEFT, null, BorderStyle.THIN,
                        VerticalAlignment.TOP),
                cell(xssf, yahei10, 255, 255, 255, HorizontalAlignment.LEFT, FMT_STOCK, BorderStyle.THIN,
                        VerticalAlignment.TOP),
                cell(xssf, yahei10, 255, 255, 255, HorizontalAlignment.LEFT, FMT_STOCK, BorderStyle.THIN,
                        VerticalAlignment.TOP),
                cell(xssf, yahei10, 255, 255, 255, HorizontalAlignment.LEFT, FMT_LT_RATIO, BorderStyle.THIN,
                        VerticalAlignment.TOP),
                cell(xssf, yahei10, 255, 255, 255, HorizontalAlignment.LEFT, FMT_PERCENT, BorderStyle.THIN,
                        VerticalAlignment.TOP),
                mergeTopBorderCell(xssf, yahei10, 255, 255, 255, null),
                mergeTopBorderCell(xssf, yahei10, 255, 255, 255, FMT_STOCK),
                mergeTopBorderCell(xssf, yahei10, 255, 255, 255, FMT_STOCK),
                mergeTopBorderCell(xssf, yahei10, 255, 255, 255, FMT_LT_RATIO),
                cell(xssf, yahei10, 255, 255, 255, HorizontalAlignment.LEFT, FMT_STOCK, BorderStyle.THIN,
                        VerticalAlignment.CENTER),
                cell(xssf, yahei10, 255, 255, 255, HorizontalAlignment.LEFT, FMT_STOCK, BorderStyle.THIN,
                        VerticalAlignment.CENTER),
                cell(xssf, yahei10, 255, 242, 204, HorizontalAlignment.LEFT, FMT_STOCK, BorderStyle.THIN,
                        VerticalAlignment.CENTER),
                cell(xssf, yahei10, BnOrdGapWeekStyle.LT_GREEN_R, BnOrdGapWeekStyle.LT_GREEN_G,
                        BnOrdGapWeekStyle.LT_GREEN_B, HorizontalAlignment.LEFT, FMT_STOCK, BorderStyle.THIN,
                        VerticalAlignment.CENTER),
                cell(xssf, yahei10, BnOrdGapWeekStyle.BEYOND_LT_GRAY, BnOrdGapWeekStyle.BEYOND_LT_GRAY,
                        BnOrdGapWeekStyle.BEYOND_LT_GRAY, HorizontalAlignment.LEFT, FMT_STOCK, BorderStyle.THIN,
                        VerticalAlignment.CENTER),
                cell(xssf, yahei10Bold, 255, 255, 0, HorizontalAlignment.LEFT, FMT_STOCK, BorderStyle.THIN,
                        VerticalAlignment.CENTER));
    }

    public static void applyLayout(Sheet sheet, int weekCount) {
        sheet.setDisplayGridlines(false);
        int[] widths = {2800, 3200, 3200, 3200, 3600, 3600, 3600, 2800, 4200, 2800, 5200, 3600, 2800, 2800,
                3600, 3600, 3200, 2800};
        for (int i = 0; i < widths.length; i++) {
            sheet.setColumnWidth(i, widths[i]);
        }
        int tailGap = BnOutLayout.tailGapCol(weekCount);
        int tailStart = BnOutLayout.tailStartCol(weekCount);
        for (int c = BnOutLayout.COL_WEEK_START; c < tailGap; c++) {
            sheet.setColumnWidth(c - 1, 3000);
        }
        for (int c = tailGap; c < tailStart; c++) {
            sheet.setColumnWidth(c - 1, 600);
        }
        for (int c = tailStart; c <= BnOutLayout.COL_OUTPUT_MAX; c++) {
            sheet.setColumnWidth(c - 1, 3000);
        }
    }

    public static void applyHeaderRowHeights(Sheet sheet) {
        setRowHeight(sheet, BnOutLayout.ROW_LT_DAYS, 420);
        setRowHeight(sheet, BnOutLayout.ROW_HDR, 480);
    }

    public static void setBlockRowHeights(Sheet sheet, int baseRow) {
        for (int i = 0; i < BnOutLayout.BLOCK_SIZE; i++) {
            setRowHeight(sheet, baseRow + i, 360);
        }
    }

    /** 大替代组多料号竖排时加高主行。 */
    public static void setMainRowHeight(Sheet sheet, int mainRow, int pnLines) {
        int lines = Math.max(1, pnLines);
        setRowHeight(sheet, mainRow, Math.min(360 + (lines - 1) * 180, 1200));
    }

    private static void setRowHeight(Sheet sheet, int layoutRow, int twips) {
        Row row = sheet.getRow(layoutRow - 1);
        if (row != null) {
            row.setHeight((short) twips);
        }
    }

    private static XSSFFont font(XSSFWorkbook wb, String name, int pt, boolean bold) {
        XSSFFont f = wb.createFont();
        f.setFontName(name);
        f.setFontHeightInPoints((short) pt);
        f.setBold(bold);
        return f;
    }

    private static XSSFCellStyle mergeBorderCell(XSSFWorkbook wb, Font font, int r, int g, int b, String fmt) {
        XSSFCellStyle st = wb.createCellStyle();
        st.setFont(font);
        st.setAlignment(HorizontalAlignment.LEFT);
        st.setVerticalAlignment(VerticalAlignment.TOP);
        st.setWrapText(true);
        st.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        st.setFillForegroundColor(new XSSFColor(new byte[]{(byte) r, (byte) g, (byte) b}, new DefaultIndexedColorMap()));
        if (fmt != null) {
            st.setDataFormat(wb.createDataFormat().getFormat(fmt));
        }
        return st;
    }

    /** 纵向合并区首行：靠上 + 列间竖线 + 块顶横线（Excel 合并后仅首格样式生效）。 */
    private static XSSFCellStyle mergeTopBorderCell(XSSFWorkbook wb, Font font, int r, int g, int b, String fmt) {
        XSSFCellStyle st = mergeBorderCell(wb, font, r, g, b, fmt);
        BnSummaryBorderSupport.applyVerticalColumnBorders(st,
                BnSummaryBorderSupport.EDGE_TOP | BnSummaryBorderSupport.EDGE_LEFT | BnSummaryBorderSupport.EDGE_RIGHT);
        return st;
    }

    private static XSSFCellStyle cell(XSSFWorkbook wb, Font font, int r, int g, int b,
                                      HorizontalAlignment align, String fmt, BorderStyle border,
                                      VerticalAlignment vertical) {
        XSSFCellStyle st = wb.createCellStyle();
        st.setFont(font);
        st.setAlignment(align);
        st.setVerticalAlignment(vertical);
        st.setWrapText(true);
        st.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        st.setFillForegroundColor(new XSSFColor(new byte[]{(byte) r, (byte) g, (byte) b}, new DefaultIndexedColorMap()));
        st.setBorderTop(border);
        st.setBorderBottom(border);
        st.setBorderLeft(border);
        st.setBorderRight(border);
        st.setTopBorderColor(IndexedColors.GREY_50_PERCENT.getIndex());
        st.setBottomBorderColor(IndexedColors.GREY_50_PERCENT.getIndex());
        st.setLeftBorderColor(IndexedColors.GREY_50_PERCENT.getIndex());
        st.setRightBorderColor(IndexedColors.GREY_50_PERCENT.getIndex());
        if (fmt != null) {
            st.setDataFormat(wb.createDataFormat().getFormat(fmt));
        }
        return st;
    }
}
