package com.poi.modelprodsales.rollup;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.integrate.ModelProdSalesLayout;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.YearMonth;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesRollupEngineTest {
    private static final YearMonth PERIOD = YearMonth.of(2026, 7);

    @Test
    void stacksTwoPlantBlocksAndRewritesSecondFormula() throws Exception {
        ModelProdSalesRollupResult result = ModelProdSalesRollupEngine.rollup(Arrays.asList(
                new ModelProdSalesRollupEngine.NamedBytes("first.xlsx", fullWorkbook("same-key", false)),
                new ModelProdSalesRollupEngine.NamedBytes("second.xlsx", fullWorkbook("same-key", true))),
                PERIOD, null);

        try (XSSFWorkbook output = new XSSFWorkbook(new ByteArrayInputStream(result.getBytes()))) {
            Sheet sheet = output.getSheet("1000");
            int data0 = ModelProdSalesLayout.rowDataStart() - 1;
            int suite = ModelProdSalesLayout.ROWS_PER_BLOCK;
            assertEquals(data0 + suite * 2 - 1 + 2, sheet.getLastRowNum());
            assertEquals("same-key", sheet.getRow(data0).getCell(0).getStringCellValue());
            assertEquals("same-key", sheet.getRow(data0 + suite).getCell(0).getStringCellValue());
            assertEquals("A" + (data0 + suite + 1) + "+1", sheet.getRow(data0 + suite).getCell(1).getCellFormula());
        }
        assertEquals(Integer.valueOf(2), result.getSetCounts().get("1000"));
        String packed = new String(result.getBytes(), java.nio.charset.StandardCharsets.ISO_8859_1);
        assertFalse(packed.contains("xl/vbaProject.bin"), "汇总不再嵌排序/生成汇总宏");
    }

    @Test
    void dataModeFlattensFormulasToValues() throws Exception {
        ModelProdSalesRollupResult result = ModelProdSalesRollupEngine.rollup(Arrays.asList(
                new ModelProdSalesRollupEngine.NamedBytes("first.xlsx", fullWorkbook("k1", true)),
                new ModelProdSalesRollupEngine.NamedBytes("second.xlsx", fullWorkbook("k2", true))),
                PERIOD, null, false);

        try (XSSFWorkbook output = new XSSFWorkbook(new ByteArrayInputStream(result.getBytes()))) {
            Sheet plant = output.getSheet("1000");
            int data0 = ModelProdSalesLayout.rowDataStart() - 1;
            int suite = ModelProdSalesLayout.ROWS_PER_BLOCK;
            assertTrue(plant.getRow(data0).getCell(1).getCellType() != CellType.FORMULA);
            assertTrue(plant.getRow(data0 + suite).getCell(1).getCellType() != CellType.FORMULA);
        }
    }

    @Test
    void rewritesCrossSheetProjectSummaryRefsBySuite() throws Exception {
        // 同簿「项目汇总 ↔ 产销表」：第二套叠加后，产销表公式应指向第二套项目汇总起始行
        ModelProdSalesRollupResult result = ModelProdSalesRollupEngine.rollup(Arrays.asList(
                new ModelProdSalesRollupEngine.NamedBytes("first.xlsx",
                        workbookWithCrossSheetLink("k1", false)),
                new ModelProdSalesRollupEngine.NamedBytes("second.xlsx",
                        workbookWithCrossSheetLink("k2", true))),
                PERIOD, null);

        try (XSSFWorkbook output = new XSSFWorkbook(new ByteArrayInputStream(result.getBytes()))) {
            Sheet plant = output.getSheet("1000");
            Sheet project = output.getSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            int projectSuite = ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES.length;
            int projectDataStart = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW + 1;
            int plantData0 = ModelProdSalesLayout.rowDataStart() - 1;
            int plantSuite = ModelProdSalesLayout.ROWS_PER_BLOCK;
            assertEquals(projectDataStart - 1 + projectSuite * 2 - 1, project.getLastRowNum());
            // 第二套产销表首行
            String plantFormula = plant.getRow(plantData0 + plantSuite).getCell(1).getCellFormula().replace("'", "");
            assertEquals(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME + "!A" + (projectDataStart + projectSuite), plantFormula);
            // 反向：项目汇总第二套首行公式指向第二套产销表首行
            int projectSecondStart0 = projectDataStart - 1 + projectSuite;
            String projectFormula = project.getRow(projectSecondStart0).getCell(1).getCellFormula().replace("'", "");
            assertEquals("1000!B" + (plantData0 + plantSuite + 1), projectFormula);
        }
        assertEquals(Integer.valueOf(2), result.getSetCounts().get(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME));
        assertEquals(Integer.valueOf(2), result.getSetCounts().get("1000"));
    }

    @Test
    void keepsHiddenSummaryAndStacksPlantSuites() throws Exception {
        // 「汇总」叠入后隐藏；厂别套仍按来源叠两套
        ModelProdSalesRollupResult result = ModelProdSalesRollupEngine.rollup(Arrays.asList(
                new ModelProdSalesRollupEngine.NamedBytes("first.xlsx",
                        workbookWithSummarySumOfPlant("k1")),
                new ModelProdSalesRollupEngine.NamedBytes("second.xlsx",
                        workbookWithSummarySumOfPlant("k2"))),
                PERIOD, null);

        try (XSSFWorkbook output = new XSSFWorkbook(new ByteArrayInputStream(result.getBytes()))) {
            assertNotNull(output.getSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME),
                    "叠表终表应留下汇总");
            assertTrue(output.isSheetHidden(
                    output.getSheetIndex(ModelProdSalesConstants.SUMMARY_SHEET_NAME)));
            // 最终汇总暂时关闭「集团汇总」（2026-12-03）
            assertNull(output.getSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME));
            Sheet plant = output.getSheet("1000");
            int data0 = ModelProdSalesLayout.rowDataStart() - 1;
            int suite = ModelProdSalesLayout.ROWS_PER_BLOCK;
            assertEquals(data0 + suite * 2 - 1 + 2, plant.getLastRowNum());
            assertEquals("k1", plant.getRow(data0).getCell(0).getStringCellValue());
            assertEquals("k2", plant.getRow(data0 + suite).getCell(0).getStringCellValue());
        }
        assertEquals(Integer.valueOf(2), result.getSetCounts().get(ModelProdSalesConstants.SUMMARY_SHEET_NAME),
                String.valueOf(result.getSetCounts()));
        assertEquals(Integer.valueOf(2), result.getSetCounts().get("1000"),
                String.valueOf(result.getSetCounts()));
    }

    @Test
    void buildsGroupSummaryWhenSourcesLackTheSheet() throws Exception {
        // 最终汇总暂时关闭「集团汇总」（2026-12-03）：不补建
        ModelProdSalesRollupResult result = ModelProdSalesRollupEngine.rollup(Arrays.asList(
                new ModelProdSalesRollupEngine.NamedBytes("only-summary.xlsx",
                        workbookWithSummarySumOfPlant("k1"))),
                PERIOD, null);

        try (XSSFWorkbook output = new XSSFWorkbook(new ByteArrayInputStream(result.getBytes()))) {
            assertNull(output.getSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME),
                    "最终汇总暂时不应出现集团汇总");
        }
        assertTrue(result.getWarnings().stream().noneMatch(w -> w.contains("集团汇总")),
                () -> String.valueOf(result.getWarnings()));
    }

    @Test
    void stacksGroupSummarySuitesWithTenRowsAndRewritesFormula() throws Exception {
        // 最终汇总暂时关闭「集团汇总」（2026-12-03）：源里有也不进终表
        ModelProdSalesRollupResult result = ModelProdSalesRollupEngine.rollup(Arrays.asList(
                new ModelProdSalesRollupEngine.NamedBytes("first.xlsx",
                        workbookWithGroupSummary("k1")),
                new ModelProdSalesRollupEngine.NamedBytes("second.xlsx",
                        workbookWithGroupSummary("k2"))),
                PERIOD, null);

        try (XSSFWorkbook output = new XSSFWorkbook(new ByteArrayInputStream(result.getBytes()))) {
            assertNull(output.getSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME),
                    "最终汇总暂时不应叠入集团汇总");
        }
        assertNull(result.getSetCounts().get(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME));
    }

    @Test
    void singleFileDoesNotValidateAgainstMonthTemplate() throws Exception {
        // 最终汇总不按月标准验表头：单份缺固定列也可叠
        ModelProdSalesRollupResult result = ModelProdSalesRollupEngine.rollup(Arrays.asList(
                new ModelProdSalesRollupEngine.NamedBytes("bad.xlsx", invalidPlantWorkbook())),
                PERIOD, null);
        assertNotNull(result.getBytes());
    }

    @Test
    void rejectsMisalignedHeadersAcrossSources() throws Exception {
        ModelProdSalesRollupHeaderException ex = assertThrows(ModelProdSalesRollupHeaderException.class,
                () -> ModelProdSalesRollupEngine.rollup(Arrays.asList(
                        new ModelProdSalesRollupEngine.NamedBytes("a.xlsx", fullWorkbook("k1", false)),
                        new ModelProdSalesRollupEngine.NamedBytes("b.xlsx", fullWorkbookWithExtraHeader())),
                        PERIOD, null));
        assertTrue(ex.getMessage().contains("表头不一致") || ex.getMessage().contains("对齐"),
                ex.getMessage());
    }

    @Test
    void allowsPlantOnlyWithoutProjectSummary() throws Exception {
        ModelProdSalesRollupResult result = ModelProdSalesRollupEngine.rollup(Arrays.asList(
                new ModelProdSalesRollupEngine.NamedBytes("data-only.xlsx", plantOnlyWorkbook())),
                PERIOD, null);
        assertNotNull(result.getBytes());
    }

    @Test
    void allowsProjectOnlyWithoutPlantOrSummarySheet() throws Exception {
        ModelProdSalesRollupResult result = ModelProdSalesRollupEngine.rollup(Arrays.asList(
                new ModelProdSalesRollupEngine.NamedBytes("emptyish.xlsx", projectOnlyWorkbook())),
                PERIOD, null);
        assertEquals(Integer.valueOf(1), result.getSetCounts().get(
                ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME));
    }

    @Test
    void rewritesLegacyProjectSummarySheetNameInFormulas() throws Exception {
        // 源簿 Sheet 名与公式仍为旧名「项目汇总」→ 叠表后统一为「项目」
        byte[] src;
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet project = wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME_LEGACY);
            int headerRow = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            for (int r = 0; r < headerRow; r++) {
                project.createRow(r);
            }
            Row header = project.createRow(headerRow);
            List<String> labels = ModelProdSalesRollupHeaderValidator.expectedProjectActiveHeaders(PERIOD);
            for (int i = 0; i < labels.size(); i++) {
                header.createCell(i).setCellValue(labels.get(i));
            }
            int data0 = headerRow + 1;
            for (int i = 0; i < ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES.length; i++) {
                Row row = project.createRow(data0 + i);
                row.createCell(0).setCellValue("p");
                row.createCell(1).setCellValue(1);
            }
            writePlantSheet(wb, "1000", "k", false, false, true);
            // 强制写成旧名引用
            Sheet plant = wb.getSheet("1000");
            plant.getRow(ModelProdSalesLayout.rowDataStart() - 1).getCell(1).setCellFormula(
                    "'" + ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME_LEGACY + "'!A"
                            + (ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW + 1));
            wb.write(out);
            src = out.toByteArray();
        }
        ModelProdSalesRollupResult result = ModelProdSalesRollupEngine.rollup(Arrays.asList(
                new ModelProdSalesRollupEngine.NamedBytes("legacy.xlsx", src)), PERIOD, null);
        try (XSSFWorkbook output = new XSSFWorkbook(new ByteArrayInputStream(result.getBytes()))) {
            assertNotNull(output.getSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME));
            String f = output.getSheet("1000").getRow(ModelProdSalesLayout.rowDataStart() - 1)
                    .getCell(1).getCellFormula();
            assertTrue(f.contains(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME), f);
            assertFalse(f.contains(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME_LEGACY), f);
        }
    }

    @Test
    void singleFileWithExtraHeaderIsAllowed() throws Exception {
        ModelProdSalesRollupResult result = ModelProdSalesRollupEngine.rollup(Arrays.asList(
                new ModelProdSalesRollupEngine.NamedBytes("extra.xlsx", fullWorkbookWithExtraHeader())),
                PERIOD, null);
        assertNotNull(result.getBytes());
    }

    @Test
    void dropsSuiteKeySheetFromRollup() throws Exception {
        byte[] src;
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            writeProjectSummary(wb, false);
            writePlantSheet(wb, "1000", "k", false, false, false);
            wb.createSheet(com.poi.modelprodsales.integrate.ModelProdSalesUserSuiteSheetSupport.KEY_SHEET)
                    .createRow(0).createCell(0).setCellValue("uid");
            wb.write(out);
            src = out.toByteArray();
        }
        ModelProdSalesRollupResult result = ModelProdSalesRollupEngine.rollup(Arrays.asList(
                new ModelProdSalesRollupEngine.NamedBytes("with-key.xlsx", src)), PERIOD, null);
        try (XSSFWorkbook output = new XSSFWorkbook(new ByteArrayInputStream(result.getBytes()))) {
            assertNull(output.getSheet(
                    com.poi.modelprodsales.integrate.ModelProdSalesUserSuiteSheetSupport.KEY_SHEET));
        }
    }

    @Test
    void keepsSourceYearWindowHeadersWhenSelectedPeriodDiffers() throws Exception {
        // 源表年窗按 1 月（2026+2027）；汇总选 2 月不得把表头改成 2027+2028
        YearMonth jan = YearMonth.of(2027, 1);
        YearMonth feb = YearMonth.of(2027, 2);
        byte[] src;
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            writeProjectSummaryForPeriod(wb, jan);
            writePlantSheetForPeriod(wb, "1000", "k", jan);
            wb.write(out);
            src = out.toByteArray();
        }
        ModelProdSalesRollupResult result = ModelProdSalesRollupEngine.rollup(Arrays.asList(
                new ModelProdSalesRollupEngine.NamedBytes("rolled.xlsx", src)), feb, null);
        try (XSSFWorkbook output = new XSSFWorkbook(new ByteArrayInputStream(result.getBytes()))) {
            Sheet plant = output.getSheet("1000");
            Row header = plant.getRow(ModelProdSalesLayout.rowHeader() - 1);
            List<Integer> janYears = com.poi.modelprodsales.ModelProdSalesProdSalesDataSupport
                    .yearsCoveringRollingWindow(jan);
            com.poi.modelprodsales.integrate.ModelProdSalesColumnMap cols =
                    ModelProdSalesLayout.columnMap(janYears);
            assertEquals(ModelProdSalesLayout.monthHeaderText(janYears.get(0), 1),
                    header.getCell(cols.monthStart()).getStringCellValue());
            assertFalse("2028-01".equals(
                    header.getCell(cols.monthStart()).getStringCellValue()));
        }
    }

    @Test
    void finalWorkbookKeepsStandardHeadersAndWeekFocusOutline() throws Exception {
        ModelProdSalesRollupResult result = ModelProdSalesRollupEngine.rollup(Arrays.asList(
                new ModelProdSalesRollupEngine.NamedBytes("first.xlsx", fullWorkbook("k1", false))),
                PERIOD, null);
        try (XSSFWorkbook output = new XSSFWorkbook(new ByteArrayInputStream(result.getBytes()))) {
            Sheet plant = output.getSheet("1000");
            Row header = plant.getRow(ModelProdSalesLayout.rowHeader() - 1);
            List<Integer> years = com.poi.modelprodsales.ModelProdSalesProdSalesDataSupport
                    .yearsCoveringRollingWindow(PERIOD);
            com.poi.modelprodsales.integrate.ModelProdSalesColumnMap cols =
                    ModelProdSalesLayout.columnMap(years);
            assertEquals(cols.totalCols(), (int) header.getLastCellNum());
            assertEquals(ModelProdSalesLayout.FIXED_HEADERS[0],
                    header.getCell(0).getStringCellValue());
            assertEquals(ModelProdSalesLayout.monthHeaderText(years.get(0), 1),
                    header.getCell(cols.monthStart()).getStringCellValue());
            assertEquals(ModelProdSalesLayout.BRIDGE_HEADERS[0],
                    header.getCell(cols.bridgeStart()).getStringCellValue());
            assertEquals(ModelProdSalesLayout.weekHeaderText(years.get(0), 1, 0),
                    header.getCell(cols.weekStart()).getStringCellValue());
            // 默认看周：月列折叠隐藏；锚点月（7 月）周列可见（历史周会隐藏）
            assertTrue(plant.isColumnHidden(cols.monthStart()), "默认看周时月列应折叠隐藏");
            int anchorYearIdx = ModelProdSalesLayout.yearIndex(years, PERIOD.getYear());
            int anchorWeekCol = cols.weekCol(anchorYearIdx, PERIOD.getMonthValue(), 0);
            assertFalse(plant.isColumnHidden(anchorWeekCol), "锚点月周列应可见");
        }
    }

    private static byte[] fullWorkbook(String key, boolean formula) throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            writeProjectSummary(wb, false);
            writePlantSheet(wb, "1000", key, formula, false, false);
            wb.write(out);
            return out.toByteArray();
        }
    }

    private static byte[] workbookWithCrossSheetLink(String key, boolean withFormula) throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            writeProjectSummary(wb, withFormula);
            writePlantSheet(wb, "1000", key, false, false, withFormula);
            wb.write(out);
            return out.toByteArray();
        }
    }

    private static byte[] workbookWithGroupSummary(String key) throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            writeProjectSummary(wb, false);
            writePlantSheet(wb, "1000", key, false, false, false);
            Sheet group = wb.createSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME);
            int header0 = ModelProdSalesLayout.groupSummaryHeaderRow0();
            for (int r = 0; r <= header0; r++) {
                if (group.getRow(r) == null) {
                    group.createRow(r);
                }
            }
            Row header = group.getRow(header0);
            List<String> labels = ModelProdSalesRollupHeaderValidator.expectedPlantHeaders(PERIOD);
            for (int i = 0; i < labels.size(); i++) {
                header.createCell(i).setCellValue(labels.get(i));
            }
            int data0 = ModelProdSalesLayout.groupSummaryDataStartRow0();
            int suite = ModelProdSalesLayout.GROUP_ROWS_PER_BLOCK;
            for (int i = 0; i < suite; i++) {
                int row = data0 + i;
                Row data = group.createRow(row);
                data.createCell(0).setCellValue(key);
                Cell cell = data.createCell(1);
                if (i == 0) {
                    cell.setCellFormula("IFERROR('1000'!B" + ModelProdSalesLayout.rowDataStart() + "*1,0)");
                } else {
                    cell.setCellValue(row);
                }
            }
            wb.write(out);
            return out.toByteArray();
        }
    }

    private static byte[] workbookWithSummarySumOfPlant(String key) throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            writeProjectSummary(wb, false);
            writePlantSheet(wb, "1000", key, false, false, false);
            Sheet summary = writePlantSheet(wb, ModelProdSalesConstants.SUMMARY_SHEET_NAME, key, false, false, false);
            // 数量列留在固定列外面，项目信息清空套内其余行时，套数仍按整套计算
            fillQuantityColumn(wb.getSheet("1000"));
            fillQuantityColumn(summary);
            // 模拟新口径：产销汇总首项 = SUM(产销xxxx 同格)
            int data0 = ModelProdSalesLayout.rowDataStart() - 1;
            summary.getRow(data0).getCell(1).setCellFormula(
                    "IFERROR('1000'!B" + (data0 + 1) + "*1,0)");
            wb.write(out);
            return out.toByteArray();
        }
    }

    private static byte[] fullWorkbookWithExtraHeader() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            writeProjectSummary(wb, false);
            Sheet sheet = writePlantSheet(wb, "1000", "k", false, false, false);
            Row header = sheet.getRow(ModelProdSalesLayout.rowHeader() - 1);
            int col = header.getLastCellNum();
            header.createCell(col).setCellValue("乱改列");
            wb.write(out);
            return out.toByteArray();
        }
    }

    private static byte[] projectOnlyWorkbook() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            writeProjectSummary(wb, false);
            wb.write(out);
            return out.toByteArray();
        }
    }

    private static byte[] plantOnlyWorkbook() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            writePlantSheet(wb, "1000", "k", false, false, false);
            wb.write(out);
            return out.toByteArray();
        }
    }

    private static byte[] invalidPlantWorkbook() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            writeProjectSummary(wb, false);
            writePlantSheet(wb, "1000", "k", false, true, false);
            wb.write(out);
            return out.toByteArray();
        }
    }

    private static void writeProjectSummary(XSSFWorkbook wb, boolean crossLinkToPlant) {
        writeProjectSummaryForPeriod(wb, PERIOD, crossLinkToPlant);
    }

    private static void writeProjectSummaryForPeriod(XSSFWorkbook wb, YearMonth period) {
        writeProjectSummaryForPeriod(wb, period, false);
    }

    private static void writeProjectSummaryForPeriod(XSSFWorkbook wb, YearMonth period,
                                                     boolean crossLinkToPlant) {
        Sheet sheet = wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
        int headerRow = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
        for (int r = 0; r < headerRow; r++) {
            sheet.createRow(r);
        }
        Row header = sheet.createRow(headerRow);
        List<String> labels = ModelProdSalesRollupHeaderValidator.expectedProjectActiveHeaders(period);
        for (int i = 0; i < labels.size(); i++) {
            header.createCell(i).setCellValue(labels.get(i));
        }
        int suite = ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES.length;
        int dataStart0 = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW; // 0-based = Excel 11 - 1
        for (int i = 0; i < suite; i++) {
            Row data = sheet.createRow(dataStart0 + i);
            data.createCell(0).setCellValue("p-" + i);
            Cell cell = data.createCell(1);
            if (crossLinkToPlant && i == 0) {
                cell.setCellFormula("'1000'!B" + ModelProdSalesLayout.rowDataStart());
            } else {
                cell.setCellValue(100 + i);
            }
        }
    }

    private static void fillQuantityColumn(Sheet sheet) {
        int data0 = ModelProdSalesLayout.rowDataStart() - 1;
        int col = ModelProdSalesLayout.FIXED_COL_COUNT;
        for (int i = 0; i < ModelProdSalesLayout.ROWS_PER_BLOCK; i++) {
            Row row = sheet.getRow(data0 + i);
            if (row == null) {
                continue;
            }
            if (row.getCell(col) == null) {
                row.createCell(col).setCellValue(i + 1);
            }
        }
    }

    private static Sheet writePlantSheet(XSSFWorkbook wb, String name, String key, boolean sameSheetFormula,
                                         boolean omitCustomer, boolean crossLinkToProject) {
        return writePlantSheetForPeriod(wb, name, key, PERIOD, sameSheetFormula, omitCustomer, crossLinkToProject);
    }

    private static Sheet writePlantSheetForPeriod(XSSFWorkbook wb, String name, String key, YearMonth period) {
        return writePlantSheetForPeriod(wb, name, key, period, false, false, false);
    }

    private static Sheet writePlantSheetForPeriod(XSSFWorkbook wb, String name, String key, YearMonth period,
                                                  boolean sameSheetFormula, boolean omitCustomer,
                                                  boolean crossLinkToProject) {
        Sheet sheet = wb.createSheet(name);
        writePlantHeaders(sheet, period, omitCustomer);
        int dataStart0 = ModelProdSalesLayout.rowDataStart() - 1;
        for (int i = 0; i < ModelProdSalesLayout.ROWS_PER_BLOCK; i++) {
            int row = dataStart0 + i;
            Row data = sheet.createRow(row);
            data.createCell(0).setCellValue(key);
            if (data.getCell(ModelProdSalesLayout.FIXED_COL_COUNT) == null) {
                data.createCell(ModelProdSalesLayout.FIXED_COL_COUNT).setCellValue(i + 1);
            }
            Cell cell = data.createCell(1);
            int excelRow = row + 1;
            if (sameSheetFormula && i == 0) {
                cell.setCellFormula("A" + excelRow + "+1");
            } else if (crossLinkToProject && i == 0) {
                cell.setCellFormula("'" + ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME + "'!A"
                        + (ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW + 1));
            } else {
                cell.setCellValue(row);
            }
        }
        return sheet;
    }

    private static void writePlantHeaders(Sheet sheet, boolean omitCustomer) {
        writePlantHeaders(sheet, PERIOD, omitCustomer);
    }

    private static void writePlantHeaders(Sheet sheet, YearMonth period, boolean omitCustomer) {
        int headerRow0 = ModelProdSalesLayout.rowHeader() - 1;
        for (int r = 0; r <= headerRow0; r++) {
            if (sheet.getRow(r) == null) {
                sheet.createRow(r);
            }
        }
        Row header = sheet.getRow(headerRow0);
        List<String> labels = ModelProdSalesRollupHeaderValidator.expectedPlantHeaders(period);
        int col = 0;
        for (String label : labels) {
            if (omitCustomer && "客户".equals(label)) {
                continue;
            }
            header.createCell(col++).setCellValue(label);
        }
    }
}
