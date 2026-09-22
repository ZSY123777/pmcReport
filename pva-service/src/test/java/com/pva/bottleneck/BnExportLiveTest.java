package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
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
 * 本地导出自检：模拟多机种 + IFS/AGGREGATE 尾部公式，写出 xlsx 并扫描 OOXML。
 */
class BnExportLiveTest {

    @Test
    void exportWritesValidModelSheetFormulas() throws Exception {
        byte[] bytes = exportBytes();
        Path out = Path.of(System.getProperty("user.dir"), "target", "bn-export-live-test.xlsx");
        Files.createDirectories(out.getParent());
        Files.write(out, bytes);
        assertTrue(bytes.length > 20_000, "export too small: " + bytes.length);

        scanWorksheetXml(bytes);

        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            assertTrue(wb.getNumberOfSheets() >= 11, "sheet count");
            Sheet summary = wb.getSheet(BnSummaryLayout.SHEET);
            assertNotNull(summary);
            Row summaryData = summary.getRow(BnSummaryLayout.ROW_DATA_START - 1);
            assertNotNull(summaryData, "summary data row missing");
            Cell pn = summaryData.getCell(BnSummaryLayout.COL_PN - 1);
            assertNotNull(pn, "summary PN missing");
            assertEquals("100-0024", pn.getStringCellValue());

            int gapRow = BnSummaryLayout.totalGapBeforeRow(BnSummaryLayout.ROW_DATA_START, 1);
            Cell remark = summary.getRow(gapRow - 1).getCell(BnSummaryLayout.COL_REMARK - 1);
            assertEquals(org.apache.poi.ss.usermodel.BorderStyle.THIN, remark.getCellStyle().getBorderBottom());

            String modelSheet = BnExcelRef.sheetNameForModel("1.6T FR4+ 6km,TFLN,666");
            Sheet model = wb.getSheet(modelSheet);
            assertNotNull(model, "missing model sheet: " + modelSheet);
            Cell modelPn = model.getRow(BnOutLayout.ROW_DATA_START - 1)
                    .getCell(BnOutLayout.COL_PN - 1);
            assertNotNull(modelPn, "model PN missing");
            assertEquals("100-0024", modelPn.getStringCellValue());

            int prodRow = findRowByLabel(model, "投产缺口");
            assertTrue(prodRow > 0, "missing 投产缺口 row");
            Cell gapCell = model.getRow(prodRow - 1).getCell(BnOutLayout.COL_WEEK_START - 1);
            assertEquals(CellType.FORMULA, gapCell.getCellType());
            String fmt = gapCell.getCellStyle().getDataFormatString();
            assertTrue(fmt.contains("Red"), "gap row should use red negative format: " + fmt);

            int formulaCount = 0;
            for (Row row : model) {
                if (row == null) {
                    continue;
                }
                for (Cell cell : row) {
                    if (cell != null && cell.getCellType() == CellType.FORMULA) {
                        formulaCount++;
                        assertFalse(cell.getCellFormula().contains("@"), "formula has @: " + cell.getAddress());
                    }
                }
            }
            assertTrue(formulaCount >= 10, "model sheet formulas: " + formulaCount);

            int tailStart = BnOutLayout.tailStartCol(4);
            Row daysRow = model.getRow(BnOutLayout.ROW_LT_DAYS - 1);
            Cell daysCell = daysRow.getCell(BnOutLayout.COL_WEEK_START - 1);
            assertEquals(CellType.FORMULA, daysCell.getCellType(), "model days row");
            assertTrue(daysCell.getCellFormula().contains("LET("));

            Cell gapDays = model.getRow(BnOutLayout.ROW_DATA_START - 1).getCell(tailStart - 1);
            assertEquals(CellType.FORMULA, gapDays.getCellType(), "缺料天数");
            assertTrue(gapDays.getCellFormula().contains("AGGREGATE")
                    || gapDays.getCellFormula().contains("COUNTIF"));

            Cell projLt = model.getRow(BnOutLayout.ROW_DATA_START - 1).getCell(tailStart + 1);
            assertEquals(CellType.FORMULA, projLt.getCellType(), "项目需求 L/T");
            Cell totalLt = model.getRow(BnOutLayout.ROW_DATA_START - 1).getCell(tailStart + 2);
            assertEquals(CellType.FORMULA, totalLt.getCellType(), "总需求 L/T");
        }
    }

    private static byte[] exportBytes() throws Exception {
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

    private static int findRowByLabel(Sheet sheet, String label) {
        for (Row row : sheet) {
            if (row == null) {
                continue;
            }
            Cell cell = row.getCell(BnOutLayout.COL_ITEM - 1);
            if (cell != null && cell.getCellType() == CellType.STRING && label.equals(cell.getStringCellValue())) {
                return row.getRowNum() + 1;
            }
        }
        return -1;
    }

    private static void scanWorksheetXml(byte[] zipBytes) throws Exception {
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                String name = entry.getName();
                if (!name.startsWith("xl/worksheets/sheet") || !name.endsWith(".xml")) {
                    continue;
                }
                String xml = new String(zis.readAllBytes(), StandardCharsets.UTF_8);
                assertFalse(xml.contains("t=\"shared\""), "shared formula in " + name);
                assertFalse(xml.contains("<f/>"), "empty formula in " + name);
                assertFalse(xml.contains("<f></f>"), "empty formula body in " + name);
                assertFalse(xml.contains("@AGGREGATE"), "@AGGREGATE in " + name);
                if (name.compareTo("xl/worksheets/sheet10.xml") >= 0
                        && name.compareTo("xl/worksheets/sheet20.xml") <= 0) {
                    assertTrue(xml.contains("_xlfn.IFS") || !xml.contains("IFS("),
                            "IFS must use _xlfn prefix in " + name);
                    assertTrue(xml.contains("<f"), "expected formulas in " + name);
                }
            }
        }
        assertFalse(BnZipXlsxFinisher.containsCalcChain(zipBytes));
    }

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
