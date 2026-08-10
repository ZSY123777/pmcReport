package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** 库存列必须写入直连源表的 SUMIFS 公式（不能依赖数值写回）。 */
class BottleneckStockFormulaSmokeTest {

    @Test
    void stockColumnsGetSumifsFormulasOnMaterialRow() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            BottleneckFormulaTestFixtures.Case c = new BottleneckFormulaTestFixtures.Case(42);
            BottleneckIntegrateContext ctx = BottleneckFormulaTestFixtures.buildContext(wb, c);
            Sheet stk = wb.createSheet("库存数据");
            BottleneckExcelUtils.setCellString(stk, 0, 0, "工厂");
            BottleneckExcelUtils.setCellString(stk, 0, 1, "物料号");
            BottleneckExcelUtils.setCellString(stk, 0, 10, "库存汇总");
            BottleneckExcelUtils.setCellString(stk, 0, 13, "RD OPR");
            BottleneckExcelUtils.setCellString(stk, 0, 19, "线边");
            BottleneckExcelUtils.setCellString(stk, 0, 21, "OPO汇总");
            BottleneckExcelUtils.setCellString(stk, 1, 0, "1000");
            BottleneckExcelUtils.setCellString(stk, 1, 1, c.pn);
            BottleneckExcelUtils.setCellNumeric(stk, 1, 10, 99);
            BottleneckExcelUtils.setCellString(stk, 1, 19, "RD");
            ctx.setWsStock(stk);
            BottleneckColumnMapResolver.prepareAll(ctx);

            Sheet out = wb.createSheet("out");
            ctx.setOutCols(BottleneckOutputColumnMap.resolve(ctx));
            BottleneckOutputHdrColCache.write(ctx, out);

            int matRow = BottleneckConstants.OUT_ROW_DATA_START + BottleneckConstants.GROUP_HDR_ROWS;
            BottleneckMaterialItem mat = BottleneckFormulaTestFixtures.material(ctx, c);
            new BottleneckIntegrateFormulaEngine().writeMaterialBlockFormula(
                    ctx, out, matRow, mat, c.model, "PCBA", 1, BottleneckConstants.OUT_ROW_DATA_START);

            BottleneckOutputColumnMap cols = ctx.getOutCols();
            int r0 = matRow - 1;
            for (int col : new int[]{cols.rdStkM5000(), cols.rdStkM2000(), cols.rdStk(),
                    cols.rdOpr(), cols.rdOpen()}) {
                String f = BottleneckExcelUtils.cellFormulaText(out, r0, col - 1);
                assertTrue(BottleneckExcelUtils.isFormulaCell(out.getRow(r0).getCell(col - 1)),
                        "col " + BottleneckExcelUtils.colLetter(col) + " should be formula, got: " + f);
                assertTrue(f.contains("SUMIFS") || f.contains("LET"),
                        "col " + BottleneckExcelUtils.colLetter(col) + " should SUMIFS/LET: " + f);
                assertTrue(f.contains("库存数据") || f.contains("库存"),
                        "col " + BottleneckExcelUtils.colLetter(col) + " should ref stock sheet: " + f);
                CellStyle st = out.getRow(r0).getCell(col - 1).getCellStyle();
                String fmt = st instanceof org.apache.poi.xssf.usermodel.XSSFCellStyle
                        ? ((org.apache.poi.xssf.usermodel.XSSFCellStyle) st).getDataFormatString()
                        : "";
                assertTrue(fmt.contains("#,##") || fmt.contains("#,##0"),
                        "col " + BottleneckExcelUtils.colLetter(col) + " should have thousand fmt, got: " + fmt);
            }

            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            wb.write(bos);
            byte[] bytes = BottleneckExcelUtils.sanitizeOoxmlZipFormulas(bos.toByteArray());
            try (XSSFWorkbook loaded = new XSSFWorkbook(new java.io.ByteArrayInputStream(bytes))) {
                Sheet sh = loaded.getSheet("out");
                String f = BottleneckExcelUtils.cellFormulaText(sh, r0, cols.rdStk() - 1);
                assertTrue(BottleneckExcelUtils.isFormulaCell(sh.getRow(r0).getCell(cols.rdStk() - 1)),
                        "after poi write reload: " + f);
                org.apache.poi.xssf.usermodel.XSSFCellStyle st =
                        (org.apache.poi.xssf.usermodel.XSSFCellStyle) sh.getRow(r0).getCell(cols.rdStk() - 1).getCellStyle();
                assertTrue(BottleneckExcelUtils.hasThousandSeparatorFormat(st.getDataFormatString()),
                        "after sanitize reload O col fmt: " + st.getDataFormatString());
            }
        }
    }

    @Test
    void mergedBlockMembersEachGetStockFormulas() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            BottleneckFormulaTestFixtures.Case c = new BottleneckFormulaTestFixtures.Case(7);
            BottleneckIntegrateContext ctx = BottleneckFormulaTestFixtures.buildContext(wb, c);
            Sheet stk = wb.createSheet("库存数据");
            BottleneckExcelUtils.setCellString(stk, 0, 0, "工厂");
            BottleneckExcelUtils.setCellString(stk, 0, 1, "物料号");
            BottleneckExcelUtils.setCellString(stk, 0, 10, "库存汇总");
            BottleneckExcelUtils.setCellString(stk, 0, 19, "线边");
            BottleneckExcelUtils.setCellString(stk, 1, 0, "1000");
            BottleneckExcelUtils.setCellString(stk, 1, 1, c.pn);
            BottleneckExcelUtils.setCellNumeric(stk, 1, 10, 12);
            BottleneckExcelUtils.setCellString(stk, 1, 19, "RD");
            ctx.setWsStock(stk);
            BottleneckColumnMapResolver.prepareAll(ctx);

            Sheet out = wb.createSheet("out");
            ctx.setOutCols(BottleneckOutputColumnMap.resolve(ctx));
            BottleneckOutputHdrColCache.write(ctx, out);

            int matRow = BottleneckConstants.OUT_ROW_DATA_START + BottleneckConstants.GROUP_HDR_ROWS;
            BottleneckMaterialItem mat = BottleneckMaterialItem.fromBomRow(ctx, ctx.getWsBom(), 5, "k", "grp");
            mat.appendRow(ctx, ctx.getWsBom(), 6);
            mat.getMembers().get(1).setPn("100-0099");

            new BottleneckIntegrateFormulaEngine().writeMaterialBlockFormula(
                    ctx, out, matRow, mat, c.model, "PCBA", 1, BottleneckConstants.OUT_ROW_DATA_START);

            BottleneckOutputColumnMap cols = ctx.getOutCols();
            for (int off = 0; off < 2; off++) {
                int r0 = matRow + off - 1;
                String f = BottleneckExcelUtils.cellFormulaText(out, r0, cols.rdStk() - 1);
                assertTrue(f.contains("SUMIFS") || f.contains("LET"),
                        "member row " + (matRow + off) + " O col formula: " + f);
            }
        }
    }
}
