package com.poi.bottleneck;

import com.poi.bottleneck.integrate.BottleneckFormulaBuilder;
import com.poi.bottleneck.integrate.BottleneckIntegrateContext;
import com.poi.bottleneck.integrate.BottleneckOutputColumnMap;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCellFormula;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.STCellFormulaType;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 验证 POI 落盘公式是 {@code <f>} 还是 {@code <f t="array">}，以及 Excel 365 打开后是否插 {@code @} 的对比基线。
 * <p>
 * 生成 {@code target/poi-excel365-formula-diagnostic.xlsx}，请用 Excel 365 打开后看 A 列说明、B 列公式栏。
 */
class PoiExcel365FormulaDiagnosticTest {

    private static final Path OUT_XLSX = Paths.get("target", "poi-excel365-formula-diagnostic.xlsx");
    private static final Path OUT_REPORT = Paths.get("target", "poi-excel365-formula-diagnostic-report.txt");

    private static final String COLUMN_FORMULA = "COLUMN($S$1:$AU$1)";
    private static final String AGGREGATE_DIV = "AGGREGATE(15,6,($S$1:$AU$1)/($S$8:$AU$8<0),1)";
    private static final String INDEX_AGG = "INDEX($S$1:$AU$1,"
            + "AGGREGATE(15,6,(COLUMN($S$1:$AU$1)-COLUMN($S$1)+1)/($S$8:$AU$8<0),1))";

    @Test
    void writeDiagnosticWorkbookAndReport() throws Exception {
        List<String> report = new ArrayList<>();
        report.add("POI Excel 365 公式诊断（落盘 XML，打开 Excel 前）");
        report.add("请用 Excel 365 打开: " + OUT_XLSX.toAbsolutePath());
        report.add("对照 A 列标签，看 B 列公式栏是否出现 @");
        report.add("");

        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("诊断");

            // row 1-based in Excel
            label(sh, 0, "1 POI setCellFormula");
            writeSetCellFormula(sh, 0, 1, COLUMN_FORMULA);

            label(sh, 1, "2 writeXssfFormulaRaw(集成路径)");
            writeRaw(sh, 1, 1, COLUMN_FORMULA);

            label(sh, 2, "3 sheet.setArrayFormula");
            writeArrayFormula(sh, 2, 1, COLUMN_FORMULA);

            label(sh, 3, "4 setCellFormula AGGREGATE/数组除法");
            writeSetCellFormula(sh, 3, 1, AGGREGATE_DIV);

            label(sh, 4, "5 setArrayFormula AGGREGATE/数组除法");
            writeArrayFormula(sh, 4, 1, AGGREGATE_DIV);

            label(sh, 5, "6 writeXssfFormulaRaw INDEX+AGGREGATE");
            writeRaw(sh, 5, 1, INDEX_AGG);

            label(sh, 6, "7 setArrayFormula INDEX+AGGREGATE");
            writeArrayFormula(sh, 6, 1, INDEX_AGG);

            BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
            ctx.setLayoutColLead(1);
            BottleneckOutputColumnMap cols = BottleneckOutputColumnMap.resolve(ctx);
            String tailGap = BottleneckFormulaBuilder.tailGapDays(cols, 4, 8, BottleneckConstants.COL_TAIL_START - 1);
            label(sh, 7, "8 缺料天数公式(普通 raw)");
            writeRaw(sh, 7, 1, tailGap);

            label(sh, 8, "9 缺料天数公式(array)");
            writeArrayFormula(sh, 8, 1, tailGap);

            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            wb.write(bos);
            byte[] bytes = bos.toByteArray();
            Files.createDirectories(OUT_XLSX.getParent());
            Files.write(OUT_XLSX, bytes);

            String sheetXml = readZipEntry(bytes, "xl/worksheets/sheet1.xml");
            assertNotNull(sheetXml, "sheet1.xml");

            String[] refs = {"B1", "B2", "B3", "B4", "B5", "B6", "B7", "B8", "B9"};
            String[] tags = {
                    "setCellFormula COLUMN",
                    "raw COLUMN",
                    "array COLUMN",
                    "setCellFormula AGGREGATE/",
                    "array AGGREGATE/",
                    "raw INDEX+AGG",
                    "array INDEX+AGG",
                    "raw tailGapDays",
                    "array tailGapDays"
            };
            for (int i = 0; i < refs.length; i++) {
                String frag = formulaXmlFragment(sheetXml, refs[i]);
                report.add("--- " + tags[i] + " (" + refs[i] + ") ---");
                report.add(frag == null ? "(无 <f>)" : frag);
                report.add("t=array? " + (frag != null && frag.contains("t=\"array\"")));
                report.add("");
            }

            report.add("结论（落盘阶段）:");
            report.add("- writeXssfFormulaRaw / setCellFormula → 仅 <f>，无 t=\"array\"");
            report.add("- setArrayFormula → <f t=\"array\" ref=\"Bn:Bn\">");
            report.add("- 集成主路径 BottleneckExcelUtils.writeXssfFormulaRaw 会 unsetT()，不可能落 array 公式");
            report.add("");
            report.add("Excel 365 手动验证:");
            report.add("- 若仅普通 <f> 行出现 @COLUMN / @AGGREGATE，而 t=array 行没有 → 根因是「普通公式 vs 数组公式」");
        }

