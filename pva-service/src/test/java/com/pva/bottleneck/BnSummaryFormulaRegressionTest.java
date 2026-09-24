package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 大替代组 + 其他机种 + 分机种 Sheet 周列公式不得被合并复制冲掉。 */
class BnSummaryFormulaRegressionTest {

    @BeforeEach
    void resetImportBatchCache() {
        BnTestImportBatchReset.clearCachedEnabledFlag();
    }

    @Test
    void altGroupWithOtherModelsKeepsSummaryAndModelWeekFormulas() throws Exception {
        byte[] bytes;
        BnTestExport.open();
        try (SXSSFWorkbook wb = new SXSSFWorkbook()) {
            BnExportStyles styles = BnExportStyles.create(wb);
            for (String name : BnSheetNames.rawSheets()) {
                wb.createSheet(name);
            }
            new BnIntegrateExporter(jdbc()).export(wb, styles, "tester");
            bytes = BnTestExport.finish(wb, 2);
            wb.dispose();
        } finally {
            BnTestExport.close();
        }

        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            Sheet summary = wb.getSheet(BnSummaryLayout.SHEET);
            assertNotNull(summary);
            int planCount = 1;
            int otherCount = 1;
            int otherBefore = BnSummaryLayout.otherSummaryBeforeRow(
                    BnSummaryLayout.ROW_DATA_START, 0, planCount, otherCount);
            int totalBefore = BnSummaryLayout.totalDemandBeforeRow(
                    BnSummaryLayout.ROW_DATA_START, 0, planCount, otherCount);
            int arrival = BnSummaryLayout.arrivalRow(
                    BnSummaryLayout.ROW_DATA_START, 0, planCount, otherCount);
            int gapBefore = BnSummaryLayout.totalGapBeforeRow(
                    BnSummaryLayout.ROW_DATA_START, 0, planCount, otherCount);

            assertFormulaContains(summary, otherBefore, BnSummaryLayout.COL_WEEK_START, "SUM");
            assertFormulaContains(summary, totalBefore, BnSummaryLayout.COL_WEEK_START, "SUMPRODUCT");
            assertFormulaContains(summary, arrival, BnSummaryLayout.COL_WEEK_START, "INDEX");
            assertFormulaContains(summary, gapBefore, BnSummaryLayout.COL_WEEK_START, "IFERROR");

            String modelSheet = BnExcelRef.sheetNameForModel("800G OSFP CDGR4+ Gen2");
            Sheet model = wb.getSheet(modelSheet);
            assertNotNull(model);
            int baseRow = BnOutLayout.ROW_DATA_START + BnOutLayout.GROUP_HDR_ROWS;
            int otherRow = baseRow + 1;
            assertFormulaContains(model, baseRow, BnOutLayout.COL_WEEK_START, "*");
            assertFormulaContains(model, otherRow, BnOutLayout.COL_WEEK_START, "SUMIFS");
        }
    }

    private static void assertFormulaContains(Sheet sheet, int row1, int col1, String fragment) {
        Cell cell = cellAt(sheet, row1, col1);
        assertNotNull(cell, "missing cell r=" + row1 + " c=" + col1);
        assertEquals(CellType.FORMULA, cell.getCellType(), "expected formula at r=" + row1 + " c=" + col1);
        String f = cell.getCellFormula();
        assertNotNull(f);
        assertTrue(f.toUpperCase().contains(fragment.toUpperCase()),
                "formula at r=" + row1 + " c=" + col1 + " missing " + fragment + ": " + f);
    }

    private static Cell cellAt(Sheet sheet, int row1, int col1) {
        Row row = sheet.getRow(row1 - 1);
        if (row == null) {
            return null;
        }
        return row.getCell(col1 - 1);
    }

    private static JdbcTemplate jdbc() {
        return new JdbcTemplate() {
            @Override
            public <T> T queryForObject(String sql, Class<T> requiredType, Object... args) {
                if (sql.contains("sys.columns") || sql.contains("BN_ImportActive")) {
                    return requiredType.cast(Integer.valueOf(0));
                }
                if (sql.contains("INFORMATION_SCHEMA.TABLES")) {
                    return requiredType.cast(Integer.valueOf(1));
                }
                if (sql.contains("COUNT(1)")) {
                    return requiredType.cast(Integer.valueOf(1));
                }
                return requiredType.cast(Integer.valueOf(0));
            }

            @Override
            public List<Map<String, Object>> queryForList(String sql, Object... args) {
                if (sql.contains("BN_AltGroup")) {
                    return List.of(
                            row("BomMaterialNo", "140-1694", "AltGroup", "G1"),
                            row("BomMaterialNo", "140-1473", "AltGroup", "G1"),
                            row("BomMaterialNo", "140-1319", "AltGroup", "G1"));
                }
                if (sql.contains("BN_DemandSummary")) {
                    return List.of(
                            row("ModelName", "800G OSFP CDGR4+ Gen2", "BomMaterialNo", "140-1319",
                                    "VersionRev", "1A", "PeriodGroup", BnDemandSummaryValues.GROUP_OPTICAL_DP,
                                    "PeriodLabel", "9/1~9/7", "QtyValue", 100),
                            row("ModelName", "800G OSFP CDGR4+ Gen2", "BomMaterialNo", "140-1319",
                                    "VersionRev", "1A", "PeriodGroup", BnDemandSummaryValues.GROUP_BN_ALLOC,
                                    "PeriodLabel", "9/1~9/7", "QtyValue", 80),
                            row("ModelName", "RD-Other-Model", "BomMaterialNo", "140-1319",
                                    "VersionRev", "1A", "PeriodGroup", BnDemandSummaryValues.GROUP_OPTICAL_DP,
                                    "PeriodLabel", "9/1~9/7", "QtyValue", 40),
                            row("ModelName", "RD-Other-Model", "BomMaterialNo", "140-1319",
                                    "VersionRev", "1A", "PeriodGroup", BnDemandSummaryValues.GROUP_BN_ALLOC,
                                    "PeriodLabel", "9/1~9/7", "QtyValue", 25));
                }
                if (sql.contains("BN_ProdPlan") && sql.contains("PeriodLabel")) {
                    return List.of(row("PeriodLabel", "9/1~9/7", "PeriodColNo", 1));
                }
                if (sql.contains("DISTINCT ModelName") && sql.contains("BN_ProdPlan")) {
                    return List.of(row("ModelName", "800G OSFP CDGR4+ Gen2"));
                }
                if (sql.contains("BN_BomList")) {
                    return List.of(row(
                            "ModelName", "800G OSFP CDGR4+ Gen2",
                            "ProcessOrPcba", "504-2661",
                            "MaterialNo", "140-1319",
                            "PartType", "DSP",
                            "Description", "IC test",
                            "ParentPn", "504-2661",
                            "VersionRev", "1A",
                            "Supplier", "BomVendor",
                            "Qty", BigDecimal.ONE));
                }
                if (sql.contains("BN_MaterialMaster")) {
                    return List.of(
                            row("MaterialNo", "140-1319", "PurchaseGroupDesc", "1243",
                                    "Manufacturer", "M1", "DeliveryDays", 20, "ReceiptProcessDays", 3,
                                    "AssemblyScrapRate", BigDecimal.valueOf(0.05)),
                            row("MaterialNo", "140-1473", "PurchaseGroupDesc", "1243",
                                    "Manufacturer", "M2", "DeliveryDays", 20, "ReceiptProcessDays", 3,
                                    "AssemblyScrapRate", BigDecimal.valueOf(0.05)),
                            row("MaterialNo", "140-1694", "PurchaseGroupDesc", "1243",
                                    "Manufacturer", "M3", "DeliveryDays", 20, "ReceiptProcessDays", 3,
                                    "AssemblyScrapRate", BigDecimal.valueOf(0.05)));
                }
                if (sql.contains("BN_RdDemand") && sql.contains("ScrapRate")) {
                    return List.of(row("ModelName", "800G OSFP CDGR4+ Gen2", "BomMaterialNo", "140-1319",
                            "ScrapRate", "0.05"));
                }
                if (sql.contains("BN_Inventory")) {
                    return List.of(
                            row("MaterialNo", "140-1319", "Plant", "1000", "LineSide", "RD",
                                    "StockQty", BigDecimal.valueOf(40), "PrPoInReview", BigDecimal.ZERO,
                                    "RdOpr", BigDecimal.ZERO, "PoInExecution", BigDecimal.ZERO),
                            row("MaterialNo", "140-1473", "Plant", "1000", "LineSide", "RD",
                                    "StockQty", BigDecimal.valueOf(25), "PrPoInReview", BigDecimal.ZERO,
                                    "RdOpr", BigDecimal.ZERO, "PoInExecution", BigDecimal.ZERO),
                            row("MaterialNo", "140-1694", "Plant", "1000", "LineSide", "RD",
                                    "StockQty", BigDecimal.valueOf(15), "PrPoInReview", BigDecimal.ZERO,
                                    "RdOpr", BigDecimal.ZERO, "PoInExecution", BigDecimal.ZERO));
                }
                if (sql.contains("BN_ProdPlan") && sql.contains("RowNo")) {
                    return List.of(row("RowNo", 1, "Factory", "1000", "ModelName", "800G OSFP CDGR4+ Gen2",
                            "ProcessStage", "PCBA", "QtyValue", 10));
                }
                if (sql.contains("BN_ProdPlan") && sql.contains("PeriodLabel") && sql.contains("QtyValue")) {
                    return List.of(row("RowNo", 1, "PeriodLabel", "9/1~9/7", "QtyValue", 10));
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
