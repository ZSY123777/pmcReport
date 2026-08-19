package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** _L1Meta 落盘表头，且用量为十列单格公式。 */
class BottleneckL1MetaHeadersTest {

    @Test
    void writeGlobalCopiesHeadersAndQtyFormulaCache() throws Exception {
        BottleneckFormulaTestFixtures.Case c = new BottleneckFormulaTestFixtures.Case(3);
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            BottleneckIntegrateContext ctx = BottleneckFormulaTestFixtures.buildContext(wb, c);
            ctx.setPlanModelDataset(java.util.List.of(c.model));
            new BottleneckCacheSheetWriter(new BottleneckSourceDataLoader()).writeGlobal(ctx);
            Sheet meta = wb.getSheet(L1MetaRegions.SHEET);
            assertEquals("BOTTLENECK_L1_HEADERS",
                    BottleneckExcelUtils.cellString(meta, 0, 0));
            assertEquals("BOM清单", BottleneckExcelUtils.cellString(meta, 1, 0));
            assertEquals("项目",
                    BottleneckExcelUtils.cellString(meta, 1, BottleneckConstants.BOM_COL_PROJECT));
            assertEquals("投产计划", BottleneckExcelUtils.cellString(meta, 2, 0));
            assertTrue(BottleneckExcelUtils.cellString(meta, 3, 0).contains("物料")
                    || "物料主数据".equals(BottleneckExcelUtils.cellString(meta, 3, 0)));
            int cacheRow0 = -1;
            for (int r = 1; r <= meta.getLastRowNum(); r++) {
                if (BottleneckExcelUtils.cellString(meta, r, L1MetaRegions.BOM_KEY).contains("|PCBA|")) {
                    cacheRow0 = r;
                    break;
                }
            }
            assertTrue(cacheRow0 >= 0);
            String part0 = BottleneckExcelUtils.cellFormulaText(meta, cacheRow0, L1MetaRegions.BOM_QTY_PART_START);
            assertTrue(part0.contains("VALUE("), part0);
            assertFalse(part0.contains(":"), part0);
            assertFalse(part0.contains("SUMPRODUCT"), part0);
            String part9 = BottleneckExcelUtils.cellFormulaText(meta, cacheRow0,
                    L1MetaRegions.BOM_QTY_PART_START + L1MetaRegions.BOM_QTY_PART_COUNT - 1);
            assertEquals("0", part9);
            Integer mapped = ctx.getBomQtyPartRowByKey().get(
                    BottleneckCacheSheetWriter.qtyKey(c.model, "PCBA", c.pn));
            assertTrue(mapped != null && mapped == cacheRow0 + 1);
        }
    }

    @Test
    void otherProcCacheHasTenColsAndQtyFormulaLooksUpOtherBucket() throws Exception {
        BottleneckFormulaTestFixtures.Case c = new BottleneckFormulaTestFixtures.Case(5);
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            BottleneckIntegrateContext ctx = BottleneckFormulaTestFixtures.buildContext(wb, c);
            Sheet bom = ctx.getWsBom();
            int rCoc = 6;
            int rCb = 7;
            BottleneckExcelUtils.setCellString(bom, rCoc - 1, ctx.getBomColModel() - 1, "504-" + c.model);
            BottleneckExcelUtils.setCellString(bom, rCoc - 1, ctx.getBomColProc() - 1, "COC");
            BottleneckExcelUtils.setCellString(bom, rCoc - 1, ctx.getBomColPn() - 1, c.pn);
            BottleneckExcelUtils.setCellNumeric(bom, rCoc - 1, ctx.getBomColQty() - 1, 2);
            BottleneckExcelUtils.setCellString(bom, rCb - 1, ctx.getBomColModel() - 1, "504-" + c.model);
            BottleneckExcelUtils.setCellString(bom, rCb - 1, ctx.getBomColProc() - 1, "CB");
            BottleneckExcelUtils.setCellString(bom, rCb - 1, ctx.getBomColPn() - 1, c.pn);
            BottleneckExcelUtils.setCellNumeric(bom, rCb - 1, ctx.getBomColQty() - 1, 4);
            ctx.setPlanModelDataset(java.util.List.of(c.model));
            new BottleneckCacheSheetWriter(new BottleneckSourceDataLoader()).writeGlobal(ctx);

            Sheet meta = wb.getSheet(L1MetaRegions.SHEET);
            int cocRow0 = -1;
            int cbRow0 = -1;
            for (int r = 1; r <= meta.getLastRowNum(); r++) {
                String key = BottleneckExcelUtils.cellString(meta, r, L1MetaRegions.BOM_KEY);
                if (key.contains("|COC|")) {
                    cocRow0 = r;
                }
                if (key.contains("|CB|")) {
                    cbRow0 = r;
                }
                assertFalse(key.contains("|OTHER|"), key);
            }
            assertTrue(cocRow0 >= 0);
            assertTrue(cbRow0 >= 0);
            String coc0 = BottleneckExcelUtils.cellFormulaText(meta, cocRow0, L1MetaRegions.BOM_QTY_PART_START);
            String coc1 = BottleneckExcelUtils.cellFormulaText(meta, cocRow0, L1MetaRegions.BOM_QTY_PART_START + 1);
            assertTrue(coc0.contains("VALUE(") && coc0.contains("6"), coc0);
            assertEquals("0", coc1);
            String cb0 = BottleneckExcelUtils.cellFormulaText(meta, cbRow0, L1MetaRegions.BOM_QTY_PART_START);
            assertTrue(cb0.contains("VALUE(") && cb0.contains("7"), cb0);

            String qtyF = BottleneckFormulaBuilder.bomQtySumFormula(ctx, bom,
                    "$Q$20", "\"COC\"", "$I$20");
            assertTrue(qtyF.contains("\"COC\""), qtyF);
            assertTrue(qtyF.contains("MATCH(k,"), qtyF);
            assertTrue(qtyF.contains("I20"), qtyF);
            assertFalse(qtyF.contains("\"OTHER\""), qtyF);
            assertFalse(qtyF.contains("\"PCBA\""), qtyF);
        }
    }
}
