package com.pva.proddemand;

import com.pva.excel.CellValues;
import com.pva.service.PvaProdDemandPlanService;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.CellValue;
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
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * 全量导出实算：历史周明细不为 Module 联动公式；总结 SUMIFS 与明细手筛合计一致。
 */
@SpringBootTest
class PpExportHistorySummaryVerifyTest {

    private static final LocalDate SPOT_WEEK = LocalDate.of(2026, 10, 15);

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private PvaProdDemandPlanService planService;

    @Test
    @Timeout(value = 15, unit = TimeUnit.MINUTES)
    void export_historyPlainDetail_summarySumifsMatchesDetail() throws Exception {
        Map<String, Object> row = jdbc.queryForList(
                "SELECT TOP 1 UploadUser, VersionNo FROM dbo.PP_ProdDetail ORDER BY UploadTime DESC").stream()
                .findFirst().orElse(null);
        assumeTrue(row != null, "no PP_ProdDetail rows");
        String user = String.valueOf(row.get("UploadUser")).trim();
        String ver = String.valueOf(row.get("VersionNo")).trim();

        BigDecimal dbNonCoherent = sumDb(user, ver, SPOT_WEEK, true);
        System.out.println("DB non-coherent 1000 Lab Module Plan Input week=" + SPOT_WEEK + " => " + dbNonCoherent);

        byte[] bytes = planService.exportExcel(user, ver, null, null, "full");
        assumeTrue(bytes != null && bytes.length > 10_000);
        Path out = Files.createTempFile("pp-export-verify-", ".xlsx");
        Files.write(out, bytes);
        System.out.println("export written " + out);

        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            Sheet detail = findSheet(wb, "投产明细", "填写");
            Sheet summary = findSheet(wb, "总结", null);
            assumeTrue(detail != null && summary != null);

            int histFormulaHits = countHistoricalModuleLinkFormulas(detail);
            System.out.println("historical Module-link formulas in detail=" + histFormulaHits);
            assertEquals(0, histFormulaHits,
                    "历史周周期格不应保留 =IF(OR(... 类 Module 联动公式");

            BigDecimal detailSum = sumDetailNonCoherent(detail, SPOT_WEEK);
            System.out.println("export detail sum (excl 相干) => " + detailSum);

            FormulaEvaluator ev = wb.getCreationHelper().createFormulaEvaluator();
            ev.evaluateAll();
            BigDecimal summaryVal = readSummaryPlanInput(ev, summary, SPOT_WEEK);
            System.out.println("export summary Plan Input (evaluated) => " + summaryVal);

            assertNotNull(summaryVal, "应能读到总结非相干 1000 Lab Module Plan Input");
            assertEquals(0, dbNonCoherent.compareTo(detailSum),
                    "明细导出合计应等于库内非相干汇总");
            assertEquals(0, dbNonCoherent.compareTo(summaryVal),
                    "总结 SUMIFS 结果应等于库内非相干汇总 (db=" + dbNonCoherent + " summary=" + summaryVal + ")");
        }
    }

    private BigDecimal sumDb(String user, String ver, LocalDate week, boolean excludeCoherent) {
        String sql = "SELECT SUM(QtyValue) FROM dbo.PP_ProdDetail WHERE UploadUser=? AND VersionNo=? "
                + "AND Item=N'Plan Input' AND BatchQty=N'1000' AND LineType=N'Lab' AND ProcessStage=N'Module' "
                + "AND PeriodDate=? "
                + (excludeCoherent ? "AND ISNULL(ProductFamily,N'')<>N'相干' " : "");
        BigDecimal v = jdbc.queryForObject(sql, BigDecimal.class, user, ver, java.sql.Date.valueOf(week));
        return v == null ? BigDecimal.ZERO : v;
    }

    private static int countHistoricalModuleLinkFormulas(Sheet detail) {
        Row header = detail.getRow(2);
        PpSheetLayout layout = PpSheetLayout.forYieldOrDetailHeader(header);
        int hits = 0;
        int lastCol = Math.max(header.getLastCellNum(), layout.itemCol + 2);
        List<Integer> histCols = new ArrayList<>();
        for (int c = layout.itemCol + 1; c < lastCol; c++) {
            LocalDate d = PpExportSheetStyles.dateAt(header.getCell(c));
            if (d != null && PpWeekWindow.isHistoricalWeek(d)) {
                histCols.add(c);
            }
        }
        int lastRow = detail.getLastRowNum();
        for (int r = 3; r <= lastRow; r++) {
            Row row = detail.getRow(r);
            if (row == null) {
                continue;
            }
            for (int c : histCols) {
                Cell cell = row.getCell(c);
                if (cell == null || cell.getCellType() != CellType.FORMULA) {
                    continue;
                }
                String f = cell.getCellFormula().toUpperCase();
                if (f.contains("IF(OR(") || f.contains("ISNA(")) {
                    hits++;
                }
            }
        }
        return hits;
    }

    private static BigDecimal sumDetailNonCoherent(Sheet detail, LocalDate week) {
        Row header = detail.getRow(2);
        PpSheetLayout layout = PpSheetLayout.forYieldOrDetailHeader(header);
        int weekCol = -1;
        short last = header.getLastCellNum();
        for (int c = layout.itemCol + 1; c < last; c++) {
            if (week.equals(PpExportSheetStyles.dateAt(header.getCell(c)))) {
                weekCol = c;
                break;
            }
        }
        if (weekCol < 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal sum = BigDecimal.ZERO;
        int lastRow = detail.getLastRowNum();
        for (int r = 3; r <= lastRow; r++) {
            Row row = detail.getRow(r);
            if (row == null) {
                continue;
            }
            String item = CellValues.rawCellText(row.getCell(layout.itemCol)).trim();
            if (!"Plan Input".equalsIgnoreCase(item)) {
                continue;
            }
            if ("相干".equals(CellValues.rawCellText(row.getCell(layout.productFamilyCol)).trim())) {
                continue;
            }
            if (!"1000".equals(CellValues.rawCellText(row.getCell(layout.batchQtyCol)).trim())) {
                continue;
            }
            if (!"Lab".equalsIgnoreCase(CellValues.rawCellText(row.getCell(layout.lineTypeCol)).trim())) {
                continue;
            }
            if (!"Module".equalsIgnoreCase(CellValues.rawCellText(row.getCell(layout.processStageCol)).trim())) {
                continue;
            }
            BigDecimal q = qtyAt(row.getCell(weekCol));
            if (q != null) {
                sum = sum.add(q);
            }
        }
        return sum;
    }

    private static BigDecimal readSummaryPlanInput(FormulaEvaluator ev, Sheet summary, LocalDate week) {
        int[] cols = detectSummaryCols(summary);
        int labelCol = cols[0];
        int itemCol = cols[1];
        int weekFrom = cols[2];
        int weekCol = -1;
        int headerYear = 2026;
        Row header = summary.getRow(2);
        if (header != null) {
            for (int c = weekFrom; c < header.getLastCellNum(); c++) {
                LocalDate d = PpExportSheetStyles.dateAt(header.getCell(c));
                if (d == null) {
                    d = PpSummaryFormulas.parseLooseDate(CellValues.rawCellText(header.getCell(c)), headerYear);
                }
                if (week.equals(d)) {
                    weekCol = c;
                    break;
                }
            }
        }
        if (weekCol < 0) {
            System.out.println("summary: no column for week " + week);
            return null;
        }
        String section = "非相干";
        String label = "";
        for (int r = 2; r <= summary.getLastRowNum(); r++) {
            Row row = summary.getRow(r);
            if (row == null) {
                continue;
            }
            String marker = PpSummaryFormulas.markerOf(textRow(row, itemCol, 0, 6));
            if (marker == null) {
                marker = PpSummaryFormulas.markerOf(textRow(row, labelCol, 0, 4));
            }
            if (marker != null) {
                section = marker;
            }
            if (PpSummaryFormulas.parseRowKey(CellValues.rawCellText(row.getCell(labelCol))) != null) {
                label = CellValues.rawCellText(row.getCell(labelCol));
            }
            String item = CellValues.rawCellText(row.getCell(itemCol));
            if (!item.toLowerCase().contains("plan") || !item.toLowerCase().contains("input")) {
                continue;
            }
            if (!"非相干".equals(section)) {
                continue;
            }
            String[] key = PpSummaryFormulas.parseRowKey(label);
            if (key == null || !"1000".equals(key[0]) || !"Lab".equalsIgnoreCase(key[1])
                    || !"Module".equalsIgnoreCase(key[2])) {
                continue;
            }
            Cell cell = row.getCell(weekCol);
            if (cell == null) {
                return null;
            }
            if (cell.getCellType() == CellType.FORMULA) {
                CellValue cv = ev.evaluate(cell);
                if (cv == null || cv.getCellType() != CellType.NUMERIC) {
                    System.out.println("summary formula err row=" + (r + 1) + " f=" + cell.getCellFormula());
                    return null;
                }
                return BigDecimal.valueOf(cv.getNumberValue());
            }
            return qtyAt(cell);
        }
        System.out.println("summary: row 1000 Lab Module Plan Input not found");
        return null;
    }

    private static String textRow(Row row, int col, int fromCol, int toCol) {
        StringBuilder sb = new StringBuilder();
        for (int c = fromCol; c <= toCol; c++) {
            sb.append(CellValues.rawCellText(row.getCell(c)));
        }
        return sb.toString();
    }

    private static int[] detectSummaryCols(Sheet summary) {
        int itemCol = 2;
        int labelCol = 1;
        int weekFrom = 3;
        for (int r = 3; r <= Math.min(summary.getLastRowNum(), 50); r++) {
            Row row = summary.getRow(r);
            if (row == null) {
                continue;
            }
            for (int c = 0; c <= 8; c++) {
                String t = CellValues.rawCellText(row.getCell(c));
                if (t.toLowerCase().contains("plan") && t.toLowerCase().contains("input")) {
                    itemCol = c;
                    break;
                }
            }
        }
        Row header = summary.getRow(2);
        if (header != null) {
            for (int c = 0; c < header.getLastCellNum(); c++) {
                if (PpExportSheetStyles.dateAt(header.getCell(c)) != null) {
                    weekFrom = c;
                    break;
                }
            }
        }
        return new int[]{labelCol, itemCol, weekFrom};
    }

    private static BigDecimal qtyAt(Cell cell) {
        if (cell == null) {
            return null;
        }
        if (cell.getCellType() == CellType.NUMERIC) {
            return BigDecimal.valueOf(cell.getNumericCellValue());
        }
        if (cell.getCellType() == CellType.FORMULA) {
            return CellValues.decimalQtyFromFormulaCache(cell);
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

    private static Sheet findSheet(Workbook wb, String a, String b) {
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            String n = wb.getSheetName(i);
            if (n.contains(a) && (b == null || n.contains(b))) {
                return wb.getSheetAt(i);
            }
        }
        return null;
    }
}
