package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.ss.util.CellRangeAddress;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 导出 xlsx：合并区合法性、明细/良率表头冒烟。 */
final class PpExportMergeAssert {

    private static final Pattern MERGE = Pattern.compile("<mergeCell ref=\"([A-Z]+)(\\d+):([A-Z]+)(\\d+)\"/>");

    private PpExportMergeAssert() {
    }

    static void assertNoDegenerateMerges(byte[] xlsx) throws IOException {
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(xlsx))) {
            ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                if (!e.getName().startsWith("xl/worksheets/sheet") || !e.getName().endsWith(".xml")) {
                    continue;
                }
                String xml = new String(zis.readAllBytes(), StandardCharsets.UTF_8);
                Matcher m = MERGE.matcher(xml);
                while (m.find()) {
                    String part = e.getName();
                    String ref = m.group(0);
                    boolean ok = PpTemplateExporter.isValidMergeRef(m.group(1), Integer.parseInt(m.group(2)),
                            m.group(3), Integer.parseInt(m.group(4)));
                    assertFalse(!ok, part + " has invalid merge " + ref);
                }
            }
        }
    }

    static void assertPcExportHeadersAndData(byte[] xlsx) throws Exception {
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(xlsx))) {
            Sheet detail = findSheet(wb, "投产明细", "填写");
            assertNotNull(detail, "detail sheet");
            Row dataRow = detail.getRow(PpPlanSheetRows.DATA_START_ROW_0);
            assertNotNull(dataRow, "detail data row");
            assertTrue(dataRow.getPhysicalNumberOfCells() > 5,
                    "detail data row should have values");

            Sheet yield = findSheet(wb, "良率", null);
            assertNotNull(yield, "yield sheet");
            Row header = yield.getRow(PpPlanSheetRows.HEADER_ROW_0);
            assertNotNull(header, "yield header row");
            for (int i = 0; i < yield.getNumMergedRegions(); i++) {
                CellRangeAddress r = yield.getMergedRegion(i);
                boolean badHeaderBand = r.getFirstRow() == PpPlanSheetRows.HEADER_ROW_0
                        && r.getLastRow() == PpPlanSheetRows.HEADER_ROW_0
                        && r.getFirstColumn() >= 4 && r.getLastColumn() >= 10;
                assertFalse(badHeaderBand,
                        "yield must not merge PC~priority headers: " + r.formatAsString());
            }
        }
    }

    private static Sheet findSheet(Workbook wb, String must, String also) {
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            String name = wb.getSheetName(i);
            if (name == null) {
                continue;
            }
            if (must != null && !name.contains(must)) {
                continue;
            }
            if (also != null && !name.contains(also)) {
                continue;
            }
            return wb.getSheetAt(i);
        }
        if (also == null) {
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                String name = wb.getSheetName(i);
                if (name != null && must != null && name.contains(must)) {
                    return wb.getSheetAt(i);
                }
            }
        }
        return null;
    }
}