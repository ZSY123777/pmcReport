package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 物料主数据 XLOOKUP：查找列与返回列末行必须等高（避免 C$2424 / X$2425）。
 */
class BottleneckMatColRangeAlignTest {

    private static final Pattern END_ROW = Pattern.compile("\\$(\\d+)$");

    @Test
    void matPnAndLtRangesShareSameEndRowWhenLtColumnHasExtraTail() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet mat = wb.createSheet("物料主数据");
            BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
            ctx.setWorkbook(wb);
            ctx.setWsMat(mat);
            ctx.setMatHdrRow(1);
            ctx.setMatColPn(3);  // C
            ctx.setMatColLt(24); // X

            BottleneckExcelUtils.setCellString(mat, 0, 2, "料号");
            BottleneckExcelUtils.setCellString(mat, 0, 23, "L/T");
            // 料号到第 10 行；L/T 多写一行尾部垃圾，旧逻辑会把 X 末行算大 1
            for (int r = 1; r <= 9; r++) {
                BottleneckExcelUtils.setCellString(mat, r, 2, "PN-" + r);
                BottleneckExcelUtils.setCellString(mat, r, 23, String.valueOf(r));
            }
            BottleneckExcelUtils.setCellString(mat, 10, 23, "orphan-lt");

            String pnR = BottleneckFormulaDirectRefs.matCol(ctx, 3);
            String ltR = BottleneckFormulaDirectRefs.matCol(ctx, 24);
            String formula = "XLOOKUP($I4," + pnR + "," + ltR + ",0)";

            assertEquals(endRow(pnR), endRow(ltR), "XLOOKUP 两端末行必须一致: " + formula);
            assertTrue(formula.contains("$C$2:$C$"), formula);
            assertTrue(formula.contains("$X$2:$X$"), formula);
        }
    }

    private static int endRow(String range) {
        Matcher m = END_ROW.matcher(range);
        assertTrue(m.find(), "无法解析末行: " + range);
        return Integer.parseInt(m.group(1));
    }
}
