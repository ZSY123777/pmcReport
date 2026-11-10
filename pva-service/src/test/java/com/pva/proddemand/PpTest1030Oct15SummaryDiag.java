package com.pva.proddemand;

import com.pva.excel.CellValues;
import com.pva.excel.PvaExcelBytes;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Downloads「2026投产需求计划10.30.xlsx」→ 导入导出后对比 2026/10/15、1000 Lab Module Plan Input（排除产品组=相干）。
 * mvn -Dtest=PpTest1030Oct15SummaryDiag test
 */
@SpringBootTest
class PpTest1030Oct15SummaryDiag {

    private static final String UPLOAD_USER = "pp-oct15-diag";
    private static final LocalDate WEEK = LocalDate.of(2026, 10, 15);

    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private PpUploadTemplateStore templateStore;
    @Autowired
    private PpBundledTemplate bundledTemplate;

    @Test
    @Timeout(value = 25, unit = TimeUnit.MINUTES)
    void importExport_compareOct15Summary() throws Exception {
        Path userXlsx = resolve1030Plan();
        assumeTrue(userXlsx != null && Files.isRegularFile(userXlsx), "missing 2026投产需求计划10.30.xlsx in Downloads");

        jdbcTemplate.update("DELETE FROM dbo.PP_BetaRamp WHERE UploadUser=?", UPLOAD_USER);
        jdbcTemplate.update("DELETE FROM dbo.PP_Yield WHERE UploadUser=?", UPLOAD_USER);
        jdbcTemplate.update("DELETE FROM dbo.PP_ProdDetail WHERE UploadUser=?", UPLOAD_USER);

        Map<String, Object> imp;
        try (InputStream in = PvaExcelBytes.openExcelStream(userXlsx)) {
            imp = new PpProdDemandImporter(jdbcTemplate).importWorkbook(in, UPLOAD_USER);
        }
        String versionNo = String.valueOf(imp.get("versionNo"));
        templateStore.save(userXlsx.toFile(), UPLOAD_USER, versionNo);
        System.out.println("import=" + imp + " file=" + userXlsx.getFileName());

        BigDecimal uploadSum = sumDetailSheet(userXlsx, false);
        BigDecimal dbAll = sumDb(versionNo, false);
        BigDecimal dbNonCoherent = sumDb(versionNo, true);
        System.out.println("upload detail sum (excl 相干) week=" + WEEK + " => " + uploadSum);
        System.out.println("DB sum all families => " + dbAll);
        System.out.println("DB sum excl 相干 => " + dbNonCoherent);

        byte[] exported = new PpProdDemandExporter(jdbcTemplate, templateStore, bundledTemplate)
                .export(UPLOAD_USER, versionNo);
        Path exportFile = Files.createTempFile("pp-1030-diag-", ".xlsx");
        Files.write(exportFile, exported);
        System.out.println("export -> " + exportFile);

        BigDecimal exportDetail = sumDetailSheet(exportFile, true);
        System.out.println("export detail sum (excl 相干) => " + exportDetail);

        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(exported))) {
            FormulaEvaluator ev = wb.getCreationHelper().createFormulaEvaluator();
            ev.evaluateAll();
            SummaryHit hit = readSummaryPlanInput(wb, ev);
            System.out.println("summary row=" + hit.row1 + " formula=" + hit.formula);
            System.out.println("summary evaluated Plan Input => " + hit.evaluated);
        }
    }

    private static Path resolve1030Plan() throws Exception {
        Path dir = Path.of(System.getProperty("user.home"), "Downloads");
        if (!Files.isDirectory(dir)) {
            return null;
        }
        try (Stream<Path> s = Files.list(dir)) {
            return s.filter(p -> {
                        String n = p.getFileName().toString().toLowerCase();
                        return n.endsWith(".xlsx") && n.contains("10.30") && n.startsWith("2026");
                    })
                    .findFirst()
                    .orElse(null);
        }
    }

    private BigDecimal sumDb(String versionNo, boolean excludeCoherent) {
        String sql = "SELECT SUM(QtyValue) FROM dbo.PP_ProdDetail WHERE UploadUser=? AND VersionNo=? "
                + "AND Item=N'Plan Input' AND BatchQty=N'1000' AND LineType=N'Lab' AND ProcessStage=N'Module' "
                + "AND PeriodDate=? "
                + (excludeCoherent ? "AND ISNULL(ProductFamily,N'')<>N'相干' " : "");
        BigDecimal v = jdbcTemplate.queryForObject(sql, BigDecimal.class, UPLOAD_USER, versionNo,
                java.sql.Date.valueOf(WEEK));
        return v == null ? BigDecimal.ZERO : v;
    }

    private static BigDecimal sumDetailSheet(Path xlsx, boolean exportMerged) throws Exception {
        BigDecimal sum = BigDecimal.ZERO;
        try (InputStream in = PvaExcelBytes.openExcelStream(xlsx);
             Workbook wb = WorkbookFactory.create(in)) {
            Sheet sheet = findSheet(wb, "投产明细", "填写");
            if (sheet == null) {
                return sum;
            }
            Row header = sheet.getRow(2);
            PpSheetLayout layout = PpSheetLayout.forYieldOrDetailHeader(header);
            if (!exportMerged) {
                PpImportSheetPrep.prepareDataSheet(sheet, 2, 3, layout);
            }
            PpProdDemandImporter importer = new PpProdDemandImporter(null);
            List<PpPeriodHeader> periods = importer.readPeriodsPublic(header, layout.itemCol + 1);
            int weekCol = -1;
            for (PpPeriodHeader ph : periods) {
                if (WEEK.equals(ph.periodDate)) {
                    weekCol = ph.colNo - 1;
                    break;
                }
            }
            if (weekCol < 0) {
                System.out.println("week column not found for " + WEEK);
                return sum;
            }
            FormulaEvaluator ev = wb.getCreationHelper().createFormulaEvaluator();
            if (exportMerged) {
                importer.bindMergeResolver(sheet);
            }
            int last = sheet.getLastRowNum();
            for (int r = 3; r <= last; r++) {
                Row row = sheet.getRow(r);
                if (row == null) {
                    continue;
                }
                String item = text(row, layout.itemCol, ev, importer, exportMerged);
                if (!"Plan Input".equalsIgnoreCase(item.trim())) {
                    continue;
                }
                String family = text(row, layout.productFamilyCol, ev, importer, exportMerged);
                if ("相干".equals(family)) {
                    continue;
                }
                String batch = text(row, layout.batchQtyCol, ev, importer, exportMerged);
                String line = text(row, layout.lineTypeCol, ev, importer, exportMerged);
                String proc = text(row, layout.processStageCol, ev, importer, exportMerged);
                if (!"1000".equals(batch.trim()) || !"Lab".equalsIgnoreCase(line.trim())
                        || !"Module".equalsIgnoreCase(proc.trim())) {
                    continue;
                }
                BigDecimal q = qtyAt(row, weekCol);
                if (q != null) {
                    sum = sum.add(q);
                }
            }
        }
        return sum;
    }

    private static SummaryHit readSummaryPlanInput(Workbook wb, FormulaEvaluator ev) {
        Sheet summary = findSheet(wb, "总结", null);
        SummaryHit hit = new SummaryHit();
        if (summary == null) {
            return hit;
        }
        int[] cols = detectSummaryCols(summary);
        int labelCol = cols[0];
        int itemCol = cols[1];
        int weekFrom = cols[2];
        int weekCol = -1;
        Row header = summary.getRow(2);
        if (header != null) {
            short last = header.getLastCellNum();
            for (int c = weekFrom; c < last; c++) {
                LocalDate d = PpExportSheetStyles.dateAt(header.getCell(c));
                if (d == null) {
                    d = PpSummaryFormulas.parseLooseDate(CellValues.rawCellText(header.getCell(c)), 2026);
                }
                if (WEEK.equals(d)) {
                    weekCol = c;
                    break;
                }
            }
        }
        if (weekCol < 0) {
            System.out.println("summary: week col missing for " + WEEK);
            return hit;
        }
        String label = "";
        int lastRow = summary.getLastRowNum();
        for (int r = 2; r <= lastRow; r++) {
            Row row = summary.getRow(r);
            if (row == null) {
                continue;
            }
            if (PpSummaryFormulas.parseRowKey(textPlain(row, labelCol)) != null) {
                label = textPlain(row, labelCol);
            }
            String item = textPlain(row, itemCol);
            if (!item.toLowerCase().contains("plan") || !item.toLowerCase().contains("input")) {
                continue;
            }
            String[] key = PpSummaryFormulas.parseRowKey(label);
            if (key == null || !"1000".equals(key[0]) || !"Lab".equalsIgnoreCase(key[1])
                    || !"Module".equalsIgnoreCase(key[2])) {
                continue;
            }
            Cell cell = row.getCell(weekCol);
            hit.row1 = r + 1;
            if (cell != null) {
                if (cell.getCellType() == org.apache.poi.ss.usermodel.CellType.FORMULA) {
                    hit.formula = cell.getCellFormula();
                    try {
                        hit.evaluated = new BigDecimal(ev.evaluate(cell).getNumberValue());
                    } catch (Exception ex) {
                        hit.evaluated = CellValues.decimalQty(cell);
                    }
                } else {
                    hit.formula = "(stored value)";
                    hit.evaluated = CellValues.decimalQty(cell);
                }
            }
            return hit;
        }
        return hit;
    }

    private static int[] detectSummaryCols(Sheet summary) {
        int itemCol = 2;
        int labelCol = 1;
        int weekFrom = 3;
        int last = Math.max(summary.getLastRowNum(), 4);
        for (int r = 3; r <= Math.min(last, 50); r++) {
            Row row = summary.getRow(r);
            if (row == null) {
                continue;
            }
            for (int c = 0; c <= 8; c++) {
                String t = textPlain(row, c);
                if (t.toLowerCase().contains("plan") && t.toLowerCase().contains("input")) {
                    itemCol = c;
                    break;
                }
            }
        }
        return new int[]{labelCol, itemCol, weekFrom};
    }

    private static BigDecimal qtyAt(Row row, int col0) {
        Cell cell = row.getCell(col0);
        if (cell == null) {
            return null;
        }
        BigDecimal q = CellValues.decimalQty(cell);
        if (q != null) {
            return q;
        }
        String t = CellValues.rawCellText(cell).replace(",", "").trim();
        if (t.isEmpty() || "-".equals(t)) {
            return null;
        }
        try {
            return new BigDecimal(t);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String text(Row row, int col, FormulaEvaluator ev, PpProdDemandImporter imp, boolean merged) {
        Cell cell = row.getCell(col);
        if (cell == null) {
            return "";
        }
        if (merged && imp != null) {
            // merge resolver needs jdbc; use display
            return CellValues.rawCellText(cell).trim();
        }
        return CellValues.rawCellText(cell).trim();
    }

    private static String textPlain(Row row, int col) {
        Cell cell = row.getCell(col);
        return cell == null ? "" : CellValues.rawCellText(cell).trim();
    }

    private static Sheet findSheet(Workbook wb, String a, String b) {
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            String n = wb.getSheetName(i);
            if (n.contains(a) && (b == null || n.contains(b))) {
                return wb.getSheetAt(i);
            }
        }
        return null;
    }

    private static final class SummaryHit {
        int row1;
        String formula = "";
        BigDecimal evaluated;
    }
}
