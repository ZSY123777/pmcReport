package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;

import org.apache.poi.ss.usermodel.Row;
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
 *   <li>列固定区：与「项目」同款两组 A–G、L–(类别前)；分厂无「倍数」，第二组少一列。类别不进组</li>
 *   <li>列近窗周 / 月+桥接与历史：见 rebuildColumnOutlines</li>
 *   <li>行：上部 Total 折叠</li>
 * </ul>
 * 固定列组合按 {@link #fixedOutlineGroups()} 绑定，勿写死整段 0～类别前。
 */
public final class ModelProdSalesColumnGrouping {

    /** 与项目/填写模板 FILL_GROUP1 对齐：A–G */
    private static final int FIXED_GROUP1_END = 6;
    /** 与项目/填写模板 FILL_GROUP2 对齐：从 L 起 */
    private static final int FIXED_GROUP2_START = 11;

    /**
     * 固定列组合：与「项目」相同两段（A–G、L–类别前）。
     * 分厂没有「倍数」，第二组比项目的 L–T 少一列，止于类别前一列（通常 L–S）。
     * H–K、类别列不进组；摘要在右，折叠后 +/- 落在组右侧第一列。
     */
    static int[][] fixedOutlineGroups() {
        int categoryCol = ModelProdSalesHeaderCatalog.plantCategoryColIndex();
        if (categoryCol <= 0) {
            return new int[0][];
        }
        int group1End = Math.min(FIXED_GROUP1_END, categoryCol - 1);
        int group2End = categoryCol - 1;
        if (group2End < FIXED_GROUP2_START) {
            return new int[][]{new int[]{0, group1End}};
        }
        return new int[][]{
                new int[]{0, group1End},
                new int[]{FIXED_GROUP2_START, group2End}
        };
    }

    public static final String[] COMBO1_FIXED_HEADERS = {
            "部门", "速率", "量产PC", "项目号", "RD/智禾 PC",
            "SM/MM", "平台", "大机种", "机种-DP/MRP", "客户", "配置",
            "上月未开工单", "WIP(换算成模块产出)",
            "Module 库存", "VIM库存", "未清销售PO", "Total良率", "总生产周期", "PIC版本",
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

    /** 默认导出：组合3 看周（月+桥接可折叠）。周分组按表的月版本。 */
    public static void apply(Sheet sheet, ModelProdSalesColumnMap cols) {
        applyView(sheet, cols, ViewMode.WEEK_FOCUS, null);
    }

    /**
     * 生成产销的分厂表：第三个列组合收到 {@code weekFoldMonth} 的前一周。
     * 该月及以后的周留在组外。
     */
    public static void applyFoldingWeeksBefore(Sheet sheet, ModelProdSalesColumnMap cols,
                                               java.time.YearMonth weekFoldMonth) {
        applyView(sheet, cols, ViewMode.WEEK_FOCUS, weekFoldMonth);
    }

    /**
     * 生成下月·分厂/汇总：只按新锚点重算<strong>列</strong>大纲（历史周折叠），
     * 不动行高、冻结、上部行布局。生成产销已做好的表头冻结与上方隐藏应原样保留。
     */
    public static void applyColumnOutlinesForRollNext(Sheet sheet, ModelProdSalesColumnMap cols) {
        if (!(sheet instanceof XSSFSheet) || cols == null) {
            return;
        }
        XSSFSheet xssf = (XSSFSheet) sheet;
        xssf.setDisplayGuts(true);
        ensureOutlinePr(xssf);
        rebuildColumnOutlines(xssf, cols, ViewMode.WEEK_FOCUS, cols.periodAnchor());
    }

    /**
     * 生成下月·集团汇总：只重算列大纲，不改建行大纲/冻结。
     */
    public static void applyGroupSummaryColumnOutlinesForRollNext(Sheet sheet, ModelProdSalesColumnMap cols) {
        if (!(sheet instanceof XSSFSheet) || cols == null) {
            return;
        }
        XSSFSheet xssf = (XSSFSheet) sheet;
        xssf.setDisplayGuts(true);
        ensureOutlinePr(xssf);
        rebuildGroupSummaryOutlines(xssf, cols);
    }

    /**
     * 「集团汇总」列组合（只要月，不要周）：
     * <ul>
     *   <li>L1：项目信息 A–R（+/- 落在 S，与厂别一致）</li>
     *   <li>L2：仅「锚点月之前」的历史月 — 默认折叠；+/- 落在<strong>第一个近窗月</strong>（可见列）</li>
     *   <li>锚点月及之后的月 + Total + 备注：不进大纲，默认始终可见</li>
     *   <li>周列：不进大纲、宽 0、hidden（避免「-」落在 AT）</li>
     * </ul>
     */
    public static void applyForGroupSummary(Sheet sheet, ModelProdSalesColumnMap cols) {
        if (!(sheet instanceof XSSFSheet) || cols == null) {
            return;
        }
        XSSFSheet xssf = (XSSFSheet) sheet;
        xssf.setDisplayGuts(true);
        ensureOutlinePr(xssf);
        rebuildGroupSummaryOutlines(xssf, cols);
        int weekGroup0 = ModelProdSalesLayout.groupSummaryWeekGroupRow0();
        int header0 = ModelProdSalesLayout.groupSummaryHeaderRow0();
        rebuildTopBlankRowOutline(xssf, true, topTotalOutlineLastRow0(), weekGroup0, header0);
        xssf.setDisplayGuts(true);
        ensureOutlinePr(xssf);
    }

    /**
     * 集团汇总专用列大纲。近窗月/Total/备注不加 outlineLevel，
     * 这样 summaryRight 的 +/- 不会落到 AT（周列）上。
     */
    private static void rebuildGroupSummaryOutlines(XSSFSheet sheet, ModelProdSalesColumnMap cols) {
        CTWorksheet ct = sheet.getCTWorksheet();
        while (ct.sizeOfColsArray() > 0) {
            ct.removeCols(0);
        }
        CTCols ctCols = ct.addNewCols();
        int bridgeEnd = cols.bridgeEnd();
        int firstHistoryMonth = firstHistoryMonthCol(cols);
        int firstNearMonth = firstMonthColOnOrAfterAnchor(cols);

        for (int c = 0; c <= bridgeEnd; c++) {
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

            int fixedGroup = fixedOutlineGroupIndex(c);
            if (fixedGroup >= 0) {
                // L1 项目信息；+/- 在 S
                col.setOutlineLevel((short) 1);
                col.setHidden(false);
                if (col.isSetCollapsed()) {
                    col.unsetCollapsed();
                }
                continue;
            }

            boolean historyMonth = cols.isMonthCol(c) && cols.isHistoryBeforeAnchor(c);
            if (historyMonth) {
                // L2 历史月：默认折叠隐藏；组摘要在右侧第一个近窗月
                col.setOutlineLevel((short) 2);
                col.setHidden(true);
                if (col.isSetCollapsed()) {
                    col.unsetCollapsed();
                }
                continue;
            }

            // 近窗月 + Total + 备注：不进大纲，始终可见
            if (col.isSetOutlineLevel()) {
                col.unsetOutlineLevel();
            }
            col.setHidden(false);
            // +/- 画在第一个近窗月上（summaryRight）
            if (c == firstNearMonth && firstHistoryMonth >= 0) {
                col.setCollapsed(true);
            } else if (col.isSetCollapsed()) {
                col.unsetCollapsed();
            }
        }

        // 周列及之后：不进大纲，彻底藏掉（防止 AT 上出现 - 号）
        int weekFrom = cols.weekStart();
        int weekTo = Math.max(cols.weekEnd() + 64, weekFrom);
        for (int c = weekFrom; c <= weekTo; c++) {
            CTCol col = ctCols.addNewCol();
            long excelCol = c + 1L;
            col.setMin(excelCol);
            col.setMax(excelCol);
            col.setWidth(0);
            col.setCustomWidth(true);
            col.setHidden(true);
            if (col.isSetOutlineLevel()) {
                col.unsetOutlineLevel();
            }
            if (col.isSetCollapsed()) {
                col.unsetCollapsed();
            }
        }

        forceFixedOutlineGroupsVisible(sheet);

        // 近窗月 / Total / 备注强制可见（防止被误伤）
        for (int c = cols.monthStart(); c <= bridgeEnd; c++) {
            if (cols.isMonthCol(c) && cols.isHistoryBeforeAnchor(c)) {
                continue;
            }
            CTCol col = colDefCovering(sheet, c);
            if (col != null) {
                col.setHidden(false);
            }
        }

        if (ct.getSheetFormatPr() == null) {
            ct.addNewSheetFormatPr();
        }
        // 仅两层：L1 项目信息 / L2 历史月 → 左上角 1～2（再点开历史）
        ct.getSheetFormatPr().setOutlineLevelCol((short) 2);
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
        applyView(sheet, cols, mode, null);
    }

    private static void applyView(Sheet sheet, ModelProdSalesColumnMap cols, ViewMode mode,
                                  java.time.YearMonth weekFoldMonth) {
        if (!(sheet instanceof XSSFSheet)) {
            return;
        }
        XSSFSheet xssf = (XSSFSheet) sheet;
        xssf.setDisplayGuts(true);
        ensureOutlinePr(xssf);
        rebuildColumnOutlines(xssf, cols, mode, weekFoldMonth);
        rebuildTopBlankRowOutline(xssf, true);
    }

    /** 上部四块 Total 折叠到对账行前一行。对账行留在套外。 */
    private static int topTotalOutlineLastRow0() {
        return ModelProdSalesLayout.rowReconcile() - 2;
    }

    /**
     * 第 1～9 行上部 Total：手动重建一层行大纲（与列大纲同思路，不用 groupRow 以免脏状态）。
     * 第 10 行对账不进这组。摘要行是周分组标签。项目数据从第 12 行起，永不进入行组。
     *
     * @param collapsed 默认 true：折叠留空区，左上角点「2」或行旁 + 可展开
     */
    static void rebuildTopBlankRowOutline(XSSFSheet sheet, boolean collapsed) {
        int lastBlank0 = topTotalOutlineLastRow0();
        int summary0 = ModelProdSalesLayout.rowWeekGroup() - 1;
        int header0 = ModelProdSalesLayout.rowHeader() - 1;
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
                                              ViewMode mode, java.time.YearMonth weekFoldMonth) {
        CTWorksheet ct = sheet.getCTWorksheet();
        while (ct.sizeOfColsArray() > 0) {
            ct.removeCols(0);
        }
        CTCols ctCols = ct.addNewCols();
        int last = cols.totalCols() - 1;
        int firstVisibleMonthCol = firstMonthColOnOrAfterAnchor(cols);
        int firstHistoryWeekCol = firstHistoryWeekCol(cols, weekFoldMonth);
        int firstHistoryMonthCol = firstHistoryMonthCol(cols);
        int firstNearWeekCol = firstNearWeekCol(cols, weekFoldMonth);

        /*
         * 列大纲层级（左上角 1～4）：
         *   L1 固定区两组（A–G、L–类别前，与项目同款；分厂无倍数）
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
            boolean historyWeek = isWeekBeforeFold(cols, c, weekFoldMonth);
            boolean nearWeek = cols.isWeekCol(c) && !historyWeek;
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

    /**
     * 有折叠月时，该月之前的周进第三个组合；该月第一周留在组外。
     * 没有折叠月时仍按表的月版本。
     */
    private static boolean isWeekBeforeFold(ModelProdSalesColumnMap cols, int col0,
                                            java.time.YearMonth weekFoldMonth) {
        if (!cols.isWeekCol(col0)) {
            return false;
        }
        if (weekFoldMonth == null) {
            return cols.isHistoryBeforeAnchor(col0);
        }
        java.time.YearMonth ym = cols.yearMonthOfWeekCol(col0);
        return ym != null && ym.isBefore(weekFoldMonth);
    }

    private static int firstNearWeekCol(ModelProdSalesColumnMap cols, java.time.YearMonth weekFoldMonth) {
        for (int c = cols.weekStart(); c <= cols.weekEnd(); c++) {
            if (!isWeekBeforeFold(cols, c, weekFoldMonth)) {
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

    private static int firstHistoryWeekCol(ModelProdSalesColumnMap cols, java.time.YearMonth weekFoldMonth) {
        for (int c = cols.weekStart(); c <= cols.weekEnd(); c++) {
            if (isWeekBeforeFold(cols, c, weekFoldMonth)) {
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
