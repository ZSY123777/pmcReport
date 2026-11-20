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
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.apache.poi.xssf.usermodel.DefaultIndexedColorMap;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/** 瓶颈汇总表样式：正文统一左对齐；周列按行类型着色（仅从机种列右侧周列开始）。 */
public final class BnSummarySheetTheme {

    /** 负数用减号，不用会计括号，避免与 Excel 错误标记混淆。 */
    static final String FMT_STOCK = "#,##0;[Red]-#,##0;\"-\"";
    static final String FMT_PERCENT = "0%";
    static final String FMT_MONTH = BnExportStyles.FMT_MONTH_HEADER;

    public final CellStyle header;
    public final CellStyle monthHeader;
    public final CellStyle legend;
    public final CellStyle body;
    public final CellStyle bodyQty;
    public final CellStyle bodyPct;
    /** 合并区 A~H：靠上、仅外框线。 */
    public final CellStyle bodyMergeTop;
    /** 采购列块内重复值：白字白底，供筛选、视觉上仍像合并。 */
    public final CellStyle bodyBuyFilterGhost;
    /** 机种列之前合并区：纯白，仅左右列竖线（无横线）；靠上左。 */
    public final CellStyle colBorderOnly;
    public final CellStyle colBorderOnlyQty;
    public final CellStyle colBorderOnlyTop;
    public final CellStyle colBorderOnlyQtyTop;
    /** 备注/机种类型列：与机种列同行网格（含横线）。 */
    public final CellStyle preModelGrid;
    public final CellStyle remark;
    public final CellStyle weekPlain;
    public final CellStyle weekTotalDemand;
    public final CellStyle weekArrival;
    public final CellStyle weekGap;
    /** 订单缺口行标签列（浅黄底）。 */
    public final CellStyle weekOrderGap;
    public final CellStyle weekOrderGapLt;
    public final CellStyle weekOrderGapBeyondLt;
    /** 汇总行底色：从机种列起（与周列同色）。 */
    public final CellStyle aggTotalDemand;
    public final CellStyle aggArrival;
    public final CellStyle aggGap;
    public final CellStyle aggOrderGap;
    /** 订单缺口行：A~L 身份列浅绿（与 LT 内周列同色）。 */
    public final CellStyle identityOrderGap;
    public final CellStyle riskEmergency;
    public final CellStyle riskHigh;
    public final CellStyle riskPotential;
    public final CellStyle riskNew;
    /** 汇总行空白格：纯白、无边框，避免出现虚线网格。 */
    public final CellStyle blankWhite;
    /** 折叠的其他机种明细：与正文一致，无浅蓝底。 */
    private CellStyle otherDetail;
    private CellStyle otherDetailQty;
    private CellStyle otherDetailPct;
    private CellStyle otherDetailWeek;

    private final XSSFWorkbook workbook;
    private final XSSFFont yahei10;
    private final CellStyle[][] identityBorderCache = new CellStyle[2][16];
    private final CellStyle[] remarkBorderCache = new CellStyle[16];
    private final CellStyle[][] riskRemarkBorderCache = new CellStyle[4][16];
    private final java.util.Map<Long, CellStyle> blockBorderFromBaseCache = new java.util.HashMap<>();

