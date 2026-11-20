package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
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
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.xml.parsers.DocumentBuilderFactory;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * 导出结构验证：用库里已有版本直接导出，检查每个 sheet 的关键内容是否还在。
 * 防止「明细没了 / 透视表丢了 / 总结全 - / 良率表头缺」这类回归。
 */
@SpringBootTest
class PpExportStructureVerifyTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PpUploadTemplateStore templateStore;

    @Autowired
    private PpBundledTemplate bundledTemplate;

    @Test
    @Timeout(value = 15, unit = TimeUnit.MINUTES)
    void exportKeepsAllSheetsAndData() throws Exception {
        List<Map<String, Object>> vers = jdbc.queryForList(
                "SELECT TOP 1 UploadUser, VersionNo, COUNT(DISTINCT RowNo) AS N "
                        + "FROM dbo.PP_ProdDetail GROUP BY UploadUser, VersionNo "
                        + "ORDER BY MAX(UploadTime) DESC");
        assumeTrue(!vers.isEmpty(), "库内没有投产明细数据");
        String user = String.valueOf(vers.get(0).get("UploadUser"));
        String ver = String.valueOf(vers.get(0).get("VersionNo"));
        long dbRows = ((Number) vers.get(0).get("N")).longValue();
        System.out.println("[verify] user=" + user + " ver=" + ver + " dbDetailRows=" + dbRows);

        long t0 = System.currentTimeMillis();
        byte[] xlsx = new PpProdDemandExporter(jdbc, templateStore, bundledTemplate).export(user, ver);
        long ms = System.currentTimeMillis() - t0;
        System.out.println("[verify] exportMs=" + ms + " bytes=" + xlsx.length);
        assertTrue(xlsx != null && xlsx.length > 100_000, "导出文件过小");
        java.nio.file.Path dump = java.nio.file.Path.of("target", "verify-export.xlsx");
        java.nio.file.Files.createDirectories(dump.getParent());
        java.nio.file.Files.write(dump, xlsx);
        System.out.println("[verify] dumped -> " + dump.toAbsolutePath());

        // 0. 逐 sheet 校验 XML 合法性（Excel 报「XML 错误 sheet7」就是这里）
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(xlsx))) {
            ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                String n = e.getName();
                if (!n.startsWith("xl/worksheets/sheet") || !n.endsWith(".xml")) {
                    continue;
                }
                byte[] data = zis.readAllBytes();
                try {
                    DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
                    f.setNamespaceAware(true);
                    f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
                    f.newDocumentBuilder().parse(new ByteArrayInputStream(data));
                } catch (Exception ex) {
                    int line = -1;
                    String msg = String.valueOf(ex.getMessage());
                    if (ex instanceof org.xml.sax.SAXParseException) {
                        line = ((org.xml.sax.SAXParseException) ex).getLineNumber();
                    }
                    String snippet = "";
                    if (line > 0) {
                        String[] lines = new String(data, java.nio.charset.StandardCharsets.UTF_8).split("\n");
                        if (line - 1 < lines.length) {
                            String l = lines[line - 1];
                            snippet = l.substring(0, Math.min(400, l.length()));
                        }
                    }
                    throw new AssertionError("XML 损坏 " + n + " : " + msg
                            + " line=" + line + "\n>>> " + snippet, ex);
                }
            }
        }

        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(xlsx))) {
            // 1. 关键 sheet 必须都在
            for (String name : new String[]{"投产明细（填写）", "良率", "总结"}) {
                assertNotNull(findSheet(wb, name), "缺少 sheet: " + name);
            }
            System.out.println("[verify] sheets=" + wb.getNumberOfSheets());

            // 2. 投产明细：表头在第 1 行（模板已改造，辅助列已删）
            Sheet detail = findSheet(wb, "投产明细（填写）");
            int dHeadRow0 = -1;
            for (int r = 0; r <= 5; r++) {
                Row rr = detail.getRow(r);
                if (rr == null) {
                    continue;
                }
                boolean hasItem = false;
                for (int c = 0; c < Math.min(rr.getLastCellNum(), 40); c++) {
                    if ("Item".equalsIgnoreCase(cellText(rr, c))) {
                        hasItem = true;
                        break;
                    }
                }
                if (hasItem) {
                    dHeadRow0 = r;
                    break;
                }
            }
            System.out.println("[verify] detail headerRow(0-based)=" + dHeadRow0);
            assertTrue(dHeadRow0 >= 0, "明细找不到 Item 表头行");
            Row head = detail.getRow(dHeadRow0);
            PpSheetLayout layout = PpSheetLayout.forYieldOrDetailHeader(head);
            System.out.println("[verify] layout pcCol=" + layout.pcCol + " itemCol=" + layout.itemCol
                    + " processSubCol=" + layout.processSubCol + " priorityCol=" + layout.priorityCol);
            assertTrue(layout.pcCol >= 0, "明细未识别到 PC 列");
            assertTrue(layout.itemCol > layout.pcCol, "明细 Item 应在 PC 右侧");
            int pcVals = 0;
            int itemVals = 0;
            for (int r = dHeadRow0 + 1; r <= Math.min(detail.getLastRowNum(), dHeadRow0 + 40); r++) {
                Row row = detail.getRow(r);
                if (row == null) {
                    continue;
                }
                if (!cellText(row, layout.pcCol).isEmpty()) {
                    pcVals++;
                }
                if (!cellText(row, layout.itemCol).isEmpty()) {
                    itemVals++;
                }
            }
            System.out.println("[verify] detail pcVals=" + pcVals + " itemVals=" + itemVals
                    + " lastRow=" + detail.getLastRowNum());
            assertTrue(pcVals > 0, "明细数据区 PC 全空（数据没写进去）");
            assertTrue(itemVals > 0, "明细数据区 Item 全空（数据没写进去）");

            // 3. 良率：表头同样在第 1 行
            Sheet yield = findSheet(wb, "良率");
            int yHeadRow0 = -1;
            for (int r = 0; r <= 5; r++) {
                Row rr = yield.getRow(r);
                if (rr == null) {
                    continue;
                }
                for (int c = 0; c < Math.min(rr.getLastCellNum(), 40); c++) {
                    if ("Item".equalsIgnoreCase(cellText(rr, c))) {
                        yHeadRow0 = r;
                        break;
                    }
                }
                if (yHeadRow0 >= 0) {
                    break;
                }
            }
            System.out.println("[verify] yield headerRow(0-based)=" + yHeadRow0);
            assertTrue(yHeadRow0 >= 0, "良率找不到 Item 表头行");
            Row yHead = yield.getRow(yHeadRow0);
            PpSheetLayout yLayout = PpSheetLayout.forYieldOrDetailHeader(yHead);
            assertTrue(!cellText(yHead, yLayout.pcCol).isEmpty(), "良率 PC 表头丢了");
            assertTrue(!cellText(yHead, yLayout.itemCol).isEmpty(), "良率 Item 表头丢了");
            int avgCol = -1;
            for (int c = yLayout.itemCol; c < yLayout.itemCol + 5; c++) {
                if ("AVG".equalsIgnoreCase(cellText(yHead, c))) {
                    avgCol = c;
                    break;
                }
            }
            int midFilled = 0;
            for (int c = yLayout.pcCol + 1; c < yLayout.itemCol; c++) {
                if (!cellText(yHead, c).isEmpty()) {
                    midFilled++;
                }
            }
            System.out.println("[verify] yield pcCol=" + yLayout.pcCol + " itemCol=" + yLayout.itemCol
                    + " avgCol=" + avgCol + " midFilled=" + midFilled);
            assertTrue(avgCol > 0, "良率 AVG 表头丢了");
            assertTrue(midFilled >= 5, "良率 PC→Item 表头缺失过多，只有 " + midFilled + " 个");

            // 4. 总结：必须是公式，不能全是 "-"
            Sheet summary = findSheet(wb, "总结");
            int sHeadRow0 = 2;
            for (int r = 0; r <= 8; r++) {
                Row rr = summary.getRow(r);
                if (rr == null) {
                    continue;
                }
                int dateCells = 0;
                for (int c = 0; c < Math.min(rr.getLastCellNum(), 200); c++) {
                    if (PpExportSheetStyles.dateAt(rr.getCell(c)) != null) {
                        dateCells++;
                    }
                }
                if (dateCells >= 3) {
                    sHeadRow0 = r;
                    break;
                }
            }
            System.out.println("[verify] summary headerRow(0-based)=" + sHeadRow0);
            int formulaCells = 0;
            int dashCells = 0;
            for (int r = sHeadRow0 + 1; r <= summary.getLastRowNum(); r++) {
                Row row = summary.getRow(r);
                if (row == null) {
                    continue;
                }
                for (int c = 0; c < Math.min(row.getLastCellNum(), 140); c++) {
                    Cell cell = row.getCell(c);
                    if (cell == null) {
                        continue;
                    }
                    if (cell.getCellType() == CellType.FORMULA) {
                        formulaCells++;
                    } else if ("-".equals(cellText(row, c))) {
                        dashCells++;
                    }
                }
            }
            System.out.println("[verify] summary formulaCells=" + formulaCells + " dashCells=" + dashCells);
            assertTrue(formulaCells > 50, "总结公式太少，实际 " + formulaCells);

            // 5. 汇总 sheet 还在
            assertNotNull(findSheet(wb, "投产汇总-周"), "投产汇总-周 丢了");
            assertNotNull(findSheet(wb, "项目投产汇总-月度"), "项目投产汇总-月度 丢了");

            // 6. 全簿合并区自检：不应存在互相重叠的合并
            int overlaps = 0;
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                Sheet sh = wb.getSheetAt(i);
                for (int a = 0; a < sh.getNumMergedRegions(); a++) {
                    org.apache.poi.ss.util.CellRangeAddress ra = sh.getMergedRegion(a);
                    for (int b = a + 1; b < sh.getNumMergedRegions(); b++) {
                        org.apache.poi.ss.util.CellRangeAddress rb = sh.getMergedRegion(b);
                        boolean hit = ra.getFirstRow() <= rb.getLastRow()
                                && rb.getFirstRow() <= ra.getLastRow()
                                && ra.getFirstColumn() <= rb.getLastColumn()
                                && rb.getFirstColumn() <= ra.getLastColumn();
                        if (hit) {
                            overlaps++;
                        }
                    }
                }
            }
            System.out.println("[verify] overlappingMergedRegions=" + overlaps);
            assertTrue(overlaps == 0, "存在重叠合并区 " + overlaps + " 处");
        }
    }

    private static Sheet findSheet(Workbook wb, String contains) {
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            String n = wb.getSheetName(i);
            if (n != null && n.replace(" ", "").contains(contains.replace(" ", ""))) {
                return wb.getSheetAt(i);
            }
        }
        return null;
    }

    private static String cellText(Row row, int c) {
        if (row == null || row.getCell(c) == null) {
            return "";
        }
        String t = com.pva.excel.CellValues.rawCellText(row.getCell(c));
        return t == null ? "" : t.trim();
    }
}