        Files.writeString(OUT_REPORT, String.join("\n", report), StandardCharsets.UTF_8);
        System.out.println(String.join("\n", report));

        String sheetXml = readZipEntry(Files.readAllBytes(OUT_XLSX), "xl/worksheets/sheet1.xml");
        assertFalse(formulaXmlFragment(sheetXml, "B2").contains("t=\"array\""));
        assertTrue(formulaXmlFragment(sheetXml, "B3").contains("t=\"array\""));
    }

    private static void label(Sheet sh, int row0, String text) {
        BottleneckExcelUtils.setCellString(sh, row0, 0, text);
    }

    private static void writeSetCellFormula(Sheet sh, int row0, int col0, String inner) {
        sh.createRow(row0).createCell(col0).setCellFormula(inner);
    }

    private static void writeRaw(Sheet sh, int row0, int col0, String inner) {
        XSSFCell cell = (XSSFCell) sh.createRow(row0).createCell(col0);
        BottleneckExcelUtils.writeXssfFormulaRaw(cell, inner);
    }

    private static void writeArrayFormula(Sheet sh, int row0, int col0, String inner) {
        CellRangeAddress range = new CellRangeAddress(row0, row0, col0, col0);
        sh.setArrayFormula(inner, range);
    }

    private static String readZipEntry(byte[] zip, String name) throws IOException {
        try (ZipInputStream zis = new ZipInputStream(new java.io.ByteArrayInputStream(zip))) {
            ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                if (name.equals(e.getName())) {
                    return new String(zis.readAllBytes(), StandardCharsets.UTF_8);
                }
            }
        }
        return null;
    }

    /** 从 worksheet XML 取出某单元格 <f> 标签全文 */
    static String formulaXmlFragment(String sheetXml, String cellRef) {
        if (sheetXml == null || cellRef == null) {
            return null;
        }
        Pattern p = Pattern.compile(
                "<c[^>]*\\sr=\"" + Pattern.quote(cellRef) + "\"[^>]*>(.*?)</c>",
                Pattern.DOTALL);
        Matcher m = p.matcher(sheetXml);
        if (!m.find()) {
            return null;
        }
        String block = m.group(1);
        int f0 = block.indexOf("<f");
        if (f0 < 0) {
            return null;
        }
        int f1 = block.indexOf("</f>", f0);
        if (f1 < 0) {
            int f1b = block.indexOf("/>", f0);
            return f1b > 0 ? block.substring(f0, f1b + 2) : block.substring(f0);
        }
        return block.substring(f0, f1 + 4);
    }

    /** 供其他测试：CT 层 array 公式是否带 t=ARRAY */
    @Test
    void arrayFormulaCtCellHasArrayType() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("t");
            sh.setArrayFormula(COLUMN_FORMULA, new CellRangeAddress(0, 0, 0, 0));
            CTCellFormula f = ((XSSFCell) sh.getRow(0).getCell(0)).getCTCell().getF();
            assertNotNull(f);
            assertTrue(f.isSetT());
            assertEqualsArrayType(f.getT());
        }
    }

    private static void assertEqualsArrayType(STCellFormulaType.Enum t) {
        assertTrue(t == STCellFormulaType.ARRAY || "array".equalsIgnoreCase(String.valueOf(t)),
                "expected ARRAY, got " + t);
    }
}
