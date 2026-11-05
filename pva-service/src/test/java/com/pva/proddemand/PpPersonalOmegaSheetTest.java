package com.pva.proddemand;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** 个人页 800G Omega,CPF2：库里有周格时网页须带出（与导出 PeriodColNo 一致）。 */
@SpringBootTest
class PpPersonalOmegaSheetTest {

    private static final String USER = "admin";
    private static final String VERSION = "202611W1";
    private static final String PC = "战思宇";
    private static final String PROJECT = "800G Omega,CPF2";

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void personalYieldShowsNovWeekFromDb() {
        assumeHasProjectRows("PP_Yield");
        PpSheetBrowser browser = new PpSheetBrowser(jdbc);
        Map<String, Object> grid = browser.loadSheet(USER, VERSION, "yield", PC, 0, 120, PROJECT, null);
        Map<String, Object> row = findRow((List<Map<String, Object>>) grid.get("rows"), "光学");
        assumeTrue(row != null, "no optical yield row for " + PROJECT);
        String p55 = str(row.get("p55"));
        assertFalse(p55 == null || p55.isBlank(), "p55 should show yield; got [" + p55 + "] row=" + row.keySet());
    }

    @Test
    void personalDetailShowsStoredWeekFromDb() {
        assumeHasProjectRows("PP_ProdDetail");
        Integer n = jdbc.queryForObject(
                "SELECT COUNT(1) FROM dbo.PP_ProdDetail WHERE UploadUser=? AND VersionNo=? "
                        + "AND ProjectName=? AND PeriodKind='WEEK' AND PeriodColNo=38 AND QtyValue<>0",
                Integer.class, USER, VERSION, PROJECT);
        assumeTrue(n != null && n > 0, "no sample week at col 38 in DB");

        PpSheetBrowser browser = new PpSheetBrowser(jdbc);
        Map<String, Object> grid = browser.loadSheet(USER, VERSION, "detail", PC, 0, 120, PROJECT, null);
        Map<String, Object> pi = findItemRow((List<Map<String, Object>>) grid.get("rows"), "Plan Input", "光学");
        assertNotNull(pi, "Plan Input optical row");
        String p38 = str(pi.get("p38"));
        assertFalse(p38 == null || p38.isBlank() || "-".equals(p38),
                "p38 Plan Input should match DB; got [" + p38 + "]");
    }

    private void assumeHasProjectRows(String table) {
        Integer c = jdbc.queryForObject(
                "SELECT COUNT(1) FROM dbo." + table + " WHERE UploadUser=? AND VersionNo=? AND ProjectName=?",
                Integer.class, USER, VERSION, PROJECT);
        assumeTrue(c != null && c > 0, "no rows in " + table);
    }

    private static Map<String, Object> findRow(List<Map<String, Object>> rows, String processContains) {
        if (rows == null) {
            return null;
        }
        for (Map<String, Object> r : rows) {
            if (PROJECT.equals(str(r.get("ProjectName")))
                    && str(r.get("ProcessStage")).contains(processContains)) {
                return r;
            }
        }
        return null;
    }

    private static Map<String, Object> findItemRow(List<Map<String, Object>> rows, String item,
                                                   String processContains) {
        if (rows == null) {
            return null;
        }
        for (Map<String, Object> r : rows) {
            if (PROJECT.equals(str(r.get("ProjectName")))
                    && item.equals(str(r.get("Item")))
                    && str(r.get("ProcessStage")).contains(processContains)) {
                return r;
            }
        }
        return null;
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }
}