    private BnSummarySheetTheme(XSSFWorkbook workbook, XSSFFont yahei10, CellStyle header, CellStyle monthHeader,
                                  CellStyle legend, CellStyle body,
                                  CellStyle bodyQty, CellStyle bodyPct, CellStyle bodyMergeTop,
                                  CellStyle bodyBuyFilterGhost,
                                  CellStyle colBorderOnly, CellStyle colBorderOnlyQty,
                                  CellStyle colBorderOnlyTop, CellStyle colBorderOnlyQtyTop,
                                  CellStyle preModelGrid, CellStyle remark, CellStyle weekPlain,
                                  CellStyle weekTotalDemand, CellStyle weekArrival, CellStyle weekGap,
                                  CellStyle weekOrderGap, CellStyle weekOrderGapLt, CellStyle weekOrderGapBeyondLt,
                                  CellStyle aggTotalDemand, CellStyle aggArrival,
                                  CellStyle aggGap, CellStyle aggOrderGap, CellStyle identityOrderGap,
                                  CellStyle riskEmergency, CellStyle riskHigh,
                                  CellStyle riskPotential, CellStyle riskNew, CellStyle blankWhite) {
        this.workbook = workbook;
        this.yahei10 = yahei10;
        this.header = header;
        this.monthHeader = monthHeader;
        this.legend = legend;
        this.body = body;
        this.bodyQty = bodyQty;
        this.bodyPct = bodyPct;
        this.bodyMergeTop = bodyMergeTop;
        this.bodyBuyFilterGhost = bodyBuyFilterGhost;
        this.colBorderOnly = colBorderOnly;
        this.colBorderOnlyQty = colBorderOnlyQty;
        this.colBorderOnlyTop = colBorderOnlyTop;
        this.colBorderOnlyQtyTop = colBorderOnlyQtyTop;
        this.preModelGrid = preModelGrid;
        this.remark = remark;
        this.weekPlain = weekPlain;
        this.weekTotalDemand = weekTotalDemand;
        this.weekArrival = weekArrival;
        this.weekGap = weekGap;
        this.weekOrderGap = weekOrderGap;
        this.weekOrderGapLt = weekOrderGapLt;
        this.weekOrderGapBeyondLt = weekOrderGapBeyondLt;
        this.aggTotalDemand = aggTotalDemand;
        this.aggArrival = aggArrival;
        this.aggGap = aggGap;
        this.aggOrderGap = aggOrderGap;
        this.identityOrderGap = identityOrderGap;
        this.riskEmergency = riskEmergency;
        this.riskHigh = riskHigh;
        this.riskPotential = riskPotential;
        this.riskNew = riskNew;
        this.blankWhite = blankWhite;
    }

    CellStyle otherDetail() {
        if (otherDetail == null) {
            otherDetail = cell(workbook, yahei10, 255, 255, 255,
                    HorizontalAlignment.LEFT, null, BorderMode.ALL);
        }
        return otherDetail;
    }

    CellStyle otherDetailQty() {
        if (otherDetailQty == null) {
            otherDetailQty = cell(workbook, yahei10, 255, 255, 255,
                    HorizontalAlignment.LEFT, FMT_STOCK, BorderMode.ALL);
        }
        return otherDetailQty;
    }

    CellStyle otherDetailPct() {
        if (otherDetailPct == null) {
            otherDetailPct = cell(workbook, yahei10, 255, 255, 255,
                    HorizontalAlignment.LEFT, FMT_PERCENT, BorderMode.ALL);
        }
        return otherDetailPct;
    }

    CellStyle otherDetailWeek() {
        if (otherDetailWeek == null) {
            otherDetailWeek = cell(workbook, yahei10, 255, 255, 255,
                    HorizontalAlignment.LEFT, FMT_STOCK, BorderMode.ALL);
        }
        return otherDetailWeek;
    }

    public CellStyle weekOrderGapWeekCell(int weekIndex, int ltDays, java.util.List<String> periodLabels) {
        return BnOrdGapWeekStyle.withinLt(weekIndex, ltDays, periodLabels, java.time.LocalDate.now())
                ? weekOrderGapLt : weekOrderGapBeyondLt;
    }

    private CellStyle titleHeader;
    private CellStyle titleMonthHeader;
    private CellStyle daysPlain;

    /**
     * 天数行（周列表头上方）：不带任何背景色，仅保留居中文字。
     * 汇总与分机种共用，用户明确要求该行不要底色。
     */
    CellStyle daysPlain() {
        if (daysPlain == null) {
            daysPlain = cell(workbook, yahei10, 255, 255, 255, HorizontalAlignment.CENTER, null,
                    BorderMode.NONE);
        }
        return daysPlain;
    }

    /** 列名标题行（仅一行）：#0070C0，白字。 */
    CellStyle titleHeader() {
        if (titleHeader == null) {
            XSSFFont font = font(workbook, "微软雅黑", 10, true);
            font.setColor(IndexedColors.WHITE.getIndex());
            titleHeader = cell(workbook, font, 0, 112, 192, HorizontalAlignment.LEFT, null, BorderMode.ALL);
        }
        return titleHeader;
    }

