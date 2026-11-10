package com.pva.proddemand;

import com.pva.service.PvaProdDemandPlanService;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.openxml4j.util.ZipSecureFile;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** 导出 xlsm 后按宏同款规则组 JSON，走 submit-json 业务层验证可提交。 */
@Disabled("个人页已改为 .xlsx 网页导入提交，不再导出含宏 xlsm")
@SpringBootTest
class PpSubmitJsonFromExportLiveTest {

    private static final int HEADER_ROW_1 = 3;
    private static final int DATA_START_1 = 4;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PvaProdDemandPlanService planService;

    @Test
    @Timeout(value = 2, unit = TimeUnit.MINUTES)
    void submitJsonKeepsFormulaAndWritesValueWithNote() {
        java.time.LocalDate open = PpWeekWindow.weekStart(PpWeekWindow.today());
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT TOP 1 UploadUser, VersionNo, PC, RowNo, PeriodColNo, QtyValue, NoteText "
                        + "FROM dbo.PP_ProdDetail WHERE PeriodKind='WEEK' AND PeriodDate>=? "
                        + "AND PC IS NOT NULL AND LTRIM(RTRIM(PC))<>N'' "
                        + "ORDER BY UploadTime DESC, VersionNo DESC, RowNo",
                java.sql.Date.valueOf(open));
        assumeTrue(!rows.isEmpty(), "no open-week detail cell");
        Map<String, Object> row = rows.get(0);
        String uploadUser = String.valueOf(row.get("UploadUser")).trim();
        String versionNo = String.valueOf(row.get("VersionNo")).trim();
        String pc = String.valueOf(row.get("PC")).trim();
        int rowNo = ((Number) row.get("RowNo")).intValue();
        int colNo = ((Number) row.get("PeriodColNo")).intValue();
        BigDecimal before = row.get("QtyValue") instanceof BigDecimal
                ? (BigDecimal) row.get("QtyValue")
                : (row.get("QtyValue") == null ? null : new BigDecimal(String.valueOf(row.get("QtyValue"))));
        String beforeNote = row.get("NoteText") == null ? "" : String.valueOf(row.get("NoteText"));

