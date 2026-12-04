package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesHeaderNames;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCol;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCols;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTWorksheet;

import java.time.YearMonth;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 按表月版本锚点：把「锚点之前」的周列做成 Excel 大纲并默认折叠隐藏。
 * <p>
 * 个人「产销数据 / 项目汇总」与最终「产销xxxx / 产销汇总」共用同一口径：
 * 过期月（如 7 月版的 5、6 月）在源表按周填写，最终表同样保留周列，默认先隐藏。
 */
public final class ModelProdSalesHistoryWeekFoldSupport {

    private ModelProdSalesHistoryWeekFoldSupport() {
    }

    /**
     * @param headerRow0 主表头行（周标签如 26/5/1）
     */
    public static void collapseWeekColumnsBeforeAnchor(Sheet sheet, int headerRow0) {
        YearMonth anchor = ModelProdSalesLayout.periodAnchor();
        if (sheet == null || anchor == null || headerRow0 < 0) {
            return;
        }
        Row header = sheet.getRow(headerRow0);
        if (header == null) {
            return;
        }
        short last = header.getLastCellNum();
        if (last <= 0) {
            return;
        }
        Set<Integer> historyWeekCols = new LinkedHashSet<Integer>();
        int firstHistory = -1;
        for (int c = 0; c < last; c++) {
            String label = ModelProdSalesCellReader.read(sheet, headerRow0, c);
            int[] week = ModelProdSalesBundleAlignedLayout.parseWeekLabel(label);
            if (week == null) {
                continue;
            }
            YearMonth ym = YearMonth.of(week[0], week[1]);
            if (!ym.isBefore(anchor)) {
                continue;
            }
            historyWeekCols.add(c);
            if (firstHistory < 0) {
                firstHistory = c;
            }
        }
        if (historyWeekCols.isEmpty()) {
            return;
        }
        if (!(sheet instanceof XSSFSheet)) {
            for (Integer col0 : historyWeekCols) {
                sheet.setColumnHidden(col0, true);
            }
            return;
        }
        applyOutlineCollapsed((XSSFSheet) sheet, last, historyWeekCols, firstHistory);
    }

    private static void applyOutlineCollapsed(XSSFSheet xssf, int totalCols,
                                              Set<Integer> historyWeekCols, int firstHistory) {
        xssf.setDisplayGuts(true);
        CTWorksheet ct = xssf.getCTWorksheet();
        if (ct.getSheetFormatPr() == null) {
            ct.addNewSheetFormatPr();
        }
        ct.getSheetFormatPr().setOutlineLevelCol((short) 1);
        if (ct.getSheetPr() == null) {
            ct.addNewSheetPr();
        }
        if (ct.getSheetPr().getOutlinePr() == null) {
            ct.getSheetPr().addNewOutlinePr();
        }
        ct.getSheetPr().getOutlinePr().setSummaryRight(true);

        int[] widths = new int[totalCols];
        boolean[] wasHidden = new boolean[totalCols];
        for (int c = 0; c < totalCols; c++) {
            widths[c] = xssf.getColumnWidth(c);
            wasHidden[c] = xssf.isColumnHidden(c);
        }

        while (ct.sizeOfColsArray() > 0) {
            ct.removeCols(0);
        }
        CTCols ctCols = ct.addNewCols();
        for (int c = 0; c < totalCols; c++) {
            CTCol col = ctCols.addNewCol();
            long excelCol = c + 1L;
            col.setMin(excelCol);
            col.setMax(excelCol);
            int width = widths[c] > 0 ? widths[c] : 10 * 256;
            col.setWidth(width / 256.0);
            col.setCustomWidth(true);
            if (historyWeekCols.contains(c)) {
                col.setOutlineLevel((short) 1);
                col.setHidden(true);
                if (c == firstHistory) {
                    col.setCollapsed(true);
                }
            } else if (wasHidden[c]) {
                col.setHidden(true);
            }
        }
        for (Integer col0 : historyWeekCols) {
            xssf.setColumnHidden(col0, true);
        }
    }

    /**
     * 生成下月·项目表专用：列组合与填写模板同一口径（A–G、L–T 两段展开；
     * 锚点前周列收成历史组并默认折叠）。不改正文、不对账、不重写上部 Total。
     * <p>旧的 {@link #shiftWeekGroupToAnchor} 会把业务分类前整段打成一块，打乱模板组合，滚月勿再用。
     */
    public static void applyProjectTemplateGroupsForRoll(Sheet sheet, int headerRow0) {
        YearMonth anchor = ModelProdSalesLayout.periodAnchor();
        if (sheet == null || anchor == null || headerRow0 < 0) {
            return;
        }
        Row header = sheet.getRow(headerRow0);
        if (header == null) {
            return;
        }
        short last = header.getLastCellNum();
        if (last <= 0) {
            return;
        }
        Set<Integer> historyWeekCols = new LinkedHashSet<Integer>();
        int firstHistory = -1;
        int lastHistory = -1;
        for (int c = 0; c < last; c++) {
            String label = ModelProdSalesCellReader.read(sheet, headerRow0, c);
            int[] week = ModelProdSalesBundleAlignedLayout.parseWeekLabel(label);
            if (week == null) {
                continue;
            }
            YearMonth ym = YearMonth.of(week[0], week[1]);
            if (!ym.isBefore(anchor)) {
                continue;
            }
            historyWeekCols.add(Integer.valueOf(c));
            if (firstHistory < 0) {
                firstHistory = c;
            }
            if (c > lastHistory) {
                lastHistory = c;
            }
        }
        if (!(sheet instanceof XSSFSheet)) {
            for (Integer col0 : historyWeekCols) {
                sheet.setColumnHidden(col0.intValue(), true);
            }
            return;
        }
        applyFillTemplateOutline((XSSFSheet) sheet, headerRow0, last, historyWeekCols,
                firstHistory, lastHistory);
    }

