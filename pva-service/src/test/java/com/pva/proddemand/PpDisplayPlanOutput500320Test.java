package com.pva.proddemand;

import com.pva.excel.PvaExcelBytes;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.InputStream;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** 500320-6：库内 Plan Output 2026/4/22=17 须原样展示，不能被 Real Input 联动成 20。 */
@SpringBootTest
class PpDisplayPlanOutput500320Test {

    private static final Path XLSX = Path.of("d:", "new", "pmcReport", "budget", "tools", "test20261022.xlsx");
    private static final String USER = "pp-display-po-test";
    private static final String VERSION = "202610W4";

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void planOutputShowsStoredDbNotRealInputShift() throws Exception {
        assumeTrue(XLSX.toFile().isFile(), "missing budget/tools/test20261022.xlsx");

        jdbc.update("DELETE FROM dbo.PP_ProdDetail WHERE UploadUser=? AND VersionNo=?", USER, VERSION);
        jdbc.update("DELETE FROM dbo.PP_Yield WHERE UploadUser=? AND VersionNo=?", USER, VERSION);
        jdbc.update("DELETE FROM dbo.PP_BetaRamp WHERE UploadUser=? AND VersionNo=?", USER, VERSION);

        try (InputStream in = PvaExcelBytes.openExcelStream(XLSX)) {
            new PpProdDemandImporter(jdbc).importWorkbook(in, USER, VERSION);
        }

        List<Map<String, Object>> poDb = jdbc.queryForList(
                "SELECT PeriodDate, QtyValue FROM dbo.PP_ProdDetail WHERE UploadUser=? AND VersionNo=? "
                        + "AND ProjectCode=N'500320-6' AND Item=N'Plan Output' AND ProcessStage LIKE N'%光学%' "
                        + "AND PeriodDate = '2026-04-22'",
                USER, VERSION);
        assumeTrue(!poDb.isEmpty(), "Excel PO 2026/4/22 should import into DB");
        String dbVal = String.valueOf(poDb.get(0).get("QtyValue")).replace(".0000", "").replace(".0", "");

        Map<String, Object> grid = new PpSheetBrowser(jdbc).loadSheet(USER, VERSION, "detail", null);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = (List<Map<String, Object>>) grid.get("rows");
        Map<String, Object> po = findOptical(rows, "Plan Output");
        int col422 = colForWeek(grid, 2026, 4, 22);
        String shown = str(po.get("p" + col422));
        assertEquals(dbVal, shown.replace(".0", ""),
                "Plan Output 2026/4/22 must match DB (Excel cached), not RI-shift 20; shown=" + shown);
    }

    private static Map<String, Object> findOptical(List<Map<String, Object>> rows, String item) {
        for (Map<String, Object> r : rows) {
            if ("500320-6".equals(str(r.get("ProjectCode")))
                    && item.equals(str(r.get("Item")))
                    && str(r.get("ProcessStage")).contains("光学")) {
                return r;
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static int colForWeek(Map<String, Object> grid, int y, int m, int d) {
        List<Map<String, Object>> cols = (List<Map<String, Object>>) grid.get("periodColumns");
        for (Map<String, Object> c : cols) {
            String label = str(c.get("labelFull"));
            if (label.isEmpty()) {
                label = str(c.get("label"));
            }
            if (label.startsWith(y + "/" + m + "/" + d)) {
                return Integer.parseInt(str(c.get("key")).substring(1));
            }
        }
        return -1;
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }
}