    CellStyle titleMonthHeader() {
        if (titleMonthHeader == null) {
            XSSFFont font = font(workbook, "微软雅黑", 10, true);
            font.setColor(IndexedColors.WHITE.getIndex());
            titleMonthHeader = cell(workbook, font, 0, 112, 192, HorizontalAlignment.LEFT, FMT_MONTH, BorderMode.ALL);
        }
        return titleMonthHeader;
    }

    private enum BorderMode {
        ALL, VERTICAL, NONE
    }

    public static BnSummarySheetTheme create(Workbook wb) {
        XSSFWorkbook xssf = wb instanceof SXSSFWorkbook
                ? ((SXSSFWorkbook) wb).getXSSFWorkbook()
                : (XSSFWorkbook) wb;
        XSSFFont yahei10 = font(xssf, "微软雅黑", 10, false);
        XSSFFont yahei10Bold = font(xssf, "微软雅黑", 10, true);
        XSSFFont yahei10Red = font(xssf, "微软雅黑", 10, false);
        yahei10Red.setColor(IndexedColors.RED.getIndex());
        XSSFFont yahei10White = font(xssf, "微软雅黑", 10, false);
        yahei10White.setColor(IndexedColors.WHITE.getIndex());
        // 标题行蓝底（#0070C0）需要白字粗体
        XSSFFont yahei10BoldWhite = font(xssf, "微软雅黑", 10, true);
        yahei10BoldWhite.setColor(IndexedColors.WHITE.getIndex());
        CellStyle bodyBuyFilterGhost = verticalBorderCell(xssf, yahei10White, 255, 255, 255,
                HorizontalAlignment.LEFT, null, VerticalAlignment.TOP, false, false);
        return new BnSummarySheetTheme(
                xssf,
                yahei10,
                cell(xssf, yahei10BoldWhite, 0, 112, 192, HorizontalAlignment.LEFT, null, BorderMode.ALL),
                cell(xssf, yahei10BoldWhite, 0, 112, 192, HorizontalAlignment.LEFT, FMT_MONTH, BorderMode.ALL),
                cell(xssf, yahei10, 255, 255, 255, HorizontalAlignment.LEFT, null, BorderMode.NONE),
                cell(xssf, yahei10, 255, 255, 255, HorizontalAlignment.LEFT, null, BorderMode.ALL),
                cell(xssf, yahei10, 255, 255, 255, HorizontalAlignment.LEFT, FMT_STOCK, BorderMode.ALL),
                cell(xssf, yahei10, 255, 255, 255, HorizontalAlignment.LEFT, FMT_PERCENT, BorderMode.ALL),
                mergeTopCell(xssf, yahei10),
                bodyBuyFilterGhost,
                verticalBorderCell(xssf, yahei10, 255, 255, 255, HorizontalAlignment.LEFT, null, VerticalAlignment.TOP, false, false),
                verticalBorderCell(xssf, yahei10, 255, 255, 255, HorizontalAlignment.LEFT, FMT_STOCK, VerticalAlignment.TOP, false, false),
                verticalBorderTopCell(xssf, yahei10, 255, 255, 255, HorizontalAlignment.LEFT, null),
                verticalBorderTopCell(xssf, yahei10, 255, 255, 255, HorizontalAlignment.LEFT, FMT_STOCK),
                gridCell(xssf, yahei10, 255, 255, 255, HorizontalAlignment.LEFT, null, VerticalAlignment.TOP),
                gridCell(xssf, yahei10, 255, 255, 255, HorizontalAlignment.LEFT, null, VerticalAlignment.TOP),
                cell(xssf, yahei10, 255, 255, 255, HorizontalAlignment.LEFT, FMT_STOCK, BorderMode.ALL),
                cell(xssf, yahei10, 208, 206, 206, HorizontalAlignment.LEFT, FMT_STOCK, BorderMode.ALL),
                cell(xssf, yahei10, 255, 255, 255, HorizontalAlignment.LEFT, FMT_STOCK, BorderMode.ALL),
                cell(xssf, yahei10, 255, 243, 202, HorizontalAlignment.LEFT, FMT_STOCK, BorderMode.ALL),
                cell(xssf, yahei10, BnOrdGapWeekStyle.LT_GREEN_R, BnOrdGapWeekStyle.LT_GREEN_G,
                        BnOrdGapWeekStyle.LT_GREEN_B, HorizontalAlignment.LEFT, FMT_STOCK, BorderMode.ALL),
                cell(xssf, yahei10, BnOrdGapWeekStyle.LT_GREEN_R, BnOrdGapWeekStyle.LT_GREEN_G,
                        BnOrdGapWeekStyle.LT_GREEN_B, HorizontalAlignment.LEFT, FMT_STOCK, BorderMode.ALL),
                cell(xssf, yahei10, BnOrdGapWeekStyle.BEYOND_LT_GRAY, BnOrdGapWeekStyle.BEYOND_LT_GRAY,
                        BnOrdGapWeekStyle.BEYOND_LT_GRAY, HorizontalAlignment.LEFT, FMT_STOCK, BorderMode.ALL),
                cell(xssf, yahei10, 208, 206, 206, HorizontalAlignment.LEFT, null, BorderMode.ALL),
                cell(xssf, yahei10, 255, 255, 255, HorizontalAlignment.LEFT, null, BorderMode.ALL),
                cell(xssf, yahei10, 255, 243, 202, HorizontalAlignment.LEFT, null, BorderMode.ALL),
                cell(xssf, yahei10, BnOrdGapWeekStyle.LT_GREEN_R, BnOrdGapWeekStyle.LT_GREEN_G,
                        BnOrdGapWeekStyle.LT_GREEN_B, HorizontalAlignment.LEFT, null, BorderMode.ALL),
                cell(xssf, yahei10, BnOrdGapWeekStyle.LT_GREEN_R, BnOrdGapWeekStyle.LT_GREEN_G,
                        BnOrdGapWeekStyle.LT_GREEN_B, HorizontalAlignment.LEFT, null, BorderMode.ALL),
                cell(xssf, yahei10, 255, 0, 0, HorizontalAlignment.LEFT, null, BorderMode.NONE),
                cell(xssf, yahei10, 255, 255, 0, HorizontalAlignment.LEFT, null, BorderMode.NONE),
                cell(xssf, yahei10, 146, 208, 80, HorizontalAlignment.LEFT, null, BorderMode.NONE),
                cell(xssf, yahei10, 0, 176, 240, HorizontalAlignment.LEFT, null, BorderMode.NONE),
                cell(xssf, yahei10, 255, 255, 255, HorizontalAlignment.LEFT, null, BorderMode.NONE));
    }

