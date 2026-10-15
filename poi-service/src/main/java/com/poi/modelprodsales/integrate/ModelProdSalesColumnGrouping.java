package com.poi.modelprodsales.integrate;

import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCol;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCols;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTWorksheet;

/**
 * Excel 列组合（三个视图）：
 * <ol>
 *   <li>组合1 — 月+桥接、周全部展开</li>
 *   <li>组合2 — 看月：月+桥接可见，周列隐藏</li>
 *   <li>组合3 — 看周：仅月+桥接默认折叠，周列始终平铺展开（无周分组）</li>
 * </ol>
 * 「月+桥接」组含：全部月列、Total、备注（及可选左右空列）。
 * 固定区默认全部可见。不用 POI {@code groupColumn}（重叠 CTCol 会导致 Excel +/- 失效），改为重建干净大纲。
 * <p>左上角层级按钮（与 Excel 大纲一致）：</p>
 * <ul>
 *   <li>列 1：仅常显固定列（按表头绑定，非写死字母）</li>
 *   <li>列 2：+ 固定组合（部门~量产PC / SM·MM~大机种 / 上月未开工~Total良率，默认可单独 +/-）</li>
 *   <li>列 3：+ 近窗周（锚点月及之后，默认显示）</li>
 *   <li>列 4：+ 月+桥接与历史</li>
 *   <li>行 1 / 2：折叠或展开第 1～9 行顶汇总</li>
 * </ul>
 * 固定列组合按 {@link #fixedOutlineGroups()} 绑定，勿写死 Excel 列号。
 */
public final class ModelProdSalesColumnGrouping {

    /**
     * 固定列大纲组合：按当前表头绑定下标（部门~量产PC / SM·MM~大机种 / 上月未开工~Total良率）。
     * 勿再写死 Excel 列号，项目信息改序后会漂。
     */
    static int[][] fixedOutlineGroups() {
        ModelProdSalesPlantColBind.Bound b = ModelProdSalesPlantColBind.currentOrDefault();
        return new int[][]{
                range(b.colDept, b.colMassPc),
                range(b.colSmMm, b.colMajorModel),
                range(b.colLastMonthOpen, b.colTotalYield)
        };
    }

    private static int[] range(int a, int b) {
        if (a < 0 || b < 0) {
            return new int[]{0, 0};
        }
        return a <= b ? new int[]{a, b} : new int[]{b, a};
    }

    public static final String[] COMBO1_FIXED_HEADERS = {
            "部门", "速率", "量产PC", "项目号", "RD/智禾 PC",
            "SM/MM", "平台", "大机种", "机种-DP/MRP", "客户", "配置",
            "上月未开工单", "WIP(换算成模块产出)",
            "Module 库存", "VIM库存", "未清销售PO", "Total良率", "PIC版本",
            ModelProdSalesLayout.HEADER_CATEGORY
    };

    public static final String COMBO2_DYNAMIC_LABEL = "月+Total/备注";
    public static final String COMBO3_DYNAMIC_LABEL = "周数据";

    public enum ViewMode {
        /** 组合1：月+桥接、周均展开 */
        ALL_EXPANDED,
        /** 组合2：看月（含桥接四列） */
        MONTH_FOCUS,
        /** 组合3：看周，月+桥接折叠 */
        WEEK_FOCUS
    }

    private ModelProdSalesColumnGrouping() {
    }

    /** 组合1：月+桥接、周全部展开 */
    public static void applyCombo1AllExpanded(Sheet sheet, ModelProdSalesColumnMap cols) {
        applyView(sheet, cols, ViewMode.ALL_EXPANDED);
    }

    /** 默认导出：组合3 看周（月+桥接可折叠） */
    public static void apply(Sheet sheet, ModelProdSalesColumnMap cols) {
        applyView(sheet, cols, ViewMode.WEEK_FOCUS);
    }

    /**
     * 「集团汇总」列组合 + 行大纲（顶部 Total 多 2 行后周分组/表头下移）。
     */
    public static void applyForGroupSummary(Sheet sheet, ModelProdSalesColumnMap cols) {
        applyView(sheet, cols, ViewMode.WEEK_FOCUS);
        if (!(sheet instanceof XSSFSheet)) {
            return;
        }
        int weekGroup0 = ModelProdSalesLayout.groupSummaryWeekGroupRow0();
        int header0 = ModelProdSalesLayout.groupSummaryHeaderRow0();
        rebuildTopBlankRowOutline((XSSFSheet) sheet, true, weekGroup0 - 1, weekGroup0, header0);
    }

    /** 组合2：看月（含 Total / 备注） */
    public static void applyCombo2MonthView(Sheet sheet, ModelProdSalesColumnMap cols) {
        applyView(sheet, cols, ViewMode.MONTH_FOCUS);
    }

