package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BnSummaryExporterTest {

    @Test
    void exportSummarySheetWithBlockFormulasAndMonthHeader() throws Exception {
        byte[] bytes;
        BnTestExport.open();
        try (SXSSFWorkbook wb = new SXSSFWorkbook()) {
            BnExportStyles styles = BnExportStyles.create(wb);
            for (String name : BnSheetNames.rawSheets()) {
                wb.createSheet(name);
            }
            new BnIntegrateExporter(stubJdbc()).export(wb, styles, "tester");
            bytes = BnTestExport.finish(wb, 2);
            wb.dispose();
        } finally {
            BnTestExport.close();
        }

        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            Sheet summary = wb.getSheet(BnSummaryLayout.SHEET);
            assertNotNull(summary, "missing 需求汇总");
            Sheet risk = wb.getSheet(BnSummaryLayout.SHEET_RISK);
            assertNotNull(risk, "missing 瓶颈汇总");
            assertEquals(9, wb.getSheetIndex(BnSummaryLayout.SHEET));
            assertEquals(10, wb.getSheetIndex(BnSummaryLayout.SHEET_RISK));

            Row hdr = summary.getRow(BnSummaryLayout.ROW_HDR - 1);
            Cell monthCell = hdr.getCell(BnSummaryLayout.COL_WEEK_START);
            assertEquals(CellType.NUMERIC, monthCell.getCellType());
            assertTrue(DateUtil.isCellDateFormatted(monthCell));
            assertEquals(LocalDate.of(2026, 12, 1), monthCell.getLocalDateTimeCellValue().toLocalDate());

            Row legend = summary.getRow(BnSummaryLayout.ROW_RISK_LEGEND_START - 1);
            assertEquals("类型", legend.getCell(BnSummaryLayout.COL_REMARK - 1).getStringCellValue());
            assertEquals("规则", legend.getCell(BnSummaryLayout.COL_MODEL_TYPE - 1).getStringCellValue());
            assertEquals("划分原则", legend.getCell(BnSummaryLayout.COL_MODEL - 1).getStringCellValue());

            Row first = summary.getRow(BnSummaryLayout.ROW_DATA_START - 1);
            assertEquals("140-1748", first.getCell(BnSummaryLayout.COL_PN - 1).getStringCellValue());
            assertEquals("BomVendor", first.getCell(BnSummaryLayout.COL_SUPP - 1).getStringCellValue());
            assertEquals("分配前", first.getCell(BnSummaryLayout.COL_ROW_TYPE - 1).getStringCellValue());
            Cell weekBefore = first.getCell(BnSummaryLayout.COL_WEEK_START - 1);
            assertEquals(CellType.NUMERIC, weekBefore.getCellType());
            assertEquals(150.0, weekBefore.getNumericCellValue(), 0.001);
            int modelAfter = BnSummaryLayout.ROW_DATA_START + 1;
            Cell weekAfter = summary.getRow(modelAfter - 1).getCell(BnSummaryLayout.COL_WEEK_START - 1);
            assertEquals(CellType.NUMERIC, weekAfter.getCellType());
            assertEquals(90.0, weekAfter.getNumericCellValue(), 0.001);
            Cell over = first.getCell(BnSummaryLayout.COL_OVER - 1);
            assertEquals(CellType.NUMERIC, over.getCellType());
            assertEquals(0.05, over.getNumericCellValue(), 0.001);

            int planCount = 1;
            int otherCount = 1;
            int detailStart = BnSummaryLayout.otherDetailStartRow(
                    BnSummaryLayout.ROW_DATA_START, 0, planCount, otherCount);
            Cell detailModel = summary.getRow(detailStart - 1).getCell(BnSummaryLayout.COL_MODEL - 1);
            assertEquals("RD-Other-Model", detailModel.getStringCellValue());
            assertTrue(summary.getRow(detailStart - 1).getOutlineLevel() > 0);

            int otherBefore = BnSummaryLayout.otherSummaryBeforeRow(
                    BnSummaryLayout.ROW_DATA_START, 0, planCount, otherCount);
            assertTrue(otherBefore > detailStart + 1, "summary row must be below other-model details");
            Cell otherLabel = summary.getRow(otherBefore - 1).getCell(BnSummaryLayout.COL_MODEL - 1);
            assertEquals("其他机种", otherLabel.getStringCellValue());
            Cell otherWeek = summary.getRow(otherBefore - 1).getCell(BnSummaryLayout.COL_WEEK_START - 1);
            assertEquals(CellType.FORMULA, otherWeek.getCellType());
            assertTrue(otherWeek.getCellFormula().contains("SUM("));

            int totalBefore = BnSummaryLayout.totalDemandBeforeRow(
                    BnSummaryLayout.ROW_DATA_START, 0, planCount, otherCount);
            Cell totalFormula = summary.getRow(totalBefore - 1).getCell(BnSummaryLayout.COL_WEEK_START - 1);
            assertEquals(CellType.FORMULA, totalFormula.getCellType());
            String totalF = totalFormula.getCellFormula();
            assertTrue(totalF.contains("SUMPRODUCT"), totalF);
            assertFalse(totalF.contains("N(T"), "N() on week range zeros total demand: " + totalF);
            assertTrue(totalF.contains("*(1+"), totalF);
            String usageCol = BnExcelRef.colLetter(BnSummaryLayout.COL_QTY);
            assertFalse(totalF.contains(usageCol + BnSummaryLayout.modelStartRow(BnSummaryLayout.ROW_DATA_START, 0, 0)
                            + ":" + usageCol),
                    "total demand must not multiply 用量列: " + totalF);
            int demandEnd = BnSummaryLayout.totalDemandModelEndRow(
                    BnSummaryLayout.ROW_DATA_START, 0, planCount, otherCount);
            int otherSummary = BnSummaryLayout.otherSummaryBeforeRow(
                    BnSummaryLayout.ROW_DATA_START, 0, planCount, otherCount);
            assertTrue(totalF.contains("S" + BnSummaryLayout.modelStartRow(BnSummaryLayout.ROW_DATA_START, 0, 0)
                    + ":S" + demandEnd), "total demand rows: " + totalF);
            assertFalse(totalF.contains("S" + otherSummary + ":S" + (otherSummary + 1)),
                    "total demand must exclude 其他机种 summary: " + totalF);

            int arrival = BnSummaryLayout.arrivalRow(BnSummaryLayout.ROW_DATA_START, 0, planCount, otherCount);
            Cell arrValue = summary.getRow(arrival - 1).getCell(BnSummaryLayout.COL_WEEK_START - 1);
            assertEquals(CellType.FORMULA, arrValue.getCellType());
            assertTrue(arrValue.getCellFormula().contains("INDEX"), arrValue.getCellFormula());

            String pnRow8 = first.getCell(BnSummaryLayout.COL_PN - 1).getStringCellValue();
            String pnRow9 = summary.getRow(modelAfter - 1).getCell(BnSummaryLayout.COL_PN - 1).getStringCellValue();
            assertEquals(pnRow8, pnRow9, "merged filter columns should repeat PN on every block row");

            int gapBefore = BnSummaryLayout.totalGapBeforeRow(
                    BnSummaryLayout.ROW_DATA_START, 0, planCount, otherCount);
            int gapAfter = BnSummaryLayout.totalGapAfterRow(
                    BnSummaryLayout.ROW_DATA_START, 0, planCount, otherCount);
            String gapBeforeF = summary.getRow(gapBefore - 1).getCell(BnSummaryLayout.COL_WEEK_START - 1).getCellFormula();
            String gapAfterF = summary.getRow(gapAfter - 1).getCell(BnSummaryLayout.COL_WEEK_START - 1).getCellFormula();
            int totalAfterRow = BnSummaryLayout.totalDemandAfterRow(
                    BnSummaryLayout.ROW_DATA_START, 0, planCount, otherCount);
            assertTrue(gapBeforeF.contains("T" + totalAfterRow));
            assertTrue(gapAfterF.contains("T" + (totalAfterRow + 1)));

            Row daysRow = summary.getRow(BnSummaryLayout.ROW_DAYS - 1);
            Cell daysWeek = daysRow.getCell(BnSummaryLayout.COL_WEEK_START - 1);
            assertNotNull(daysWeek, "days row must align with week columns");
            assertEquals(CellType.FORMULA, daysWeek.getCellType());
            assertTrue(daysWeek.getCellFormula().contains("LET("));
            Cell daysTypeCol = daysRow.getCell(BnSummaryLayout.COL_ROW_TYPE - 1);
            assertTrue(daysTypeCol == null || daysTypeCol.getCellType() == CellType.BLANK,
                    "days must not be written on 类型 column");

            Cell remark = first.getCell(BnSummaryLayout.COL_REMARK - 1);
            assertNotNull(remark);
            assertEquals(CellType.STRING, remark.getCellType(), "remark risk level as text");
            assertTrue(remark.getStringCellValue().contains("风险"), remark.getStringCellValue());

            int blockEnd = BnSummaryLayout.orderGapAfterRow(
                    BnSummaryLayout.ROW_DATA_START, 0, planCount, otherCount);
            CellRangeAddress buyMerge = findMerge(summary, BnSummaryLayout.ROW_DATA_START - 1,
                    BnSummaryLayout.COL_BUY - 1);
            assertNotNull(buyMerge);
            assertEquals(blockEnd - 1, buyMerge.getLastRow());
            assertNull(findMerge(summary, BnSummaryLayout.ROW_DATA_START - 1,
                    BnSummaryLayout.COL_REMARK - 1), "备注列不得纵向合并");
            assertNull(findMerge(summary, BnSummaryLayout.ROW_DATA_START - 1,
                    BnSummaryLayout.COL_MODEL_TYPE - 1), "机种类型列不得纵向合并");
            assertEquals(VerticalAlignment.TOP,
                    first.getCell(BnSummaryLayout.COL_BUY - 1).getCellStyle().getVerticalAlignment());
            assertEquals(BorderStyle.THIN,
                    first.getCell(BnSummaryLayout.COL_MODEL - 1).getCellStyle().getBorderBottom());
            Cell remarkModelRow = summary.getRow(modelAfter - 1).getCell(BnSummaryLayout.COL_REMARK - 1);
            assertNotNull(remarkModelRow);
            assertEquals(BorderStyle.NONE, remarkModelRow.getCellStyle().getBorderTop());
            assertEquals(BorderStyle.NONE, remarkModelRow.getCellStyle().getBorderBottom());
            int gapBeforeRow = BnSummaryLayout.totalGapBeforeRow(
                    BnSummaryLayout.ROW_DATA_START, 0, planCount, otherCount);
            Cell remarkMid = summary.getRow(gapBeforeRow - 1).getCell(BnSummaryLayout.COL_REMARK - 1);
            assertEquals(BorderStyle.NONE, remarkMid.getCellStyle().getBorderTop());
            assertEquals(BorderStyle.NONE, remarkMid.getCellStyle().getBorderBottom());
            int totalBeforeRow = BnSummaryLayout.totalDemandBeforeRow(
                    BnSummaryLayout.ROW_DATA_START, 0, planCount, otherCount);
            Cell totalModel = summary.getRow(totalBeforeRow - 1).getCell(BnSummaryLayout.COL_MODEL - 1);
            assertEquals(themeFill(totalModel), themeFill(
                    summary.getRow(totalBeforeRow - 1).getCell(BnSummaryLayout.COL_WEEK_START - 1)));
            assertTrue(summary instanceof XSSFSheet);
            assertNotNull(((XSSFSheet) summary).getCTWorksheet().getAutoFilter());

            String modelSheet = BnExcelRef.sheetNameForModel("800G OSFP CDGR4+ Gen2");
            Sheet model = wb.getSheet(modelSheet);
            assertNotNull(model);
            int labelRow = BnOutLayout.ROW_DATA_START + BnOutLayout.GROUP_HDR_ROWS + 1;
            Cell otherModel = model.getRow(labelRow - 1).getCell(BnOutLayout.COL_ITEM - 1);
            assertEquals(CellType.STRING, otherModel.getCellType());
            assertEquals("其他机种", otherModel.getStringCellValue());
            assertFalse(otherModel.getCellStyle().getDataFormatString().contains("("));
            assertNoSharedFormulaSlaves(wb);
        }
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
                    if (!(cell instanceof org.apache.poi.xssf.usermodel.XSSFCell)) {
                        continue;
                    }
                    org.apache.poi.xssf.usermodel.XSSFCell xcell =
                            (org.apache.poi.xssf.usermodel.XSSFCell) cell;
                    org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCellFormula xf = xcell.getCTCell().getF();
                    assertFalse(xf != null && xf.isSetSi(), "shared formula si at " + sheet.getSheetName()
                            + "!" + cell.getAddress().formatAsString());
                    assertFalse(xf != null && xf.isSetT()
                            && xf.getT() == org.openxmlformats.schemas.spreadsheetml.x2006.main.STCellFormulaType.SHARED,
                            "shared formula type at " + sheet.getSheetName()
                                    + "!" + cell.getAddress().formatAsString());
                }
            }
        }
    }

    private static short themeFill(Cell cell) {
        return cell.getCellStyle().getFillForegroundColor();
    }

    private static CellRangeAddress findMerge(Sheet sheet, int row0, int col0) {
        for (int i = 0; i < sheet.getNumMergedRegions(); i++) {
            CellRangeAddress region = sheet.getMergedRegion(i);
            if (region.getFirstRow() <= row0 && region.getLastRow() >= row0
                    && region.getFirstColumn() <= col0 && region.getLastColumn() >= col0) {
                return region;
            }
        }
        return null;
    }

    private static JdbcTemplate stubJdbc() {
        return new JdbcTemplate() {
            @Override
            public <T> T queryForObject(String sql, Class<T> requiredType, Object... args) {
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
                if (sql.contains("BN_DemandSummary")) {
                    return List.of(
                            row("ModelName", "800G OSFP CDGR4+ Gen2", "BomMaterialNo", "140-1748",
                                    "VersionRev", "1A", "PeriodGroup", BnDemandSummaryValues.GROUP_OPTICAL_DP,
                                    "PeriodLabel", "9/1~9/7", "QtyValue", 150),
                            row("ModelName", "800G OSFP CDGR4+ Gen2", "BomMaterialNo", "140-1748",
                                    "VersionRev", "1A", "PeriodGroup", BnDemandSummaryValues.GROUP_BN_ALLOC,
                                    "PeriodLabel", "9/1~9/7", "QtyValue", 90),
                            row("ModelName", "RD-Other-Model", "BomMaterialNo", "140-1748",
                                    "VersionRev", "1A", "PeriodGroup", BnDemandSummaryValues.GROUP_OPTICAL_DP,
                                    "PeriodLabel", "9/1~9/7", "QtyValue", 40),
                            row("ModelName", "RD-Other-Model", "BomMaterialNo", "140-1748",
                                    "VersionRev", "1A", "PeriodGroup", BnDemandSummaryValues.GROUP_BN_ALLOC,
                                    "PeriodLabel", "9/1~9/7", "QtyValue", 25)
                    );
                }
                if (sql.contains("BN_ProdPlan") && sql.contains("PeriodLabel")) {
                    return List.of(
                            row("PeriodLabel", "9/1~9/7", "PeriodColNo", 1),
                            row("PeriodLabel", "12月-26", "PeriodColNo", 2)
                    );
                }
                if (sql.contains("DISTINCT ModelName") && sql.contains("BN_ProdPlan")) {
                    return List.of(row("ModelName", "800G OSFP CDGR4+ Gen2"));
                }
                if (sql.contains("BN_BomList")) {
                    return List.of(row(
                            "ModelName", "800G OSFP CDGR4+ Gen2",
                            "ProcessOrPcba", "504-2661",
                            "MaterialNo", "140-1748",
                            "PartType", "DSP",
                            "Description", "IC test",
                            "ParentPn", "504-2661",
                            "VersionRev", "1A",
                            "Supplier", "BomVendor"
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
                if (sql.contains("BN_Inventory")) {
                    return List.of(row(
                            "MaterialNo", "140-1748",
                            "Plant", "1000",
                            "LineSide", "RD",
                            "StockQty", BigDecimal.ZERO,
                            "PrPoInReview", BigDecimal.ZERO,
                            "RdOpr", BigDecimal.ZERO,
                            "PoInExecution", BigDecimal.ZERO
                    ));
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
