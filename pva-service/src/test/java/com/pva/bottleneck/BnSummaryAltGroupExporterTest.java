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

class BnSummaryAltGroupExporterTest {

    @BeforeEach
    void resetImportBatchCache() {
        BnTestImportBatchReset.clearCachedEnabledFlag();
    }

    @Test
    void summaryKeepsDistinctAltGroupPnsOnHeaderRows() throws Exception {
        byte[] bytes;
        BnTestExport.open();
        try (SXSSFWorkbook wb = new SXSSFWorkbook()) {
            BnExportStyles styles = BnExportStyles.create(wb);
            for (String name : BnSheetNames.rawSheets()) {
                wb.createSheet(name);
            }
            JdbcTemplate jdbc = altGroupJdbc();
            BnExportContext ctx = BnExportContext.load(jdbc, "tester");
            BnIntegrateValues values = BnIntegrateValues.load(jdbc, "tester");
            BnDemandSummaryValues demandSummary = BnDemandSummaryValues.load(jdbc);
            BnPeriodQtyValues periodQty = BnPeriodQtyValues.load(jdbc, "tester");
            new BnSummaryExporter().export(wb, ctx, values, demandSummary, periodQty);
            bytes = BnTestExport.finish(wb, 2);
            wb.dispose();
        } finally {
            BnTestExport.close();
        }

        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            Sheet summary = wb.getSheet(BnSummaryLayout.SHEET);
            assertNotNull(summary);
            int blockFirst = BnSummaryLayout.ROW_DATA_START;
            int modelBefore = BnSummaryLayout.modelStartRow(blockFirst, 0, 0);
            int modelAfter = modelBefore + 1;
            int arrival = BnSummaryLayout.arrivalRow(blockFirst, 0, 1, 0);
            assertEquals("140-1319", cellText(summary, modelBefore, BnSummaryLayout.COL_PN));
            assertEquals("140-1473", cellText(summary, modelAfter, BnSummaryLayout.COL_PN));
            assertEquals("140-1694", cellText(summary, arrival, BnSummaryLayout.COL_PN));
            assertEquals(40.0, cellNum(summary, modelBefore, BnSummaryLayout.COL_STK), 0.001);
            assertEquals(25.0, cellNum(summary, modelAfter, BnSummaryLayout.COL_STK), 0.001);
            assertEquals(15.0, cellNum(summary, arrival, BnSummaryLayout.COL_STK), 0.001);
            assertEquals(BnSummaryLayout.blockSize(1, 0, 0),
                    BnSummaryLayout.blockSize(1, 0));
            assertEquals("800G OSFP CDGR4+ Gen2",
                    cellText(summary, modelBefore, BnSummaryLayout.COL_MODEL));
            assertEquals(79.0, summary.getRow(blockFirst - 1).getCell(BnSummaryLayout.COL_STK - 1).getNumericCellValue(),
                    0.001);

            String modelSheet = BnExcelRef.sheetNameForModel("800G OSFP CDGR4+ Gen2");
            org.apache.poi.ss.usermodel.Sheet model = wb.getSheet(modelSheet);
            int mainRow = BnOutLayout.ROW_DATA_START + BnOutLayout.GROUP_HDR_ROWS;
            assertEquals(79.0, model.getRow(mainRow - 1).getCell(BnOutLayout.COL_RD_STK - 1).getNumericCellValue(),
                    0.001);
        }
    }

    static double cellNum(Sheet sheet, int row1, int col1) {
        Row row = sheet.getRow(row1 - 1);
        if (row == null) {
            return 0;
        }
        Cell cell = row.getCell(col1 - 1);
        if (cell == null) {
            return 0;
        }
        return cell.getNumericCellValue();
    }

    static String cellText(Sheet sheet, int row1, int col1) {
        Row row = sheet.getRow(row1 - 1);
        if (row == null) {
            return "";
        }
        Cell cell = row.getCell(col1 - 1);
        if (cell == null || cell.getCellType() == CellType.BLANK) {
            return "";
        }
        if (cell.getCellType() == CellType.STRING) {
            return cell.getStringCellValue();
        }
        return cell.toString();
    }

    private static JdbcTemplate altGroupJdbc() {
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
                                    "PeriodLabel", "9/1~9/7", "QtyValue", 80));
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
                            "Supplier", "BomVendor"));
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
                if (sql.contains("BN_InventoryBlock")) {
                    return List.of(row("MaterialNo", "140-1319", "Plant", "1000", "Qty", BigDecimal.ONE,
                            "IsBlocked", "是"));
                }
                if (sql.contains("BN_ProdPlan") && sql.contains("RowNo")) {
                    return List.of(row("RowNo", 1, "Factory", "1000", "ModelName", "800G OSFP CDGR4+ Gen2",
                            "ProcessStage", "PCBA"));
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
