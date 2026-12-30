package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.springframework.jdbc.core.JdbcTemplate;

/** 投产计划数量列：原列存值，QtyFormula 存公式。 */
final class BnProdPlanFormulaStore {

    private BnProdPlanFormulaStore() {
    }

    static void ensureColumns(JdbcTemplate jdbc) {
        jdbc.execute(
                "IF COL_LENGTH('dbo.BN_ProdPlan', 'QtyFormula') IS NULL "
                        + "ALTER TABLE dbo.BN_ProdPlan ADD QtyFormula NVARCHAR(MAX) NULL");
    }

    static String formulaOf(Row row, int col) {
        if (row == null || col <= 0) {
            return null;
        }
        Cell cell = row.getCell(col - 1);
        if (cell == null || cell.getCellType() != CellType.FORMULA) {
            return null;
        }
        try {
            String f = cell.getCellFormula();
            return f == null || f.trim().isEmpty() ? null : f.trim();
        } catch (RuntimeException ex) {
            return null;
        }
    }
}