    /** 备注/机种类型列：块外框线，组内无横线。 */
    CellStyle remarkBorder(int edges) {
        int idx = edges & 0xF;
        CellStyle cached = remarkBorderCache[idx];
        if (cached != null) {
            return cached;
        }
        XSSFCellStyle st = verticalBorderCell(workbook, yahei10, 255, 255, 255,
                HorizontalAlignment.LEFT, null, VerticalAlignment.TOP, false, false);
        BnSummaryBorderSupport.applyEdges(st, edges);
        remarkBorderCache[idx] = st;
        return st;
    }

    /** 备注首行风险底色 + 块外框线。 */
    CellStyle riskRemarkBorder(String risk, int edges) {
        int riskIdx = riskIndex(risk);
        int idx = edges & 0xF;
        if (riskIdx < 0) {
            return remarkBorder(edges);
        }
        CellStyle cached = riskRemarkBorderCache[riskIdx][idx];
        if (cached != null) {
            return cached;
        }
        int[] rgb = riskRgb(riskIdx);
        XSSFCellStyle st = verticalBorderCell(workbook, yahei10, rgb[0], rgb[1], rgb[2],
                HorizontalAlignment.LEFT, null, VerticalAlignment.TOP, false, false);
        BnSummaryBorderSupport.applyEdges(st, edges);
        riskRemarkBorderCache[riskIdx][idx] = st;
        return st;
    }

