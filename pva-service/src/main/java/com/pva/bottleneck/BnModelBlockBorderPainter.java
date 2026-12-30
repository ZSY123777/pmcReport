package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

/** 分机种料号块：风险合并填色、备注/料号无内横线、合并列靠上左。 */
final class BnModelBlockBorderPainter {

    private BnModelBlockBorderPainter() {
    }

    static void paintBlock(Sheet sheet, int blockFirst, int blockEnd, BnOutSheetTheme theme,
                           String prodRisk, String ordRisk, boolean mergePn, int tailStart) {
        paintBlock(sheet, blockFirst, blockEnd, theme, prodRisk, ordRisk, mergePn, true, tailStart);
    }

    static void paintBlock(Sheet sheet, int blockFirst, int blockEnd, BnOutSheetTheme theme,
                           String prodRisk, String ordRisk, boolean mergePn, boolean mergeLt, int tailStart) {
        if (sheet == null || theme == null || blockEnd < blockFirst) {
            return;
        }
        paintRiskColumns(sheet, blockFirst, blockEnd, theme, prodRisk, ordRisk);
        paintRemarkColumn(sheet, blockFirst, blockEnd, theme);
        for (int c = BnOutLayout.COL_SHARED; c <= BnOutLayout.COL_ITEM; c++) {
            if (c == BnOutLayout.COL_PN && !mergePn) {
                paintPnUnmerged(sheet, blockFirst, blockEnd, theme);
                continue;
            }
            if (c == BnOutLayout.COL_SUPP && !mergePn) {
                paintUnmergedIdentity(sheet, blockFirst, blockEnd, c, theme);
                continue;
            }
            if (c == BnOutLayout.COL_LT && !mergeLt) {
                paintLtUnmerged(sheet, blockFirst, blockEnd, theme);
                continue;
            }
            paintMergedIdentityColumn(sheet, blockFirst, blockEnd, c, theme);
        }
        // 项目列及以右（周列/尾部）：保持写格时的完整网格，不在此重刷块框线。
        paintTailColumns(sheet, blockFirst, blockEnd, tailStart, theme);
        applyMergeTopAlign(sheet, blockFirst, theme, mergePn, mergeLt, tailStart);
        applyRiskMergeTopAlign(sheet, blockFirst, theme);
    }

    private static void paintRiskColumns(Sheet sheet, int blockFirst, int blockEnd, BnOutSheetTheme theme,
                                         String prodRisk, String ordRisk) {
        for (int r = blockFirst; r <= blockEnd; r++) {
            int edges = BnSummaryBorderSupport.blockEdges(r, blockFirst, blockEnd);
            paintOneRiskCol(sheet, r, blockFirst, BnOutLayout.COL_PROD_RISK, theme, prodRisk, edges);
            paintOneRiskCol(sheet, r, blockFirst, BnOutLayout.COL_ORD_RISK, theme, ordRisk, edges);
        }
    }

    /**
     * 风险列：单元格由 {@link BnIntegrateExporter} 写成公式，这里<b>只补边框</b>，
     * 不写文字、不刷底色 —— 否则会冲掉公式，且静态底色会盖住条件格式。
     */
    private static void paintOneRiskCol(Sheet sheet, int row, int blockFirst, int col, BnOutSheetTheme theme,
                                        String risk, int edges) {
        Cell cell = ensureCell(sheet, row, col);
        cell.setCellStyle(theme.remarkBorder(edges));
    }

    /** 合并后的风险列：左上角靠上靠左，与料号合并格一致。 */
    private static void applyRiskMergeTopAlign(Sheet sheet, int blockFirst, BnOutSheetTheme theme) {
        int edges = BnSummaryBorderSupport.EDGE_TOP | BnSummaryBorderSupport.EDGE_LEFT
                | BnSummaryBorderSupport.EDGE_RIGHT;
        ensureCell(sheet, blockFirst, BnOutLayout.COL_PROD_RISK).setCellStyle(theme.remarkBorder(edges));
        ensureCell(sheet, blockFirst, BnOutLayout.COL_ORD_RISK).setCellStyle(theme.remarkBorder(edges));
    }

    private static void paintRemarkColumn(Sheet sheet, int blockFirst, int blockEnd, BnOutSheetTheme theme) {
        for (int r = blockFirst; r <= blockEnd; r++) {
            int edges = BnSummaryBorderSupport.blockEdges(r, blockFirst, blockEnd);
            ensureCell(sheet, r, BnOutLayout.COL_REMARK).setCellStyle(theme.remarkBorder(edges));
        }
    }

