package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesBorderSupport;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

/**
 * 写完公式后，按套内位置重刷月/周区边框（内灰、外缘黑）。
 * 避免 RegionUtil 串改共享样式。
 */
public final class ModelProdSalesPeriodBorderPainter {

    private ModelProdSalesPeriodBorderPainter() {
    }

    public static void paint(Sheet sheet, ModelProdSalesStyles styles,
                             int blockStart0, int blockEnd0, int colStart0, int colEnd0) {
        if (sheet == null || styles == null || blockEnd0 < blockStart0 || colEnd0 < colStart0) {
            return;
        }
        for (int r = blockStart0; r <= blockEnd0; r++) {
            // 与 BlockFormulaWriter 一致：模块投入及之后行用强调底色
            boolean accent = (r - blockStart0) >= ModelProdSalesLayout.ITEM_MODULE_INPUT;
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            for (int c = colStart0; c <= colEnd0; c++) {
                Cell cell = row.getCell(c);
                if (cell == null) {
                    cell = row.createCell(c);
                }
                int edges = ModelProdSalesBorderSupport.outerEdges(
                        r, c, blockStart0, blockEnd0, colStart0, colEnd0);
                cell.setCellStyle(styles.periodNumeric(accent, edges));
            }
        }
    }

    /**
     * 上部 Total 一行。外缘仍按整块计算，底色按这一行的类别，不按块内行号。
     */
    public static void paintRow(Sheet sheet, ModelProdSalesStyles styles,
                                int row0, int blockStart0, int blockEnd0,
                                int colStart0, int colEnd0, boolean accent) {
        if (sheet == null || styles == null || row0 < blockStart0 || row0 > blockEnd0
                || colEnd0 < colStart0) {
            return;
        }
        Row row = sheet.getRow(row0);
        if (row == null) {
            return;
        }
        for (int c = colStart0; c <= colEnd0; c++) {
            Cell cell = row.getCell(c);
            if (cell == null) {
                cell = row.createCell(c);
            }
            int edges = ModelProdSalesBorderSupport.outerEdges(
                    row0, c, blockStart0, blockEnd0, colStart0, colEnd0);
            cell.setCellStyle(styles.periodNumeric(accent, edges));
        }
    }
}