    private static int riskIndex(String risk) {
        if ("紧急停线风险".equals(risk)) {
            return 0;
        }
        if ("高风险预警".equals(risk)) {
            return 1;
        }
        if ("潜在风险监控".equals(risk)) {
            return 2;
        }
        if ("新物料/项目导入".equals(risk)) {
            return 3;
        }
        return -1;
    }

    private static int[] riskRgb(int riskIdx) {
        switch (riskIdx) {
            case 0:
                return new int[]{255, 0, 0};
            case 1:
                return new int[]{255, 255, 0};
            case 2:
                return new int[]{146, 208, 80};
            case 3:
            default:
                return new int[]{0, 176, 240};
        }
    }

    /** 机种/周列：保留底色与格式，块内行无内横线。 */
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

    /** 合并区 A~K：按块内行位置返回独立框线样式（不共享、不经 RegionUtil）。 */
    CellStyle identityBorder(boolean qty, int edges) {
        int idx = edges & 0xF;
        int slot = qty ? 1 : 0;
        CellStyle cached = identityBorderCache[slot][idx];
        if (cached != null) {
            return cached;
        }
        String fmt = qty ? FMT_STOCK : null;
        XSSFCellStyle st = verticalBorderCell(workbook, yahei10, 255, 255, 255,
                HorizontalAlignment.LEFT, fmt, VerticalAlignment.TOP, false, false);
        BnSummaryBorderSupport.applyEdges(st, edges);
        identityBorderCache[slot][idx] = st;
        return st;
    }

    /** 机种列最小宽度（导出结束后按内容加宽）。 */
    static final int MODEL_COL_MIN_WIDTH = 5200;

    public static void applyLayout(Sheet sheet, int weekCount) {
        sheet.setDisplayGridlines(false);
        int[] widths = {3200, 2800, 3200, 4200, 2400, 7200, 5200, 2400, 3600, 3600, 3600, 4800, 3200, MODEL_COL_MIN_WIDTH,
                2800, 2800, 4200, 3600, 2800};
        for (int i = 0; i < widths.length; i++) {
            sheet.setColumnWidth(i, widths[i]);
        }
        int weekEnd = weekCount > 0 ? BnSummaryLayout.COL_WEEK_START + weekCount - 1 : BnSummaryLayout.COL_WEEK_START;
        for (int c = BnSummaryLayout.COL_WEEK_START; c <= weekEnd; c++) {
            sheet.setColumnWidth(c - 1, 3000);
        }
    }

    public static void fitModelColumn(Sheet sheet, int firstRow, int lastRow) {
        int modelCol0 = BnSummaryLayout.COL_MODEL - 1;
        int typeCol0 = BnSummaryLayout.COL_ROW_TYPE - 1;
        int maxChars = 8;
        for (int r = firstRow - 1; r <= lastRow - 1; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            if (!isPlanModelRow(row, typeCol0)) {
                continue;
            }
            Cell cell = row.getCell(modelCol0);
            if (cell == null) {
                continue;
            }
            String text = cell.getStringCellValue();
            if (text != null && !text.isEmpty()) {
                maxChars = Math.max(maxChars, text.length());
            }
        }
        int width = Math.min(14000, Math.max(MODEL_COL_MIN_WIDTH, maxChars * 256 + 512));
        sheet.setColumnWidth(modelCol0, width);
    }

    /** 仅投产计划机种行（分配前/后），不含总需求/缺口等汇总标签。 */
    private static boolean isPlanModelRow(Row row, int typeCol0) {
        Cell typeCell = row.getCell(typeCol0);
        if (typeCell == null || typeCell.getCellType() != org.apache.poi.ss.usermodel.CellType.STRING) {
            return false;
        }
        String t = typeCell.getStringCellValue();
        if (t == null) {
            return false;
        }
        t = t.trim();
        return BnSummaryLayout.ALLOC_BEFORE.equals(t) || BnSummaryLayout.ALLOC_AFTER.equals(t);
    }

