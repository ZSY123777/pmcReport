package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 库存数据「线边」保留源表公式，预读不得写回固化文本。 */
class BottleneckStockLineSideMaterializeTest {

    @Test
    void loadGlobal_preservesLineSideFormula() throws Exception {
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
            String formula = "VLOOKUP(W2,'用户端模板'!D:E,2,0)";
            ls.setCellFormula(formula);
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

            Cell after = stk.getRow(1).getCell(19);
            assertTrue(BottleneckExcelUtils.isFormulaCell(after), "线边应仍为公式");
            String actual = BottleneckExcelUtils.cellFormulaText(after);
            assertTrue(actual.contains("VLOOKUP") || actual.contains("用户端模板"),
                    "公式文本应保留，实际=" + actual);
            assertEquals("RD", BottleneckExcelUtils.cellString(stk, 1, 19),
                    "预读仍可从缓存读到 RD");
        }
    }
}
