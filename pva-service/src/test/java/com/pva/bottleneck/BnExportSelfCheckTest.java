package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 导出自检：模拟多周/多机种，写出 xlsx 并校验用户反馈的关键点。
 */
class BnExportSelfCheckTest {

    @Test
    void exportSelfCheckWritesValidWorkbook() throws Exception {
        BnTestImportBatchReset.clearCachedEnabledFlag();
        BnExportPrefetch.setSyncPrefetch(true);
        long t0 = System.nanoTime();
        byte[] bytes;
        try {
            bytes = new BottleneckStyledExporter(stubJdbc()).export("self-check");
        } finally {
            BnExportPrefetch.setSyncPrefetch(false);
        }
        long ms = (System.nanoTime() - t0) / 1_000_000L;

        Path out = Path.of("target", "bn-self-check.xlsx");
        Files.createDirectories(out.getParent());
        Files.write(out, bytes);
        assertTrue(bytes.length > 30_000, "export too small: " + bytes.length);
        assertFalse(BnZipXlsxFinisher.containsCalcChain(bytes));

        scanOoxml(bytes);

        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            Sheet summary = wb.getSheet(BnSummaryLayout.SHEET);
            assertNotNull(summary);

            Row daysRow = summary.getRow(BnSummaryLayout.ROW_DAYS - 1);
            Cell daysCell = daysRow.getCell(BnSummaryLayout.COL_WEEK_START - 1);
            assertEquals(CellType.FORMULA, daysCell.getCellType(), "summary days must be formula");
            assertTrue(daysCell.getCellFormula().contains("LET("));

            int planCount = 1;
            int otherCount = 1;
            int detailStart = BnSummaryLayout.otherDetailStartRow(
                    BnSummaryLayout.ROW_DATA_START, 0, planCount, otherCount);
            int otherBefore = BnSummaryLayout.otherSummaryBeforeRow(
                    BnSummaryLayout.ROW_DATA_START, 0, planCount, otherCount);
            assertTrue(otherBefore > detailStart + 1, "other summary below details");
            assertEquals("RD-Other-Model",
                    summary.getRow(detailStart - 1).getCell(BnSummaryLayout.COL_MODEL - 1).getStringCellValue());
            assertEquals("其他机种",
                    summary.getRow(otherBefore - 1).getCell(BnSummaryLayout.COL_MODEL - 1).getStringCellValue());

            int totalBefore = BnSummaryLayout.totalDemandBeforeRow(
                    BnSummaryLayout.ROW_DATA_START, 0, planCount, otherCount);
            Cell totalF = summary.getRow(totalBefore - 1).getCell(BnSummaryLayout.COL_WEEK_START - 1);
            assertEquals(CellType.FORMULA, totalF.getCellType());
            String totalFormula = totalF.getCellFormula();
            assertTrue(totalFormula.contains("SUMPRODUCT"), totalFormula);
            assertFalse(totalFormula.contains(
                            BnExcelRef.colLetter(BnSummaryLayout.COL_QTY) + BnSummaryLayout.ROW_DATA_START + ":"),
                    "total demand must not multiply 用量: " + totalFormula);
            int demandEnd = BnSummaryLayout.totalDemandModelEndRow(
                    BnSummaryLayout.ROW_DATA_START, 0, planCount, otherCount);
            assertTrue(totalFormula.contains("S" + BnSummaryLayout.ROW_DATA_START + ":S" + demandEnd),
                    totalFormula);
            assertFalse(totalFormula.contains("S" + otherBefore + ":S" + (otherBefore + 1)),
                    "exclude other summary from total: " + totalFormula);

            Cell usage = summary.getRow(BnSummaryLayout.ROW_DATA_START - 1)
                    .getCell(BnSummaryLayout.COL_QTY - 1);
            assertEquals(CellType.NUMERIC, usage.getCellType());
            assertEquals(0.0, usage.getNumericCellValue(), 0.001);

            String modelSheet = BnExcelRef.sheetNameForModel("1.6T FR4+ 6km,TFLN,666");
            Sheet model = wb.getSheet(modelSheet);
            assertNotNull(model);

            Cell modelDays = model.getRow(BnOutLayout.ROW_LT_DAYS - 1)
                    .getCell(BnOutLayout.COL_WEEK_START - 1);
            assertEquals(CellType.FORMULA, modelDays.getCellType());
            assertTrue(modelDays.getCellFormula().contains("LET("));

            int tailStart = BnOutLayout.tailStartCol(29);
            int mainRow = BnOutLayout.ROW_DATA_START + BnOutLayout.GROUP_HDR_ROWS;
            Row main = model.getRow(mainRow - 1);
            assertEquals(CellType.FORMULA, main.getCell(tailStart - 1).getCellType(), "缺料天数");
            assertEquals(CellType.FORMULA, main.getCell(tailStart + 1).getCellType(), "项目需求 L/T");
            assertEquals(CellType.FORMULA, main.getCell(tailStart + 2).getCellType(), "总需求 L/T");
            String gapF = main.getCell(tailStart - 1).getCellFormula();
            assertTrue(gapF.contains("AGGREGATE") || gapF.contains("COUNTIF"), gapF);
        }
        System.out.println("BnExportSelfCheck export ms=" + ms + " size=" + bytes.length
                + " path=" + out.toAbsolutePath());
        assertTrue(ms < 120_000, "export too slow: " + ms + "ms");
    }

    private static void scanOoxml(byte[] zipBytes) throws Exception {
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (!entry.getName().startsWith("xl/worksheets/sheet") || !entry.getName().endsWith(".xml")) {
                    continue;
                }
                String xml = new String(zis.readAllBytes(), StandardCharsets.UTF_8);
                assertFalse(xml.contains("t=\"shared\""), "shared formula in " + entry.getName());
                assertFalse(xml.contains("<f/>"), "empty f in " + entry.getName());
                if (!"xl/worksheets/sheet2.xml".equals(entry.getName())) {
                    assertFalse(hasFormulaWithValue(xml), "v+f in " + entry.getName());
                }
            }
        }
    }

    private static boolean hasFormulaWithValue(String xml) {
        int i = 0;
        while (i < xml.length()) {
            int cStart = xml.indexOf("<c ", i);
            if (cStart < 0) {
                break;
            }
            int cEnd = xml.indexOf("</c>", cStart);
            if (cEnd < 0) {
                break;
            }
            String block = xml.substring(cStart, cEnd + 4);
            if (block.contains("<f") && block.contains("<v")) {
                return true;
            }
            i = cEnd + 4;
        }
        return false;
    }

    private static JdbcTemplate stubJdbc() {
        List<String> weekLabels = new ArrayList<>();
        for (int w = 1; w <= 29; w++) {
            weekLabels.add("9/" + w + "~9/" + (w + 6));
        }
        return new JdbcTemplate() {
            @Override
            public <T> T queryForObject(String sql, Class<T> requiredType) {
                return queryForObject(sql, requiredType, new Object[0]);
            }

            @Override
            public <T> T queryForObject(String sql, Class<T> requiredType, Object... args) {
                if (sql.contains("INFORMATION_SCHEMA.TABLES")) {
                    return requiredType.cast(1);
                }
                if (sql.contains("COUNT(1)")) {
                    return requiredType.cast(3);
                }
                return requiredType.cast(0);
            }

            @Override
            public List<Map<String, Object>> queryForList(String sql) {
                return queryForList(sql, new Object[0]);
            }

            @Override
            public List<Map<String, Object>> queryForList(String sql, Object... args) {
                if (sql.contains("BN_DemandSummary_Column")) {
                    List<Map<String, Object>> cols = new ArrayList<>();
                    cols.add(row("PeriodColNo", 1, "PeriodGroup", BnDemandSummaryValues.GROUP_OPTICAL_DP,
                            "PeriodLabel", "9/1~9/7", "ColKind", "WEEK"));
                    cols.add(row("PeriodColNo", 2, "PeriodGroup", BnDemandSummaryValues.GROUP_BN_ALLOC,
                            "PeriodLabel", "9/1~9/7", "ColKind", "WEEK"));
                    return cols;
                }
                if (sql.contains("BN_DemandSummary")) {
                    List<Map<String, Object>> rows = new ArrayList<>();
                    rows.add(row("ModelName", "1.6T FR4+ 6km,TFLN,666", "BomMaterialNo", "100-0024",
                            "VersionRev", "1A", "PeriodGroup", BnDemandSummaryValues.GROUP_OPTICAL_DP,
                            "PeriodLabel", "9/1~9/7", "QtyValue", 0));
                    rows.add(row("ModelName", "1.6T FR4+ 6km,TFLN,666", "BomMaterialNo", "100-0024",
                            "VersionRev", "1A", "PeriodGroup", BnDemandSummaryValues.GROUP_BN_ALLOC,
                            "PeriodLabel", "9/1~9/7", "QtyValue", 0));
                    rows.add(row("ModelName", "Other-High-Demand", "BomMaterialNo", "100-0024",
                            "VersionRev", "1A", "PeriodGroup", BnDemandSummaryValues.GROUP_OPTICAL_DP,
                            "PeriodLabel", "9/1~9/7", "QtyValue", 500000));
                    rows.add(row("ModelName", "Other-High-Demand", "BomMaterialNo", "100-0024",
                            "VersionRev", "1A", "PeriodGroup", BnDemandSummaryValues.GROUP_BN_ALLOC,
                            "PeriodLabel", "9/1~9/7", "QtyValue", 400000));
                    return rows;
                }
                if (sql.contains("BN_ProdPlan") && sql.contains("PeriodLabel")) {
                    List<Map<String, Object>> rows = new ArrayList<>();
                    int col = 1;
                    for (String label : weekLabels) {
                        rows.add(row("PeriodLabel", label, "PeriodColNo", col++));
                    }
                    return rows;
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
                                    "MaterialNo", "100-0024", "PartType", "电容", "Description", "CAP",
                                    "ParentPn", "504-2661", "MaterialRev", "1A"),
                            row("ModelName", "800G OSFP CDGR4+ Gen2", "ProcessOrPcba", "504-2661",
                                    "MaterialNo", "140-1748", "PartType", "DSP", "Description", "IC",
                                    "ParentPn", "504-2661", "MaterialRev", "1A")
                    );
                }
                if (sql.contains("BN_MaterialMaster")) {
                    return List.of(
                            row("MaterialNo", "100-0024", "PurchaseGroupDesc", "buyer", "Manufacturer", "MFG",
                                    "DeliveryDays", 30, "ReceiptProcessDays", 3, "AssemblyScrapRate", BigDecimal.ZERO,
                                    "MinOrderQty", 1000),
                            row("MaterialNo", "140-1748", "PurchaseGroupDesc", "buyer", "Manufacturer", "MFG",
                                    "DeliveryDays", 20, "ReceiptProcessDays", 3, "AssemblyScrapRate", BigDecimal.valueOf(0.05),
                                    "MinOrderQty", 500)
                    );
                }
                if (sql.contains("BN_RdDemand") && sql.contains("ScrapRate")) {
                    return List.of(row("RowNo", 1, "ModelName", "1.6T FR4+ 6km,TFLN,666",
                            "ProjectCode", "", "ProcessOrPcba", "", "PcbaEvbVer", "", "TopPn", "", "ParentPn", "",
                            "BomMaterialNo", "100-0024", "VersionRev", "1A", "OwnerName", "", "PartType", "",
                            "Description", "", "QtyBom", BigDecimal.ONE, "ScrapRate", "0", "Supplier", "",
                            "Remark", "", "AltGroup", "", "Priority", 1, "MaterialPhase", "", "AltGroupLarge", ""));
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
                if (sql.contains("BN_ArrivalPlan")) {
                    return List.of(row("RowNo", 1, "MaterialNo", "100-0024", "PeriodLabel", "9/1~9/7", "QtyValue", 100));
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
