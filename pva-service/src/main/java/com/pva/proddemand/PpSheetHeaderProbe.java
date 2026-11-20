package com.pva.proddemand;

import com.pva.excel.CellValues;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

import java.util.Locale;

/**
 * 导入时自动定位表头行：用户上传的文件可能是模版原样（第 1 行填写规则、第 2 行月份带、第 3 行表头），
 * 也可能是导出后的瘦身文件（第 1 行表头）。这里按「Item + PC」等列名扫前几行，找到真正的表头。
 */
final class PpSheetHeaderProbe {

    /** 最多向下找多少行表头（正常 1~5 行内必命中）。 */
    private static final int MAX_HEADER_SCAN_ROWS = 12;
    private static final int MAX_HEADER_SCAN_COLS = 200;

    private PpSheetHeaderProbe() {
    }

    /** 明细（含良率）：表头行 1-based，找不到返回 {@link PpPlanSheetRows#HEADER_ROW_1}。 */
    static int findDetailHeaderRow1(Sheet sheet) {
        return findHeaderRow1(sheet, PpPlanSheetRows.HEADER_ROW_1);
    }

    /** 良率表头行 1-based。 */
    static int findYieldHeaderRow1(Sheet sheet) {
        return findHeaderRow1(sheet, PpPlanSheetRows.HEADER_ROW_1);
    }

    /**
     * 明细 / 良率表：表头行必须同时有 Item 与 PC 列名，避免把「填写规则」说明行误判成表头。
     */
    private static int findHeaderRow1(Sheet sheet, int defaultRow1) {
        if (sheet == null) {
            return defaultRow1;
        }
        int last = Math.min(sheet.getLastRowNum(), MAX_HEADER_SCAN_ROWS - 1);
        for (int r = 0; r <= last; r++) {
            Row row = sheet.getRow(r);
            if (!rowHasItemHeader(row)) {
                continue;
            }
            if (!rowHasPcHeader(row)) {
                continue;
            }
            return r + 1;
        }
        return defaultRow1;
    }

    private static boolean rowHasItemHeader(Row row) {
        return headerCol(row, "Item") >= 0;
    }

    private static boolean rowHasPcHeader(Row row) {
        return headerCol(row, "PC") >= 0;
    }

    /** 0-based 列号，找不到 -1。 */
    static int headerCol(Row header, String name) {
        if (header == null || name == null) {
            return -1;
        }
        int limit = Math.min(header.getLastCellNum(), MAX_HEADER_SCAN_COLS);
        for (int c = 0; c < limit; c++) {
            Cell cell = header.getCell(c);
            String t = cell == null ? "" : CellValues.rawCellText(cell).trim();
            if (t.isEmpty()) {
                continue;
            }
            if (name.equalsIgnoreCase(t) || name.equals(t)
                    || t.replace("*", "").trim().equalsIgnoreCase(name)) {
                return c;
            }
            if ("PC".equalsIgnoreCase(name) && t.toUpperCase(Locale.ROOT).startsWith("PC")) {
                return c;
            }
        }
        return -1;
    }
}