package com.poi.bottleneck;

import com.poi.bottleneck.integrate.BottleneckFormulaBuilder;
import com.poi.bottleneck.integrate.BottleneckIntegrateContext;
import com.poi.bottleneck.integrate.BottleneckOutputColumnMap;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 诊断：哪种写入方式在 wb.write() 后仍能保留公式。
 */
class BottleneckFormulaInjectionDiagnosticTest {

    private static String letSample() {
        return "LET(h,Sheet1!$2:$2,d,Sheet1!$A:$Z,cPn,XMATCH(\"料号\",h),XLOOKUP(\"x\",INDEX(d,,cPn),INDEX(d,,cRet),\"\"))";
    }

    @Test
    void builtInWeekFormulaExceedsExcelLimit() {
        String builtIn = BottleneckFormulaBuilder.weekCumDaysBuiltIn(BottleneckConstants.COL_WEEK_START);
        System.out.println("builtIn len=" + builtIn.length());
        assertTrue(builtIn.length() > BottleneckFormulaBuilder.EXCEL_MAX_FORMULA_LEN);
        String udf = BottleneckFormulaBuilder.weekCumDaysForOutput(BottleneckConstants.COL_WEEK_START);
        System.out.println("universal LET len=" + udf.length() + " formula=" + udf);
        assertTrue(udf.length() <= BottleneckFormulaBuilder.EXCEL_MAX_FORMULA_LEN);
        assertTrue(udf.contains("LET("));
    }

