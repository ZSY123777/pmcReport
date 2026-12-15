package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

/**
 * 瓶颈汇总框线：须在 {@link BnSummaryExporter} 完成 A~K 合并居上之后调用。
 * A~K 合并区画列竖线与块外框；L/M 不合并，按行完整网格对齐机种列。
 */
final class BnSummaryBorderPainter {

    private BnSummaryBorderPainter() {
    }

    static void paintBlock(Sheet sheet, int blockFirst, int blockEnd, BnSummarySheetTheme theme,
                           boolean mergePn) {
        if (sheet == null || theme == null || blockEnd < blockFirst) {
            return;
        }
        paintMergedIdentityGrid(sheet, blockFirst, blockEnd, theme, mergePn);
        paintRemarkModelTypeGrid(sheet, blockFirst, blockEnd, theme);
    }

    /** A~K：合并区框线（列间竖线 + 块顶/块底横线；块内行无内横线）。 */
    private static void paintMergedIdentityGrid(Sheet sheet, int blockFirst, int blockEnd,
                                                BnSummarySheetTheme theme, boolean mergePn) {
        for (int c = BnSummaryLayout.COL_TYPE; c <= BnSummaryLayout.COL_PO; c++) {
            boolean qty = c >= BnSummaryLayout.COL_STK;
            for (int r = blockFirst; r <= blockEnd; r++) {
                int edges = BnSummaryBorderSupport.blockEdges(r, blockFirst, blockEnd);
                CellStyle style = c == BnSummaryLayout.COL_PN && !mergePn
                        ? theme.remarkBorder(edges)
                        : theme.identityBorder(qty, edges);
                ensureCell(sheet, r, c).setCellStyle(style);
            }
        }
    }

    /**
     * L/M：组内无横线。<b>备注列不在这里刷任何底色</b>。
     *
     * <p>备注文字由 {@link BnSummaryFormulaBuilder#riskRemarkFormula} 计算，底色由
     * {@link BnSummaryRemarkFormatter} 的条件格式按同一格文字上色 —— 与分机种 Sheet 完全一致。
     * 这里若按 Java 算出的 {@code risk} 预涂底色，会出现「有底色、没文字」：
     * Java 的判定窗与 Excel 公式的判定窗不完全等价时，两者就会打架。</p>
     */
    private static void paintRemarkModelTypeGrid(Sheet sheet, int blockFirst, int blockEnd,
                                                 BnSummarySheetTheme theme) {
        for (int r = blockFirst; r <= blockEnd; r++) {
            int edges = BnSummaryBorderSupport.blockEdges(r, blockFirst, blockEnd);
            for (int c = BnSummaryLayout.COL_REMARK; c <= BnSummaryLayout.COL_MODEL_TYPE; c++) {
                Cell cell = ensureCell(sheet, r, c);
                if (r > blockFirst) {
                    cell.setBlank();
                }
                cell.setCellStyle(theme.remarkBorder(edges));
            }
        }
    }

    private static Cell ensureCell(Sheet sheet, int layoutRow, int layoutCol) {
        Row row = sheet.getRow(layoutRow - 1);
        if (row == null) {
            row = sheet.createRow(layoutRow - 1);
        }
        Cell cell = row.getCell(layoutCol - 1);
        if (cell == null) {
            cell = row.createCell(layoutCol - 1);
        }
        return cell;
    }
}
