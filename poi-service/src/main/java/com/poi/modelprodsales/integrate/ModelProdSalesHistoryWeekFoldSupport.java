package com.poi.modelprodsales.integrate;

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
}
