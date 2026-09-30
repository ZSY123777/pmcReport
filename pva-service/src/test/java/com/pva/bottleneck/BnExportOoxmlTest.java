package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 导出 OOXML 自检：无共享从属公式、sheet XML 无非法空公式、可完整重读。
 */
class BnExportOoxmlTest {

    @Test
    void styledExportPassesOoxmlChecks() throws Exception {
        byte[] bytes = exportBytes();
        assertTrue(bytes.length > 5000, "export too small");
        assertEquals('P', bytes[0]);
        assertEquals('K', bytes[1]);

        scanWorksheetXml(bytes);
        assertThemeAndCalcPr(bytes);

        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            assertNoBrokenFormulas(wb);
            assertNoSharedFormulaSlaves(wb);
            Sheet summary = wb.getSheet(BnSummaryLayout.SHEET);
            assertTrue(summary.getLastRowNum() >= BnSummaryLayout.ROW_DATA_START,
                    "summary has no data rows");
            assertEquals("140-1748",
                    summary.getRow(BnSummaryLayout.ROW_DATA_START - 1)
                            .getCell(BnSummaryLayout.COL_PN - 1).getStringCellValue());
            String modelSheet = BnExcelRef.sheetNameForModel("800G OSFP CDGR4+ Gen2");
            Sheet model = wb.getSheet(modelSheet);
            assertTrue(model != null && model.getLastRowNum() >= BnOutLayout.ROW_DATA_START,
                    "model sheet empty: " + modelSheet);
            assertFalse(xmlHasConditionalFormatting(bytes),
                    "export should not use conditional formatting (styles via CellStyle)");
            assertPreModelGridBorders(summary);
            assertSummaryMergedColumnBorders(summary);
            assertModelBlockDetailRowGrid(model);
            assertSummaryModelColumnGrid(summary);
            assertSummaryRiskKindRow(summary, 2);
            assertSummaryRiskRemarkFormula(summary, 2);
            assertModelTailFormulas(model, 2);
        }
    }

    private static void assertModelTailFormulas(Sheet model, int weekCount) {
        int tailStart = BnOutLayout.tailStartCol(weekCount);
        int mainRow = BnOutLayout.ROW_DATA_START + BnOutLayout.GROUP_HDR_ROWS;
        org.apache.poi.ss.usermodel.Row row = model.getRow(mainRow - 1);
        assertTrue(row != null, "missing model main row");
        Cell gapDays = row.getCell(tailStart - 1);
        assertTrue(gapDays != null && gapDays.getCellType() == CellType.FORMULA,
                "gap days formula missing at col " + tailStart);
        assertTrue(gapDays.getCellFormula().contains("MIN(IF(")
                || gapDays.getCellFormula().contains("COUNTIF"), gapDays.getCellFormula());
        String gapFmt = gapDays.getCellStyle().getDataFormatString();
        assertTrue(gapFmt.contains("Red"), "gap days should use red negative format: " + gapFmt);
        Cell moq = row.getCell(tailStart);
        assertTrue(moq != null && moq.getCellType() == CellType.FORMULA, "MOQ formula missing");
        Cell replen = row.getCell(tailStart + 5);
        assertTrue(replen != null && replen.getCellType() == CellType.FORMULA, "replen formula missing");
        assertTrue(replen.getCellFormula().contains("IFS"), replen.getCellFormula());
        assertTrue(replen.getCellFormula().contains("\"ok\""), replen.getCellFormula());
        Cell ltRatio = row.getCell(tailStart + 7);
        assertTrue(ltRatio != null && ltRatio.getCellType() == CellType.FORMULA, "lt ratio formula missing");
        String fmt = ltRatio.getCellStyle().getDataFormatString();
        assertTrue(fmt.contains("0.00%") || fmt.contains("0.00\\%"),
                "lt ratio should use two-decimal percent format: " + fmt);
        Cell rdStk = row.getCell(BnOutLayout.COL_RD_STK - 1);
        assertTrue(rdStk != null && rdStk.getCellType() == CellType.NUMERIC, "RD stock should be numeric value");
    }

    private static byte[] exportBytes() throws Exception {
        BnTestExport.open();
        try (SXSSFWorkbook wb = new SXSSFWorkbook(200)) {
            BnExportStyles styles = BnExportStyles.create(wb);
            for (String name : BnSheetNames.rawSheets()) {
                wb.createSheet(name);
            }
            new BnIntegrateExporter(stubJdbc()).export(wb, styles, "tester");
            byte[] bytes = BnTestExport.finish(wb, 2);
            wb.dispose();
            return bytes;
        } finally {
            BnTestExport.close();
        }
    }

    private static void assertThemeAndCalcPr(byte[] zipBytes) throws Exception {
        boolean theme = false;
        boolean calcPr = false;
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (BnOfficeOpenXmlPackaging.THEME_ENTRY.equals(entry.getName())) {
                    theme = zis.readAllBytes().length > 100;
                }
                if ("xl/workbook.xml".equals(entry.getName())) {
                    String wb = new String(zis.readAllBytes(), StandardCharsets.UTF_8);
                    calcPr = wb.contains("calcMode=\"manual\"") && wb.contains("fullCalcOnLoad=\"0\"");
                }
            }
        }
        assertTrue(theme, "missing theme part");
        assertTrue(calcPr, "missing manual calcPr");
    }

    private static void scanWorksheetXml(byte[] zipBytes) throws Exception {
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                String name = entry.getName();
                if (!name.startsWith("xl/worksheets/sheet") || !name.endsWith(".xml")) {
                    continue;
                }
                byte[] buf = zis.readAllBytes();
                String xml = new String(buf, StandardCharsets.UTF_8);
                assertFalse(xml.contains("t=\"shared\""), "shared formula in " + name);
                assertFalse(xml.matches("(?s).*<f[^>]*si=\"\\d+\"[^>]*/>.*"),
                        "shared slave formula in " + name);
                assertFalse(xml.contains("<f/>"), "empty formula tag in " + name);
                assertFalse(xml.contains("<f></f>"), "empty formula body in " + name);
                assertFalse(hasFormulaCellWithCachedValue(xml),
                        "formula cell must not keep cached <v> in " + name);
                assertFalse(hasStaleA1OnlyDimension(xml, name),
                        "SXSSF dimension must cover used cells in " + name);
            }
        }
    }

    /** {@code dimension ref="A1"} 但 sheet 有数据时 Excel 会报内容损坏。 */
    private static boolean hasStaleA1OnlyDimension(String xml, String sheetPath) {
        if (!xml.contains("<c ")) {
            return false;
        }
        if (!xml.contains("<dimension ref=\"A1\"")) {
            return false;
        }
        int cStart = xml.indexOf("<c r=\"");
        if (cStart < 0) {
            return false;
        }
        String addr = xml.substring(cStart + 6, xml.indexOf('"', cStart + 6));
        return addr.length() > 2 || !addr.equals("A1");
    }

    private static boolean hasFormulaCellWithCachedValue(String xml) {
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

    private static void assertNoBrokenFormulas(Workbook wb) {
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            for (Row row : sheet) {
                if (row == null) {
                    continue;
                }
                for (Cell cell : row) {
                    if (cell == null || cell.getCellType() != CellType.FORMULA) {
                        continue;
                    }
                    String f = cell.getCellFormula();
                    assertFalse(f == null || f.isEmpty(),
                            "empty formula at " + sheet.getSheetName() + "!" + cell.getAddress().formatAsString());
                }
            }
        }
    }

    private static boolean xmlHasConditionalFormatting(byte[] zipBytes) throws Exception {
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                String name = entry.getName();
                if (name.startsWith("xl/worksheets/sheet") && name.endsWith(".xml")) {
                    String xml = new String(zis.readAllBytes(), StandardCharsets.UTF_8);
                    if (xml.contains("<conditionalFormatting")) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static void assertSummaryMergedColumnBorders(Sheet summary) {
        int blockFirst = BnSummaryLayout.ROW_DATA_START;
        for (int c = BnSummaryLayout.COL_TYPE; c <= BnSummaryLayout.COL_PO; c++) {
            Cell cell = summary.getRow(blockFirst - 1).getCell(c - 1);
            assertEquals(BorderStyle.THIN, cell.getCellStyle().getBorderRight(),
                    "merge col right border c=" + c);
        }
    }

    private static void assertPreModelGridBorders(Sheet summary) {
        int blockFirst = BnSummaryLayout.ROW_DATA_START;
        int blockEnd = BnSummaryLayout.orderGapAfterRow(blockFirst, 0, 1, 0);
        for (int r = blockFirst + 1; r < blockEnd; r++) {
            for (int c = BnSummaryLayout.COL_REMARK; c <= BnSummaryLayout.COL_MODEL_TYPE; c++) {
                Row row = summary.getRow(r - 1);
                if (row == null) {
                    continue;
                }
                Cell cell = row.getCell(c - 1);
                if (cell == null) {
                    continue;
                }
                assertEquals(BorderStyle.NONE, cell.getCellStyle().getBorderTop(),
                        "no inner top border r=" + r + " c=" + c);
                assertEquals(BorderStyle.NONE, cell.getCellStyle().getBorderBottom(),
                        "no inner bottom border r=" + r + " c=" + c);
                assertEquals(BorderStyle.THIN, cell.getCellStyle().getBorderLeft(),
                        "vertical left r=" + r + " c=" + c);
                assertEquals(BorderStyle.THIN, cell.getCellStyle().getBorderRight(),
                        "vertical right r=" + r + " c=" + c);
            }
        }
    }

    private static void assertModelBlockDetailRowGrid(Sheet model) {
        int baseRow = BnOutLayout.ROW_DATA_START + BnOutLayout.GROUP_HDR_ROWS;
        int midRow = baseRow + 1;
        Cell item = model.getRow(midRow - 1).getCell(BnOutLayout.COL_ITEM - 1);
        Cell week = model.getRow(midRow - 1).getCell(BnOutLayout.COL_WEEK_START - 1);
        assertEquals(BorderStyle.THIN, item.getCellStyle().getBorderTop(),
                "item col row grid top");
        assertEquals(BorderStyle.THIN, item.getCellStyle().getBorderBottom(),
                "item col row grid bottom");
        assertEquals(BorderStyle.THIN, week.getCellStyle().getBorderTop(),
                "week col row grid top");
        assertEquals(BorderStyle.THIN, week.getCellStyle().getBorderBottom(),
                "week col row grid bottom");
    }

    private static void assertSummaryRiskKindRow(Sheet summary, int weekCount) {
        org.apache.poi.ss.usermodel.Row kind = summary.getRow(BnSummaryLayout.ROW_RISK_KIND - 1);
        assertTrue(kind != null, "missing risk kind row");
        double k = kind.getCell(BnSummaryLayout.COL_WEEK_START - 1).getNumericCellValue();
        assertTrue(k >= 1 && k <= 3, "week col kind flag expected 1..3, got " + k);
    }

    private static void assertSummaryRiskRemarkFormula(Sheet summary, int weekCount) {
        int blockFirst = BnSummaryLayout.ROW_DATA_START;
        Cell remark = summary.getRow(blockFirst - 1).getCell(BnSummaryLayout.COL_REMARK - 1);
        assertTrue(remark != null && remark.getCellType() == CellType.STRING,
                "remark must be exported risk text");
        String text = remark.getStringCellValue();
        assertTrue(text.contains("风险"), "remark text: " + text);
    }

    private static void assertSummaryModelColumnGrid(Sheet summary) {
        int blockFirst = BnSummaryLayout.ROW_DATA_START;
        int midRow = blockFirst + 1;
        Cell model = summary.getRow(midRow - 1).getCell(BnSummaryLayout.COL_MODEL - 1);
        assertEquals(BorderStyle.THIN, model.getCellStyle().getBorderTop(),
                "model col inner horizontal");
        assertEquals(BorderStyle.THIN, model.getCellStyle().getBorderBottom(),
                "model col inner horizontal");
    }

    private static void assertNoSharedFormulaSlaves(Workbook wb) {
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            for (Row row : sheet) {
                if (row == null) {
                    continue;
                }
                for (Cell cell : row) {
                    if (cell == null || cell.getCellType() != CellType.FORMULA) {
                        continue;
                    }
                    if (!(cell instanceof XSSFCell)) {
                        continue;
                    }
                    XSSFCell xcell = (XSSFCell) cell;
                    org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCellFormula xf = xcell.getCTCell().getF();
                    assertFalse(xf != null && xf.isSetSi(),
                            "si at " + sheet.getSheetName() + "!" + cell.getAddress().formatAsString());
                    assertFalse(xf != null && xf.isSetT()
                            && xf.getT() == org.openxmlformats.schemas.spreadsheetml.x2006.main.STCellFormulaType.SHARED,
                            "shared type at " + sheet.getSheetName() + "!" + cell.getAddress().formatAsString());
                }
            }
        }
    }

    private static JdbcTemplate stubJdbc() {
        return new JdbcTemplate() {
            @Override
            public <T> T queryForObject(String sql, Class<T> requiredType, Object... args) {
                if (sql.contains("COUNT(1)")) {
                    return requiredType.cast(Integer.valueOf(1));
                }
                return requiredType.cast(Integer.valueOf(0));
            }

            @Override
            public List<Map<String, Object>> queryForList(String sql, Object... args) {
                if (sql.contains("BN_ProdPlan") && sql.contains("PeriodLabel")) {
                    return List.of(
                            row("PeriodLabel", "9/1~9/7", "PeriodColNo", 1),
                            row("PeriodLabel", "12月-26", "PeriodColNo", 2)
                    );
                }
                if (sql.contains("DISTINCT ModelName") && sql.contains("BN_ProdPlan")) {
                    return List.of(row("ModelName", "800G OSFP CDGR4+ Gen2"));
                }
                if (sql.contains("FROM dbo.BN_BomList") && sql.contains("GROUP BY ModelName")) {
                    return List.of(row(
                            "ModelName", "800G OSFP CDGR4+ Gen2",
                            "ProcessOrPcba", "504-2661",
                            "MaterialNo", "140-1748",
                            "PartType", "DSP",
                            "Description", "IC test",
                            "ParentPn", "504-2661",
                            "MaterialRev", "1A"
                    ));
                }
                if (sql.contains("BN_MaterialMaster")) {
                    return List.of(row(
                            "MaterialNo", "140-1748",
                            "PurchaseGroupDesc", "1243",
                            "Manufacturer", "Marvell",
                            "DeliveryDays", 20,
                            "ReceiptProcessDays", 3,
                            "AssemblyScrapRate", BigDecimal.valueOf(0.05)
                    ));
                }
                if (sql.contains("BN_RdDemand") && sql.contains("ScrapRate")) {
                    return List.of(row(
                            "ModelName", "800G OSFP CDGR4+ Gen2",
                            "BomMaterialNo", "140-1748",
                            "ScrapRate", "0.05"
                    ));
                }
                if (sql.contains("BN_InventoryBlock")) {
                    return List.of();
                }
                if (sql.contains("BN_Inventory")) {
                    return List.of(
                            row("MaterialNo", "140-1748", "Plant", "1000", "LineSide", "RD",
                                    "StockQty", BigDecimal.valueOf(95), "PrPoInReview", BigDecimal.ZERO,
                                    "RdOpr", BigDecimal.ZERO, "PoInExecution", BigDecimal.valueOf(197900)),
                            row("MaterialNo", "140-1748", "Plant", "2000", "LineSide", "MFG",
                                    "StockQty", BigDecimal.valueOf(5), "PrPoInReview", BigDecimal.ZERO,
                                    "RdOpr", BigDecimal.ZERO, "PoInExecution", BigDecimal.ZERO)
                    );
                }
                if (sql.contains("BN_ProdPlan") && sql.contains("RowNo")) {
                    return List.of(row(
                            "RowNo", 1,
                            "Factory", "1000",
                            "ModelName", "800G OSFP CDGR4+ Gen2",
                            "ProcessStage", "PCBA"
                    ));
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