    /** 组合3：看周 */
    public static void applyCombo3WeekView(Sheet sheet, ModelProdSalesColumnMap cols) {
        applyView(sheet, cols, ViewMode.WEEK_FOCUS);
    }

    /** @deprecated 请用 {@link #applyCombo3WeekView} */
    public static void applyCombo2View(Sheet sheet, ModelProdSalesColumnMap cols) {
        applyCombo3WeekView(sheet, cols);
    }

    public static void applyView(Sheet sheet, ModelProdSalesColumnMap cols, ViewMode mode) {
        if (!(sheet instanceof XSSFSheet)) {
            return;
        }
        XSSFSheet xssf = (XSSFSheet) sheet;
        xssf.setDisplayGuts(true);
        ensureOutlinePr(xssf);
        rebuildColumnOutlines(xssf, cols, mode);
        rebuildTopBlankRowOutline(xssf, true);
    }

    /**
     * 第 1～9 行留空区：手动重建一层行大纲（与列大纲同思路，不用 groupRow 以免脏状态）。
     * 摘要行 = 第 10 行（周分组标签）；项目数据从第 12 行起，永不进入行组。
     *
     * @param collapsed 默认 true：折叠留空区，左上角点「2」或行旁 + 可展开
     */
    static void rebuildTopBlankRowOutline(XSSFSheet sheet, boolean collapsed) {
        int lastBlank0 = ModelProdSalesLayout.ROW_WEEK_GROUP - 2;
        int summary0 = ModelProdSalesLayout.ROW_WEEK_GROUP - 1;
        int header0 = ModelProdSalesLayout.ROW_HEADER - 1;
        rebuildTopBlankRowOutline(sheet, collapsed, lastBlank0, summary0, header0);
    }

    /**
     * @param lastBlank0 折叠区最后一行（0-based），含在内
     * @param summary0   周分组标签行（折叠摘要行）
     * @param header0    主表头行
     */
    public static void rebuildTopBlankRowOutline(XSSFSheet sheet, boolean collapsed,
                                          int lastBlank0, int summary0, int header0) {
        if (sheet == null) {
            return;
        }
        int last = Math.max(sheet.getLastRowNum(), header0);

        for (int r = 0; r <= last; r++) {
            clearRowOutlineState(sheet, r, false);
        }

        for (int r = 0; r <= lastBlank0; r++) {
            org.apache.poi.xssf.usermodel.XSSFRow row = ensureXssfRow(sheet, r);
            org.openxmlformats.schemas.spreadsheetml.x2006.main.CTRow ct = row.getCTRow();
            // 须先清 zeroHeight：XSSFRow#setZeroHeight(false) 内部会 setHidden(false)，
            // 若放在 setHidden(true) 之后会把大纲折叠冲掉。
            row.setZeroHeight(false);
            ct.setOutlineLevel((short) 1);
            ct.setHidden(collapsed);
        }

        org.apache.poi.xssf.usermodel.XSSFRow summary = ensureXssfRow(sheet, summary0);
        org.openxmlformats.schemas.spreadsheetml.x2006.main.CTRow summaryCt = summary.getCTRow();
        if (summaryCt.isSetOutlineLevel()) {
            summaryCt.unsetOutlineLevel();
        }
        if (collapsed) {
            summaryCt.setCollapsed(true);
        } else if (summaryCt.isSetCollapsed()) {
            summaryCt.unsetCollapsed();
        }
        if (summaryCt.isSetHidden()) {
            summaryCt.unsetHidden();
        }
        summary.setZeroHeight(false);

        for (int r = header0; r <= last; r++) {
            clearRowOutlineState(sheet, r, true);
        }

        CTWorksheet ws = sheet.getCTWorksheet();
        if (ws.getSheetFormatPr() == null) {
            ws.addNewSheetFormatPr();
        }
        ws.getSheetFormatPr().setOutlineLevelRow((short) 1);
    }

    private static org.apache.poi.xssf.usermodel.XSSFRow ensureXssfRow(XSSFSheet sheet, int row0) {
        org.apache.poi.ss.usermodel.Row row = sheet.getRow(row0);
        if (row == null) {
            row = sheet.createRow(row0);
        }
        return (org.apache.poi.xssf.usermodel.XSSFRow) row;
    }

    private static void clearRowOutlineState(XSSFSheet sheet, int row0, boolean createIfAbsent) {
        org.apache.poi.ss.usermodel.Row row = sheet.getRow(row0);
        if (row == null) {
            if (!createIfAbsent) {
                return;
            }
            row = sheet.createRow(row0);
        }
        row.setZeroHeight(false);
        if (!(row instanceof org.apache.poi.xssf.usermodel.XSSFRow)) {
            return;
        }
        org.openxmlformats.schemas.spreadsheetml.x2006.main.CTRow ct =
                ((org.apache.poi.xssf.usermodel.XSSFRow) row).getCTRow();
        if (ct.isSetOutlineLevel()) {
            ct.unsetOutlineLevel();
        }
        if (ct.isSetCollapsed()) {
            ct.unsetCollapsed();
        }
        if (ct.isSetHidden()) {
            ct.unsetHidden();
        }
    }

