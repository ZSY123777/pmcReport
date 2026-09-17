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
 * 固定区（图3 项目信息 A–O + 预留 P–R + 类别 S）默认全部可见。不用 POI {@code groupColumn}（重叠 CTCol 会导致 Excel +/- 失效），改为重建干净大纲。
 * 同时将表头上方第 1～9 行编成行组并默认折叠（隐藏），左侧 +/- 可展开。
 */
public final class ModelProdSalesColumnGrouping {

    public static final String[] COMBO1_FIXED_HEADERS = {
            "部门", "速率", "量产PC", "项目号", "RD/智禾 PC",
            "SM/MM", "平台", "大机种", "机种-DP/MRP", "客户", "配置",
            "上月未开工单", "WIP(换算成模块产出)",
            "Module 库存", "VIM库存", "未清销售PC", "Total良率", "PIC版本",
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
        applyHiddenTopBlankRows(xssf);
    }

    /**
     * 第 1～9 行留空区：编成一层行组并默认折叠隐藏。
     * 摘要行在组下方（第 10 行分组标签），Excel 左侧会出现 +/-。
     */
    static void applyHiddenTopBlankRows(XSSFSheet sheet) {
        int lastBlank0 = ModelProdSalesLayout.ROW_WEEK_GROUP - 2;
        if (sheet == null || lastBlank0 < 0) {
            return;
        }
        for (int r = 0; r <= lastBlank0; r++) {
            if (sheet.getRow(r) == null) {
                sheet.createRow(r);
            }
        }
        try {
            sheet.ungroupRow(0, lastBlank0);
        } catch (RuntimeException ignored) {
            // 尚未分组时部分 POI 版本会抛错
        }
        sheet.groupRow(0, lastBlank0);
        sheet.setRowSumsBelow(true);
        sheet.setRowGroupCollapsed(lastBlank0, true);
        for (int r = 0; r <= lastBlank0; r++) {
            org.apache.poi.ss.usermodel.Row row = sheet.getRow(r);
            if (row != null) {
                row.setZeroHeight(true);
            }
        }
        // 折叠组可能波及摘要行；显式保证第 10/11 行可见
        org.apache.poi.ss.usermodel.Row weekGroup = sheet.getRow(ModelProdSalesLayout.ROW_WEEK_GROUP - 1);
        if (weekGroup != null) {
            weekGroup.setZeroHeight(false);
        }
        org.apache.poi.ss.usermodel.Row header = sheet.getRow(ModelProdSalesLayout.ROW_HEADER - 1);
        if (header != null) {
            header.setZeroHeight(false);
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

            if (historyMonth) {
                col.setOutlineLevel((short) 2);
                if (c == firstHistoryMonthCol) {
                    col.setCollapsed(true);
                }
                col.setHidden(mode != ViewMode.ALL_EXPANDED);
                continue;
            }

            if (cols.isMonthBridgeBlockCol(c)) {
                col.setOutlineLevel((short) 1);
                if (c == firstVisibleMonthCol || (firstVisibleMonthCol < 0 && c == cols.monthBridgeBlockStart())) {
                    col.setCollapsed(mode == ViewMode.WEEK_FOCUS);
                }
                if (mode == ViewMode.WEEK_FOCUS) {
                    col.setHidden(true);
                }
                continue;
            }

            if (historyWeek) {
                col.setOutlineLevel((short) 1);
                if (c == firstHistoryWeekCol) {
                    col.setCollapsed(true);
                }
                // 默认看周：历史周折叠隐藏；全展开可见；看月时周区整段隐藏
                col.setHidden(mode != ViewMode.ALL_EXPANDED);
                continue;
            }

            if (cols.isWeekCol(c) && mode == ViewMode.MONTH_FOCUS) {
                col.setHidden(true);
            }
        }

        for (int c = 0; c <= last; c++) {
            sheet.setColumnHidden(c, isColumnHiddenInMode(c, cols, mode));
        }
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
        if (!ct.getSheetFormatPr().isSetOutlineLevelCol()) {
            ct.getSheetFormatPr().setOutlineLevelCol((short) 1);
        }
        if (!ct.getSheetFormatPr().isSetOutlineLevelRow()) {
            ct.getSheetFormatPr().setOutlineLevelRow((short) 1);
        }
        if (ct.getSheetPr() == null) {
            ct.addNewSheetPr();
        }
        if (ct.getSheetPr().getOutlinePr() == null) {
            ct.getSheetPr().addNewOutlinePr();
        }
        ct.getSheetPr().getOutlinePr().setSummaryRight(false);
        ct.getSheetPr().getOutlinePr().setSummaryBelow(true);
    }
}
