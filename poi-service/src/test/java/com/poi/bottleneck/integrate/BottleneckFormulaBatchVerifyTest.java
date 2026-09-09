package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 100 套合成数据：校验输出公式形态（纯公式，无 Java 缓存写回）。
 */
class BottleneckFormulaBatchVerifyTest {

    private static final int CASES = 100;

    @Test
    void hundredSyntheticCasesFormulaShapeOnly() throws Exception {
        List<String> failures = new ArrayList<>();
        int passed = 0;

        for (int seed = 0; seed < CASES; seed++) {
            try {
                runOneCase(seed);
                passed++;
            } catch (AssertionError e) {
                failures.add("seed=" + seed + " " + e.getMessage());
            }
        }

        String report = "passed=" + passed + "/" + CASES + "\n";
        if (!failures.isEmpty()) {
            report += "failures:\n" + String.join("\n", failures);
        }
        Path out = Paths.get("target", "bottleneck-formula-batch-100.log");
        Files.createDirectories(out.getParent());
        Files.writeString(out, report, StandardCharsets.UTF_8);

        assertTrue(failures.isEmpty(),
                "批量校验失败 " + failures.size() + "/" + CASES + "，详见 " + out.toAbsolutePath()
                        + "\n" + String.join("\n", failures.subList(0, Math.min(5, failures.size()))));
    }

    private static void runOneCase(int seed) throws Exception {
        BottleneckFormulaTestFixtures.Case c = new BottleneckFormulaTestFixtures.Case(seed);
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            BottleneckIntegrateContext ctx = BottleneckFormulaTestFixtures.buildContext(wb, c);
            Sheet out = wb.createSheet("out");
            ctx.setOutCols(BottleneckOutputColumnMap.resolve(ctx));
            BottleneckOutputHdrColCache.write(ctx, out);

            int hdrRow = BottleneckConstants.OUT_ROW_DATA_START;
            int matRow = hdrRow + BottleneckConstants.GROUP_HDR_ROWS;
            BottleneckProcGroupHeaderFormulaWriter.write(ctx, out, c.model, hdrRow, "PCBA", 1,
                    BottleneckFormulaTestFixtures.PLAN_DATA_ROW);

            BottleneckMaterialItem mat = BottleneckFormulaTestFixtures.material(ctx, c);
            BottleneckIntegrateFormulaEngine engine = new BottleneckIntegrateFormulaEngine();
            engine.writeMaterialBlockFormula(ctx, out, matRow, mat, c.model, "PCBA", 1, hdrRow);
            engine.ensureStockFormulasForBlock(ctx, out, matRow, mat, c.model, "PCBA");

            BottleneckOutputColumnMap cols = ctx.getOutCols();
            int r0 = matRow - 1;

            assertFalse(BottleneckExcelUtils.isFormulaCell(out.getRow(hdrRow - 1).getCell(cols.shared() - 1)),
                "PCBA行C无公式");
            assertEquals(c.model, BottleneckExcelUtils.cellString(out, r0, cols.item() - 1));

            String cF = BottleneckExcelUtils.cellFormulaText(out, r0, cols.shared() - 1);
            assertTrue(cF.contains("proj"), "C列proj seed=" + seed);
            assertFalse(cF.contains("\"" + c.bomProject + "\""), "C列不写死项目 seed=" + seed);

            String lF = BottleneckExcelUtils.cellFormulaText(out, r0, cols.supp() - 1);
            assertTrue(lF.contains("'BOM清单'!") || lF.contains("BOM清单") || lF.contains("BOM"),
                    "L列直连BOM seed=" + seed);
            assertFalse(lF.contains("'物料主数据'!"), "L列供应商不读物料 seed=" + seed);
            assertFalse(lF.contains("INDEX(d,,"), "L列无INDEX矩形 seed=" + seed);

            String rF = BottleneckExcelUtils.cellFormulaText(out, r0, cols.qty() - 1);
            assertTrue(rF.contains("MATCH(") && rF.contains("INDEX(") && rF.contains("+"),
                    "R列应按料号定位后十列相加 seed=" + seed);
            assertFalse(rF.contains("SUMPRODUCT"), "R列无SUMPRODUCT seed=" + seed);

            String nF = BottleneckExcelUtils.cellFormulaText(out, r0, cols.overIssue() - 1);
            assertTrue(nF.contains("XLOOKUP") || nF.contains("物料主数据"),
                    "N列超领公式 seed=" + seed);
            assertFalse(BottleneckExcelUtils.hasFormulaCachedValue(out.getRow(r0).getCell(cols.supp() - 1)),
                    "L列不应有缓存 seed=" + seed);
        }
    }
}
