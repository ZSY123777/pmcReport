package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DemandSummaryExporterTest {

    @Test
    void headerColorsSurviveLargeExport() throws Exception {
        DemandSummaryExporter exporter = new DemandSummaryExporter(stubJdbc(450));
        byte[] bytes = exporter.export();

        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            Sheet sheet = wb.getSheet(DemandSummaryLayout.SHEET_NAME);
            assertNotNull(sheet);
            assertHeaderFilled(sheet.getRow(DemandSummaryLayout.GROUP_ROW - 1).getCell(24));
            assertHeaderFilled(sheet.getRow(DemandSummaryLayout.HEADER_ROW - 1).getCell(1));
            assertHeaderFilled(sheet.getRow(DemandSummaryLayout.HEADER_ROW - 1).getCell(26));
            assertEquals("9/1`9/7",
                    sheet.getRow(DemandSummaryLayout.HEADER_ROW - 1).getCell(26).getStringCellValue());
            Row groupRow = sheet.getRow(DemandSummaryLayout.GROUP_ROW - 1);
            assertEquals("光学投产-DP", groupRow.getCell(23).getStringCellValue());
            assertEquals("光学投产-DP", groupRow.getCell(24).getStringCellValue());
            assertEquals("", groupRow.getCell(25).getStringCellValue());
            assertEquals("光学投产-DP", groupRow.getCell(26).getStringCellValue());
            assertEquals("光学投产-DP", groupRow.getCell(28).getStringCellValue());
            assertEquals("瓶颈分配-物料", groupRow.getCell(30).getStringCellValue());
            assertEquals(0, sheet.getNumMergedRegions());
            assertNotNull(((org.apache.poi.xssf.usermodel.XSSFSheet) sheet).getCTWorksheet().getAutoFilter());

            Cell opticalTotalCell = sheet.getRow(DemandSummaryLayout.DATA_START_ROW - 1).getCell(28);
            assertEquals(CellType.FORMULA, opticalTotalCell.getCellType());
            assertEquals("Y3", opticalTotalCell.getCellFormula());

            Cell bnTotalCell = sheet.getRow(DemandSummaryLayout.DATA_START_ROW - 1).getCell(31);
            assertEquals(CellType.FORMULA, bnTotalCell.getCellType());
            assertEquals("AE3", bnTotalCell.getCellFormula());
            assertEquals(BorderStyle.THIN, opticalTotalCell.getCellStyle().getBorderTop());
        }
    }

    private static void assertHeaderFilled(Cell cell) {
        assertNotNull(cell);
        assertNotEquals(FillPatternType.NO_FILL, cell.getCellStyle().getFillPattern());
        if (cell.getCellStyle() instanceof org.apache.poi.xssf.usermodel.XSSFCellStyle) {
            XSSFColor color = ((org.apache.poi.xssf.usermodel.XSSFCellStyle) cell.getCellStyle())
                    .getFillForegroundColorColor();
            assertNotNull(color);
            assertNotEquals("FFFFFFFF", color.getARGBHex());
        }
    }

    private static JdbcTemplate stubJdbc(int rowCount) {
        return new JdbcTemplate() {
            @Override
            public <T> T queryForObject(String sql, Class<T> requiredType, Object... args) {
                throw new UnsupportedOperationException(sql);
            }

            @Override
            public List<Map<String, Object>> queryForList(String sql, Object... args) {
                return queryForList(sql);
            }

            @Override
            public List<Map<String, Object>> queryForList(String sql) {
                if (sql.contains("BN_DemandSummary_Column") && sql.contains("ColKind='FIXED'")) {
                    List<Map<String, Object>> cols = new ArrayList<Map<String, Object>>();
                    cols.add(fixedColumn(25, "DemandUsage", "需求用量"));
                    return cols;
                }
                if (sql.contains("BN_DemandSummary_Column")) {
                    List<Map<String, Object>> cols = new ArrayList<Map<String, Object>>();
                    cols.add(column(24, "光学投产-DP", "MC", "MC"));
                    cols.add(column(25, "光学投产-DP", "9月-26", "MONTH"));
                    cols.add(column(26, "光学投产-DP", "9/1`9/7", "WEEK"));
                    cols.add(column(27, "光学投产-DP", "六个月总需求", "SKIP"));
                    cols.add(column(28, "光学投产-DP", "总需求", "SKIP"));
                    cols.add(column(29, "瓶颈分配-物料", "9月-26", "MONTH"));
                    cols.add(column(30, "瓶颈分配-物料", "总需求", "SKIP"));
                    return cols;
                }
                if (sql.contains("QtyValue")) {
                    return new ArrayList<Map<String, Object>>();
                }
                if (sql.contains("RowNo IN")) {
                    return new ArrayList<Map<String, Object>>();
                }
                if (sql.contains("Mc IS NOT NULL") && sql.contains("RowNo IN")) {
                    return new ArrayList<Map<String, Object>>();
                }
                if (sql.contains("Mc")) {
                    return new ArrayList<Map<String, Object>>();
                }
                if (sql.contains("DISTINCT RowNo")) {
                    List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
                    for (int i = 1; i <= rowCount; i++) {
                        Map<String, Object> row = new LinkedHashMap<String, Object>();
                        row.put("RowNo", i);
                        row.put("BomMaterialNo", "PN-" + i);
                        row.put("QtyBom", null);
                        row.put("DemandUsage", new java.math.BigDecimal("0.11"));
                        row.put("AltGroupLargePriority", null);
                        row.put("AltGroupLarge", null);
                        rows.add(row);
                    }
                    return rows;
                }
                throw new UnsupportedOperationException(sql);
            }
        };
    }

    private static Map<String, Object> fixedColumn(int colNo, String fieldKey, String label) {
        Map<String, Object> col = new HashMap<String, Object>();
        col.put("PeriodColNo", colNo);
        col.put("PeriodGroup", fieldKey);
        col.put("PeriodLabel", label);
        return col;
    }

    private static Map<String, Object> column(int colNo, String group, String label, String kind) {
        Map<String, Object> col = new HashMap<String, Object>();
        col.put("PeriodColNo", colNo);
        col.put("PeriodGroup", group);
        col.put("PeriodLabel", label);
        col.put("ColKind", kind);
        return col;
    }
}
