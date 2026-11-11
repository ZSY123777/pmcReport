package com.pva.proddemand;

import com.pva.service.PvaProdDemandPlanService;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Comment;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * 端到端：库里 PP_ProdDetail.NoteText → 导出 xlsx 对应格子批注。
 * 用真实版本 202610W5 校验，含用户举例的那一行。
 */
@SpringBootTest
class PpExportNotesLiveTest {

    private static final String VERSION = "202610W5";
    private static final String PROJECT = "8x200G OSFP224 ZFR8-2  Ara A0";
    private static final LocalDate WEEK = LocalDate.of(2026, 10, 8);

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private PvaProdDemandPlanService planService;

    @Test
    @Timeout(value = 10, unit = TimeUnit.MINUTES)
    void dbNotesLandOnCells() throws Exception {
        List<Map<String, Object>> notes = jdbc.queryForList(
                "SELECT PC, ProjectName, ProjectCode, BatchQty, LineType, ProcessStage, Item, PeriodDate, NoteText "
                        + "FROM dbo.PP_ProdDetail WHERE UploadUser='admin' AND VersionNo=? "
                        + "AND NoteText IS NOT NULL AND NoteText<>''", VERSION);
        assumeTrue(!notes.isEmpty(), "版本 " + VERSION + " 库里没有批注，先在页面录入");

        String expected = null;
        for (Map<String, Object> n : notes) {
            if (PROJECT.equals(String.valueOf(n.get("ProjectName")).trim())
                    && "Lab".equalsIgnoreCase(String.valueOf(n.get("LineType")).trim())
                    && "Module".equalsIgnoreCase(String.valueOf(n.get("ProcessStage")).trim())
                    && "Plan Input".equalsIgnoreCase(String.valueOf(n.get("Item")).trim())
                    && WEEK.equals(toDate(n.get("PeriodDate")))) {
                expected = String.valueOf(n.get("NoteText")).trim();
            }
        }
        assumeTrue(expected != null, "库里没有用户举例的那条批注");

        byte[] bytes = planService.exportExcel("admin", VERSION, null, null, "full");
        Path out = Path.of("target", "pp-notes-export.xlsx");
        Files.createDirectories(out.getParent());
        Files.write(out, bytes);

        Map<String, byte[]> zip = readZip(bytes);
        Map<String, String> parts = verifyOoxml(zip);

        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            Sheet detail = findSheet(wb, "投产明细", "填写");
            assertNotNull(detail, "投产明细 sheet");
            Row header = detail.getRow(2);
            assertNotNull(header);
            PpSheetLayout layout = PpSheetLayout.forYieldOrDetailHeader(header);
            Map<LocalDate, Integer> weekCol = PpDetailWeekColumns.dateToColumnMap(detail, layout, 3);
            Integer col1 = weekCol.get(WEEK);
            assertNotNull(col1, "导出表头里找不到周 2026-10-08 的列");

            String[] carry = new String[8];
            int found = 0;
            for (int r = 3; r <= detail.getLastRowNum(); r++) {
                Row row = detail.getRow(r);
                if (row == null) {
                    continue;
                }
                String item = cellText(row, layout.itemCol);
                if (!PpDetailImportBounds.isKnownDetailItem(item)) {
                    continue;
                }
                String project = carryText(carry, 3, cellText(row, layout.projectNameCol));
                String batch = carryText(carry, 5, cellText(row, layout.batchQtyCol));
                String line = carryText(carry, 6, cellText(row, layout.lineTypeCol));
                String stage = carryText(carry, 7, cellText(row, layout.processStageCol));
                if (!project.equals(PROJECT) || !batch.equals("1000")
                        || !line.equalsIgnoreCase("Lab") || !stage.equalsIgnoreCase("Module")
                        || !item.equalsIgnoreCase("Plan Input")) {
                    continue;
                }
                found++;
                Cell cell = row.getCell(col1 - 1);
                assertNotNull(cell, "目标格子不存在");
                Comment comment = cell.getCellComment();
                assertNotNull(comment, "行 " + (r + 1) + " 周列 " + col1 + " 没有批注");
                assertEquals(expected, comment.getString().getString().trim(),
                        "行 " + (r + 1) + " 批注内容不对");
                // 批注框钉在格子上（0-based 行）
                String box = parts.get("vml");
                assertTrue(box.contains("<x:Row>" + r + "</x:Row>"), "vml 缺少行锚点 " + r);
            }
            assertTrue(found > 0, "导出里没找到该项目 Lab Module Plan Input 行");
        }
    }

    /** OOXML 层校验：comments 与 vml 一致、legacyDrawing 位置合法。 */
    private static Map<String, String> verifyOoxml(Map<String, byte[]> zip) {
        String detailPath = detailSheetPath(zip);
        assertNotNull(detailPath, "找不到投产明细 worksheet part");

        String sheetXml = new String(zip.get(detailPath), StandardCharsets.UTF_8);
        int legacy = sheetXml.indexOf("<legacyDrawing");
        assertTrue(legacy >= 0, "投产明细缺 legacyDrawing（批注图形引用）");
        int extLst = sheetXml.indexOf("<extLst");
        assertTrue(extLst < 0 || legacy < extLst, "legacyDrawing 必须在 extLst 之前");

        String base = detailPath.substring(detailPath.lastIndexOf('/') + 1);
        String rels = new String(zip.get("xl/worksheets/_rels/" + base + ".rels"), StandardCharsets.UTF_8);
        String vmlPart = relTarget(rels, relAttr(rels, "vmlDrawing"));
        String commentsPart = relTarget(rels, relAttr(rels, "comments"));
        assertNotNull(vmlPart, "投产明细缺 vmlDrawing 关系");
        assertNotNull(commentsPart, "投产明细缺 comments 关系");

        String comments = new String(zip.get(vmlPrefix(commentsPart)), StandardCharsets.UTF_8);
        String vml = new String(zip.get(vmlPrefix(vmlPart)), StandardCharsets.UTF_8);
        int commentCount = countOccurrences(comments, "<comment ");
        int shapeCount = countOccurrences(vml, "<v:shape ");
        assertTrue(commentCount > 0, "comments part 没有批注");
        assertEquals(commentCount, shapeCount, "comments 与 vml 批注数不一致，Excel 会修复删批注");

        String types = new String(zip.get("[Content_Types].xml"), StandardCharsets.UTF_8);
        assertTrue(types.contains("comments"), "[Content_Types] 缺 comments 声明");

        Map<String, String> parts = new LinkedHashMap<>();
        parts.put("vml", vml);
        return parts;
    }

    private static String vmlPrefix(String part) {
        return part;
    }

    private static Map<String, byte[]> readZip(byte[] xlsx) throws Exception {
        Map<String, byte[]> zip = new LinkedHashMap<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(xlsx))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                zip.put(entry.getName(), zis.readAllBytes());
            }
        }
        return zip;
    }

    private static String detailSheetPath(Map<String, byte[]> zip) {
        String wb = new String(zip.get("xl/workbook.xml"), StandardCharsets.UTF_8);
        String rels = new String(zip.get("xl/_rels/workbook.xml.rels"), StandardCharsets.UTF_8);
        java.util.regex.Matcher rel = java.util.regex.Pattern.compile("<Relationship\\b([^>]*)/?>").matcher(rels);
        Map<String, String> idToTarget = new LinkedHashMap<>();
        while (rel.find()) {
            idToTarget.put(attr(rel.group(1), "Id"), attr(rel.group(1), "Target"));
        }
        java.util.regex.Matcher sheet = java.util.regex.Pattern.compile("<sheet\\b([^>]*)/?>").matcher(wb);
        while (sheet.find()) {
            String name = attr(sheet.group(1), "name");
            if (name.contains("投产明细") && name.contains("填写")) {
                String target = idToTarget.get(attr(sheet.group(1), "r:id"));
                if (target != null) {
                    int slash = target.lastIndexOf('/');
                    return "xl/worksheets/" + (slash >= 0 ? target.substring(slash + 1) : target);
                }
            }
        }
        return null;
    }

    /** rels 里按 Type 关键字取 Target 并解析成 zip 路径。 */
    private static String relTarget(String rels, String typeWord) {
        if (typeWord == null) {
            return null;
        }
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("<Relationship\\b([^>]*)/?>").matcher(rels);
        while (m.find()) {
            if (attr(m.group(1), "Type").endsWith("/" + typeWord)) {
                String target = attr(m.group(1), "Target");
                if (target.startsWith("../")) {
                    return "xl/" + target.substring(3);
                }
                if (target.startsWith("/")) {
                    return target.substring(1);
                }
                return "xl/worksheets/" + target;
            }
        }
        return null;
    }

    private static String relAttr(String rels, String typeWord) {
        return typeWord;
    }

    private static int countOccurrences(String xml, String tag) {
        int count = 0;
        int i = 0;
        while ((i = xml.indexOf(tag, i)) >= 0) {
            count++;
            i += tag.length();
        }
        return count;
    }

    private static LocalDate toDate(Object raw) {
        if (raw instanceof java.sql.Date) {
            return ((java.sql.Date) raw).toLocalDate();
        }
        if (raw instanceof java.util.Date) {
            return new java.sql.Date(((java.util.Date) raw).getTime()).toLocalDate();
        }
        return null;
    }

    private static String carryText(String[] carry, int index, String current) {
        if (current != null && !current.isEmpty()) {
            carry[index] = current;
        }
        return carry[index] == null ? "" : carry[index];
    }

    private static String cellText(Row row, int col0) {
        if (row == null || col0 < 0) {
            return "";
        }
        Cell cell = row.getCell(col0);
        if (cell != null && cell.getCellType() == org.apache.poi.ss.usermodel.CellType.FORMULA) {
            return "";
        }
        return com.pva.excel.CellValues.rawCellText(cell).trim();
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

    private static String attr(String attrs, String key) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(key + "=\"([^\"]*)\"").matcher(attrs);
        return m.find() ? m.group(1) : "";
    }
}
