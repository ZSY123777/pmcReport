package com.poi.bottleneck;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import com.poi.bottleneck.integrate.BottleneckFormulaBuilder;
import com.poi.bottleneck.integrate.BottleneckFormulaContext;
import com.poi.bottleneck.integrate.BottleneckIntegrateContext;
import com.poi.bottleneck.integrate.BottleneckOutputHdrColCache;
import com.poi.bottleneck.integrate.BottleneckOutputColumnMap;
import com.poi.bottleneck.integrate.BottleneckTailGapDaysCalc;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BottleneckFormulaWriteTest {

    @Test
    void countLetFormulaCellsDetectsLet() throws Exception {
        String inner = "LET(h,Sheet1!$2:$2,XLOOKUP(\"x\",h,\"\"))";
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("t");
            BottleneckExcelUtils.setFormula(sh, 2, 10, "=" + inner);
            BottleneckExcelUtils.setFormula(sh, 2, 11, "=0");
            assertEquals(2, BottleneckExcelUtils.countFormulaCells(sh, 0));
            assertEquals(1, BottleneckExcelUtils.countLetFormulaCells(sh, 0));
            assertTrue(BottleneckExcelUtils.cellFormulaText(sh, 2, 10).contains("LET"));
        }
    }

    @Test
    void formulaSurvivesStyleCopy() throws Exception {
        String inner = "LET(h,Sheet1!$2:$2,XLOOKUP(\"x\",h,\"\"))";
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("t");
            Sheet layout = wb.createSheet("layout");
            BottleneckExcelUtils.setFormula(sh, 2, 10, "=" + inner);
            CellStyle st = wb.createCellStyle();
            layout.createRow(2).createCell(10).setCellStyle(st);
            BottleneckExcelUtils.copyLayoutEmbedRange(layout, sh, 3, 1, 3, 11, 3, 1, wb, false, true);
            assertTrue(BottleneckExcelUtils.isFormulaCell(sh.getRow(2).getCell(10)));
            assertTrue(BottleneckExcelUtils.cellFormulaText(sh, 2, 10).contains("LET"));
        }
    }

    @Test
    void letFormulaUsesColumnCacheNotXmatch() {
        String inner = "LET(d,Sheet1!$A$2:$Z$100,XLOOKUP(\"x\",INDEX(d,,5),INDEX(d,,8),\"\"))";
        String stored = BottleneckExcelUtils.prepareFormulaForXlsxStorage(inner);
        assertTrue(stored.contains("_xlfn.LET("), stored);
        assertTrue(stored.contains("INDEX(_xlpm.d,,5)"), stored);
        assertFalse(stored.toUpperCase(Locale.ROOT).contains("XMATCH"), stored);
    }

    @Test
    void letPnLookupUsesDirectMatSheet() {
        BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
        ctx.setMatColPn(5);
        ctx.setMatColDesc(8);
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet mat = wb.createSheet("物料主数据");
            mat.createRow(0).createCell(4).setCellValue("料号");
            mat.getRow(0).createCell(7).setCellValue("描述");
            ctx.setWsMat(mat);
            ctx.setMatHdrRow(1);
            String f = BottleneckFormulaBuilder.letPnLookup(ctx, mat, 5, 8, "$E$10", "\"\"");
            assertFalse(f.toUpperCase(Locale.ROOT).contains("XMATCH"), f);
            assertTrue(f.contains("'物料主数据'!"), f);
            assertFalse(f.contains("_L1Meta"), f);
            assertFalse(f.contains("LET("), f);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Test
    void letFormulaGetsXlpmPrefixForExcelOoxml() {
        String inner = "LET(d,Sheet1!$A$2:$Z$100,XLOOKUP(\"x\",INDEX(d,,5),INDEX(d,,8),\"\"))";
        String stored = BottleneckExcelUtils.prepareFormulaForXlsxStorage(inner);
        assertTrue(stored.contains("_xlfn.LET("), stored);
        assertTrue(stored.contains("_xlpm.d"), stored);
        assertTrue(stored.contains("INDEX(_xlpm.d,,5)"), stored);
        assertFalse(stored.toUpperCase(Locale.ROOT).contains("XMATCH"), stored);
    }

    @Test
    void nestedLetBindingsGetXlpmPrefix() {
        String inner = "LET(rd,1,vDo,LET(cM,Sheet1!$A:$A,cP,Sheet1!$C:$C,cPn,Sheet1!$G:$G,"
                + "cRet,Sheet1!$U:$U,XLOOKUP(1,cPn=$I4,cRet,\"\")),rd+IF(vDo=\"是\",0,0))";
        String stored = BottleneckExcelUtils.prepareFormulaForXlsxStorage(inner);
        assertTrue(stored.contains("_xlpm.cM"), stored);
        assertTrue(stored.contains("_xlpm.cP"), stored);
        assertFalse(stored.contains(" LET( cM,"), stored);
    }

    @Test
    void invalidLetWrapBareXlookupUnwrapped() {
        String inner = "LET(XLOOKUP($I4,INDIRECT(\"mat!$C:$C\"),INDIRECT(\"mat!$H:$H\"),\"\"))";
        String stored = BottleneckExcelUtils.prepareFormulaForXlsxStorage(inner);
        assertFalse(stored.toUpperCase(Locale.ROOT).contains("LET("), stored);
        assertTrue(stored.contains("XLOOKUP("), stored);
    }

    @Test
    void letFormulaSurvivesWorkbookFactoryRoundTrip() throws Exception {
        String inner = "LET(\n"
                + "h,Sheet1!$2:$2,\n"
                + "d,Sheet1!$A:$Z,\n"
                + "cPn,XMATCH(\"料号\",h),\n"
                + "cRet,XMATCH(\"描述\",h),\n"
                + "XLOOKUP(\"x\",INDEX(d,,cPn),INDEX(d,,cRet),\"\"))";
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("t");
            BottleneckExcelUtils.setFormula(sh, 0, 0, "=" + inner);
            Cell c = sh.getRow(0).getCell(0);
            assertEquals(CellType.FORMULA, c.getCellType(), "cell type after write");
            String stored = c.getCellFormula();
            assertFalse(stored.contains("@"), "stored formula must not contain @: " + stored);
            assertTrue(stored.contains("_xlfn.LET") || stored.contains("LET"), "formula text: " + stored);

            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            wb.write(bos);
            try (Workbook wb2 = WorkbookFactory.create(new ByteArrayInputStream(bos.toByteArray()))) {
                Cell c2 = wb2.getSheetAt(0).getRow(0).getCell(0);
                assertEquals(CellType.FORMULA, c2.getCellType(), "cell type after reload");
                String reloaded = c2.getCellFormula();
                assertTrue(reloaded.contains("LET"), "reloaded: " + reloaded);
            }
        }
    }

    @Test
    void dollarRefsPreservedInLetFormula() throws Exception {
        String inner = "LET(\n"
                + "h,'投产计划'!$4:$4,\n"
                + "d,'投产计划'!$A:$ZZ,\n"
                + "cM,XMATCH(\"机种\",h),\n"
                + "XLOOKUP(1,(INDEX(d,,cM)=\"x\")*(INDEX(d,,cP)=\"y\"),INDEX(d,,cRet),0))";
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("t");
            BottleneckExcelUtils.setFormula(sh, 5, 3, "=" + inner);
            String stored = sh.getRow(5).getCell(3).getCellFormula();
            assertTrue(stored.contains("$4:$4"), "dollar row ref kept: " + stored);
            assertTrue(stored.contains("_xlfn.LET") || stored.contains("LET"), stored);

            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            wb.write(bos);
            try (Workbook wb2 = WorkbookFactory.create(new ByteArrayInputStream(bos.toByteArray()))) {
                String reloaded = wb2.getSheetAt(0).getRow(5).getCell(3).getCellFormula();
                assertTrue(reloaded.contains("$4:$4"), "after save: " + reloaded);
            }
        }
    }

    @Test
    void simpleStringFormulaStillWorks() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("t");
            BottleneckExcelUtils.setFormula(sh, 10, 0, "=\"其他\"");
            assertEquals(CellType.FORMULA, sh.getRow(10).getCell(0).getCellType());
            assertEquals("\"其他\"", sh.getRow(10).getCell(0).getCellFormula());
        }
    }

    @Test
    void iferrorNotPrefixedWithXlfn() {
        String f = "IFERROR(N(LET(h,Sheet1!$2:$2,XLOOKUP(\"x\",h,\"\")),0),0)";
        String clean = BottleneckExcelUtils.prepareFormulaForXlsxStorage(f);
        assertFalse(clean.contains("_xlfn.IFERROR"), clean);
        assertTrue(clean.contains("IFERROR("), clean);
        assertTrue(clean.contains("_xlfn.LET"), clean);
    }

    @Test
    void stripAtFromAggregateAndUdfLikeMacro() {
        String withAt = "IF(COUNTIF($S$8:$AU$8,\"<0\")>0,"
                + "IFERROR(@AGGREGATE(15,6,(@$S$1:$AU$1)/(@$S$8:$AU$8<0),1)-IFERROR($M4,0),0),"
                + "IFERROR(@AGGREGATE(4,6,$S$1:$AU$1)-IFERROR($M4,0),0))";
        String clean = BottleneckExcelUtils.prepareFormulaForXlsxStorage(withAt);
        assertFalse(clean.contains("@"), clean);
        assertTrue(clean.contains("AGGREGATE(15,6,($S$1:$AU$1)/($S$8:$AU$8<0),1)"), clean);
        String udfAt = "IF(LEN(TRIM($S2))=0,0,@BottleneckPeriodSpanDays($S2)"
                + "+IF(@BottleneckIsPeriodHdr(OFFSET($S2,0,-1)),N(OFFSET($S1,0,-1)),0))";
        String udfClean = BottleneckExcelUtils.prepareFormulaForXlsxStorage(udfAt);
        assertFalse(udfClean.contains("@"), udfClean);
        assertTrue(udfClean.contains("BottleneckPeriodSpanDays($S2)"), udfClean);
        assertTrue(udfClean.contains("BottleneckIsPeriodHdr("), udfClean);
    }

    @Test
    void leadingAtBeforeLetIsStripped() {
        String f = " @LET(h,Sheet1!$2:$2,XLOOKUP(\"x\",h,\"\"))";
        String clean = BottleneckExcelUtils.prepareFormulaForXlsxStorage(f);
        assertFalse(clean.contains("@"), clean);
        assertTrue(clean.contains("_xlfn.LET"), clean);
    }

    @Test
    void formulaCachedValueSurvivesWorkbookWrite() throws Exception {
        String inner = "LET(h,Sheet1!$2:$2,XLOOKUP(\"x\",h,\"\"))";
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("t");
            BottleneckExcelUtils.setFormula(sh, 0, 0, "=" + inner);
            Cell c = sh.getRow(0).getCell(0);
            BottleneckExcelUtils.cacheFormulaNumeric(c, 42.5);
            assertEquals(CellType.FORMULA, c.getCellType());
            assertEquals(42.5, c.getNumericCellValue(), 0.001);

            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            wb.write(bos);
            try (Workbook wb2 = WorkbookFactory.create(new ByteArrayInputStream(bos.toByteArray()))) {
                Cell c2 = wb2.getSheetAt(0).getRow(0).getCell(0);
                assertEquals(CellType.FORMULA, c2.getCellType());
                assertEquals(42.5, c2.getNumericCellValue(), 0.001);
            }
        }
    }

    @Test
    void calcChainRemovedOnWorkbookWrite() throws Exception {
        String inner = "LET(h,Sheet1!$2:$2,XLOOKUP(\"x\",h,\"\"))";
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("t");
            BottleneckExcelUtils.setFormula(sh, 0, 0, "=" + inner);
            BottleneckExcelUtils.removeXssfCalculationChainSafely(wb);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            wb.write(bos);
            byte[] bytes = bos.toByteArray();
            BottleneckExcelUtils.assertOoxmlZipPackage(bytes);
            assertFalse(BottleneckExcelUtils.zipContainsEntry(bytes, "xl/calcChain.xml"));
        }
    }

    @Test
    void removeCalcChainClearsPoiFieldBeforeCellDelete() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("t");
            Row row = sh.createRow(0);
            Cell cell = row.createCell(0);
            cell.setCellFormula("1+1");
            org.apache.poi.xssf.model.CalculationChain chain = new org.apache.poi.xssf.model.CalculationChain();
            org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCalcChain ct = chain.getCTCalcChain();
            for (int i = 0; i < 2000; i++) {
                org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCalcCell item = ct.addNewC();
                item.setR("A1");
                item.setI(1);
            }
            java.lang.reflect.Field field = XSSFWorkbook.class.getDeclaredField("calcChain");
            field.setAccessible(true);
            field.set(wb, chain);
            assertTrue(wb.getCalculationChain() != null);
            long start = System.nanoTime();
            BottleneckExcelUtils.removeXssfCalculationChainSafely(wb);
            row.removeCell(cell);
            long elapsedMs = (System.nanoTime() - start) / 1000000L;
            assertNull(wb.getCalculationChain());
            assertTrue(elapsedMs < 2000L, "删格仍在改计算链，耗时 " + elapsedMs + " ms");
        }
    }

    @Test
    void letPlanWeekLookupUsesRetVariableAndBidirectionalModelMatch() throws Exception {
        BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
        ctx.setPlanColModel(1);
        ctx.setPlanColProc(2);
        ctx.setPlanColWeekStart(4);
        ctx.setPlanHdrRow(1);
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet plan = wb.createSheet("投产计划");
            ctx.setWsPlan(plan);
            Row hdr = plan.createRow(0);
            hdr.createCell(1).setCellValue("机种");
            hdr.createCell(2).setCellValue("制程端");
            hdr.createCell(3).setCellValue("W1");
            ctx.setOutCols(BottleneckOutputColumnMap.resolve(ctx));
            int outCol = ctx.getOutCols().weekStart();
            String inner = BottleneckFormulaBuilder.letPlanWeekLookup(ctx, plan,
                    "\"100G QSFP28 BiDi SR1.2 Gen4 IIVI\"", "\"PCBA\"", outCol);
            assertTrue(inner.contains("ret,XLOOKUP"), inner);
            assertTrue(inner.contains("SEARCH"), inner);
            assertFalse(inner.contains("IFERROR"), inner);
            assertTrue(inner.matches("(?s).*\\nret\\n\\)\\s*$"), inner);
            Sheet out = wb.createSheet("out");
            BottleneckExcelUtils.setFormula(out, 3, outCol - 1, "=" + inner);
            BottleneckExcelUtils.sanitizeAllWorkbookFormulas(wb);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            wb.write(bos);
            byte[] bytes = BottleneckExcelUtils.sanitizeOoxmlZipFormulas(bos.toByteArray());
            try (Workbook wb2 = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
                String reloaded = BottleneckExcelUtils.cellFormulaText(wb2.getSheet("out"), 3, outCol - 1);
                assertFalse(reloaded.contains("@"), reloaded);
                assertTrue(reloaded.contains("ret"), reloaded);
                assertTrue(reloaded.contains("\n"), "重载后公式应保留换行: " + reloaded);
            }
        }
    }

    @Test
    void tailGapDaysFormulaUsesLetFilter() {
        BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
        ctx.setLayoutColLead(1);
        BottleneckOutputColumnMap cols = BottleneckOutputColumnMap.resolve(ctx);
        int mainR = 14;
        int ordR = 18;
        String f = BottleneckFormulaBuilder.tailGapDays(cols, mainR, ordR, BottleneckConstants.COL_TAIL_START - 1);
        assertTrue(f.contains("_xlfn.FILTER($S$1:$AU$1,$S$" + ordR + ":$AU$" + ordR + "<0)"), f);
        assertTrue(f.contains("COUNTIF($S$" + ordR + ":$AU$" + ordR + ",\"<0\")>0"), f);
        assertTrue(f.contains("MIN(neg)-N($M" + mainR + ")"), f);
        assertTrue(f.contains("MAX($S$1:$AU$1)-N($M" + mainR + ")"), f);
        assertFalse(f.contains("ROWS(neg)"), f);
        assertFalse(f.contains("AGGREGATE"), f);
        assertFalse(f.contains("@"), f);
        String stored = BottleneckExcelUtils.prepareFormulaForXlsxStorage(f);
        assertTrue(stored.contains("_xlfn.FILTER"), stored);
        assertTrue(stored.contains("_xlpm.neg"), stored);
        assertFalse(stored.contains("@"), stored);
        assertTrue(stored.contains("\n"), "LET 公式落盘应保留换行: " + stored);
    }

    @Test
    void prepareFormula_chineseLetNames_doNotSplitCompoundOrTouchStrings() {
        // 机种产销：说明注释含「剩余销/销」；结果用剩余销。旧逻辑会把剩余销拆成 剩余_xlpm.销
        String f = "LET(\n"
                + "  说明, \"不跨段C：剩余销=销*(1-跨总和)，仅销售预测厂\",\n"
                + "  销, A1,\n"
                + "  跨总和, 0.5,\n"
                + "  剩余销, 销*(1-跨总和),\n"
                + "  光良, 1,\n"
                + "  模良, 1,\n"
                + "  ROUND(剩余销/(光良*模良),0)\n"
                + ")";
        String stored = BottleneckExcelUtils.prepareFormulaForXlsxStorage(f);
        assertTrue(stored.contains("_xlpm.剩余销"), stored);
        assertTrue(stored.contains("_xlpm.销"), stored);
        assertFalse(stored.contains("剩余_xlpm.销"), "不可把剩余销拆开: " + stored);
        assertTrue(stored.contains("\"不跨段C：剩余销=销*(1-跨总和)，仅销售预测厂\""),
                "注释字符串内不得插入 _xlpm.: " + stored);
        assertTrue(stored.contains("ROUND(_xlpm.剩余销/(_xlpm.光良*_xlpm.模良),0)"), stored);
    }

    @Test
    void tailGapDaysWrittenAsPlainLetFormula() throws Exception {
        BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
        ctx.setLayoutColLead(1);
        ctx.setColGapDays(BottleneckConstants.COL_TAIL_START);
        BottleneckOutputColumnMap cols = BottleneckOutputColumnMap.resolve(ctx);
        int mainR = 14;
        int ordR = 18;
        String f = BottleneckFormulaBuilder.tailGapDays(cols, mainR, ordR, BottleneckConstants.COL_TAIL_START - 1);
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("OUT");
            BottleneckExcelUtils.setFormula(sh, mainR - 1, BottleneckConstants.COL_TAIL_START - 1, "=" + f);
            assertFalse(BottleneckExcelUtils.isXssfArrayFormula(
                    (org.apache.poi.xssf.usermodel.XSSFCell) sh.getRow(mainR - 1).getCell(BottleneckConstants.COL_TAIL_START - 1)));
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            wb.write(bos);
            byte[] bytes = BottleneckExcelUtils.sanitizeOoxmlZipFormulas(bos.toByteArray());
            String sheetXml = PoiExcel365FormulaDiagnosticTest.formulaXmlFragment(
                    readSheet1(bytes), "AV" + mainR);
            assertTrue(sheetXml != null && !sheetXml.contains("t=\"array\""), sheetXml);
            assertTrue(sheetXml.contains("FILTER"), sheetXml);
            assertFalse(sheetXml.contains("AGGREGATE"), sheetXml);
            assertFalse(sheetXml.contains("@"), sheetXml);
            try (Workbook wb2 = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
                String reloaded = BottleneckExcelUtils.cellFormulaText(wb2.getSheet("OUT"), mainR - 1,
                        BottleneckConstants.COL_TAIL_START - 1);
                assertFalse(reloaded.isEmpty(), reloaded);
                assertTrue(reloaded.contains("FILTER") || reloaded.contains("FILTER"), reloaded);
                assertFalse(reloaded.contains("@"), reloaded);
            }
        }
    }

    private static String readSheet1(byte[] zip) throws Exception {
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zip))) {
            ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                if ("xl/worksheets/sheet1.xml".equals(e.getName())) {
                    return new String(zis.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                }
            }
        }
        return "";
    }

    @Test
    void parseFirstLtValueTakesFirstLine() {
        Sheet sh = mockLtCell("30\n60");
        assertEquals(30, BottleneckTailGapDaysCalc.parseFirstLtValue(sh, 1, 1), 0.001);
    }

    private static Sheet mockLtCell(String lt) {
        XSSFWorkbook wb = new XSSFWorkbook();
        Sheet sh = wb.createSheet("t");
        BottleneckExcelUtils.setCellString(sh, 0, 0, lt);
        return sh;
    }

    @Test
    void tailGapDaysFormulaMatchesLetFilterShape() {
        BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
        ctx.setLayoutColLead(1);
        BottleneckOutputColumnMap cols = BottleneckOutputColumnMap.resolve(ctx);
        int mainR = 74;
        int ordR = 78;
        String f = BottleneckFormulaBuilder.tailGapDays(cols, mainR, ordR, BottleneckConstants.COL_TAIL_START - 1);
        assertTrue(f.contains("_xlfn.FILTER($S$1:$AU$1,$S$" + ordR + ":$AU$" + ordR + "<0)"), f);
        assertTrue(f.contains("COUNTIF($S$" + ordR + ":$AU$" + ordR + ",\"<0\")>0"), f);
        assertTrue(f.contains("MIN(neg)-N($M" + mainR + ")"), f);
        assertTrue(f.contains("MAX($S$1:$AU$1)-N($M" + mainR + ")"), f);
        assertFalse(f.contains("AGGREGATE"), f);
    }

    @Test
    void tailStockKitQtyUsesRelativeRefsAndParentheses() {
        BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
        ctx.setLayoutColLead(1);
        BottleneckOutputColumnMap cols = BottleneckOutputColumnMap.resolve(ctx);
        String f = BottleneckFormulaBuilder.tailStockKitQty(cols, 4, 6, 8);
        assertTrue(f.contains("SUM($R4:$R5)"), f);
        assertTrue(f.contains("SUM(O4:O8)"), f);
        assertFalse(f.contains("N(N4)"), f);
        assertFalse(f.contains("COUNTIFS"), f);
        assertFalse(f.contains("$"), f);
    }

    @Test
    void qtyBlockTimesOverUsesFirstRowOnly() {
        BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
        ctx.setLayoutColLead(1);
        BottleneckOutputColumnMap cols = BottleneckOutputColumnMap.resolve(ctx);
        String f = BottleneckFormulaBuilder.qtyBlockTimesOver(cols, 10, 12);
        assertTrue(f.contains("$R10"), f);
        assertFalse(f.contains("SUM($R10:$R12)"), f);
        assertTrue(f.contains("*(1+N($N10))"), f);
        assertFalse(f.contains("SUMPRODUCT"), f);
    }

    @Test
    void letRdOtherWeekSumAddsOneSumifsPerMemberPn() throws Exception {
        BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
        ctx.setRdColPn(8);
        ctx.setRdColModel(2);
        ctx.setRdHdrRow(2);
        ctx.setLayoutColLead(1);
        ctx.setPlanColWeekStart(BottleneckConstants.PLAN_COL_WEEK_START);
        ctx.setPlanHdrRow(1);
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet rd = wb.createSheet("RD总需求");
            Sheet out = wb.createSheet("out");
            Sheet plan = wb.createSheet("投产计划");
            ctx.setWsRd(rd);
            ctx.setWsPlan(plan);
            ctx.setWorkbook(wb);
            ctx.setOutCols(BottleneckOutputColumnMap.resolve(ctx));
            int weekOut = ctx.getOutCols().weekStart();

            String weekHdr = "6/22~6/28";
            BottleneckExcelUtils.setCellString(out, BottleneckConstants.ROW_HDR - 1, weekOut - 1, weekHdr);
            Row rdHdr = rd.createRow(1);
            rdHdr.createCell(1).setCellValue("机种");
            rdHdr.createCell(7).setCellValue("料号");
            rdHdr.createCell(21).setCellValue(weekHdr);
            Row planHdr = plan.createRow(0);
            planHdr.createCell(ctx.getPlanColWeekStart() - 1).setCellValue(weekHdr);

            BottleneckFormulaContext.forOutput(ctx, out, 1);
            String f = BottleneckFormulaBuilder.letRdOtherWeekSum(ctx, rd, weekOut,
                    java.util.List.of("$I419", "$I420", "$I421"), "$Q419");
            assertTrue(f.contains("$I419"), f);
            assertTrue(f.contains("$I420"), f);
            assertTrue(f.contains("$I421"), f);
            assertTrue(f.contains("\"<>\"&$Q419"), f);
            assertEquals(3, countOccurrences(f, "SUMIFS("), f);
            assertEquals(2, countOccurrences(f, "+SUMIFS("), f);
        }
    }

    private static int countOccurrences(String s, String token) {
        int n = 0;
        for (int i = 0; (i = s.indexOf(token, i)) >= 0; i += token.length()) {
            n++;
        }
        return n;
    }

    @Test
    void aggregateFormulaSurvivesStyleCopy() throws Exception {
        String f = "IF(COUNTIF($S8,\"<0\")>0,AGGREGATE(15,6,($S$1:$AU$1)),0)";
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("t");
            Sheet layout = wb.createSheet("layout");
            BottleneckExcelUtils.setFormula(sh, 7, 47, "=" + f);
            CellStyle st = wb.createCellStyle();
            layout.createRow(7).createCell(47).setCellStyle(st);
            BottleneckExcelUtils.copyLayoutEmbedRange(layout, sh, 8, 48, 8, 57, 8, 48, wb, false, true);
            assertTrue(BottleneckExcelUtils.isFormulaCell(sh.getRow(7).getCell(47)),
                    "AGGREGATE formula must survive tail style copy");
        }
    }

    @Test
    void tailGapDaysOutputUsesPlainLetFormula() throws Exception {
        BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
        ctx.setLayoutColLead(1);
        BottleneckOutputColumnMap cols = BottleneckOutputColumnMap.resolve(ctx);
        String f = BottleneckFormulaBuilder.tailGapDays(cols, 4, 8, BottleneckConstants.COL_TAIL_START - 1);
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("out");
            BottleneckExcelUtils.setFormula(sh, 3, 47, "=" + f);
            BottleneckExcelUtils.sanitizeAllWorkbookFormulas(wb);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            wb.write(bos);
            byte[] bytes = BottleneckExcelUtils.sanitizeOoxmlZipFormulas(bos.toByteArray());
            try (Workbook wb2 = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
                String reloaded = BottleneckExcelUtils.cellFormulaText(wb2.getSheetAt(0), 3, 47);
                assertFalse(reloaded.isEmpty(), reloaded);
                assertTrue(reloaded.contains("FILTER"), reloaded);
                assertFalse(reloaded.contains("@"), reloaded);
            }
        }
    }

    @Test
    void sanitizeOoxmlZipFormulasStripsAtFromWorksheetXml() {
        String withAt = "IFERROR(@AGGREGATE(15,6,(@$S$1:$AU$1)/(@$S$8:$AU$8<0),1),0)";
        String clean = BottleneckExcelUtils.prepareFormulaForXlsxStorage(withAt);
        String xml = "<worksheet><sheetData><row r=\"1\"><c r=\"AV4\"><f>" + withAt + "</f></c></row></sheetData></worksheet>";
        byte[] out = BottleneckExcelUtils.sanitizeWorksheetXmlFormulas(xml.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        String result = new String(out, java.nio.charset.StandardCharsets.UTF_8);
        assertFalse(result.contains("@AGGREGATE"), result);
        assertTrue(result.contains(clean), result);
    }

    @Test
    void shiftFormulaRefsWorksWithoutLeadingEquals() {
        String shifted = BottleneckExcelUtils.shiftFormulaRefs("S1+S2", 2, 0);
        assertEquals("U1+U2", shifted);
    }

    @Test
    void setFormulaWithCachedStringWritesFormulaAndCache() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("out");
            BottleneckExcelUtils.setFormulaWithCachedString(sh, 7, 0, "其他周需求");
            assertEquals(0, BottleneckExcelUtils.countFormulaCellsWithoutCachedValue(sh, 0));
            assertEquals("其他周需求", BottleneckExcelUtils.cellString(sh, 7, 0));
            assertTrue(BottleneckExcelUtils.isFormulaCell(sh.getRow(7).getCell(0)));
        }
    }

    @Test
    void matAssemblyScrapLookupSpansPnColumnNotSingleRow() {
        BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
        ctx.setMatColPn(3);
        ctx.setMatColAssemblyScrap(20);
        ctx.setMatHdrRow(1);
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet mat = wb.createSheet("物料主数据");
            mat.createRow(0).createCell(2).setCellValue("物料号");
            mat.getRow(0).createCell(19).setCellValue("装配报废率");
            for (int r = 2; r <= 10; r++) {
                mat.createRow(r - 1).createCell(2).setCellValue("100-00" + r);
                if (r == 9) {
                    mat.getRow(r - 1).createCell(19).setCellValue(3);
                }
            }
            ctx.setWsMat(mat);
            String f = BottleneckFormulaBuilder.matAssemblyScrapLookup(ctx, "$I$9");
            assertTrue(f.contains("$C$2:$C$"), f);
            assertFalse(f.contains("$C$2:$C$2"), f);
            assertTrue(f.contains("$T$2:$T$"), f);
            assertFalse(f.contains("$T$2:$T$2"), f);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Test
    void matAssemblyScrapDisplayUsesL1MetaByPnOnly() {
        BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
        ctx.setMatColPn(3);
        ctx.setMatColAssemblyScrap(20);
        ctx.setMatHdrRow(1);
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet mat = wb.createSheet("物料主数据");
            ctx.setWsMat(mat);
            ctx.setWorkbook(wb);
            mat.createRow(0).createCell(2).setCellValue("料号");
            mat.createRow(0).createCell(19).setCellValue("装配报废率");
            BottleneckOutputHdrColCache.write(ctx, null);
            String f = BottleneckFormulaBuilder.matAssemblyScrapDisplay(ctx, "$I$9");
            assertTrue(f.startsWith("LET(r,XLOOKUP"), f);
            assertTrue(f.contains("'物料主数据'!"), f);
            assertFalse(f.contains("_L1Meta"), f);
            assertTrue(f.contains("$I$9"), f);
            assertFalse(f.contains("BOM清单"), f);
            assertFalse(f.contains("504-"), f);
            assertFalse(f.contains("SEARCH"), f);
            assertEquals(1, f.split("XLOOKUP", -1).length - 1, f);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Test
    void letBomLookupScrapUsesMatAssemblyScrapByPn() throws Exception {
        BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
        ctx.setBomColScrap(13);
        ctx.setMatColPn(3);
        ctx.setMatColAssemblyScrap(20);
        ctx.setMatHdrRow(1);
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            ctx.setWorkbook(wb);
            ctx.setWsMat(wb.createSheet("物料主数据"));
            ctx.getWsMat().createRow(0).createCell(2).setCellValue("料号");
            ctx.getWsMat().getRow(0).createCell(19).setCellValue("装配报废率");
            ctx.setWsBom(wb.createSheet("BOM清单"));
            BottleneckOutputHdrColCache.write(ctx, null);
            String f = BottleneckFormulaBuilder.letBomLookup(ctx, ctx.getWsBom(), ctx.getBomColScrap(),
                    "$Q$9", "\"PCBA\"", "$I$9", "0");
            assertTrue(f.startsWith("XLOOKUP"), f);
            assertTrue(f.contains("'物料主数据'!"), f);
            assertFalse(f.contains("_L1Meta"), f);
            assertTrue(f.contains("$I$9"), f);
            assertFalse(f.contains("BOM清单"), f);
            assertFalse(f.contains("504-"), f);
            assertFalse(f.contains("SEARCH"), f);
        }
    }

    @Test
    void letBomLookupNumSumsMatchingRows() throws Exception {
        BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
        ctx.setBomColModel(1);
        ctx.setBomColProc(3);
        ctx.setBomColPn(7);
        ctx.setBomColQty(12);
        ctx.setBomHdrRow(4);
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet bom = wb.createSheet("BOM清单");
            ctx.setWsBom(bom);
            ctx.setWorkbook(wb);
            bom.createRow(3).createCell(0).setCellValue("机种");
            bom.getRow(3).createCell(1).setCellValue("项目代码");
            ctx.setBomColProject(2);
            BottleneckOutputHdrColCache.write(ctx, null);
            String f = BottleneckFormulaBuilder.letBomLookupNum(ctx, bom, ctx.getBomColQty(),
                    "$Q$17", "\"PCBA\"", "$I$17", "M1", "PCBA", "PN1");
            assertTrue(f.contains("MATCH(k,"), f);
            assertTrue(f.contains("INDEX("), f);
            assertTrue(f.contains("Q17"), f);
            assertFalse(f.contains("$Q"), f);
            assertTrue(f.contains("I17"), f);
            assertFalse(f.contains("$I"), f);
            assertTrue(f.contains("\"PCBA\""), f);
            assertTrue(f.contains("+"), f);
            assertFalse(f.contains("SUMPRODUCT"), f);
            assertFalse(f.contains("_L1Meta'!W8"), f);

            String firstF = BottleneckFormulaBuilder.bomQtySumFormula(ctx, bom,
                    "\"M1\"", "\"PCBA\"", "\"PN1\"");
            assertTrue(firstF.contains("MATCH(k,"), firstF);
            assertTrue(firstF.contains("\"PCBA\""), firstF);
            assertTrue(firstF.contains("INDEX("), firstF);
            assertFalse(firstF.contains("SUMPRODUCT"), firstF);

            String otherF = BottleneckFormulaBuilder.bomQtySumFormula(ctx, bom,
                    "\"M1\"", "\"COC\"", "\"PN1\"");
            assertTrue(otherF.contains("\"COC\""), otherF);
            assertFalse(otherF.contains("\"OTHER\""), otherF);
            assertTrue(otherF.contains("MATCH(k,"), otherF);
            assertTrue(otherF.contains("INDEX("), otherF);
        }
    }

    @Test
    void stockOpenFormulaUsesSumifsAcrossFactories() {
        BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
        ctx.setStkColPn(1);
        ctx.setStkColRdOpen(5);
        ctx.setStkColFactory(2);
        ctx.setStkColLineSide(3);
        ctx.setStkHdrRow(1);
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet stk = wb.createSheet("库存");
            stk.createRow(0).createCell(0).setCellValue("料号");
            ctx.setWsStock(stk);
            String f = BottleneckFormulaBuilder.letStockRdMfgAllFactories(ctx, stk, null, 5,
                    "$I$9", "$Q$9", "\"PCBA\"");
            assertTrue(f.contains("SUMIFS"), f);
            assertTrue(f.contains("1000") || f.contains("STK_FAC"), f);
            assertFalse(f.contains("_L1Meta"), f);
            assertFalse(f.contains("*|OPEN"), f);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Test
    void letBomLookupDescUsesDirectBomSheet() throws Exception {
        BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
        ctx.setBomColModel(1);
        ctx.setBomColProc(3);
        ctx.setBomColPn(7);
        ctx.setBomColDesc(8);
        ctx.setBomHdrRow(4);
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet bom = wb.createSheet("BOM清单");
            ctx.setWsBom(bom);
            ctx.setWorkbook(wb);
            bom.createRow(3).createCell(0).setCellValue("m");
            BottleneckOutputHdrColCache.write(ctx, null);
            String f = BottleneckFormulaBuilder.letBomLookup(ctx, bom, ctx.getBomColDesc(),
                    "$Q$9", "\"PCBA\"", "$I$9", "\"\"");
            assertTrue(f.contains("LET("), f);
            assertTrue(f.contains("XLOOKUP(1,"), f);
            assertTrue(f.contains("'BOM清单'!"), f);
            assertTrue(f.contains("$Q$9"), f);
            assertTrue(f.contains("$I$9"), f);
            assertFalse(f.contains("_L1Meta"), f);
        }
    }

    @Test
    void letBomLookupDirectPcbaUsesSearchAnd504Prefix() throws Exception {
        BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
        ctx.setBomColModel(1);
        ctx.setBomColProc(3);
        ctx.setBomColPn(7);
        ctx.setBomColProject(9);
        ctx.setBomHdrRow(4);
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet bom = wb.createSheet("BOM清单");
            ctx.setWsBom(bom);
            ctx.setWorkbook(wb);
            BottleneckOutputHdrColCache.write(ctx, null);
            String f = BottleneckFormulaBuilder.letBomLookup(ctx, bom, ctx.getBomColProject(),
                    "$Q$9", "\"PCBA\"", "$I$9", "\"\"");
            assertTrue(f.contains("SEARCH($Q$9,cM)"), f);
            assertTrue(f.contains("LEFT(cP,4)=\"504-\""), f);
            assertFalse(f.contains("_L1Meta!$V"), f);
        }
    }

    @Test
    void letPnLookupSuppUsesDirectMatColRange() throws Exception {
        BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
        ctx.setMatColPn(3);
        ctx.setMatColSupp(20);
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet mat = wb.createSheet("物料主数据");
            ctx.setWsMat(mat);
            ctx.setMatHdrRow(1);
            mat.createRow(0).createCell(2).setCellValue("料号");
            mat.getRow(0).createCell(19).setCellValue("制造商");
            ctx.setWorkbook(wb);
            BottleneckOutputHdrColCache.write(ctx, null);
            String f = BottleneckFormulaBuilder.letPnLookup(ctx, mat, ctx.getMatColPn(),
                    ctx.getMatColSupp(), "$I$4", "\"\"");
            assertTrue(f.contains("'物料主数据'!"), f);
            assertFalse(f.contains("_L1Meta"), f);
            assertFalse(f.contains("INDEX(d,,"), f);
            assertFalse(f.contains("INDIRECT"), f);
        }
    }

    @Test
    void letSharedUsageResolvesProjectFromBomNotLiteral() throws Exception {
        BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
        ctx.setBomColModel(4);
        ctx.setBomColProc(6);
        ctx.setBomColPn(10);
        ctx.setBomColProject(3);
        ctx.setBomHdrRow(1);
        ctx.setRdColPn(1);
        ctx.setRdColProj(2);
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            ctx.setWsBom(wb.createSheet("BOM"));
            ctx.setWsRd(wb.createSheet("RD"));
            ctx.setWorkbook(wb);
            BottleneckOutputHdrColCache.write(ctx, null);
            String f = BottleneckFormulaBuilder.letSharedUsage(ctx, ctx.getWsRd(), "$I$4",
                    "$Q$4", "\"PCBA\"");
            assertTrue(f.contains("proj,XLOOKUP"), f);
            assertTrue(f.contains("'RD'!") || f.contains("'RD总需求'!"), f);
            assertFalse(f.contains("dRd,"), f);
            assertFalse(f.contains("500631"), f);
            assertFalse(f.contains("\"<>\"&\"5"), f);
        }
    }
}