    @Test
    void udfWeekCumDaysSurvivesWriteAndReload() throws Exception {
        String weekF = BottleneckFormulaBuilder.weekCumDaysForOutput(BottleneckConstants.COL_WEEK_START);
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("out");
            BottleneckExcelUtils.setWeekHdrCell(sh, BottleneckConstants.ROW_HDR,
                    BottleneckConstants.COL_WEEK_START, "6/22~6/30");
            BottleneckExcelUtils.setFormula(sh, 2, 19, "=" + letSample());
            BottleneckExcelUtils.setFormula(sh, 0, 18, "=" + weekF);
            BottleneckExcelUtils.setFormula(sh, 3, 18, "=$T$3*$R4");

            assertTrue(BottleneckExcelUtils.isFormulaCell(sh.getRow(2).getCell(19)), "LET in memory");
            assertTrue(BottleneckExcelUtils.isFormulaCell(sh.getRow(0).getCell(18)), "week in memory");
            assertTrue(BottleneckExcelUtils.isFormulaCell(sh.getRow(3).getCell(18)), "simple in memory");

            byte[] bytes = writeBytes(wb);
            int fInXml = countFormulaTagsInSheetXml(bytes, "out");
            assertTrue(fInXml >= 3, "sheet xml <f> count=" + fInXml);

            try (Workbook wb2 = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
                Sheet sh2 = wb2.getSheet("out");
                assertTrue(BottleneckExcelUtils.isFormulaCell(sh2.getRow(2).getCell(19)), "LET after reload");
                assertTrue(BottleneckExcelUtils.isFormulaCell(sh2.getRow(0).getCell(18)), "week after reload");
                assertTrue(BottleneckExcelUtils.isFormulaCell(sh2.getRow(3).getCell(18)), "simple after reload");
                String letReloaded = BottleneckExcelUtils.cellFormulaText(sh2.getRow(2).getCell(19));
                assertTrue(letReloaded.contains("_xlpm.") || letReloaded.contains("LET"), letReloaded);
                assertTrue(BottleneckExcelUtils.cellFormulaText(sh2.getRow(0).getCell(18))
                        .contains("LET("), "week universal LET formula");
            }
        }
    }

    @Test
    void setCellStyleAfterFormulaMustKeepFormula() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("t");
            Sheet layout = wb.createSheet("layout");
            BottleneckExcelUtils.setFormula(sh, 2, 10, "=" + letSample());
            CellStyle st = wb.createCellStyle();
            layout.createRow(3).createCell(11).setCellStyle(st);
            BottleneckExcelUtils.copyLayoutEmbedRange(layout, sh, 3, 1, 3, 11, 3, 1, wb, false, true);

            Cell c = sh.getRow(2).getCell(10);
            assertTrue(BottleneckExcelUtils.isFormulaCell(c), "formula after style copy");

            byte[] bytes = writeBytes(wb);
            try (Workbook wb2 = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
                Cell c2 = wb2.getSheet("t").getRow(2).getCell(10);
                assertTrue(BottleneckExcelUtils.isFormulaCell(c2), "formula after write+reload");
            }
        }
    }

    @Test
    void setCellStyleDirectlyOnFormulaCell() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("t");
            BottleneckExcelUtils.setFormula(sh, 2, 10, "=" + letSample());
            XSSFCell cell = (XSSFCell) sh.getRow(2).getCell(10);
            String before = BottleneckExcelUtils.cellFormulaText(cell);
            CellStyle st = wb.createCellStyle();
            cell.setCellStyle(st);
            boolean stillFormula = BottleneckExcelUtils.isFormulaCell(cell);
            String after = BottleneckExcelUtils.cellFormulaText(cell);
            System.out.println("setCellStyle direct: beforeLen=" + before.length()
                    + " stillFormula=" + stillFormula + " afterLen=" + after.length());

            byte[] bytes = writeBytes(wb);
            int fInXml = countFormulaTagsInSheetXml(bytes, "t");
            try (Workbook wb2 = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
                Cell c2 = wb2.getSheet("t").getRow(2).getCell(10);
                assertTrue(BottleneckExcelUtils.isFormulaCell(c2),
                        "must survive style+write; xmlF=" + fInXml + " memAfterStyle=" + stillFormula);
            }
        }
    }

    @Test
    void setBlankThenSetFormulaWorks() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("t");
            Row row = sh.createRow(0);
            Cell cell = row.createCell(18);
            cell.setBlank();
            BottleneckExcelUtils.setFormula(sh, 0, 18, "=" + BottleneckFormulaBuilder.weekCumDays(19));
            assertTrue(BottleneckExcelUtils.isFormulaCell(cell));
            byte[] bytes = writeBytes(wb);
            try (Workbook wb2 = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
                assertTrue(BottleneckExcelUtils.isFormulaCell(wb2.getSheet("t").getRow(0).getCell(18)));
            }
        }
    }

    @Test
    void integrateLikePipelineOnFreshWorkbook() throws Exception {
        BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
        ctx.setLayoutColLead(1);
        BottleneckOutputColumnMap cols = BottleneckOutputColumnMap.resolve(ctx);
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("FP28");
            Sheet layout = wb.createSheet("用户端模板");
            // 模拟 copyMaterialBlockLayoutStyles：先贴版式
            CellStyle yellow = wb.createCellStyle();
            for (int c = 0; c < 30; c++) {
                layout.createRow(134).createCell(52 + c).setCellStyle(yellow);
            }
            BottleneckExcelUtils.copyLayoutEmbedRange(layout, sh,
                    BottleneckConstants.ROW_DATA_START, 1,
                    BottleneckConstants.ROW_DATA_START + 4, 30,
                    3, 1, wb, false, true);

            BottleneckExcelUtils.setCellString(sh, 3, cols.pn() - 1, "100-0024");
            BottleneckExcelUtils.setFormula(sh, 2, cols.weekStart() - 1, "=" + letSample());
            BottleneckExcelUtils.setFormula(sh, 3, cols.desc() - 1, "=" + letSample());
            BottleneckExcelUtils.setFormula(sh, 3, cols.weekStart() - 1,
                    "=$T$3*$" + BottleneckExcelUtils.colLetter(cols.qty()) + "4");

            int memCount = BottleneckExcelUtils.countFormulaCells(sh, 0);
            byte[] bytes = writeBytes(wb);
            int xmlF = countFormulaTagsInSheetXml(bytes, "FP28");
            try (Workbook wb2 = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
                Sheet sh2 = wb2.getSheet("FP28");
                int reloadCount = BottleneckExcelUtils.countFormulaCells(sh2, 0);
                System.out.println("pipeline mem=" + memCount + " xmlF=" + xmlF + " reload=" + reloadCount);
                assertTrue(reloadCount >= 3, "reload formula count");
                assertTrue(xmlF >= 3, "xml formula count");
            }
        }
    }

    @Test
    void formulasSurviveOnWorkbookOpenedFromBytes() throws Exception {
        byte[] template;
        try (XSSFWorkbook tpl = new XSSFWorkbook()) {
            tpl.createSheet("投产计划");
            tpl.createSheet("用户端模板");
            template = writeBytes(tpl);
        }
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(template))) {
            Sheet out = wb.createSheet("FP28 Test");
            BottleneckExcelUtils.setFormula(out, 2, 19, "=" + letSample());
            BottleneckExcelUtils.setFormula(out, 0, 18,
                    "=" + BottleneckFormulaBuilder.weekCumDaysForOutput(BottleneckConstants.COL_WEEK_START));
            byte[] outBytes = writeWorkbookBytes(wb);
            try (Workbook wb2 = WorkbookFactory.create(new ByteArrayInputStream(outBytes))) {
                Sheet sh2 = wb2.getSheet("FP28 Test");
                int n = BottleneckExcelUtils.countFormulaCells(sh2, 0);
                assertTrue(n >= 2, "formula count after loaded-wb roundtrip=" + n);
            }
        }
    }

    private static byte[] writeBytes(XSSFWorkbook wb) throws Exception {
        return writeWorkbookBytes(wb);
    }

    private static byte[] writeWorkbookBytes(Workbook wb) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        wb.write(bos);
        return bos.toByteArray();
    }

    private static int countFormulaTagsInSheetXml(byte[] xlsx, String sheetName) throws Exception {
        String path = "xl/worksheets/sheet1.xml";
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(xlsx))) {
            ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                if (e.getName().startsWith("xl/worksheets/sheet") && e.getName().endsWith(".xml")) {
                    byte[] buf = zis.readAllBytes();
                    String xml = new String(buf, StandardCharsets.UTF_8);
                    int count = 0;
                    int idx = 0;
                    while ((idx = xml.indexOf("<f", idx)) >= 0) {
                        count++;
                        idx += 2;
                    }
                    if (count > 0) {
                        return count;
                    }
                }
            }
        }
        return 0;
    }
}
