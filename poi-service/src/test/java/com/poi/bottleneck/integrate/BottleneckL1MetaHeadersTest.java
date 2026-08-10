package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** _L1Meta 仅落盘各源表表头 */
class BottleneckL1MetaHeadersTest {

    @Test
    void writeGlobalOnlyCopiesSourceSheetHeaders() throws Exception {
        BottleneckFormulaTestFixtures.Case c = new BottleneckFormulaTestFixtures.Case(3);
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            BottleneckIntegrateContext ctx = BottleneckFormulaTestFixtures.buildContext(wb, c);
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
        }
    }
}
