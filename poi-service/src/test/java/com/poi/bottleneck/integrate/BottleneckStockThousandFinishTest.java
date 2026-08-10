package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** 落盘链路（含 finish reapply）后库存列须保留千分位，避免 Excel 显示科学计数法。 */
class BottleneckStockThousandFinishTest {

    @Test
    void finishFormulaKeepsStockThousandFormatOnOutputSheet() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            BottleneckFormulaTestFixtures.Case c = new BottleneckFormulaTestFixtures.Case(99);
            BottleneckIntegrateContext ctx = BottleneckFormulaTestFixtures.buildContext(wb, c);
            Sheet stk = wb.createSheet("库存数据");
            BottleneckExcelUtils.setCellString(stk, 0, 0, "工厂");
            BottleneckExcelUtils.setCellString(stk, 0, 1, "物料号");
            BottleneckExcelUtils.setCellString(stk, 0, 10, "库存汇总");
            BottleneckExcelUtils.setCellString(stk, 0, 19, "线边");
            BottleneckExcelUtils.setCellString(stk, 1, 0, "1000");
            BottleneckExcelUtils.setCellString(stk, 1, 1, c.pn);
            BottleneckExcelUtils.setCellNumeric(stk, 1, 10, 6864160);
            BottleneckExcelUtils.setCellString(stk, 1, 19, "RD");
            ctx.setWsStock(stk);
            BottleneckColumnMapResolver.prepareAll(ctx);

            Sheet out = wb.createSheet("out");
            ctx.setOutCols(BottleneckOutputColumnMap.resolve(ctx));
            BottleneckOutputHdrColCache.write(ctx, out);
            BottleneckExcelUtils.setCellString(out, 0, BottleneckConstants.COL_OUTPUT_MAX - 1,
                    BottleneckConstants.OUTPUT_SHEET_MARKER);

            int matRow = BottleneckConstants.OUT_ROW_DATA_START + BottleneckConstants.GROUP_HDR_ROWS;
            BottleneckMaterialItem mat = BottleneckFormulaTestFixtures.material(ctx, c);
            new BottleneckIntegrateFormulaEngine().writeMaterialBlockFormula(
                    ctx, out, matRow, mat, c.model, "PCBA", 1, BottleneckConstants.OUT_ROW_DATA_START);

            BottleneckExcelUtils.reapplyStockThousandFormatsOnOutputSheets(wb, ctx);
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            wb.write(bos);
            byte[] bytes = BottleneckExcelUtils.sanitizeOoxmlZipFormulas(bos.toByteArray());

            try (XSSFWorkbook loaded = new XSSFWorkbook(new java.io.ByteArrayInputStream(bytes))) {
                Sheet sh = loaded.getSheet("out");
                BottleneckOutputColumnMap cols = ctx.getOutCols();
                int r0 = matRow - 1;
                XSSFCellStyle st = (XSSFCellStyle) sh.getRow(r0).getCell(cols.rdStk() - 1).getCellStyle();
                assertTrue(BottleneckExcelUtils.hasThousandSeparatorFormat(st.getDataFormatString()),
                        "O col after finishFormula: " + st.getDataFormatString());
                st = (XSSFCellStyle) sh.getRow(r0).getCell(cols.rdOpen() - 1).getCellStyle();
                assertTrue(BottleneckExcelUtils.hasThousandSeparatorFormat(st.getDataFormatString()),
                        "P col after finishFormula: " + st.getDataFormatString());
            }
        }
    }

    @Test
    void finishValueKeepsStockThousandFormatOnOutputSheet() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            BottleneckFormulaTestFixtures.Case c = new BottleneckFormulaTestFixtures.Case(100);
            BottleneckIntegrateContext ctx = BottleneckFormulaTestFixtures.buildContext(wb, c);
            Sheet stk = wb.createSheet("库存数据");
            BottleneckExcelUtils.setCellString(stk, 0, 0, "工厂");
            BottleneckExcelUtils.setCellString(stk, 0, 1, "物料号");
            BottleneckExcelUtils.setCellString(stk, 0, 10, "库存汇总");
            BottleneckExcelUtils.setCellString(stk, 0, 19, "线边");
            BottleneckExcelUtils.setCellString(stk, 1, 0, "1000");
            BottleneckExcelUtils.setCellString(stk, 1, 1, c.pn);
            BottleneckExcelUtils.setCellNumeric(stk, 1, 10, 6864160);
            BottleneckExcelUtils.setCellString(stk, 1, 19, "RD");
            ctx.setWsStock(stk);
            BottleneckColumnMapResolver.prepareAll(ctx);
            new BottleneckSourceDataLoader().loadGlobal(ctx);

            Sheet out = wb.createSheet("out");
            ctx.setOutCols(BottleneckOutputColumnMap.resolve(ctx));
            BottleneckExcelUtils.setCellString(out, 0, BottleneckConstants.COL_OUTPUT_MAX - 1,
                    BottleneckConstants.OUTPUT_SHEET_MARKER);

            int matRow = BottleneckConstants.OUT_ROW_DATA_START + BottleneckConstants.GROUP_HDR_ROWS;
            BottleneckMaterialItem mat = BottleneckFormulaTestFixtures.material(ctx, c);
            new BottleneckMaterialBlockValueWriter().write(ctx, out, matRow, mat, c.model, "PCBA", 1);

            BottleneckExcelUtils.reapplyStockThousandFormatsOnOutputSheets(wb, ctx);
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            wb.write(bos);
            byte[] bytes = bos.toByteArray();

            try (XSSFWorkbook loaded = new XSSFWorkbook(new java.io.ByteArrayInputStream(bytes))) {
                Sheet sh = loaded.getSheet("out");
                BottleneckOutputColumnMap cols = ctx.getOutCols();
                int r0 = matRow - 1;
                XSSFCellStyle st = (XSSFCellStyle) sh.getRow(r0).getCell(cols.rdStk() - 1).getCellStyle();
                assertTrue(BottleneckExcelUtils.hasThousandSeparatorFormat(st.getDataFormatString()),
                        "O col after finishValue: " + st.getDataFormatString());
                st = (XSSFCellStyle) sh.getRow(r0).getCell(cols.rdOpen() - 1).getCellStyle();
                assertTrue(BottleneckExcelUtils.hasThousandSeparatorFormat(st.getDataFormatString()),
                        "P col after finishValue: " + st.getDataFormatString());
            }
        }
    }
}