    /**
     * 生成下月：列和格子不动，只把表头周标签早于当前锚点的周列收进历史组合并默认折叠。
     * 其它列的大纲、隐藏和列宽原样留下。不要再 {@code setColumnHidden}，否则 CTCol 重叠，+/- 失效。
     * <p>项目表滚月请改用 {@link #applyProjectTemplateGroupsForRoll}。
     */
    public static void shiftWeekGroupToAnchor(Sheet sheet, int headerRow0) {
        YearMonth anchor = ModelProdSalesLayout.periodAnchor();
        if (sheet == null || anchor == null || headerRow0 < 0) {
            return;
        }
        Row header = sheet.getRow(headerRow0);
        if (header == null) {
            return;
        }
        short last = header.getLastCellNum();
        if (last <= 0) {
            return;
        }
        Set<Integer> historyWeekCols = new LinkedHashSet<Integer>();
        int firstHistory = -1;
        for (int c = 0; c < last; c++) {
            String label = ModelProdSalesCellReader.read(sheet, headerRow0, c);
            int[] week = ModelProdSalesBundleAlignedLayout.parseWeekLabel(label);
            if (week == null) {
                continue;
            }
            YearMonth ym = YearMonth.of(week[0], week[1]);
            if (!ym.isBefore(anchor)) {
                continue;
            }
            historyWeekCols.add(c);
            if (firstHistory < 0) {
                firstHistory = c;
            }
        }
        if (historyWeekCols.isEmpty()) {
            return;
        }
        if (!(sheet instanceof XSSFSheet)) {
            for (Integer col0 : historyWeekCols) {
                sheet.setColumnHidden(col0, true);
            }
            return;
        }
        applyShiftKeepingOtherOutline((XSSFSheet) sheet, headerRow0, last, historyWeekCols, firstHistory);
    }

    /** 与 {@link com.poi.modelprodsales.ModelProdSalesPersonalDateTemplateSupport} 填写模板 FILL_GROUP 对齐。 */
    private static final int FILL_GROUP1_START = 0;
    private static final int FILL_GROUP1_END = 6;
    private static final int FILL_GROUP2_START = 11;
    private static final int FILL_GROUP2_END = 19;

    /**
     * 填写模板同款：A–G / L–T 同级展开；历史周同级默认折叠；业务分类与近窗周不进组。
     */
    private static void applyFillTemplateOutline(XSSFSheet xssf, int headerRow0, int totalCols,
                                                 Set<Integer> historyWeekCols,
                                                 int firstHistory, int lastHistory) {
        xssf.setDisplayGuts(true);
        CTWorksheet ct = xssf.getCTWorksheet();
        if (ct.getSheetFormatPr() == null) {
            ct.addNewSheetFormatPr();
        }
        if (ct.getSheetPr() == null) {
            ct.addNewSheetPr();
        }
        if (ct.getSheetPr().getOutlinePr() == null) {
            ct.getSheetPr().addNewOutlinePr();
        }
        ct.getSheetPr().getOutlinePr().setSummaryRight(true);
        showOutlineSymbols(ct);
        ct.getSheetFormatPr().setOutlineLevelCol((short) 1);

        int bizCol = -1;
        for (int c = 0; c < totalCols; c++) {
            String label = ModelProdSalesCellReader.read(xssf, headerRow0, c);
            if (ModelProdSalesHeaderNames.same("业务分类", label)) {
                bizCol = c;
                break;
            }
        }

        int[] widths = new int[totalCols];
        boolean[] wasHidden = new boolean[totalCols];
        if (ct.sizeOfColsArray() > 0) {
            for (CTCol col : ct.getColsArray(0).getColList()) {
                int from = (int) col.getMin() - 1;
                int to = (int) col.getMax() - 1;
                if (to >= totalCols) {
                    to = totalCols - 1;
                }
                for (int c = Math.max(0, from); c <= to; c++) {
                    if (col.isSetWidth()) {
                        widths[c] = (int) Math.round(col.getWidth() * 256);
                    }
                    wasHidden[c] = col.getHidden();
                }
            }
        }

        int group3Summary = lastHistory >= 0 && lastHistory + 1 < totalCols ? lastHistory + 1 : -1;

        while (ct.sizeOfColsArray() > 0) {
            ct.removeCols(0);
        }
        CTCols ctCols = ct.addNewCols();
        for (int c = 0; c < totalCols; c++) {
            CTCol col = ctCols.addNewCol();
            long excelCol = c + 1L;
            col.setMin(excelCol);
            col.setMax(excelCol);
            int width = widths[c] > 0 ? widths[c] : 10 * 256;
            col.setWidth(width / 256.0);
            col.setCustomWidth(true);

            boolean inHistory = historyWeekCols.contains(Integer.valueOf(c));
            boolean inFixed1 = c >= FILL_GROUP1_START && c <= FILL_GROUP1_END;
            boolean inFixed2 = c >= FILL_GROUP2_START && c <= FILL_GROUP2_END;
            if (bizCol >= 0 && c == bizCol) {
                col.setHidden(false);
                continue;
            }
            if (inHistory) {
                col.setOutlineLevel((short) 1);
                col.setHidden(true);
                continue;
            }
            if (c == group3Summary && lastHistory >= FILL_GROUP2_END) {
                col.setHidden(false);
                col.setCollapsed(true);
                continue;
            }
            if (inFixed1 || inFixed2) {
                col.setOutlineLevel((short) 1);
                col.setHidden(false);
                continue;
            }
            if (wasHidden[c]) {
                col.setHidden(true);
            }
        }
    }

