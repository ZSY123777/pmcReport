package com.pva.proddemand;

import com.pva.excel.PvaExcelBytes;
import com.pva.service.PvaProdDemandPlanService;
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
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * 导入/导出规则端到端（用户重申版），用用户的真实文件 2026投产需求计划11.5.xlsx：
 * 1. 版本号：今天上传记本周周四版本（202611W2）；
 * 2. 历史边界按版本算（≤ 版本周周一所在周锚点）：即使公式也按缓存值入库，导出全是值；
 * 3. 未来：只入库手填 Plan Input / Real Input；公式不入库（导出按页面重写）；有批注则导入/导出实际值；
 * 4. 总结周列：窗口（上个月 1 号→下个月最后一天）外隐藏、窗口内可见；投产明细旧周列折叠隐藏。
 */
@SpringBootTest
class PpImportRuleLiveTest {

    private static final String TEST_USER = "pp-rule-test";

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private PvaProdDemandPlanService planService;

    @Test
    @Timeout(value = 20, unit = TimeUnit.MINUTES)
    void handTypedValuesWin() throws Exception {
        Path file = Path.of("C:", "Users", "eva.zhan", "Downloads", "2026投产需求计划11.5.xlsx");
        if (!Files.isRegularFile(file)) {
            file = Path.of("data", "pp-upload", "admin", "202611W1.xlsx");
        }
        assumeTrue(Files.isRegularFile(file), "缺少测试导入文件 " + file);
        System.out.println("import file=" + file);

        // 1) 导入：今天 11.11（周四 11.12）→ 版本 202611W2
        Map<String, Object> imp;
        try (InputStream in = PvaExcelBytes.openExcelStream(file)) {
            imp = new PpProdDemandImporter(jdbc).importWorkbook(in, TEST_USER);
        }
        String ver = String.valueOf(imp.get("versionNo"));
        System.out.println("import version=" + ver + " detail=" + imp.get("PP_ProdDetail"));
        assertEquals("202611W2", ver, "今天 2026-11-11 的上传应记 202611W2");

        // 2) 历史（≤11.8）手填 Module Plan Input 入库；期望值以文件实际为准（实际值优先）
        List<Map<String, Object>> hist = jdbc.queryForList(
                "SELECT QtyValue FROM dbo.PP_ProdDetail WHERE UploadUser=? AND VersionNo=? "
                        + "AND ProjectName LIKE N'%3.2T MBOM%' AND ProcessStage='Module' "
                        + "AND LOWER(Item) LIKE '%plan%input%' AND LOWER(Item) NOT LIKE '%output%' "
                        + "AND PeriodDate='2026-11-01'",
                TEST_USER, ver);
        System.out.println("3.2T MBOM Module PI @11.1 = " + hist);
        assertTrue(!hist.isEmpty(), "手填的 Module Plan Input（历史周 11.1）没有入库");
        BigDecimal expectPi = new BigDecimal(String.valueOf(hist.get(0).get("QtyValue")));
        Integer futurePoNoNote = jdbc.queryForObject(
                "SELECT COUNT(*) FROM dbo.PP_ProdDetail WHERE UploadUser=? AND VersionNo=? "
                        + "AND LOWER(Item) LIKE '%plan%output%' AND PeriodDate > '2026-11-08' "
                        + "AND QtyValue IS NOT NULL AND (NoteText IS NULL OR LTRIM(RTRIM(NoteText))='')",
                Integer.class, TEST_USER, ver);
        System.out.println("future Plan Output without note stored=" + futurePoNoNote);
        assertTrue(futurePoNoNote != null && futurePoNoNote == 0,
                "未来 Plan Output 无批注不应入库公式缓存: " + futurePoNoNote);
        Integer futureHandPi = jdbc.queryForObject(
                "SELECT COUNT(*) FROM dbo.PP_ProdDetail WHERE UploadUser=? AND VersionNo=? "
                        + "AND LOWER(Item) LIKE '%plan%input%' AND LOWER(Item) NOT LIKE '%output%' "
                        + "AND PeriodDate > '2026-11-08' AND QtyValue IS NOT NULL",
                Integer.class, TEST_USER, ver);
        System.out.println("future hand-typed Plan Input stored cells=" + futureHandPi);
        assertTrue(futureHandPi != null && futureHandPi > 0, "未来周手填 Plan Input 应有入库: " + futureHandPi);

        // 3) 导出该版本
        byte[] bytes = planService.exportExcel(TEST_USER, ver, null, null, "full");
        Path out = Path.of("target", "pp-rule-export.xlsx");
        Files.createDirectories(out.getParent());
        Files.write(out, bytes);

        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            Sheet detail = findSheet(wb, "投产明细", "填写");
            assertNotNull(detail, "投产明细 sheet");
            PpSheetLayout layout = PpSheetLayout.forYieldOrDetailHeader(detail.getRow(2));
            Map<LocalDate, Integer> weekCol = PpDetailWeekColumns.dateToColumnMap(detail, layout, 3);

            // 3a) 历史 11.1：手填值按数值显示（实际值优先，不得被公式替代）
            Integer col1101 = weekCol.get(LocalDate.of(2026, 11, 1));
            assertNotNull(col1101, "11.1 周列不存在");
            Row piRow = findModulePiRow(detail, layout, "3.2T MBOM");
            Cell histCell = piRow.getCell(col1101 - 1);
            System.out.println("11.1 Module PI cell type=" + (histCell == null ? "null" : histCell.getCellType()));
            assertTrue(histCell != null && histCell.getCellType() == CellType.NUMERIC,
                    "历史周 11.1 的 Module PI 应为手填数值");
            assertEquals(expectPi.doubleValue(), histCell.getNumericCellValue(), 0.001,
                    "11.1 Module PI 应为文件手填值 " + expectPi);

            // 3b) 投产明细：旧周列折叠隐藏，当前周可见
            Integer col1022 = weekCol.get(LocalDate.of(2026, 10, 22));
            if (col1022 != null) {
                assertTrue(detail.isColumnHidden(col1022 - 1), "旧周 10.22 应折叠隐藏");
            }
            Integer col1115 = weekCol.get(LocalDate.of(2026, 11, 15));
            if (col1115 != null) {
                assertFalse(detail.isColumnHidden(col1115 - 1), "未来周 11.15 不应隐藏");
            }

            // 3c) 总结：窗口（上个月～下个月，今天 11 月 → 2026/10/1～2026/12/31）外周列隐藏，窗口内可见。
            // 模板右侧第二套表头（数值/公式型垃圾列）按设计隐藏，不算真周列。
            Sheet summary = findSheet(wb, "总结", null);
            assertNotNull(summary, "总结 sheet");
            Row sumHeader = summary.getRow(2);
            assertNotNull(sumHeader, "总结表头行");
            int checked = 0;
            for (int c = 0; c < sumHeader.getLastCellNum(); c++) {
                Cell cell = sumHeader.getCell(c);
                if (cell == null || cell.getCellType() == CellType.FORMULA
                        || cell.getCellType() == CellType.NUMERIC) {
                    continue;
                }
                LocalDate d = PpExportSheetStyles.dateAt(cell);
                if (d == null) {
                    continue;
                }
                checked++;
                boolean hidden = summary.isColumnHidden(c);
                if (PpSummaryReportWindow.contains(d)) {
                    assertFalse(hidden, "总结窗口内周列不应隐藏: " + d);
                } else {
                    assertTrue(hidden, "总结窗口外周列应隐藏: " + d);
                }
            }
            System.out.println("summary week columns checked=" + checked);
            assertTrue(checked > 5, "总结周列解析异常: " + checked);
        }
    }

    private static Row findModulePiRow(Sheet detail, PpSheetLayout layout, String projectPart) {
        for (int r = 3; r <= detail.getLastRowNum(); r++) {
            Row row = detail.getRow(r);
            if (row == null) {
                continue;
            }
            if (text(row, layout.projectNameCol).contains(projectPart)
                    && "Module".equalsIgnoreCase(text(row, layout.processStageCol))
                    && "Plan Input".equalsIgnoreCase(text(row, layout.itemCol))) {
                return row;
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

    private static String text(Row row, int col0) {
        if (row == null || col0 < 0) {
            return "";
        }
        Cell cell = row.getCell(col0);
        if (cell != null && cell.getCellType() == CellType.FORMULA) {
            return "";
        }
        return com.pva.excel.CellValues.rawCellText(cell).trim();
    }

    @org.junit.jupiter.api.AfterEach
    void cleanup() {
        jdbc.update("DELETE FROM dbo.PP_ProdDetail WHERE UploadUser=?", TEST_USER);
        jdbc.update("DELETE FROM dbo.PP_Yield WHERE UploadUser=?", TEST_USER);
        jdbc.update("DELETE FROM dbo.PP_BetaRamp WHERE UploadUser=?", TEST_USER);
    }
}
