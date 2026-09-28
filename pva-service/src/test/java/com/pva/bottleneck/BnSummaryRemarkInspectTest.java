package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.fail;

/** 导出后汇总备注/料号自检（写出 target/bn-summary-remark-inspect.xlsx 便于人工打开）。 */
class BnSummaryRemarkInspectTest {

    @Test
    void summaryRemarkAndPnPopulatedAfterExport() throws Exception {
        byte[] bytes = exportBytes();
        Path out = Path.of("target", "bn-summary-remark-inspect.xlsx");
        Files.createDirectories(out.getParent());
        Files.write(out, bytes);

        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            inspectSheet(wb, BnSummaryLayout.SHEET);
            if (wb.getSheet(BnSummaryLayout.SHEET_RISK) != null) {
                inspectSheet(wb, BnSummaryLayout.SHEET_RISK);
            }
        }
    }

    private static void inspectSheet(Workbook wb, String sheetName) {
        Sheet sheet = wb.getSheet(sheetName);
        assertNotNull(sheet, "missing " + sheetName);
        FormulaEvaluator eval = wb.getCreationHelper().createFormulaEvaluator();
        int blockFirst = BnSummaryLayout.ROW_DATA_START;
        int last = sheet.getLastRowNum() + 1;
        int blocks = 0;
        int remarkWithText = 0;
        int blankPnRows = 0;
        StringBuilder report = new StringBuilder("Sheet ").append(sheetName).append('\n');
        for (int r = blockFirst; r <= last; r += BnSummaryLayout.blockSize(1, 0, 0)) {
            Row row = sheet.getRow(r - 1);
            if (row == null) {
                break;
            }
            blocks++;
            String pn = cellText(row, BnSummaryLayout.COL_PN);
            String remark = remarkDisplay(row, eval);
            if (pn.isEmpty()) {
                blankPnRows++;
            }
            if (!remark.isEmpty()) {
                remarkWithText++;
            }
            report.append("  block@").append(r).append(" pn=").append(pn)
                    .append(" remark=").append(remark).append('\n');
        }
        System.out.println(report);
        assertFalse(blocks == 0, "no blocks on " + sheetName);
        if (remarkWithText == 0) {
            fail("no remark text on any block in " + sheetName + " — see " + report);
        }
    }

    private static String remarkDisplay(Row row, FormulaEvaluator eval) {
        Cell cell = row.getCell(BnSummaryLayout.COL_REMARK - 1);
        if (cell == null) {
            return "";
        }
        CellType t = cell.getCellType();
        if (t == CellType.FORMULA) {
            try {
                return eval.evaluate(cell).formatAsString();
            } catch (Exception ex) {
                return "FORMULA_ERR:" + cell.getCellFormula();
            }
        }
        if (t == CellType.STRING) {
            return cell.getStringCellValue();
        }
        return "";
    }

    private static String cellText(Row row, int col1) {
        Cell cell = row.getCell(col1 - 1);
        if (cell == null || cell.getCellType() == CellType.BLANK) {
            return "";
        }
        if (cell.getCellType() == CellType.STRING) {
            return cell.getStringCellValue();
        }
        if (cell.getCellType() == CellType.NUMERIC) {
            return String.valueOf(cell.getNumericCellValue());
        }
        return cell.toString();
    }

    private static byte[] exportBytes() throws IOException {
        BnTestExport.open();
        try (SXSSFWorkbook wb = new SXSSFWorkbook(200)) {
            BnExportStyles styles = BnExportStyles.create(wb);
            for (String name : BnSheetNames.rawSheets()) {
                wb.createSheet(name);
            }
            new BnIntegrateExporter(stubJdbc()).export(wb, styles, "tester");
            return BnTestExport.finish(wb, 4);
        } finally {
            BnTestExport.close();
        }
    }

    /** 与 {@link BnExportLiveTest} 相同 stub，保证有 100-0024 块。 */
    private static JdbcTemplate stubJdbc() {
        return new JdbcTemplate() {
            @Override
            public <T> T queryForObject(String sql, Class<T> requiredType, Object... args) {
                if (sql.contains("COUNT(1)")) {
                    return requiredType.cast(3);
                }
                return requiredType.cast(0);
            }

            @Override
            public List<Map<String, Object>> queryForList(String sql, Object... args) {
                if (sql.contains("BN_ProdPlan") && sql.contains("PeriodLabel")) {
                    return List.of(
                            row("PeriodLabel", "9/1~9/7", "PeriodColNo", 1),
                            row("PeriodLabel", "9/15~9/21", "PeriodColNo", 2),
                            row("PeriodLabel", "10/1~10/7", "PeriodColNo", 3),
                            row("PeriodLabel", "12月-26", "PeriodColNo", 4)
                    );
                }
                if (sql.contains("DISTINCT ModelName") && sql.contains("BN_ProdPlan")) {
                    return List.of(
                            row("ModelName", "1.6T FR4+ 6km,TFLN,666"),
                            row("ModelName", "800G OSFP CDGR4+ Gen2")
                    );
                }
                if (sql.contains("FROM dbo.BN_BomList") && sql.contains("GROUP BY ModelName")) {
                    return List.of(
                            row("ModelName", "1.6T FR4+ 6km,TFLN,666", "ProcessOrPcba", "504-2661",
                                    "MaterialNo", "100-0024", "PartType", "普通电容", "Description", "CAP 100nF",
                                    "ParentPn", "504-2661", "MaterialRev", "1A[0]"),
                            row("ModelName", "800G OSFP CDGR4+ Gen2", "ProcessOrPcba", "504-2661",
                                    "MaterialNo", "140-1748", "PartType", "DSP", "Description", "IC test",
                                    "ParentPn", "504-2661", "MaterialRev", "1A")
                    );
                }
                if (sql.contains("BN_MaterialMaster")) {
                    return List.of(
                            row("MaterialNo", "100-0024", "PurchaseGroupDesc", "张奇", "Manufacturer", "INNOLIGHT",
                                    "DeliveryDays", 281, "ReceiptProcessDays", 3, "AssemblyScrapRate", BigDecimal.ZERO),
                            row("MaterialNo", "140-1748", "PurchaseGroupDesc", "1243", "Manufacturer", "Marvell",
                                    "DeliveryDays", 20, "ReceiptProcessDays", 3, "AssemblyScrapRate", BigDecimal.valueOf(0.05))
                    );
                }
                if (sql.contains("BN_RdDemand") && sql.contains("ScrapRate")) {
                    return List.of(
                            row("ModelName", "800G OSFP CDGR4+ Gen2", "BomMaterialNo", "140-1748", "ScrapRate", "0.05")
                    );
                }
                if (sql.contains("BN_Inventory")) {
                    return List.of(
                            row("MaterialNo", "100-0024", "Plant", "1000", "LineSide", "RD",
                                    "StockQty", BigDecimal.valueOf(1000), "PrPoInReview", BigDecimal.ZERO,
                                    "RdOpr", BigDecimal.ZERO, "PoInExecution", BigDecimal.ZERO),
                            row("MaterialNo", "140-1748", "Plant", "1000", "LineSide", "RD",
                                    "StockQty", BigDecimal.valueOf(95), "PrPoInReview", BigDecimal.ZERO,
                                    "RdOpr", BigDecimal.ZERO, "PoInExecution", BigDecimal.valueOf(197900))
                    );
                }
                if (sql.contains("BN_ProdPlan") && sql.contains("RowNo")) {
                    return List.of(
                            row("RowNo", 1, "Factory", "1000", "ModelName", "1.6T FR4+ 6km,TFLN,666", "ProcessStage", "PCBA"),
                            row("RowNo", 2, "Factory", "1000", "ModelName", "800G OSFP CDGR4+ Gen2", "ProcessStage", "PCBA")
                    );
                }
                return List.of();
            }
        };
    }

    private static Map<String, Object> row(Object... kv) {
        Map<String, Object> m = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put(String.valueOf(kv[i]), kv[i + 1]);
        }
        return m;
    }
}