    /**
     * 与填写模板同一套：项目信息级别 1，业务分类不进组，历史周级别 2。
     * 折叠标记写在历史周第一列（这一列同时隐藏）。不要写在右侧可见列上，
     * 否则加减号对不上组，点了没反应。不要 {@code getColumnWidth}/{@code setColumnHidden}，
     * 否则列定义重叠，按钮同样失效。
     */
    private static void applyShiftKeepingOtherOutline(XSSFSheet xssf, int headerRow0, int totalCols,
                                                      Set<Integer> historyWeekCols, int firstHistory) {
        xssf.setDisplayGuts(true);
        CTWorksheet ct = xssf.getCTWorksheet();
        if (ct.getSheetFormatPr() == null) {
            ct.addNewSheetFormatPr();
        }
        if (ct.getSheetPr() == null) {
            ct.addNewSheetPr();
        }
        if (ct.getSheetPr().getOutlinePr() == null) {
            ct.getSheetPr().addNewOutlinePr();
        }
        ct.getSheetPr().getOutlinePr().setSummaryRight(true);
        showOutlineSymbols(ct);

        int bizCol = -1;
        for (int c = 0; c < totalCols; c++) {
            String label = ModelProdSalesCellReader.read(xssf, headerRow0, c);
            if (ModelProdSalesHeaderNames.same("业务分类", label)) {
                bizCol = c;
            }
        }
        int lastHistory = firstHistory;
        for (Integer col0 : historyWeekCols) {
            if (col0.intValue() > lastHistory) {
                lastHistory = col0.intValue();
            }
        }
        int buttonCol = lastHistory + 1 < totalCols ? lastHistory + 1 : -1;

        int[] widths = new int[totalCols];
        boolean[] wasHidden = new boolean[totalCols];
        if (ct.sizeOfColsArray() > 0) {
            for (CTCol col : ct.getColsArray(0).getColList()) {
                int from = (int) col.getMin() - 1;
                int to = (int) col.getMax() - 1;
                if (to >= totalCols) {
                    to = totalCols - 1;
                }
                for (int c = Math.max(0, from); c <= to; c++) {
                    if (col.isSetWidth()) {
                        widths[c] = (int) Math.round(col.getWidth() * 256);
                    }
                    wasHidden[c] = col.getHidden();
                }
            }
        }
        ct.getSheetFormatPr().setOutlineLevelCol((short) 2);

        while (ct.sizeOfColsArray() > 0) {
            ct.removeCols(0);
        }
        CTCols ctCols = ct.addNewCols();
        for (int c = 0; c < totalCols; c++) {
            CTCol col = ctCols.addNewCol();
            long excelCol = c + 1L;
            col.setMin(excelCol);
            col.setMax(excelCol);
            int width = widths[c] > 0 ? widths[c] : 10 * 256;
            col.setWidth(width / 256.0);
            col.setCustomWidth(true);
            boolean inHistory = c >= firstHistory && c <= lastHistory;
            if (inHistory) {
                col.setOutlineLevel((short) 2);
                col.setHidden(true);
                if (c == firstHistory) {
                    col.setCollapsed(true);
                }
            } else if (bizCol >= 0 && c < bizCol && !wasHidden[c]) {
                col.setOutlineLevel((short) 1);
                col.setHidden(false);
            } else if (c == bizCol || c == buttonCol) {
                col.setHidden(false);
            } else if (wasHidden[c]) {
                col.setHidden(true);
            }
        }
    }

    private static void showOutlineSymbols(CTWorksheet ct) {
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
