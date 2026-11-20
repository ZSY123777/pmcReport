package com.pva.proddemand;

import com.pva.service.PvaProdDemandPlanService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 对照页面展示值与库里原始值（2026/11/8、11/15、11/22）。 */
@SpringBootTest
class PpPageVsDbDumpTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PvaProdDemandPlanService planService;

    @Test
    void dumpPageValues() throws Exception {
        Map<String, Object> row = jdbc.queryForList(
                "SELECT TOP 1 UploadUser, VersionNo, PC FROM dbo.PP_ProdDetail WHERE VersionNo='202611W3' "
                        + "AND ProjectCode='500699-1' ORDER BY UploadUser").stream().findFirst().orElse(null);
        String user = str(row.get("UploadUser"));
        String ver = str(row.get("VersionNo"));
        String pc = str(row.get("PC"));

        List<Map<String, Object>> tabs = planService.sheetTabs(pc, ver, false);
        String detailKey = "detail";
        for (Map<String, Object> t : tabs) {
            if ("detail".equals(str(t.get("kind")))) {
                detailKey = str(t.get("key"));
            }
        }
        Map<String, Object> grid = planService.sheetData(pc, ver, detailKey, 0, 5000, null, null, false);
        List<Map<String, Object>> rows = cast(grid.get("rows"));
        List<Map<String, Object>> cols = cast(grid.get("periodColumns"));

        List<String> want = List.of("2026-11-08", "2026-11-15", "2026-11-22");
        Map<String, String> keyToDate = new LinkedHashMap<>();
        for (Map<String, Object> c : cols) {
            String d = str(c.get("periodDate"));
            if (want.contains(d)) {
                keyToDate.put(str(c.get("key")), d);
            }
        }

        StringBuilder sb = new StringBuilder("code|line|stage|item|cycle|date|page|db\n");
        Map<String, String> dbVals = new LinkedHashMap<>();
        for (Map<String, Object> r : jdbc.queryForList(
                "SELECT ProjectCode, LineType, ProcessStage, Item, ProcessSub, CONVERT(varchar(10), PeriodDate, 120) d, "
                        + "QtyValue FROM dbo.PP_ProdDetail WHERE VersionNo=? AND ProjectCode='500699-1' "
                        + "AND PeriodDate IN ('2026-11-08','2026-11-15','2026-11-22')", ver)) {
            dbVals.put(str(r.get("ProjectCode")) + "|" + str(r.get("LineType")) + "|" + str(r.get("ProcessStage"))
                    + "|" + str(r.get("Item")) + "|" + str(r.get("d")), num(r.get("QtyValue")));
        }

        for (Map<String, Object> r : rows) {
            String code = str(r.get("ProjectCode"));
            if (!code.equals("500699-1")) {
                continue;
            }
            for (Map.Entry<String, String> e : keyToDate.entrySet()) {
                String k = code + "|" + str(r.get("LineType")) + "|" + str(r.get("ProcessStage")) + "|"
                        + str(r.get("Item")) + "|" + e.getValue();
                sb.append(code).append('|').append(str(r.get("LineType"))).append('|')
                        .append(str(r.get("ProcessStage"))).append('|').append(str(r.get("Item"))).append('|')
                        .append(str(r.get("ProcessSub"))).append('|').append(e.getValue()).append('|')
                        .append(num(r.get(e.getKey()))).append('|')
                        .append(dbVals.getOrDefault(k, "-")).append('\n');
            }
        }

        Path out = Path.of("target", "page-vs-db.txt");
        Files.createDirectories(out.getParent());
        Files.write(out, sb.toString().getBytes(StandardCharsets.UTF_8));
        System.out.println("=== page vs db written " + out.toAbsolutePath());
        System.out.println(sb);
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> cast(Object o) {
        return o instanceof List ? (List<Map<String, Object>>) o : new ArrayList<>();
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private static String num(Object o) {
        if (o == null) {
            return "";
        }
        String s = String.valueOf(o).trim();
        if (s.isEmpty() || "-".equals(s)) {
            return "";
        }
        try {
            return new java.math.BigDecimal(s).stripTrailingZeros().toPlainString();
        } catch (RuntimeException ex) {
            return s;
        }
    }
}