    public static boolean isGroupCollapsed(XSSFSheet sheet, int col0) {
        CTCol col = colDefCovering(sheet, col0);
        return col != null && col.isSetCollapsed() && col.getCollapsed();
    }

    private static void rebuildColumnOutlines(XSSFSheet sheet, ModelProdSalesColumnMap cols,
                                              ViewMode mode) {
        CTWorksheet ct = sheet.getCTWorksheet();
        while (ct.sizeOfColsArray() > 0) {
            ct.removeCols(0);
        }
        CTCols ctCols = ct.addNewCols();
        int last = cols.totalCols() - 1;
        int firstVisibleMonthCol = firstMonthColOnOrAfterAnchor(cols);
        int firstHistoryWeekCol = firstHistoryWeekCol(cols);
        int firstHistoryMonthCol = firstHistoryMonthCol(cols);
        int firstNearWeekCol = firstNearWeekCol(cols);

        /*
         * 列大纲层级（左上角 1～4）：
         *   L1 固定组合 ABC / FGH / LMNOPQ（互不同组，默认可 +/-，不隐藏）
         *   L2 近窗周（锚点月及之后，默认看周时显示）
         *   L3 月+桥接、历史周/月（默认看周时折叠）
         * 固定组合不可与周同级，否则点「1」会把 ABC 当成隐藏。
         */
        for (int c = 0; c <= last; c++) {
            CTCol col = ctCols.addNewCol();
            long excelCol = c + 1L;
            col.setMin(excelCol);
            col.setMax(excelCol);
            int width = ModelProdSalesColumnWidths.widthFor(c, cols);
            col.setWidth((double) width / 256);
            col.setCustomWidth(true);

            if (ModelProdSalesLayout.isDefaultHiddenFixedCol(c)) {
                col.setHidden(true);
                continue;
            }

            boolean historyMonth = cols.isMonthCol(c) && cols.isHistoryBeforeAnchor(c);
            boolean historyWeek = cols.isWeekCol(c) && cols.isHistoryBeforeAnchor(c);
            boolean nearWeek = cols.isWeekCol(c) && !cols.isHistoryBeforeAnchor(c);
            boolean monthBridge = cols.isMonthBridgeBlockCol(c) && !historyMonth;
            int fixedGroup = fixedOutlineGroupIndex(c);

            if (historyMonth || historyWeek) {
                col.setOutlineLevel((short) 3);
                if (c == firstHistoryMonthCol || c == firstHistoryWeekCol) {
                    col.setCollapsed(mode != ViewMode.ALL_EXPANDED);
                }
                col.setHidden(mode != ViewMode.ALL_EXPANDED);
                continue;
            }

            if (monthBridge) {
                col.setOutlineLevel((short) 3);
                if (c == firstVisibleMonthCol || (firstVisibleMonthCol < 0 && c == cols.monthBridgeBlockStart())) {
                    col.setCollapsed(mode == ViewMode.WEEK_FOCUS);
                }
                col.setHidden(mode == ViewMode.WEEK_FOCUS);
                continue;
            }

            if (nearWeek) {
                // 锚点月及之后的周：默认看周时必须显示
                col.setOutlineLevel((short) 2);
                if (c == firstNearWeekCol) {
                    col.setCollapsed(mode == ViewMode.MONTH_FOCUS);
                }
                col.setHidden(mode == ViewMode.MONTH_FOCUS);
                continue;
            }

            if (fixedGroup >= 0) {
                col.setOutlineLevel((short) 1);
                col.setHidden(false);
                if (col.isSetCollapsed()) {
                    col.unsetCollapsed();
                }
            }
        }

        for (int c = 0; c <= last; c++) {
            sheet.setColumnHidden(c, isColumnHiddenInMode(c, cols, mode));
        }
        // 固定组合强制可见（组合≠隐藏；仅用户点组旁 +/- 才收起）
        forceFixedOutlineGroupsVisible(sheet);

        if (ct.getSheetFormatPr() == null) {
            ct.addNewSheetFormatPr();
        }
        ct.getSheetFormatPr().setOutlineLevelCol((short) 3);
    }

