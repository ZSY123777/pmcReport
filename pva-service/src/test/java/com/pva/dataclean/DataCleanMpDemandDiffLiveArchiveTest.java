package com.pva.dataclean;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * 用本地已清洗存档核对：POI 读「光学投产汇总」后，两版 RD 总需求应标出数量变化。
 */
class DataCleanMpDemandDiffLiveArchiveTest {

    @TempDir
    Path tmp;

    @Test
    void poiDiffAgainstPreviousArchiveHighlightsQtyChanges() throws Exception {
        Path dir = Paths.get("data/data-clean");
        Path prev = dir.resolve("985c3f7b1d68443bae5417c2605b9c5c.xlsx");
        Path curSrc = dir.resolve("2b84a2b880584111bdac759eccedc94d.xlsx");
        assumeTrue(Files.isRegularFile(prev) && Files.isRegularFile(curSrc),
                "本地没有这两份清洗存档，跳过");

        Path cur = tmp.resolve("cur.xlsx");
        Files.copy(curSrc, cur, StandardCopyOption.REPLACE_EXISTING);

        DataCleanMpDemandDiffService svc = new DataCleanMpDemandDiffService();
        setField(svc, "enabled", Boolean.TRUE);
        setField(svc, "maxSheetMb", Integer.valueOf(96));
        setField(svc, "configuredPreviousPath", prev.toAbsolutePath().toString());
        DataCleanXlsxService.Stats st = new DataCleanXlsxService.Stats();

        Map<String, Object> out = svc.appendChangeSheet(cur, "admin", "RD物料总需求--2026.xlsx", st);
        int diff = out == null || out.get("diffCells") == null
                ? 0 : ((Number) out.get("diffCells")).intValue();
        System.out.println("live demand diff cells=" + diff + " out=" + out);
        assertTrue(diff > 0, "两版 RD 总需求的光学投产汇总应有数量变化，实际标红 " + diff);
        try (org.apache.poi.xssf.usermodel.XSSFWorkbook wb =
                     new org.apache.poi.xssf.usermodel.XSSFWorkbook(Files.newInputStream(cur))) {
            assertTrue(wb.getSheet("光学投产汇总") != null);
            assertTrue(wb.getSheet("光学投产汇总变更") != null);
            assertTrue(wb.getNumberOfSheets() > 2);
        }
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        java.lang.reflect.Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        f.set(target, value);
    }
}