    public static void setRowHeight(Sheet sheet, int layoutRow, int twips) {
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

    private static XSSFCellStyle mergeTopCell(XSSFWorkbook wb, XSSFFont font) {
        return verticalBorderTopCell(wb, font, 255, 255, 255, HorizontalAlignment.LEFT, null);
    }

    /** 机种列之前：仅左右竖线；可选块顶/块底横线（合并区外框）。 */
    private static XSSFCellStyle verticalBorderCell(XSSFWorkbook wb, Font font, int r, int g, int b,
                                                    HorizontalAlignment align, String fmt,
                                                    VerticalAlignment vertical, boolean blockTop, boolean blockBottom) {
        XSSFCellStyle st = wb.createCellStyle();
        st.setFont(font);
        st.setAlignment(align);
        st.setVerticalAlignment(vertical);
        st.setWrapText(true);
        st.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        st.setFillForegroundColor(new XSSFColor(new byte[]{(byte) r, (byte) g, (byte) b}, new DefaultIndexedColorMap()));
        XSSFColor borderColor = summaryBorderColor();
        st.setBorderLeft(BorderStyle.THIN);
        st.setBorderRight(BorderStyle.THIN);
        st.setLeftBorderColor(borderColor);
        st.setRightBorderColor(borderColor);
        st.setBorderTop(blockTop ? BorderStyle.THIN : BorderStyle.NONE);
        st.setBorderBottom(blockBottom ? BorderStyle.THIN : BorderStyle.NONE);
        if (blockTop) {
            st.setTopBorderColor(borderColor);
        }
        if (blockBottom) {
            st.setBottomBorderColor(borderColor);
        }
        if (fmt != null) {
            st.setDataFormat(wb.createDataFormat().getFormat(fmt));
        }
        return st;
    }

    private static XSSFCellStyle verticalBorderTopCell(XSSFWorkbook wb, Font font, int r, int g, int b,
                                                       HorizontalAlignment align, String fmt) {
        return verticalBorderCell(wb, font, r, g, b, align, fmt, VerticalAlignment.TOP, true, true);
    }

    private static XSSFCellStyle gridCell(XSSFWorkbook wb, Font font, int r, int g, int b,
                                          HorizontalAlignment align, String fmt, VerticalAlignment vertical) {
        XSSFCellStyle st = cell(wb, font, r, g, b, align, fmt, BorderMode.ALL);
        st.setVerticalAlignment(vertical);
        return st;
    }

    private static XSSFCellStyle cell(XSSFWorkbook wb, Font font, int r, int g, int b,
                                      HorizontalAlignment align, String fmt, BorderMode borderMode) {
        XSSFCellStyle st = wb.createCellStyle();
        st.setFont(font);
        st.setAlignment(align);
        st.setVerticalAlignment(VerticalAlignment.CENTER);
        st.setWrapText(true);
        if (borderMode != BorderMode.NONE) {
            st.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            st.setFillForegroundColor(new XSSFColor(new byte[]{(byte) r, (byte) g, (byte) b}, new DefaultIndexedColorMap()));
            XSSFColor borderColor = summaryBorderColor();
            if (borderMode == BorderMode.ALL) {
                st.setBorderTop(BorderStyle.THIN);
                st.setBorderBottom(BorderStyle.THIN);
                st.setBorderLeft(BorderStyle.THIN);
                st.setBorderRight(BorderStyle.THIN);
                st.setTopBorderColor(borderColor);
                st.setBottomBorderColor(borderColor);
                st.setLeftBorderColor(borderColor);
                st.setRightBorderColor(borderColor);
            } else {
                st.setBorderLeft(BorderStyle.THIN);
                st.setBorderRight(BorderStyle.THIN);
                st.setLeftBorderColor(borderColor);
                st.setRightBorderColor(borderColor);
            }
        } else {
            st.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            st.setFillForegroundColor(new XSSFColor(new byte[]{(byte) r, (byte) g, (byte) b}, new DefaultIndexedColorMap()));
        }
        if (fmt != null) {
            st.setDataFormat(wb.createDataFormat().getFormat(fmt));
        }
        return st;
    }

    private static XSSFColor summaryBorderColor() {
        return new XSSFColor(BnSummaryBorderSupport.BORDER_RGB, new DefaultIndexedColorMap());
    }
}
