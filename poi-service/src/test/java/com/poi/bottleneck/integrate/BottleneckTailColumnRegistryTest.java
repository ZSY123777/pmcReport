package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BottleneckTailColumnRegistryTest {

    @Test
    void registry_coversAllTailHeaders() {
        assertEquals(10, BottleneckTailColumnRegistry.all().size());
        assertTrue(BottleneckTailColumnRegistry.all().stream()
                .anyMatch(c -> BottleneckTailHeaders.REPLEN_QTY.equals(c.header())));
        assertTrue(BottleneckTailColumnRegistry.all().stream()
                .anyMatch(c -> BottleneckTailHeaders.STOCK_KIT.equals(c.header())));
    }

    @Test
    void findMissing_detectsEmptyReplenQty() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            org.apache.poi.ss.usermodel.Sheet sh = wb.createSheet("out");
            BottleneckIntegrateContext ctx = stubCtx();
            int mainR = BottleneckConstants.OUT_ROW_DATA_START;
            fillMinimalTail(ctx, sh, mainR, false);
            BottleneckOutputColumnMap cols = BottleneckOutputColumnMap.resolve(ctx);
            List<String> missing = BottleneckTailColumnRegistry.findMissingValueTailCells(ctx, sh, mainR, cols);
            assertTrue(missing.stream().anyMatch(s -> s.contains("补单数量")));
        }
    }

    @Test
    void findMissing_passesWhenTailWritten() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            org.apache.poi.ss.usermodel.Sheet sh = wb.createSheet("out");
            BottleneckIntegrateContext ctx = stubCtx();
            int mainR = BottleneckConstants.OUT_ROW_DATA_START;
            fillMinimalTail(ctx, sh, mainR, true);
            BottleneckOutputColumnMap cols = BottleneckOutputColumnMap.resolve(ctx);
            List<String> missing = BottleneckTailColumnRegistry.findMissingValueTailCells(ctx, sh, mainR, cols);
            assertTrue(missing.isEmpty(), "missing=" + missing);
        }
    }

    private static BottleneckIntegrateContext stubCtx() {
        BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
        ctx.setLayoutColLead(1);
        ctx.setColGapDays(48);
        ctx.setColMoq(49);
        ctx.setColProjLt(50);
        ctx.setColTotalLt(51);
        ctx.setColProjRepl(52);
        ctx.setColTotalRepl(53);
        ctx.setColReplenQty(54);
        ctx.setColStockKit(55);
        ctx.setColRatio(56);
        ctx.setColOrderNote(57);
        ctx.setTailEndOut(57);
        return ctx;
    }

    private static void fillMinimalTail(BottleneckIntegrateContext ctx, org.apache.poi.ss.usermodel.Sheet sh,
                                         int mainR, boolean withReplen) {
        BottleneckExcelUtils.setCellNumeric(sh, mainR - 1, ctx.getColGapDays() - 1, 5);
        BottleneckExcelUtils.setCellNumeric(sh, mainR - 1, ctx.getColMoq() - 1, 1000);
        BottleneckExcelUtils.setCellNumeric(sh, mainR - 1, ctx.getColProjLt() - 1, 100);
        BottleneckExcelUtils.setCellNumeric(sh, mainR - 1, ctx.getColTotalLt() - 1, 200);
        BottleneckExcelUtils.setCellNumeric(sh, mainR - 1, ctx.getColProjRepl() - 1, -50);
        BottleneckExcelUtils.setCellNumeric(sh, mainR - 1, ctx.getColTotalRepl() - 1, -80);
        if (withReplen) {
            BottleneckExcelUtils.setCellString(sh, mainR - 1, ctx.getColReplenQty() - 1, "ok");
            BottleneckExcelUtils.setCellNumeric(sh, mainR - 1, ctx.getColStockKit() - 1, 336521);
            BottleneckExcelUtils.setCellNumeric(sh, mainR - 1, ctx.getColRatio() - 1, 0.5);
        }
        BottleneckExcelUtils.setCellNumeric(sh, mainR - 1, BottleneckConstants.COL_QTY - 1, 1);
    }
}