        Map<String, Object> formula = new LinkedHashMap<>();
        formula.put("rowNo", rowNo);
        formula.put("periodColNo", colNo);
        formula.put("formula", true);
        formula.put("value", "999");
        formula.put("note", "json-note-check");
        Map<String, Object> dash = new LinkedHashMap<>();
        dash.put("rowNo", rowNo);
        dash.put("periodColNo", 1);
        dash.put("value", "-");
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("versionNo", versionNo);
        body.put("changes", List.of(dash, formula));
        try {
            Map<String, Object> formulaResult = planService.submitJson(pc, versionNo, body);
            assertNotNull(formulaResult);
            BigDecimal afterFormula = loadDbQty(uploadUser, versionNo, rowNo, colNo);
            assertTrue(afterFormula == null, "formula must not store 999, got " + afterFormula);
            String note = loadNote(uploadUser, versionNo, rowNo, colNo);
            assertEquals("json-note-check", note);

            BigDecimal newQty = before == null ? new BigDecimal("7") : before.add(BigDecimal.ONE);
            Map<String, Object> value = new LinkedHashMap<>();
            value.put("rowNo", rowNo);
            value.put("periodColNo", colNo);
            value.put("value", newQty.toPlainString());
            value.put("note", "json-note-check");
            body.put("changes", List.of(value));
            Map<String, Object> valueResult = planService.submitJson(pc, versionNo, body);
            assertTrue(intVal(valueResult.get("cellsPatched")) >= 1, "value submit: " + valueResult);
            assertEquals(0, newQty.compareTo(loadDbQty(uploadUser, versionNo, rowNo, colNo)));
            assertEquals("json-note-check", loadNote(uploadUser, versionNo, rowNo, colNo));
        } finally {
            Map<String, Object> back = new LinkedHashMap<>();
            back.put("rowNo", rowNo);
            back.put("periodColNo", colNo);
            back.put("value", before == null ? "" : before.stripTrailingZeros().toPlainString());
            back.put("note", beforeNote);
            body.put("changes", List.of(back));
            planService.submitJson(pc, versionNo, body);
        }
    }

    @Test
    @Timeout(value = 5, unit = TimeUnit.MINUTES)
    void exportThenSubmitOneCellChange() throws Exception {
        ZipSecureFile.setMinInflateRatio(0.001);
        Map<String, Object> row = resolvePcCase();
        assumeTrue(row != null, "no PP_ProdDetail PC row in DB");

        String uploadUser = String.valueOf(row.get("UploadUser")).trim();
        String versionNo = String.valueOf(row.get("VersionNo")).trim();
        String pc = String.valueOf(row.get("PC")).trim();
        assumeTrue(!uploadUser.isEmpty() && !versionNo.isEmpty() && !pc.isEmpty());

        byte[] bytes = planService.exportExcel(pc, versionNo, null, null, "pc");
        assumeTrue(bytes.length > 20_000);

        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            Sheet detail = wb.getSheet("投产明细（填写）");
            if (detail == null) {
                detail = findSheetContains(wb, "投产明细");
            }
            assertNotNull(detail, "detail sheet");

            Sheet cfg = wb.getSheet(PpPlanScope.META_SHEET);
            assertNotNull(cfg, "_PVA config");
            assertTrue(readCfg(cfg, 6).contains("投产明细"), "DetailSheet in _PVA");

            int headerRow1 = (int) Math.round(cellNumber(cfg, 8, 2, HEADER_ROW_1));
            int dataStart1 = (int) Math.round(cellNumber(cfg, 7, 2, DATA_START_1));
            int hiddenCol1 = (int) Math.round(cellNumber(cfg, 9, 2, 0));
            if (hiddenCol1 <= 0) {
                hiddenCol1 = findHiddenRowNoCol(detail, headerRow1);
            }
            assertTrue(hiddenCol1 > 0, "_PpRowNo column");
            assertEquals(findHiddenRowNoCol(detail, headerRow1), hiddenCol1,
                    "_PVA HiddenRowNoCol must match header _PpRowNo column");

            int itemCol1 = findItemCol(detail, headerRow1);
            int weekCol1 = openWeekCol(detail, headerRow1, hiddenCol1);
            assumeTrue(weekCol1 > 0, "no open week column on export");
            int closedCol1 = firstWeekCol(detail, headerRow1, hiddenCol1);

            int excelRow1 = firstDataRow(detail, dataStart1, hiddenCol1, itemCol1);
            assumeTrue(excelRow1 > 0, "no data row");

            int rowNo = (int) Math.round(cellNumber(detail, excelRow1, hiddenCol1, 0));
            assumeTrue(rowNo > 0, "rowNo");

            BigDecimal before = loadDbQty(uploadUser, versionNo, rowNo, weekCol1);
            BigDecimal newQty = before == null ? BigDecimal.ONE : before.add(BigDecimal.ONE);

            List<Map<String, Object>> changes = new ArrayList<>();
            if (closedCol1 > 0 && closedCol1 != weekCol1) {
                Map<String, Object> dash = new LinkedHashMap<>();
                dash.put("rowNo", rowNo);
                dash.put("periodColNo", closedCol1);
                dash.put("value", "-");
                changes.add(dash);
            }
            Map<String, Object> noted = new LinkedHashMap<>();
            noted.put("rowNo", rowNo);
            noted.put("periodColNo", weekCol1);
            noted.put("formula", true);
            noted.put("value", "999");
            noted.put("note", "json-note-check");
            changes.add(noted);
            Map<String, Object> ch = new LinkedHashMap<>();
            ch.put("rowNo", rowNo);
            ch.put("periodColNo", weekCol1);
            ch.put("value", newQty.stripTrailingZeros().toPlainString());
            ch.put("note", "");
            changes.add(ch);

            Map<String, Object> body = new LinkedHashMap<>();
            body.put("versionNo", versionNo);
            body.put("changes", changes.subList(0, changes.size() - 1));
            Map<String, Object> formulaResult = planService.submitJson(pc, versionNo, body);
            assertNotNull(formulaResult);
            BigDecimal afterFormula = loadDbQty(uploadUser, versionNo, rowNo, weekCol1);
            assertTrue(afterFormula == null, "formula submit must not persist 999, got " + afterFormula);

            body.put("changes", java.util.List.of(ch));
            Map<String, Object> result = planService.submitJson(pc, versionNo, body);
            assertTrue(intVal(result.get("updated")) >= 1 || intVal(result.get("cellsPatched")) >= 1,
                    "submit result: " + result);

            BigDecimal after = loadDbQty(uploadUser, versionNo, rowNo, weekCol1);
            assertEquals(0, newQty.compareTo(after), "DB qty after submit");

            // revert value; formula+note above must not keep the fake 999
            ch.put("value", before == null ? "" : before.stripTrailingZeros().toPlainString());
            ch.put("formula", false);
            changes.clear();
            changes.add(ch);
            planService.submitJson(pc, versionNo, body);
            if (before == null) {
                assertNullQty(uploadUser, versionNo, rowNo, weekCol1);
            }
        }
    }

    private static String readCfg(Sheet cfg, int excelRow1) {
        Row r = cfg.getRow(excelRow1 - 1);
        if (r == null) {
            return "";
        }
        Cell c = r.getCell(1);
        return c == null ? "" : new DataFormatter().formatCellValue(c).trim();
    }

    private static double cellNumber(Sheet sheet, int row1, int col1, double fallback) {
        Row r = sheet.getRow(row1 - 1);
        if (r == null) {
            return fallback;
        }
        Cell c = r.getCell(col1 - 1);
        if (c == null) {
            return fallback;
        }
        if (c.getCellType() == org.apache.poi.ss.usermodel.CellType.NUMERIC) {
            return c.getNumericCellValue();
        }
        try {
            return Double.parseDouble(new DataFormatter().formatCellValue(c).trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static int findHiddenRowNoCol(Sheet sheet, int headerRow1) {
        Row h = sheet.getRow(headerRow1 - 1);
        if (h == null) {
            return 0;
        }
        DataFormatter fmt = new DataFormatter();
        short last = h.getLastCellNum();
        for (int c = 0; c < last; c++) {
            if ("_PpRowNo".equals(fmt.formatCellValue(h.getCell(c)).trim())) {
                return c + 1;
            }
        }
        return 0;
    }

    private static int findItemCol(Sheet sheet, int headerRow1) {
        Row h = sheet.getRow(headerRow1 - 1);
        if (h == null) {
            return 16;
        }
        DataFormatter fmt = new DataFormatter();
        short last = h.getLastCellNum();
        for (int c = 0; c < last; c++) {
            if ("Item".equals(fmt.formatCellValue(h.getCell(c)).trim())) {
                return c + 1;
            }
        }
        return 16;
    }

    private static int openWeekCol(Sheet sheet, int headerRow1, int hiddenCol1) {
        java.time.LocalDate open = PpWeekWindow.weekStart(PpWeekWindow.today());
        Row h = sheet.getRow(headerRow1 - 1);
        if (h == null) {
            return 0;
        }
        DataFormatter fmt = new DataFormatter();
        int last = hiddenCol1 > 1 ? hiddenCol1 - 1 : h.getLastCellNum();
        for (int c = 1; c <= last; c++) {
            Cell cell = h.getCell(c - 1);
            if (cell == null) {
                continue;
            }
            java.time.LocalDate d = null;
            if (cell.getCellType() == org.apache.poi.ss.usermodel.CellType.NUMERIC
                    && DateUtil.isCellDateFormatted(cell)) {
                d = cell.getLocalDateTimeCellValue().toLocalDate();
            } else {
                String t = fmt.formatCellValue(cell).trim();
                if (t.matches("\\d{4}/\\d{1,2}/\\d{1,2}")) {
                    String[] p = t.split("/");
                    d = java.time.LocalDate.of(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]));
                }
            }
            if (d != null && !d.isBefore(open)) {
                return c;
            }
        }
        return 0;
    }

    private void assertNullQty(String uploadUser, String versionNo, int rowNo, int periodColNo) {
        BigDecimal after = loadDbQty(uploadUser, versionNo, rowNo, periodColNo);
        assertTrue(after == null, "formula submit must not persist the calculated number");
    }

    private static int firstWeekCol(Sheet sheet, int headerRow1, int hiddenCol1) {
        Row h = sheet.getRow(headerRow1 - 1);
        if (h == null) {
            return 0;
        }
        DataFormatter fmt = new DataFormatter();
        int last = hiddenCol1 > 1 ? hiddenCol1 - 1 : h.getLastCellNum();
        for (int c = 1; c <= last; c++) {
            Cell cell = h.getCell(c - 1);
            if (cell == null) {
                continue;
            }
            if (cell.getCellType() == org.apache.poi.ss.usermodel.CellType.NUMERIC
                    && DateUtil.isCellDateFormatted(cell)) {
                return c;
            }
            String t = fmt.formatCellValue(cell).trim();
            if (t.isEmpty() || t.contains("Total")) {
                continue;
            }
            if (t.matches("\\d{4}/\\d{1,2}/\\d{1,2}")) {
                return c;
            }
        }
        return 0;
    }

    private static int firstDataRow(Sheet sheet, int dataStart1, int hiddenCol1, int itemCol1) {
        DataFormatter fmt = new DataFormatter();
        for (int r = dataStart1; r <= dataStart1 + 500; r++) {
            Row row = sheet.getRow(r - 1);
            if (row == null) {
                continue;
            }
            int rowNo = (int) Math.round(cellNumber(sheet, r, hiddenCol1, 0));
            if (rowNo <= 0) {
                continue;
            }
            String item = fmt.formatCellValue(row.getCell(itemCol1 - 1)).trim();
            if (!item.isEmpty()) {
                return r;
            }
        }
        return 0;
    }

    private String loadNote(String uploadUser, String versionNo, int rowNo, int periodColNo) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT NoteText FROM dbo.PP_ProdDetail WHERE UploadUser=? AND VersionNo=? "
                        + "AND RowNo=? AND PeriodColNo=? AND PeriodKind='WEEK'",
                uploadUser, versionNo, rowNo, periodColNo);
        if (rows.isEmpty() || rows.get(0).get("NoteText") == null) {
            return "";
        }
        return String.valueOf(rows.get(0).get("NoteText")).trim();
    }

    private BigDecimal loadDbQty(String uploadUser, String versionNo, int rowNo, int periodColNo) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT QtyValue FROM dbo.PP_ProdDetail WHERE UploadUser=? AND VersionNo=? "
                        + "AND RowNo=? AND PeriodColNo=? AND PeriodKind='WEEK'",
                uploadUser, versionNo, rowNo, periodColNo);
        if (rows.isEmpty() || rows.get(0).get("QtyValue") == null) {
            return null;
        }
        Object v = rows.get(0).get("QtyValue");
        if (v instanceof BigDecimal) {
            return (BigDecimal) v;
        }
        return new BigDecimal(String.valueOf(v));
    }

    private static int intVal(Object o) {
        if (o == null) {
            return 0;
        }
        if (o instanceof Number) {
            return ((Number) o).intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(o).trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static Sheet findSheetContains(Workbook wb, String part) {
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            String name = wb.getSheetName(i);
            if (name != null && name.contains(part)) {
                return wb.getSheetAt(i);
            }
        }
        return null;
    }

    private Map<String, Object> resolvePcCase() {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT TOP 1 UploadUser, VersionNo, PC FROM dbo.PP_ProdDetail "
                        + "WHERE PC IS NOT NULL AND LTRIM(RTRIM(PC)) <> N'' "
                        + "ORDER BY UploadTime DESC, VersionNo DESC");
        return rows.isEmpty() ? null : rows.get(0);
    }
}
