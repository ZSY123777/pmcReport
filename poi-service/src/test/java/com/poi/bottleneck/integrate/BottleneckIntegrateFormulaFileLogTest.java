package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 公式集成日志落盘 smoke */
class BottleneckIntegrateFormulaFileLogTest {

    @Test
    void auditWritesLatestLogUnderLogsDir() throws Exception {
        BottleneckFormulaTestFixtures.Case c = new BottleneckFormulaTestFixtures.Case(7);
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            BottleneckIntegrateContext ctx = BottleneckFormulaTestFixtures.buildContext(wb, c);
            Sheet out = wb.createSheet("out");
            ctx.setOutCols(BottleneckOutputColumnMap.resolve(ctx));
            BottleneckOutputHdrColCache.write(ctx, out);
            BottleneckExcelUtils.setCellString(out, 0, BottleneckConstants.COL_OUTPUT_MAX - 1,
                    BottleneckConstants.OUTPUT_SHEET_MARKER);

            int hdrRow = BottleneckConstants.OUT_ROW_DATA_START;
            int matRow = hdrRow + BottleneckConstants.GROUP_HDR_ROWS;
            BottleneckProcGroupHeaderFormulaWriter.write(ctx, out, c.model, hdrRow, "PCBA", 1,
                    BottleneckFormulaTestFixtures.PLAN_DATA_ROW);
            BottleneckMaterialItem mat = BottleneckFormulaTestFixtures.material(ctx, c);
            new BottleneckIntegrateFormulaEngine().writeMaterialBlockFormula(ctx, out, matRow, mat,
                    c.model, "PCBA", 1, hdrRow);

            BottleneckIntegrateFormulaFileLog.beginSession("单测");
            BottleneckIntegrateFormulaFileLog.auditWorkbook(wb, ctx);
            BottleneckIntegrateFormulaFileLog.endSession("OK", "单测");

            String text = Files.readString(BottleneckIntegrateFormulaFileLog.latestPath(),
                    StandardCharsets.UTF_8);
            assertTrue(text.contains("[formula]"), text);
            assertTrue(text.contains("L供应商"), text);
            assertFalse(text.contains("[BAD]"), text);
            assertTrue(text.contains("$AH") || text.contains("物料主数据") || text.contains("L供应商"), text);
        }
    }
}
