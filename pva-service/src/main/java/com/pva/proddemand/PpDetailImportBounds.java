package com.pva.proddemand;

import com.pva.excel.CellValues;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

import java.math.BigDecimal;
import java.util.List;

/** 投产明细（填写）有效数据区：截断「以上填充」及表尾汇总脏行。 */
final class PpDetailImportBounds {

    static final int DATA_START_ROW_0 = PpPlanSheetRows.DATA_START_ROW_0;

    private PpDetailImportBounds() {
    }

    static boolean isFooterMarker(String text) {
        if (text == null || text.isEmpty()) {
            return false;
        }
        String t = text.replace(" ", "").replace("\u3000", "").trim();
        if (t.isEmpty()) {
            return false;
        }
        if (t.contains("以上填充") || t.contains("以上请") || t.contains("以上数据")) {
            return true;
        }
        if ("以上".equals(t) || t.startsWith("以上") && t.length() <= 8) {
            return true;
        }
        if (t.contains("以下空白") || t.contains("勿填") || t.contains("到此为止")) {
            return true;
        }
        return t.contains("汇总") && t.length() <= 12;
    }

    static boolean isFooterMarkerRow(Row row, PpSheetLayout layout) {
        if (row == null || layout == null) {
            return false;
        }
        for (int c = layout.joinColStart; c <= layout.itemCol; c++) {
            Cell cell = row.getCell(c);
            if (cell == null) {
                continue;
            }
            if (isFooterMarker(CellValues.rawCellText(cell).trim())) {
                return true;
            }
        }
        return false;
    }

    /** 0-based 最后一行可导入行（不含「以上填充」及其下）。 */
    static int lastImportableRow0(Sheet sheet, PpSheetLayout layout) {
        return lastImportableRow0(sheet, layout, DATA_START_ROW_0);
    }

    /** 表头自动探测后：数据从 {@code dataStartRow0} 开始。 */
    static int lastImportableRow0(Sheet sheet, PpSheetLayout layout, int dataStartRow0) {
        if (sheet == null || layout == null) {
            return 0;
        }
        int last = sheet.getLastRowNum();
        for (int r = dataStartRow0; r <= last; r++) {
            Row row = sheet.getRow(r);
            if (row != null && isFooterMarkerRow(row, layout)) {
                return Math.max(dataStartRow0 - 1, r - 1);
            }
        }
        return last;
    }

    static boolean isKnownDetailItem(String item) {
        if (item == null || item.isEmpty()) {
            return false;
        }
        String t = item.trim().toLowerCase();
        return (t.contains("plan") || t.contains("real")) && (t.contains("input") || t.contains("output"));
    }

    /**
     * 项目区全空、但周列有大数：表尾透视/合计残留，整段截断。
     */
    static boolean isPeriodOnlyFooterRow(Row row, PpSheetLayout layout, List<PpPeriodHeader> periods,
                                         PpProdDemandImporter importer, FormulaEvaluator ev) {
        if (row == null || layout == null || importer == null || periods == null) {
            return false;
        }
        if (isFooterMarkerRow(row, layout)) {
            return true;
        }
        String item = importer.textPublic(row, layout.itemCol, ev);
        if (isKnownDetailItem(item)) {
            return false;
        }
        if (!importer.isRowBlankPublic(row, layout.blankScanFromCol0(), layout.blankScanToCol0(), ev)) {
            return false;
        }
        for (PpPeriodHeader ph : periods) {
            if (!PpPeriodHeader.KIND_WEEK.equals(ph.kind)) {
                continue;
            }
            BigDecimal qty = PpWeekWindow.isHistoricalWeek(ph.periodDate)
                    ? PpDetailImportWeekCells.readPastWeekQty(row, ph.colNo)
                    : importer.decimalPublic(row, ph.colNo - 1, ev);
            if (qty != null) {
                return true;
            }
            String note = PpDetailNotes.normalize(PpDetailImportWeekCells.readNote(row, ph.colNo));
            if (!note.isEmpty()) {
                return true;
            }
        }
        return false;
    }
}
