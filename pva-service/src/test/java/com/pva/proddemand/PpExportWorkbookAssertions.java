package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.ss.util.CellRangeAddress;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 全量导出 xlsx 打开性、透视、总结/良率表头、差异 sheet 等冒烟断言。 */
final class PpExportWorkbookAssertions {

    private static final Pattern YIELD_RULE_MERGE = Pattern.compile("mergeCell ref=\"E1:N2\"");

    private PpExportWorkbookAssertions() {
    }

    static void assertFullExport(byte[] xlsx) throws Exception {
        assertFalse(PpExportZipPost.containsSharedFormulaRef(xlsx),
                "must not leave broken shared-formula si= refs (Excel repair dialog)");
        assertTrue(hasPivotTableParts(xlsx), "workbook should retain pivotTable parts (月度/周汇总)");
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(xlsx))) {
            Sheet summary = findSheet(wb, "总结", null);
            assertNotNull(summary, "总结 sheet");
            assertTrue(summary.getNumMergedRegions() >= 8,
                    "总结应保留模版合并区，merges=" + summary.getNumMergedRegions());

            Sheet monthly = findSheet(wb, "项目投产汇总", "月度");
            if (monthly != null) {
                assertTrue(monthly.getNumMergedRegions() >= 1 || monthly.getPhysicalNumberOfRows() >= 5,
                        "月度汇总 sheet 不应被裁成空表");
            }

            Sheet yield = findSheet(wb, "良率", null);
            assertNotNull(yield);
            assertYieldInstructionMerge(yield, xlsx);

            Sheet diff = findSheet(wb, "较上一版", null);
            if (diff == null) {
                diff = findSheet(wb, "变动差异", null);
            }
            assertNotNull(diff, "较上一版变动差异 sheet");
            assertDiffSheetHasBanner(diff);

            Sheet detail = findSheet(wb, "投产明细", "填写");
            assertNotNull(detail);
            int metaMerges = 0;
            PpSheetLayout layout = PpSheetLayout.forYieldOrDetailHeader(detail.getRow(2));
            for (int i = 0; i < detail.getNumMergedRegions(); i++) {
                CellRangeAddress r = detail.getMergedRegion(i);
                if (r.getFirstRow() >= 3 && r.getFirstColumn() <= layout.metaMergeColEnd0()) {
                    metaMerges++;
                }
            }
            assertTrue(metaMerges > 0, "投产明细数据区应有竖向合并");
        }
    }

    private static void assertYieldInstructionMerge(Sheet yield, byte[] xlsx) throws IOException {
        boolean mergedInPoi = false;
        for (int i = 0; i < yield.getNumMergedRegions(); i++) {
            CellRangeAddress r = yield.getNumMergedRegions() > 0 ? yield.getMergedRegion(i) : null;
            if (r != null && r.getFirstColumn() == 4 && r.getLastColumn() == 13
                    && r.getFirstRow() == 0 && r.getLastRow() == 1) {
                mergedInPoi = true;
                break;
            }
        }
        String yieldXml = sheetXmlContaining(xlsx, "填写规则", "良率");
        boolean mergedInXml = yieldXml != null && YIELD_RULE_MERGE.matcher(yieldXml).find();
        assertTrue(mergedInPoi || mergedInXml,
                "良率填写规则区应合并 E1:N2 (mergedInPoi=" + mergedInPoi + ")");
    }

    private static void assertDiffSheetHasBanner(Sheet diff) {
        for (int r = 0; r <= 4; r++) {
            Row row = diff.getRow(r);
            if (row == null) {
                continue;
            }
            for (int c = 0; c < 6; c++) {
                if (row.getCell(c) == null) {
                    continue;
                }
                String t = com.pva.excel.CellValues.rawCellText(row.getCell(c)).trim();
                if (t.contains("对比") || t.contains("上一版") || t.contains("暂无可对比") || t.contains("没有差异")) {
                    return;
                }
            }
        }
        assertTrue(false, "差异 sheet 应有说明标题行");
    }

    private static boolean hasPivotTableParts(byte[] xlsx) throws IOException {
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(xlsx))) {
            ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                String n = e.getName();
                if (n.startsWith("xl/pivotTables/") || n.startsWith("xl/pivotCacheDefinition")
                        || n.startsWith("xl/pivotCacheRecords")) {
                    return true;
                }
            }
        }
        return false;
    }

    private static String sheetXmlContaining(byte[] xlsx, String needle1, String needle2) throws IOException {
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(xlsx))) {
            ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                if (!e.getName().startsWith("xl/worksheets/sheet") || !e.getName().endsWith(".xml")) {
                    continue;
                }
                String xml = new String(zis.readAllBytes(), StandardCharsets.UTF_8);
                if (xml.contains(needle1) || xml.contains(needle2)) {
                    return xml;
                }
            }
        }
        return null;
    }

    private static Sheet findSheet(Workbook wb, String must, String also) {
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            String name = wb.getSheetName(i);
            if (name != null && name.contains(must) && (also == null || name.contains(also))) {
                return wb.getSheetAt(i);
            }
        }
        return null;
    }
}