    private static void paintMergedIdentityColumn(Sheet sheet, int blockFirst, int blockEnd,
                                                  int col, BnOutSheetTheme theme) {
        boolean qty = isQtyCol(col);
        for (int r = blockFirst; r <= blockEnd; r++) {
            int edges = BnSummaryBorderSupport.blockEdges(r, blockFirst, blockEnd);
            ensureCell(sheet, r, col).setCellStyle(theme.identityBorder(qty, edges));
        }
    }

    /** 大替代组料号列：组内无横线（与备注列一致）。 */
    private static void paintPnUnmerged(Sheet sheet, int blockFirst, int blockEnd, BnOutSheetTheme theme) {
        for (int r = blockFirst; r <= blockEnd; r++) {
            int edges = BnSummaryBorderSupport.blockEdges(r, blockFirst, blockEnd);
            ensureCell(sheet, r, BnOutLayout.COL_PN).setCellStyle(theme.remarkBorder(edges));
        }
    }

    /** 大替代组供应商列：跟料号一样分开写，组内无横线。 */
    private static void paintUnmergedIdentity(Sheet sheet, int blockFirst, int blockEnd, int col,
                                              BnOutSheetTheme theme) {
        for (int r = blockFirst; r <= blockEnd; r++) {
            int edges = BnSummaryBorderSupport.blockEdges(r, blockFirst, blockEnd);
            ensureCell(sheet, r, col).setCellStyle(theme.remarkBorder(edges));
        }
    }

    /** 主/替代 L/T 不同：各行各自展示，组内无内横线。 */
    private static void paintLtUnmerged(Sheet sheet, int blockFirst, int blockEnd, BnOutSheetTheme theme) {
        for (int r = blockFirst; r <= blockEnd; r++) {
            int edges = BnSummaryBorderSupport.blockEdges(r, blockFirst, blockEnd);
            ensureCell(sheet, r, BnOutLayout.COL_LT).setCellStyle(theme.identityBorder(true, edges));
        }
    }

    private static void paintTailColumns(Sheet sheet, int blockFirst, int blockEnd, int tailStart,
                                         BnOutSheetTheme theme) {
        for (int off = 0; off < BnOutLayout.TAIL_COLUMN_COUNT; off++) {
            int c = tailStart + off;
            for (int r = blockFirst; r <= blockEnd; r++) {
                int edges = BnSummaryBorderSupport.blockEdges(r, blockFirst, blockEnd);
                Cell cell = ensureCell(sheet, r, c);
                if (r == blockFirst) {
                    cell.setCellStyle(mergeTopTailStyle(theme, off));
                    continue;
                }
                cell.setCellStyle(tailBodyStyle(theme, off, edges));
            }
        }
    }

    private static CellStyle mergeTopTailStyle(BnOutSheetTheme theme, int tailOffset) {
        if (tailOffset == 0) {
            return theme.metaMergeTopGapDays;
        }
        if (tailOffset == 6 || tailOffset == 9) {
            return theme.metaMergeTop;
        }
        if (tailOffset == 8) {
            return theme.metaMergeTopLtRatio;
        }
        return theme.metaMergeTopQty;
    }

    private static CellStyle tailBodyStyle(BnOutSheetTheme theme, int tailOffset, int edges) {
        if (tailOffset == 0) {
            return theme.identityBorder(true, edges);
        }
        if (tailOffset == 6 || tailOffset == 9) {
            return theme.identityBorder(false, edges);
        }
        if (tailOffset == 8) {
            return theme.identityBorder(true, edges);
        }
        return theme.identityBorder(true, edges);
    }

    private static void applyMergeTopAlign(Sheet sheet, int blockFirst, BnOutSheetTheme theme,
                                           boolean mergePn, boolean mergeLt, int tailStart) {
        for (int c = BnOutLayout.COL_SHARED; c <= BnOutLayout.COL_ITEM; c++) {
            if ((c == BnOutLayout.COL_PN || c == BnOutLayout.COL_SUPP) && !mergePn) {
                continue;
            }
            if (c == BnOutLayout.COL_LT && !mergeLt) {
                continue;
            }
            Cell cell = ensureCell(sheet, blockFirst, c);
            boolean qty = isQtyCol(c);
            cell.setCellStyle(qty ? theme.metaMergeTopQty : theme.metaMergeTop);
        }
    }

    private static boolean isQtyCol(int col) {
        return col == BnOutLayout.COL_RD_STK_M5000
                || col == BnOutLayout.COL_RD_STK_M2000
                || col == BnOutLayout.COL_MFG_STK_M5000
                || col == BnOutLayout.COL_MFG_STK_M2000
                || col == BnOutLayout.COL_MFG_STK_M1000
                || col == BnOutLayout.COL_RD_OPR
                || col == BnOutLayout.COL_LT
                || col == BnOutLayout.COL_OVER_ISSUE
                || col == BnOutLayout.COL_RD_STK
                || col == BnOutLayout.COL_RD_OPEN
                || col == BnOutLayout.COL_QTY;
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
