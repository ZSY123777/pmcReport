package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BottleneckBomQtyOwnerAndCacheAppendTest {

    @Test
    void resolveOwnerPrefersExactThenLongestFuzzy() {
        List<String> plans = List.of("6.4T NPO Gen1", "6.4T NPO Gen1 Special");
        assertEquals("6.4T NPO Gen1",
                BottleneckExcelUtils.resolveBestPlanModelOwner("6.4T NPO Gen1", plans));
        assertEquals("6.4T NPO Gen1 Special",
                BottleneckExcelUtils.resolveBestPlanModelOwner("6.4T NPO Gen1 Special", plans));
        assertEquals("6.4T NPO Gen1 Special",
                BottleneckExcelUtils.resolveBestPlanModelOwner("xx 6.4T NPO Gen1 Special yy", plans));
        assertEquals("2699",
                BottleneckExcelUtils.resolveBestPlanModelOwner("504-2699", List.of("2699", "other")));
        assertNull(BottleneckExcelUtils.resolveBestPlanModelOwner("NOPE", plans));
    }

    @Test
    void gen1AndGen1Dot1StayDistinctByExactAndVersionBoundary() {
        String gen1 = "PCIe7 NPO ILS Gen1, Sipho, 688";
        String gen11 = "PCIe7 NPO ILS Gen1.1, Sipho, 688";
        List<String> plans = List.of(gen1, gen11);

        // 精确相等：各归各的，不被对方抢走
        assertEquals(gen11, BottleneckExcelUtils.resolveBestPlanModelOwner(gen11, plans));
        assertEquals(gen1, BottleneckExcelUtils.resolveBestPlanModelOwner(gen1, plans));
        assertEquals(gen11, BottleneckExcelUtils.resolveBestPlanModelOwner(
                "PCIe7 NPO ILS Gen1.1，Sipho，688", plans)); // 全角逗号

        // 短名前缀：Gen1 不得命中 Gen1.1（.1 边界）
        assertEquals(gen1, BottleneckExcelUtils.resolveBestPlanModelOwner("PCIe7 NPO ILS Gen1", plans));
        assertEquals(gen11, BottleneckExcelUtils.resolveBestPlanModelOwner("PCIe7 NPO ILS Gen1.1", plans));

        assertTrue(BottleneckExcelUtils.modelEquals(gen11, "PCIe7 NPO ILS Gen1.1, Sipho, 688"));
        assertTrue(!BottleneckExcelUtils.modelMatches(gen1, gen11),
                "完整 Gen1 与 Gen1.1 不应互相 contains 命中");
    }

    @Test
    void longNameBomDoesNotInflateShortNameQtyWhenBothInPlan() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet bom = wb.createSheet("BOM清单");
            bom.createRow(0).createCell(0).setCellValue("hdr");
            writeBom(bom, 1, "M1", "COC", "PN-1", 2);
            writeBom(bom, 2, "M1 Special", "COC", "PN-1", 90);

            BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
            ctx.setWorkbook(wb);
            ctx.setWsBom(bom);
            ctx.setBomColModel(1);
            ctx.setBomColProc(3);
            ctx.setBomColPn(7);
            ctx.setBomColQty(12);
            ctx.setBomHdrRow(1);
            ctx.setPlanModelDataset(List.of("M1", "M1 Special"));

            assertEquals(2.0, BottleneckIntegrateLookup.sumBomQtyByPlanProc(ctx, "M1", "COC", "PN-1"), 1e-9);
            assertEquals(90.0, BottleneckIntegrateLookup.sumBomQtyByPlanProc(ctx, "M1 Special", "COC", "PN-1"), 1e-9);
        }
    }

    @Test
    void sameModelPnRefreshesSameRowAndNewKeyAppends() throws Exception {
        BottleneckFormulaTestFixtures.Case c = new BottleneckFormulaTestFixtures.Case(3);
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            BottleneckIntegrateContext ctx = BottleneckFormulaTestFixtures.buildContext(wb, c);
            ctx.setPlanModelDataset(List.of(c.model));
            BottleneckCacheSheetWriter writer = new BottleneckCacheSheetWriter(new BottleneckSourceDataLoader());
            writer.writeGlobal(ctx);

            Sheet meta = wb.getSheet(L1MetaRegions.SHEET);
            String key = BottleneckCacheSheetWriter.qtyKey(c.model, "PCBA", c.pn);
            int firstRow0 = -1;
            for (int r = 1; r <= meta.getLastRowNum(); r++) {
                if (key.equals(BottleneckExcelUtils.cellString(meta, r, L1MetaRegions.BOM_KEY))) {
                    firstRow0 = r;
                    break;
                }
            }
            assertTrue(firstRow0 >= 0);
            String firstFormula = BottleneckExcelUtils.cellFormulaText(
                    meta, firstRow0, L1MetaRegions.BOM_QTY_PART_START);
            assertTrue(firstFormula.contains("VALUE("), firstFormula);

            // 同机种+料号再次集成：必须原地刷新同一行（第一次/第二次引用相同内容）
            BottleneckExcelUtils.setFormula(meta, firstRow0, L1MetaRegions.BOM_QTY_PART_START, "999");
            writer.writeBomQtyCache(ctx);
            String refreshed = BottleneckExcelUtils.cellFormulaText(
                    meta, firstRow0, L1MetaRegions.BOM_QTY_PART_START);
            assertNotEquals("999", refreshed);
            assertTrue(refreshed.contains("VALUE("), refreshed);
            assertEquals(key, BottleneckExcelUtils.cellString(meta, firstRow0, L1MetaRegions.BOM_KEY));
            assertEquals(Integer.valueOf(firstRow0 + 1), ctx.getBomQtyPartRowByKey().get(key));

            // 新机种+料号：滚动追加
            String newModel = c.model + " Extra";
            int bomR = BottleneckExcelUtils.lastRowWithData(ctx.getWsBom(), ctx.getBomColPn() - 1) + 2;
            BottleneckExcelUtils.setCellString(ctx.getWsBom(), bomR - 1, ctx.getBomColModel() - 1, newModel);
            BottleneckExcelUtils.setCellString(ctx.getWsBom(), bomR - 1, ctx.getBomColProc() - 1,
                    BottleneckConstants.PCBA_PREFIX + "X");
            BottleneckExcelUtils.setCellString(ctx.getWsBom(), bomR - 1, ctx.getBomColPn() - 1, "PN-NEW");
            BottleneckExcelUtils.setCellNumeric(ctx.getWsBom(), bomR - 1, ctx.getBomColQty() - 1, 7);
            ctx.setPlanModelDataset(List.of(c.model, newModel));
            writer.writeBomQtyCache(ctx);

            String newKey = BottleneckCacheSheetWriter.qtyKey(newModel, "PCBA", "PN-NEW");
            Integer newMapped = ctx.getBomQtyPartRowByKey().get(newKey);
            assertTrue(newMapped != null && newMapped > firstRow0 + 1, "new key should append after old");
            assertEquals(newKey, BottleneckExcelUtils.cellString(meta, newMapped - 1, L1MetaRegions.BOM_KEY));
            assertEquals(key, BottleneckExcelUtils.cellString(meta, firstRow0, L1MetaRegions.BOM_KEY));
        }
    }

    @Test
    void duplicateKeysAreDedupedSoMatchHitsSameRow() throws Exception {
        BottleneckFormulaTestFixtures.Case c = new BottleneckFormulaTestFixtures.Case(3);
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            BottleneckIntegrateContext ctx = BottleneckFormulaTestFixtures.buildContext(wb, c);
            ctx.setPlanModelDataset(List.of(c.model));
            BottleneckCacheSheetWriter writer = new BottleneckCacheSheetWriter(new BottleneckSourceDataLoader());
            writer.writeGlobal(ctx);

            Sheet meta = wb.getSheet(L1MetaRegions.SHEET);
            String key = BottleneckCacheSheetWriter.qtyKey(c.model, "PCBA", c.pn);
            int firstRow0 = -1;
            for (int r = 1; r <= meta.getLastRowNum(); r++) {
                if (key.equalsIgnoreCase(BottleneckExcelUtils.cellString(meta, r, L1MetaRegions.BOM_KEY))) {
                    firstRow0 = r;
                    break;
                }
            }
            assertTrue(firstRow0 >= 0);

            // 模拟历史 bug：同键又追加了一行脏数据
            int dupRow0 = meta.getLastRowNum() + 1;
            BottleneckExcelUtils.setCellString(meta, dupRow0, L1MetaRegions.BOM_KEY, key);
            BottleneckExcelUtils.setFormula(meta, dupRow0, L1MetaRegions.BOM_QTY_PART_START, "888");

            writer.writeBomQtyCache(ctx);

            assertEquals(key, BottleneckExcelUtils.cellString(meta, firstRow0, L1MetaRegions.BOM_KEY));
            assertTrue(BottleneckExcelUtils.cellString(meta, dupRow0, L1MetaRegions.BOM_KEY).isEmpty(),
                    "duplicate key row should be cleared");
            assertEquals(Integer.valueOf(firstRow0 + 1), ctx.getBomQtyPartRowByKey().get(key));
            String shared = BottleneckExcelUtils.cellFormulaText(meta, firstRow0, L1MetaRegions.BOM_QTY_PART_START);
            assertTrue(shared.contains("VALUE("), shared);
        }
    }

    @Test
    void eachModelSheetGetsOwnQtyNotOnlyLast() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet bom = wb.createSheet("BOM清单");
            bom.createRow(0).createCell(0).setCellValue("hdr");
            writeBom(bom, 1, "ModelA", "COC", "PN-1", 2);
            writeBom(bom, 2, "ModelB", "COC", "PN-1", 5);
            writeBom(bom, 3, "504-ModelA", "504-X", "PN-2", 3);
            writeBom(bom, 4, "504-ModelA-Extra", "504-Y", "PN-2", 7);

            BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
            ctx.setWorkbook(wb);
            ctx.setWsBom(bom);
            ctx.setBomColModel(1);
            ctx.setBomColProc(3);
            ctx.setBomColPn(7);
            ctx.setBomColQty(12);
            ctx.setBomHdrRow(1);
            ctx.setPlanModelDataset(List.of("ModelA", "ModelB", "ModelA-Extra"));

            assertEquals(2.0, BottleneckIntegrateLookup.sumBomQtyByPlanProc(ctx, "ModelA", "COC", "PN-1"), 1e-9);
            assertEquals(5.0, BottleneckIntegrateLookup.sumBomQtyByPlanProc(ctx, "ModelB", "COC", "PN-1"), 1e-9);
            assertEquals(3.0, BottleneckIntegrateLookup.sumBomQtyByPlanProc(ctx, "ModelA", "PCBA", "PN-2"), 1e-9);
            assertEquals(7.0, BottleneckIntegrateLookup.sumBomQtyByPlanProc(ctx, "ModelA-Extra", "PCBA", "PN-2"), 1e-9);

            new BottleneckCacheSheetWriter(new BottleneckSourceDataLoader()).writeBomQtyCache(ctx);
            assertTrue(ctx.getBomQtyPartRowByKey().containsKey(
                    BottleneckCacheSheetWriter.qtyKey("ModelA", "COC", "PN-1")));
            assertTrue(ctx.getBomQtyPartRowByKey().containsKey(
                    BottleneckCacheSheetWriter.qtyKey("ModelB", "COC", "PN-1")));
            assertTrue(ctx.getBomQtyPartRowByKey().containsKey(
                    BottleneckCacheSheetWriter.qtyKey("ModelA", "PCBA", "PN-2")));
            assertTrue(ctx.getBomQtyPartRowByKey().containsKey(
                    BottleneckCacheSheetWriter.qtyKey("ModelA-Extra", "PCBA", "PN-2")));
        }
    }

    private static void writeBom(Sheet bom, int row0, String model, String proc, String pn, double qty) {
        bom.createRow(row0).createCell(0).setCellValue(model);
        bom.getRow(row0).createCell(2).setCellValue(proc);
        bom.getRow(row0).createCell(6).setCellValue(pn);
        bom.getRow(row0).createCell(11).setCellValue(qty);
    }
}
