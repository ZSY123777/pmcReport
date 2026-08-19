package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;

/**
 * 料号块 H（采购）/ I（BOM料号）：
 * 先拆除版式拷来的合并区，把首行值写入块内每一行，再按规则重新合并。
 * 替代组不合并料号列；采购始终取首个料号对应采购名。
 */
public final class BottleneckBlockIdentityMerge {

    private BottleneckBlockIdentityMerge() {
    }

    public static void apply(Sheet wsOut, int mainR, BottleneckOutputColumnMap cols, BottleneckMaterialItem mat) {
        if (wsOut == null || cols == null || mainR < 1) {
            return;
        }
        int r1 = mainR - 1;
        int r2 = mainR + BottleneckConstants.BLOCK_SIZE - 2;
        int buyC = cols.buy() - 1;
        int pnC = cols.pn() - 1;

        BottleneckExcelUtils.removeMergedRegionsOverlapping(wsOut, r1, r2, buyC, buyC);
        BottleneckExcelUtils.removeMergedRegionsOverlapping(wsOut, r1, r2, pnC, pnC);

        fillColumnFromFirst(wsOut, r1, r2, buyC);

        boolean altGroup = mat != null && mat.getMembers() != null && mat.getMembers().size() > 1;
        if (!altGroup) {
            fillColumnFromFirst(wsOut, r1, r2, pnC);
            BottleneckExcelUtils.addMergedRegionIfAbsent(wsOut, r1, r2, pnC, pnC);
            centerColumn(wsOut, r1, r2, pnC);
        }
        BottleneckExcelUtils.addMergedRegionIfAbsent(wsOut, r1, r2, buyC, buyC);
        centerColumn(wsOut, r1, r2, buyC);
    }

    private static void fillColumnFromFirst(Sheet wsOut, int r1, int r2, int col0) {
        Row firstRow = wsOut.getRow(r1);
        Cell first = firstRow == null ? null : firstRow.getCell(col0);
        if (first == null || isBlank(first)) {
            return;
        }
        CellStyle style = first.getCellStyle();
        boolean formula = BottleneckExcelUtils.isFormulaCell(first);
        String formulaText = formula ? BottleneckExcelUtils.cellFormulaText(first) : null;
        String text = formula ? null : BottleneckExcelUtils.cellString(wsOut, r1, col0);
        for (int r = r1 + 1; r <= r2; r++) {
            if (formula && formulaText != null && !formulaText.isEmpty()) {
                BottleneckExcelUtils.setFormula(wsOut, r, col0, "=" + formulaText);
            } else if (text != null && !text.isEmpty()) {
                BottleneckExcelUtils.setCellString(wsOut, r, col0, text);
            } else {
                continue;
            }
            Cell dest = wsOut.getRow(r) == null ? null : wsOut.getRow(r).getCell(col0);
            if (dest != null && style != null) {
                dest.setCellStyle(style);
            }
        }
    }

    private static void centerColumn(Sheet wsOut, int r1, int r2, int col0) {
        if (wsOut.getWorkbook() == null) {
            return;
        }
        CellStyle centered = null;
        for (int r = r1; r <= r2; r++) {
            Row row = wsOut.getRow(r);
            if (row == null) {
                row = wsOut.createRow(r);
            }
            Cell cell = row.getCell(col0);
            if (cell == null) {
                cell = row.createCell(col0);
            }
            if (centered == null && cell.getCellStyle() != null) {
                centered = wsOut.getWorkbook().createCellStyle();
                centered.cloneStyleFrom(cell.getCellStyle());
                centered.setAlignment(HorizontalAlignment.CENTER);
                centered.setVerticalAlignment(VerticalAlignment.CENTER);
            }
            if (centered != null) {
                cell.setCellStyle(centered);
            }
        }
    }

    private static boolean isBlank(Cell cell) {
        if (cell == null || cell.getCellType() == CellType.BLANK) {
            return true;
        }
        if (BottleneckExcelUtils.isFormulaCell(cell)) {
            return false;
        }
        return BottleneckExcelUtils.cellString(cell.getSheet(), cell.getRowIndex(), cell.getColumnIndex()).isEmpty();
    }
}
