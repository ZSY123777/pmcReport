package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

/** 分机种 Sheet：按第 2 行表头识别备注 / 下单备注 / BOM 料号列（1-based 列号）。 */
public final class BnModelSheetColumns {

    public final int remarkCol;
    public final int orderNoteCol;
    public final int bomPnCol;

    public BnModelSheetColumns(int remarkCol, int orderNoteCol, int bomPnCol) {
        this.remarkCol = remarkCol;
        this.bomPnCol = bomPnCol;
        this.orderNoteCol = orderNoteCol;
    }

    public static BnModelSheetColumns fromHeaderRow(Sheet sheet) {
        return fromHeaderRow(sheet, -1);
    }

    /** @param weekCount 导出周数；≥0 时在表头未扫到「下单备注」时按尾部列布局回退 */
    public static BnModelSheetColumns fromHeaderRow(Sheet sheet, int weekCount) {
        int hdr = BnOutLayout.ROW_HDR;
        int bom = findColumn(sheet, hdr, "BOM料号");
        if (bom <= 0) {
            bom = findColumn(sheet, hdr, "BOM");
        }
        if (bom <= 0) {
            bom = BnOutLayout.COL_PN;
        }
        int remark = findRemarkColumn(sheet, hdr);
        if (remark <= 0) {
            remark = BnOutLayout.COL_REMARK;
        }
        int orderNote = findColumn(sheet, hdr, BnTailHeaders.ORDER_NOTE);
        if (orderNote <= 0 && weekCount >= 0) {
            orderNote = BnOutLayout.tailStartCol(weekCount) + BnOutLayout.TAIL_COLUMN_COUNT - 1;
        }
        return new BnModelSheetColumns(remark, orderNote, bom);
    }

    private static int findRemarkColumn(Sheet sheet, int headerRow1) {
        Row row = sheet.getRow(headerRow1 - 1);
        if (row == null) {
            return -1;
        }
        short last = row.getLastCellNum();
        for (int c = 0; c < last; c++) {
            String text = headerCellText(row, c);
            if (text.isEmpty()) {
                continue;
            }
            if (text.contains(BnTailHeaders.ORDER_NOTE)) {
                continue;
            }
            if ("备注".equals(text) || text.startsWith("备注")) {
                return c + 1;
            }
        }
        return -1;
    }

    static int findColumn(Sheet sheet, int headerRow1, String label) {
        if (sheet == null || label == null || label.isEmpty()) {
            return -1;
        }
        Row row = sheet.getRow(headerRow1 - 1);
        if (row == null) {
            return -1;
        }
        short last = row.getLastCellNum();
        for (int c = 0; c < last; c++) {
            if (headerMatches(headerCellText(row, c), label)) {
                return c + 1;
            }
        }
        return -1;
    }

    static boolean headerMatches(String cell, String label) {
        if (cell.isEmpty() || label.isEmpty()) {
            return false;
        }
        if (cell.equals(label)) {
            return true;
        }
        String compactCell = cell.replace(" ", "");
        String compactLabel = label.replace(" ", "");
        return compactCell.equals(compactLabel) || cell.contains(label);
    }

    static String headerCellText(Row row, int col0) {
        Cell cell = row.getCell(col0);
        if (cell == null) {
            return "";
        }
        switch (cell.getCellType()) {
            case STRING:
                return normalizeHeader(cell.getStringCellValue());
            case NUMERIC:
                return normalizeHeader(String.valueOf(cell.getNumericCellValue()));
            default:
                return "";
        }
    }

    private static String normalizeHeader(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replace('\r', ' ').replace('\n', ' ').trim();
    }

}
