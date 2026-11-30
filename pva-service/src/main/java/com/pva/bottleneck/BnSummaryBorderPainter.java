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
                           String risk, boolean mergePn) {
        paintBlock(sheet, blockFirst, blockEnd, theme, risk, mergePn, false);
    }

    /**
     * @param remarkIsFormula 备注格已写风险公式：只套底色，不覆盖值
     */
    static void paintBlock(Sheet sheet, int blockFirst, int blockEnd, BnSummarySheetTheme theme,
                           String risk, boolean mergePn, boolean remarkIsFormula) {
        if (sheet == null || theme == null || blockEnd < blockFirst) {
            return;
        }
        paintMergedIdentityGrid(sheet, blockFirst, blockEnd, theme, mergePn);
        paintRemarkModelTypeGrid(sheet, blockFirst, blockEnd, theme, risk, remarkIsFormula);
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
     * L/M：组内无横线；备注风险仅首行填色。
     * <p>备注格可能是<b>公式</b>（{@link BnSummaryFormulaBuilder#riskRemarkFormula}），
     * 此时不能改值，只套底色样式；{@code risk} 为空但仍写了公式时按「高风险」底色兜底，
     * 让公式重算出风险后颜色也可见。</p>
     */
    private static void paintRemarkModelTypeGrid(Sheet sheet, int blockFirst, int blockEnd,
                                                 BnSummarySheetTheme theme, String risk,
                                                 boolean remarkIsFormula) {
        boolean hasRisk = risk != null && !risk.isEmpty();
        String styleRisk = hasRisk ? risk : (remarkIsFormula ? BnSummaryLayout.RISK_HIGH_FALLBACK : null);
        for (int r = blockFirst; r <= blockEnd; r++) {
            int edges = BnSummaryBorderSupport.blockEdges(r, blockFirst, blockEnd);
            for (int c = BnSummaryLayout.COL_REMARK; c <= BnSummaryLayout.COL_MODEL_TYPE; c++) {
                Cell cell = ensureCell(sheet, r, c);
                if (r > blockFirst) {
                    cell.setBlank();
                }
                if (c == BnSummaryLayout.COL_REMARK && r == blockFirst) {
                    if (remarkIsFormula) {
                        cell.setCellStyle(theme.riskRemarkBorder(styleRisk, edges));
                        continue;
                    }
                    if (hasRisk) {
                        cell.setCellValue(risk);
                        cell.setCellStyle(theme.riskRemarkBorder(risk, edges));
                        continue;
                    }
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