    /** 固定组合列一律取消 hidden/collapsed，避免被周/月大纲误伤 */
    private static void forceFixedOutlineGroupsVisible(XSSFSheet sheet) {
        for (int[] g : fixedOutlineGroups()) {
            for (int c = g[0]; c <= g[1]; c++) {
                sheet.setColumnHidden(c, false);
                CTCol col = colDefCovering(sheet, c);
                if (col == null) {
                    continue;
                }
                col.setHidden(false);
                if (col.isSetCollapsed()) {
                    col.unsetCollapsed();
                }
                if (!col.isSetOutlineLevel() || col.getOutlineLevel() != 1) {
                    col.setOutlineLevel((short) 1);
                }
            }
        }
    }

    /** @return 落在哪个固定组合内；-1 表示不参加固定组合 */
    static int fixedOutlineGroupIndex(int col0) {
        int[][] groups = fixedOutlineGroups();
        for (int i = 0; i < groups.length; i++) {
            if (col0 >= groups[i][0] && col0 <= groups[i][1]) {
                return i;
            }
        }
        return -1;
    }

    private static int firstNearWeekCol(ModelProdSalesColumnMap cols) {
        for (int c = cols.weekStart(); c <= cols.weekEnd(); c++) {
            if (!cols.isHistoryBeforeAnchor(c)) {
                return c;
            }
        }
        return cols.weekStart();
    }

    private static int firstMonthColOnOrAfterAnchor(ModelProdSalesColumnMap cols) {
        for (int c = cols.monthStart(); c <= cols.monthEnd(); c++) {
            if (!cols.isHistoryBeforeAnchor(c)) {
                return c;
            }
        }
        return cols.monthBridgeBlockStart();
    }

    private static int firstHistoryWeekCol(ModelProdSalesColumnMap cols) {
        for (int c = cols.weekStart(); c <= cols.weekEnd(); c++) {
            if (cols.isHistoryBeforeAnchor(c)) {
                return c;
            }
        }
        return -1;
    }

    private static int firstHistoryMonthCol(ModelProdSalesColumnMap cols) {
        for (int c = cols.monthStart(); c <= cols.monthEnd(); c++) {
            if (cols.isHistoryBeforeAnchor(c)) {
                return c;
            }
        }
        return -1;
    }

    private static boolean isColumnHiddenInMode(int col0, ModelProdSalesColumnMap cols, ViewMode mode) {
        if (ModelProdSalesLayout.isDefaultHiddenFixedCol(col0)) {
            return true;
        }
        boolean history = cols.isHistoryBeforeAnchor(col0);
        if (cols.isMonthBridgeBlockCol(col0)) {
            if (mode == ViewMode.WEEK_FOCUS) {
                return true;
            }
            if (history) {
                return mode != ViewMode.ALL_EXPANDED;
            }
            return false;
        }
        if (cols.isWeekCol(col0)) {
            if (mode == ViewMode.MONTH_FOCUS) {
                return true;
            }
            if (history) {
                return mode != ViewMode.ALL_EXPANDED;
            }
            return false;
        }
        return false;
    }

    private static CTCol colDefCovering(XSSFSheet sheet, int col0) {
        if (sheet.getCTWorksheet().sizeOfColsArray() == 0) {
            return null;
        }
        long excelCol = col0 + 1L;
        for (CTCol col : sheet.getCTWorksheet().getColsArray(0).getColList()) {
            if (excelCol >= col.getMin() && excelCol <= col.getMax()) {
                return col;
            }
        }
        return null;
    }

    private static void ensureOutlinePr(XSSFSheet sheet) {
        CTWorksheet ct = sheet.getCTWorksheet();
        if (ct.getSheetFormatPr() == null) {
            ct.addNewSheetFormatPr();
        }
        // 列最多三层（近周 L1 / 月 L2 / 历史 L3）→ 左上角列按钮 1～4；行一层 → 行按钮 1～2
        ct.getSheetFormatPr().setOutlineLevelCol((short) 3);
        ct.getSheetFormatPr().setOutlineLevelRow((short) 1);
        if (ct.getSheetPr() == null) {
            ct.addNewSheetPr();
        }
        if (ct.getSheetPr().getOutlinePr() == null) {
            ct.getSheetPr().addNewOutlinePr();
        }
        // 列摘要在右：ABC 折叠后 +/- 落在 D 列侧（与参考图一致）
        ct.getSheetPr().getOutlinePr().setSummaryRight(true);
        ct.getSheetPr().getOutlinePr().setSummaryBelow(true);

        // 左上角行/列层级按钮依赖大纲符号可见
        org.openxmlformats.schemas.spreadsheetml.x2006.main.CTSheetViews views = ct.getSheetViews();
        if (views == null) {
            views = ct.addNewSheetViews();
        }
        org.openxmlformats.schemas.spreadsheetml.x2006.main.CTSheetView view;
        if (views.sizeOfSheetViewArray() == 0) {
            view = views.addNewSheetView();
            view.setWorkbookViewId(0);
        } else {
            view = views.getSheetViewArray(0);
        }
        view.setShowOutlineSymbols(true);
    }
}
