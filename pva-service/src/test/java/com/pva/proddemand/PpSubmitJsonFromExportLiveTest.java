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
@SpringBootTest
class PpSubmitJsonFromExportLiveTest {

    private static final int HEADER_ROW_1 = 3;
    private static final int DATA_START_1 = 4;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PvaProdDemandPlanService planService;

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

        byte[] bytes = planService.exportExcel(pc, versionNo, null, "pc");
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
            int weekCol1 = firstWeekCol(detail, headerRow1, hiddenCol1);
            assumeTrue(weekCol1 > 0, "no week column on export");

            int excelRow1 = firstDataRow(detail, dataStart1, hiddenCol1, itemCol1);
            assumeTrue(excelRow1 > 0, "no data row");

            int rowNo = (int) Math.round(cellNumber(detail, excelRow1, hiddenCol1, 0));
            assumeTrue(rowNo > 0, "rowNo");

            BigDecimal before = loadDbQty(uploadUser, versionNo, rowNo, weekCol1);
            BigDecimal newQty = before == null ? BigDecimal.ONE : before.add(BigDecimal.ONE);

            List<Map<String, Object>> changes = new ArrayList<>();
            Map<String, Object> ch = new LinkedHashMap<>();
            ch.put("rowNo", rowNo);
            ch.put("periodColNo", weekCol1);
            ch.put("value", newQty.stripTrailingZeros().toPlainString());
            changes.add(ch);

            Map<String, Object> body = new LinkedHashMap<>();
            body.put("versionNo", versionNo);
            body.put("changes", changes);

            Map<String, Object> result = planService.submitJson(pc, versionNo, body);
            assertTrue(intVal(result.get("updated")) >= 1 || intVal(result.get("cellsPatched")) >= 1,
                    "submit result: " + result);

            BigDecimal after = loadDbQty(uploadUser, versionNo, rowNo, weekCol1);
            assertEquals(0, newQty.compareTo(after), "DB qty after submit");

            // revert
            ch.put("value", before == null ? "" : before.stripTrailingZeros().toPlainString());
            planService.submitJson(pc, versionNo, body);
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
