package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 库存线边 VLOOKUP 须固化为 RD/MFG 文本，否则直连 SUMIFS 全空。 */
class BottleneckStockLineSideMaterializeTest {

    @Test
    void materializeReplacesLineSideFormulaWithCachedRdMfg() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet stk = wb.createSheet("库存数据");
            BottleneckExcelUtils.setCellString(stk, 0, 0, "工厂");
            BottleneckExcelUtils.setCellString(stk, 0, 1, "物料号");
            BottleneckExcelUtils.setCellString(stk, 0, 10, "库存汇总");
            BottleneckExcelUtils.setCellString(stk, 0, 19, "线边");
            BottleneckExcelUtils.setCellString(stk, 1, 0, "1000");
            BottleneckExcelUtils.setCellString(stk, 1, 1, "120-0094");
            BottleneckExcelUtils.setCellNumeric(stk, 1, 10, 100);
            Cell ls = stk.getRow(1).createCell(19);
            ls.setCellFormula("VLOOKUP(W2,'用户端模板'!D:E,2,0)");
            BottleneckExcelUtils.cacheFormulaString(ls, "RD");

            BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
            ctx.setWorkbook(wb);
            ctx.setWsStock(stk);
            ctx.setStkHdrRow(1);
            ctx.setStkColPn(2);
            ctx.setStkColRdStk(11);
            ctx.setStkColFactory(1);
            ctx.setStkColLineSide(20);

            BottleneckSourceDataStore store = new BottleneckSourceDataLoader().loadGlobal(ctx);
            assertFalse(store.getStkRowsByKey().isEmpty());
            assertEquals("RD", BottleneckExcelUtils.cellString(stk, 1, 19));
            assertEquals(CellType.STRING, stk.getRow(1).getCell(19).getCellType());
            assertFalse(BottleneckExcelUtils.isFormulaCell(stk.getRow(1).getCell(19)));

            String f = BottleneckFormulaBuilder.letStockRdMfg(ctx, stk, null, 11, "$I4", "1000", "$Q4", "\"PCBA\"");
            assertTrue(f.contains("SUMIFS"), f);
            assertTrue(f.contains("\"RD\""), f);
            assertTrue(f.contains("库存数据") || f.contains("$K$"), f);
        }
    }
}
