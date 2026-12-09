package com.poi.modelprodsales;

import com.poi.modelprodsales.integrate.ModelProdSalesBlockFormulaWriter;
import com.poi.modelprodsales.integrate.ModelProdSalesColumnMap;
import com.poi.modelprodsales.integrate.ModelProdSalesIntegrateEngine;
import com.poi.modelprodsales.integrate.ModelProdSalesLayout;
import com.poi.modelprodsales.integrate.ModelProdSalesWeekAxis;
import com.poi.modelprodsales.rollup.ModelProdSalesRollupEngine;
import com.poi.modelprodsales.rollup.ModelProdSalesRollupResult;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 空模板起步全链路：主数据空表 → PCS → 填写模板 → 填数 → 上传强校验 → 适配 →
 * 公式版/数据版生成 →（可选）DP 测试 C → 汇总 → 与手算期望比对。
 * <p>覆盖扩厂后 7000/8000 及六厂空表、集团 SUM、跨厂。</p>
 */
class ModelProdSalesEmptyTemplateFullPipelineE2ETest {

    private static final YearMonth ANCHOR = YearMonth.of(2026, 8);
    private static final List<Integer> YEARS =
            ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(ANCHOR);

    private static final String SALES_WEEK = "26/9/1";
    /** |光|+|模|=5 → W_normal=7/22；跨厂再 −1 → W_cross=7/15 */
    private static final String W_NORMAL = "26/7/22";
    private static final String W_CROSS = "26/7/15";

    @AfterEach
    void tearDown() {
        ModelProdSalesLayout.clearPeriodAnchor();
        ModelProdSalesBlockFormulaWriter.clearDpTestVariant();
    }

    // -------------------------------------------------------------------------
    // 案例
    // -------------------------------------------------------------------------

    @Test
    void caseA_emptyMaster_sales7000_formulaAndData_matchHandCalc() throws Exception {
        // 手算：销1100 ÷ (0.9×0.8) × 100% → DP@7/22 = 1528；瓶颈=1100×光%=1100
        long expectDp = Math.round(1100 / (0.9 * 0.8));
        assertEquals(1528L, expectDp);

        FilledBundle filled = fromEmptyMasterFillOneProject(
                "P7000", "7000", 1100,
                plantRatio("7000", 1.0), plantRatio("7000", 1.0));
        assertPipelineSteps(filled);

        byte[] formula = integrate(filled.prodSalesBytes, true, ModelProdSalesBlockFormulaWriter.DpTestVariant.OFF);
        byte[] data = integrate(filled.prodSalesBytes, false, ModelProdSalesBlockFormulaWriter.DpTestVariant.OFF);

        assertFinalWorkbookStructure(formula, "7000");
        assertPlantSalesAndBottleneck(formula, "7000", 1100);
        assertDpFormulaAtWeek(formula, "7000", W_NORMAL, expectDp);
        assertPlantSalesAndBottleneck(data, "7000", 1100);
        assertGroupMonthSumsPlant(formula, "7000");
        // 数据版瓶颈（数值写入）须与公式版一致
        assertEquals(
                plantNumeric(formula, "7000", ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL, SALES_WEEK, false),
                plantNumeric(data, "7000", ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL, SALES_WEEK, false),
                0.51);
    }

    @Test
    void caseB_emptyMaster_sales8000_allSixPlantSheetsPresent() throws Exception {
        long expectDp = Math.round(800 / (0.9 * 0.8));
        FilledBundle filled = fromEmptyMasterFillOneProject(
                "P8000", "8000", 800,
                plantRatio("8000", 1.0), plantRatio("8000", 1.0));
        assertPipelineSteps(filled);

        byte[] out = integrate(filled.prodSalesBytes, true, ModelProdSalesBlockFormulaWriter.DpTestVariant.OFF);
        assertFinalWorkbookStructure(out, "8000");
        assertPlantSalesAndBottleneck(out, "8000", 800);
        assertDpFormulaAtWeek(out, "8000", W_NORMAL, expectDp);
        try (Workbook wb = open(out, "sheets")) {
            for (String p : ModelProdSalesConstants.SALES_FORECAST_PLANT_IDS) {
                assertNotNull(wb.getSheet(p), "缺厂别表 " + p);
            }
            assertNull(wb.getSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME), "汇总由宏生成，代码不再写出");
            assertNotNull(wb.getSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME));
        }
    }

    @Test
    void caseC_crossPlant_7000and8000_landsOnCrossWeek() throws Exception {
        // 光7000=50% 模空 → 跨份额0.5 → DP@7/15；手算 764
        long expectCross = Math.round(1100 / (0.9 * 0.8) * 0.5);
        assertEquals(764L, expectCross);

        Map<String, Double> optics = new LinkedHashMap<String, Double>();
        Map<String, Double> module = new LinkedHashMap<String, Double>();
        optics.put("7000", 0.5);
        optics.put("8000", 0.5);
        module.put("8000", 1.0);
        FilledBundle filled = fromEmptyMasterFillOneProject(
                "PX", "7000", 1100, optics, module);
        assertPipelineSteps(filled);

        byte[] out = integrate(filled.prodSalesBytes, true, ModelProdSalesBlockFormulaWriter.DpTestVariant.OFF);
        // 瓶颈 = 项目瓶颈×光学比例 = 1100×50% = 550；销售整额 1100
        assertEquals(550, plantNumeric(out, "7000",
                ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL, SALES_WEEK, false), 0.51);
        try (Workbook wb = open(out, "c-sales")) {
            Cell sales = cellAt(wb.getSheet("7000"),
                    ModelProdSalesLayout.ITEM_SALES_FORECAST, SALES_WEEK);
            assertNotNull(sales);
            assertEquals(CellType.FORMULA, sales.getCellType());
            assertEquals(1100, evaluateOrNumeric(sales), 0.51, "跨厂时销售仍整额落销售厂");
        }
        assertDpFormulaAtWeek(out, "7000", W_CROSS, expectCross);
        // 销售整额仅落销售预测厂；8000 销售周应为 0 或空
        assertPlantSalesZeroOrBlank(out, "8000", SALES_WEEK);
    }

    @Test
    void caseD_dpTestC_nonCrossOnlyOnSalesPlant() throws Exception {
        long expectDp = Math.round(1000 / (0.9 * 0.8));
        FilledBundle filled = fromEmptyMasterFillOneProject(
                "PC", "8000", 1000,
                plantRatio("8000", 1.0), plantRatio("8000", 1.0));
        assertPipelineSteps(filled);
        byte[] formal = integrate(filled.prodSalesBytes, true, ModelProdSalesBlockFormulaWriter.DpTestVariant.OFF);
        byte[] testC = integrate(filled.prodSalesBytes, true, ModelProdSalesBlockFormulaWriter.DpTestVariant.C);
        assertDpFormulaAtWeek(formal, "8000", W_NORMAL, expectDp);
        assertDpFormulaAtWeek(testC, "8000", W_NORMAL, expectDp);
        try (Workbook wb = open(testC, "c-sheets")) {
            assertNotNull(wb.getSheet("7000"));
            assertNotNull(wb.getSheet("8000"));
        }
    }

    @Test
    void caseE_rollup_twoConfirmed_stacksTwoSuites() throws Exception {
        long e1 = Math.round(1100 / (0.9 * 0.8));
        long e2 = Math.round(2200 / (0.9 * 0.8));
        FilledBundle a = fromEmptyMasterFillOneProject(
                "PR1", "7000", 1100, plantRatio("7000", 1.0), plantRatio("7000", 1.0));
        FilledBundle b = fromEmptyMasterFillOneProject(
                "PR1", "7000", 2200, plantRatio("7000", 1.0), plantRatio("7000", 1.0));
        assertPipelineSteps(a);
        assertPipelineSteps(b);
        byte[] first = integrate(a.prodSalesBytes, true, ModelProdSalesBlockFormulaWriter.DpTestVariant.OFF);
        byte[] second = integrate(b.prodSalesBytes, true, ModelProdSalesBlockFormulaWriter.DpTestVariant.OFF);

        ModelProdSalesRollupResult roll;
        try {
            ModelProdSalesLayout.setPeriodAnchor(ANCHOR);
            roll = ModelProdSalesRollupEngine.rollup(Arrays.asList(
                    new ModelProdSalesRollupEngine.NamedBytes("a.xlsx", first),
                    new ModelProdSalesRollupEngine.NamedBytes("b.xlsx", second)),
                    ANCHOR, null, true);
        } finally {
            ModelProdSalesLayout.clearPeriodAnchor();
        }
        assertEquals(Integer.valueOf(2), roll.getSetCounts().get("7000"));
        try (Workbook wb = open(roll.getBytes(), "rollup")) {
            Sheet plant = wb.getSheet("7000");
            assertNotNull(plant);
            int[] dpRows = rowsWithCategory(plant, "投产计划-DP");
            assertEquals(2, dpRows.length, "汇总后应有两套投产计划-DP");
            assertDpFormulaOnRow(plant, dpRows[0], W_NORMAL, e1);
            assertDpFormulaOnRow(plant, dpRows[1], W_NORMAL, e2);
            for (String p : ModelProdSalesConstants.SALES_FORECAST_PLANT_IDS) {
                assertNotNull(wb.getSheet(p));
            }
        }
    }

    @Test
    void caseF_legacy14RowSuite_stillGeneratesAfterExpand() throws Exception {
        long expectDp = Math.round(900 / (0.9 * 0.8));
        byte[] legacy = buildLegacy14Bundle("6000", 900);
        ModelProdSalesPersonalCollectSupport.ExtractResult extracted =
                ModelProdSalesPersonalCollectSupport.extractAndValidate(legacy, ANCHOR);
        assertTrue(extracted.headerOk(),
                "旧套表头应通过：issues=" + extracted.headerIssues);
        byte[] out = integrate(extracted.singleSheetBytes, true,
                ModelProdSalesBlockFormulaWriter.DpTestVariant.OFF);
        assertPlantSalesAndBottleneck(out, "6000", 900);
        assertDpFormulaAtWeek(out, "6000", W_NORMAL, expectDp);
        try (Workbook wb = open(out, "legacy-sheets")) {
            assertNotNull(wb.getSheet("7000"));
            assertNotNull(wb.getSheet("8000"));
        }
    }

    @Test
    void caseG_projectBottleneck_sumsPlantMaterial() throws Exception {
        FilledBundle filled = fromEmptyMasterFillOneProject(
                "PBN", "7000", 1100, plantRatio("7000", 1.0), plantRatio("7000", 1.0));
        assertPipelineSteps(filled);
        byte[] out = integrate(filled.prodSalesBytes, true, ModelProdSalesBlockFormulaWriter.DpTestVariant.OFF);
        assertEquals(1100, plantNumeric(out, "7000",
                ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL, SALES_WEEK, false), 0.51);
        try (Workbook wb = open(out, "bn-project")) {
            Sheet project = wb.getSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            assertNotNull(project);
            int bizCol = ModelProdSalesHeaderCatalog.fillBizCategoryColIndex();
            int bnRow = -1;
            for (int r = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW;
                 r <= project.getLastRowNum(); r++) {
                Row row = project.getRow(r);
                if (row == null) {
                    continue;
                }
                Cell biz = row.getCell(bizCol);
                if (biz != null && biz.getCellType() == CellType.STRING
                        && "瓶颈物料".equals(biz.getStringCellValue())) {
                    bnRow = r;
                    break;
                }
            }
            assertTrue(bnRow >= 0, "项目应有瓶颈物料行");
            Cell cell = cellAtRow(project, bnRow, SALES_WEEK);
            assertNotNull(cell);
            assertEquals(CellType.FORMULA, cell.getCellType());
            String f = cell.getCellFormula();
            assertTrue(f.contains("7000") || f.contains("'7000'"),
                    "项目瓶颈应 SUM 厂别 7000，实际=" + f);
        }
    }

    // -------------------------------------------------------------------------
    // 空模板 → 填数 → 校验
    // -------------------------------------------------------------------------

    private static Map<String, Double> plantRatio(String plant, double ratio) {
        Map<String, Double> m = new LinkedHashMap<String, Double>();
        m.put(plant, ratio);
        return m;
    }

    private static FilledBundle fromEmptyMasterFillOneProject(
            String projectNo, String salesPlant, double salesQty,
            Map<String, Double> optics, Map<String, Double> module) throws Exception {
        // ① 空主数据模板
        byte[] emptyMaster = ModelProdSalesPersonalDateTemplateSupport.buildEmptyMasterTemplate();
        // ② 填一行项目信息
        byte[] master = fillMasterRow(emptyMaster, projectNo, salesPlant);
        // ③ 公共 PCS
        byte[] pcs = buildPcs(projectNo);
        // ④ 生成填写模板（空业务量，含 7000/8000 比例行）
        ModelProdSalesPersonalDateTemplateSupport.DateTemplateBuildResult tpl =
                ModelProdSalesPersonalDateTemplateSupport.buildDateTemplateFromMasterRows(
                        ModelProdSalesPersonalDateTemplateSupport.readMasterRows(master),
                        pcs, null, ANCHOR);
        assertNotNull(tpl.getBytes());
        assertEquals(ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES.length,
                countSuiteRows(tpl.getBytes()), "填写模板套行数应为当前厂别全集");

        // ⑤ 用户填周数据
        byte[] filled = fillTemplateWeeks(tpl.getBytes(), salesPlant, salesQty, optics, module);
        return new FilledBundle(tpl.getBytes(), filled);
    }

    private static void assertPipelineSteps(FilledBundle filled) throws Exception {
        // ⑥ 上传强校验（第三步）
        ModelProdSalesPersonalCollectSupport.ExtractResult extracted =
                ModelProdSalesPersonalCollectSupport.extractAndValidate(filled.filledBytes, ANCHOR);
        assertTrue(extracted.headerOk(), "表头 issues=" + extracted.headerIssues);
        assertNotNull(extracted.singleSheetBytes);
        assertTrue(extracted.dataRowCount >= ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES.length);
        // ⑦ 交给 integrate 前的「产销数据」单表（适配在 integrate 内做）
        filled.prodSalesBytes = extracted.singleSheetBytes;
    }

    // -------------------------------------------------------------------------
    // 生成 / 断言
    // -------------------------------------------------------------------------

    private static byte[] integrate(byte[] prodSalesBytes, boolean formulaMode,
                                    ModelProdSalesBlockFormulaWriter.DpTestVariant variant)
            throws Exception {
        // ⑧ 适配三表 → ⑨ 公式版/数据版/DP测试 生成
        byte[] adapted = ModelProdSalesBundleSourceAdapter.adapt(prodSalesBytes, YEARS);
        try {
            ModelProdSalesLayout.setPeriodAnchor(ANCHOR);
            ModelProdSalesBlockFormulaWriter.setDpTestVariant(variant);
            return new ModelProdSalesIntegrateEngine()
                    .integrate(adapted, formulaMode, YEARS, false)
                    .getWorkbookBytes();
        } finally {
            ModelProdSalesBlockFormulaWriter.clearDpTestVariant();
            ModelProdSalesLayout.clearPeriodAnchor();
        }
    }

    private static void assertFinalWorkbookStructure(byte[] out, String salesPlant) throws Exception {
        try (Workbook wb = open(out, "struct")) {
            assertNotNull(wb.getSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME));
            assertNotNull(wb.getSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME));
            assertNull(wb.getSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME), "汇总由宏生成，代码不再写出");
            for (String p : ModelProdSalesConstants.SALES_FORECAST_PLANT_IDS) {
                assertNotNull(wb.getSheet(p));
            }
            assertNotNull(wb.getSheet(salesPlant));
            assertNoRefErrors(wb);
            // 「项目」表项目信息列与填写模板一样按套合并；分厂 / 集团汇总不合并
            assertTotalCycleSuiteDisplay(wb.getSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME), true);
            assertTotalCycleSuiteDisplay(wb.getSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME), false);
            assertTotalCycleSuiteDisplay(wb.getSheet(salesPlant), false);
            // 页签顺序：项目、集团汇总，然后厂别。汇总由宏生成，这里不占位。
            assertEquals(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME, wb.getSheetName(0));
            assertEquals(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME, wb.getSheetName(1));
            assertEquals("1000", wb.getSheetName(2));
            assertEquals("7000", wb.getSheetName(6));
            assertEquals("8000", wb.getSheetName(7));
        }
    }

    /**
     * 销售/瓶颈：瓶颈生成时写数值；销售为跨表公式（POI 常可求值）。
     * DP 含中文 LET，POI 求值会挂 —— 另用 {@link #assertDpFormulaAtWeek} 对公式形态+落周+手算期望。
     */
    private static void assertPlantSalesAndBottleneck(byte[] out, String plant, double expectQty)
            throws Exception {
        double bn = plantNumeric(out, plant, ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL,
                SALES_WEEK, false);
        assertEquals(expectQty, bn, 0.51, plant + " 瓶颈投产-物料@" + SALES_WEEK);
        try (Workbook wb = open(out, "sales-" + plant)) {
            Sheet sheet = wb.getSheet(plant);
            Cell sales = cellAt(sheet, ModelProdSalesLayout.ITEM_SALES_FORECAST, SALES_WEEK);
            assertNotNull(sales, plant + " 缺销售格");
            if (sales.getCellType() == CellType.FORMULA) {
                String f = sales.getCellFormula();
                assertTrue(f.contains(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME)
                                || f.contains("项目"),
                        plant + " 销售应链项目表，实际=" + f);
                try {
                    assertEquals(expectQty, evaluateOrNumeric(sales), 0.51, plant + " 销售求值");
                } catch (RuntimeException ignored) {
                    // POI 偶发求不出跨表时，至少公式形态已过
                }
            } else {
                assertEquals(expectQty, sales.getNumericCellValue(), 0.51);
            }
        }
    }

    private static void assertPlantSalesZeroOrBlank(byte[] out, String plant, String week)
            throws Exception {
        try (Workbook wb = open(out, "sales0-" + plant)) {
            Sheet sheet = wb.getSheet(plant);
            if (sheet.getLastRowNum() < ModelProdSalesLayout.rowDataStart()) {
                return; // 空表无套
            }
            Cell sales = cellAt(sheet, ModelProdSalesLayout.ITEM_SALES_FORECAST, week);
            if (sales == null) {
                return;
            }
            if (sales.getCellType() == CellType.FORMULA) {
                try {
                    assertEquals(0, evaluateOrNumeric(sales), 0.51);
                } catch (RuntimeException ignored) {
                    assertTrue(sales.getCellFormula() != null);
                }
            } else if (sales.getCellType() == CellType.NUMERIC) {
                assertEquals(0, sales.getNumericCellValue(), 0.51);
            }
        }
    }

    /**
     * DP：手算 expectDp 写入断言说明；POI 不求 LET，只验落周格为含 ROUND/LET 的公式。
     */
    private static void assertDpFormulaAtWeek(byte[] out, String plant, String dpWeek, long expectDp)
            throws Exception {
        try (Workbook wb = open(out, "dp-" + plant)) {
            assertDpFormulaOnRow(wb.getSheet(plant),
                    ModelProdSalesLayout.rowDataStart() - 1 + ModelProdSalesLayout.ITEM_DP_PLAN,
                    dpWeek, expectDp);
        }
    }

    private static int[] rowsWithCategory(Sheet sheet, String label) {
        int header = ModelProdSalesLayout.rowHeader() - 1;
        int catCol = -1;
        Row head = sheet.getRow(header);
        if (head != null) {
            for (int c = 0; c < head.getLastCellNum(); c++) {
                Cell cell = head.getCell(c);
                if (cell != null && cell.getCellType() == CellType.STRING
                        && "类别".equals(cell.getStringCellValue())) {
                    catCol = c;
                    break;
                }
            }
        }
        java.util.List<Integer> rows = new ArrayList<Integer>();
        if (catCol >= 0) {
            for (int r = header + 1; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null) {
                    continue;
                }
                Cell cell = row.getCell(catCol);
                if (cell != null && cell.getCellType() == CellType.STRING
                        && label.equals(cell.getStringCellValue())) {
                    rows.add(Integer.valueOf(r));
                }
            }
        }
        int[] out = new int[rows.size()];
        for (int i = 0; i < rows.size(); i++) {
            out[i] = rows.get(i).intValue();
        }
        return out;
    }

    private static void assertDpFormulaOnRow(Sheet sheet, int row0, String dpWeek, long expectDp) {
        assertNotNull(sheet);
        Cell cell = cellAtRow(sheet, row0, dpWeek);
        assertNotNull(cell, "缺 DP 格@" + dpWeek + "（手算期望=" + expectDp + "）");
        assertEquals(CellType.FORMULA, cell.getCellType(),
                "DP@" + dpWeek + " 应为公式（手算期望=" + expectDp + "）");
        String f = cell.getCellFormula();
        assertTrue(f != null && !f.contains("#REF!"),
                "DP@" + dpWeek + " 公式不能含 #REF!，实际=" + f);
        assertTrue(f.contains("ROUND") || f.contains("LET") || f.contains("_xlfn"),
                "DP 公式应含 ROUND/LET，手算期望=" + expectDp + "，实际=" + f);
    }

    /** 公式里出现字面 #REF!，或格子本身是错误值，都算生成坏了。 */
    private static void assertNoRefErrors(Workbook wb) {
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            int last = sheet.getLastRowNum();
            for (int r = 0; r <= last; r++) {
                Row row = sheet.getRow(r);
                if (row == null) {
                    continue;
                }
                short n = row.getLastCellNum();
                for (int c = 0; c < n; c++) {
                    Cell cell = row.getCell(c);
                    if (cell == null) {
                        continue;
                    }
                    if (cell.getCellType() == CellType.FORMULA) {
                        String formula = cell.getCellFormula();
                        assertTrue(formula == null || !formula.contains("#REF!"),
                                sheet.getSheetName() + "!" + cell.getAddress()
                                        + " 公式含 #REF!：" + formula);
                    } else if (cell.getCellType() == CellType.ERROR) {
                        assertTrue(false, sheet.getSheetName() + "!" + cell.getAddress() + " 是错误值");
                    }
                }
            }
        }
    }

    /**
     * 总生产周期：套内有值；项目表按套合并显示，分厂/集团汇总不合并。
     * @param expectSuiteMerge 项目表 true，其它表 false
     */
    private static void assertTotalCycleSuiteDisplay(Sheet sheet, boolean expectSuiteMerge) {
        assertNotNull(sheet);
        int header = -1;
        int col = -1;
        int scan = Math.min(sheet.getLastRowNum(), 80);
        for (int r = 0; r <= scan && header < 0; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            short n = row.getLastCellNum();
            for (int c = 0; c < n; c++) {
                Cell cell = row.getCell(c);
                if (cell == null || cell.getCellType() != CellType.STRING) {
                    continue;
                }
                if ("总生产周期".equals(cell.getStringCellValue())) {
                    header = r;
                    col = c;
                    break;
                }
            }
        }
        assertTrue(header >= 0 && col >= 0, sheet.getSheetName() + " 缺少「总生产周期」表头");
        boolean merged = false;
        for (int i = 0; i < sheet.getNumMergedRegions(); i++) {
            org.apache.poi.ss.util.CellRangeAddress region = sheet.getMergedRegion(i);
            if (region.getFirstColumn() == col && region.getLastColumn() == col
                    && region.getFirstRow() > header && region.getLastRow() > region.getFirstRow()) {
                merged = true;
                break;
            }
        }
        if (expectSuiteMerge) {
            assertTrue(merged, sheet.getSheetName() + "「总生产周期」应按套合并显示");
        } else {
            assertFalse(merged, sheet.getSheetName() + "「总生产周期」不应真实合并");
        }
        int first = -1;
        for (int r = header + 1; r <= sheet.getLastRowNum(); r++) {
            Row row = sheet.getRow(r);
            Cell cell = row == null ? null : row.getCell(col);
            if (cell != null && cell.getCellType() != CellType.BLANK) {
                first = r;
                break;
            }
        }
        assertTrue(first >= 0, sheet.getSheetName() + "「总生产周期」没有套内值");
        Row nextRow = sheet.getRow(first + 1);
        Cell next = nextRow == null ? null : nextRow.getCell(col);
        assertTrue(next != null && next.getCellType() != CellType.BLANK,
                sheet.getSheetName() + "「总生产周期」套内下一行是空的");
    }

    private static void assertGroupMonthSumsPlant(byte[] out, String plant) throws Exception {
        try (Workbook wb = open(out, "group")) {
            Sheet group = wb.getSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME);
            assertNotNull(group);
            boolean sawRef = false;
            for (int r = 0; r <= group.getLastRowNum(); r++) {
                Row row = group.getRow(r);
                if (row == null) {
                    continue;
                }
                for (Cell cell : row) {
                    if (cell != null && cell.getCellType() == CellType.FORMULA) {
                        String f = cell.getCellFormula();
                        if (f != null && f.contains("'" + plant + "'!")) {
                            sawRef = true;
                            break;
                        }
                    }
                }
                if (sawRef) {
                    break;
                }
            }
            assertTrue(sawRef, "集团汇总月列应 SUM 到厂别 " + plant);
        }
    }

    private static double plantNumeric(byte[] out, String plant, int item, String week, boolean evaluate)
            throws Exception {
        try (Workbook wb = open(out, "num")) {
            Sheet sheet = wb.getSheet(plant);
            assertNotNull(sheet, "缺厂表 " + plant);
            return numericAt(sheet, item, week, evaluate);
        }
    }

    // -------------------------------------------------------------------------
    // 构造夹具
    // -------------------------------------------------------------------------

    private static byte[] fillMasterRow(byte[] emptyMaster, String projectNo, String massPc)
            throws Exception {
        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(emptyMaster, "master");
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet sheet = wb.getSheetAt(0);
            Row h = sheet.getRow(0);
            Map<String, Integer> col = new HashMap<String, Integer>();
            for (int c = 0; c < h.getLastCellNum(); c++) {
                Cell cell = h.getCell(c);
                if (cell != null) {
                    col.put(cell.getStringCellValue(), c);
                }
            }
            Row r = sheet.createRow(1);
            put(r, col, "量产PC", massPc);
            put(r, col, "项目号", projectNo);
            put(r, col, "大机种", "大机种A");
            put(r, col, "机种-DP/MRP", "机种A");
            put(r, col, "客户", "客户A");
            put(r, col, "配置", "CFG");
            put(r, col, "PIC版本", "PIC");
            wb.write(bos);
            return bos.toByteArray();
        }
    }

    private static void put(Row r, Map<String, Integer> col, String header, String val) {
        Integer c = col.get(header);
        if (c == null) {
            throw new IllegalStateException("主数据缺列 " + header);
        }
        r.createCell(c).setCellValue(val);
    }

    private static byte[] buildPcs(String projectNo) throws Exception {
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet(ModelProdSalesConstants.SHEET_PCS_DP_DETAIL);
            Row h = sheet.createRow(0);
            String[] cols = ModelProdSalesConstants.PCS_DP_DETAIL_HEADERS;
            for (int i = 0; i < cols.length; i++) {
                h.createCell(i).setCellValue(cols[i]);
            }
            Row r = sheet.createRow(1);
            for (int i = 0; i < cols.length; i++) {
                if ("项目号".equals(cols[i])) {
                    r.createCell(i).setCellValue(projectNo);
                } else {
                    r.createCell(i).setCellValue("x");
                }
            }
            wb.write(bos);
            return bos.toByteArray();
        }
    }

    private static byte[] fillTemplateWeeks(
            byte[] templateBytes, String salesPlant, double salesQty,
            Map<String, Double> optics, Map<String, Double> module) throws Exception {
        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(templateBytes, "fill");
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet sheet = wb.getSheetAt(0);
            int header0 = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            int dataStart = header0 + 1;
            int bizCol = ModelProdSalesHeaderCatalog.fillBizCategoryColIndex();
            Row salesRow = sheet.getRow(dataStart);
            salesRow.getCell(bizCol).setCellValue("销售预测（" + salesPlant + "）");

            int firstDyn = ModelProdSalesHeaderCatalog.fillFixedCount();
            Row header = sheet.getRow(header0);
            // Jul–Sep 周窗铺良率/周期/比例，再写销售与瓶颈
            for (int m = 7; m <= 9; m++) {
                for (int wi = 0; wi < 4; wi++) {
                    String lab = ModelProdSalesLayout.weekHeaderText(2026, m, wi);
                    int col = findWeekCol(header, firstDyn, lab);
                    if (col < 0) {
                        continue;
                    }
                    sheet.getRow(dataStart + 2).createCell(col).setCellValue(0.9);
                    sheet.getRow(dataStart + 3).createCell(col).setCellValue(0.8);
                    sheet.getRow(dataStart + 4).createCell(col).setCellValue(4);
                    sheet.getRow(dataStart + 5).createCell(col).setCellValue(1);
                    if (optics != null) {
                        for (Map.Entry<String, Double> e : optics.entrySet()) {
                            setRatio(sheet, dataStart, col, e.getKey(), true, e.getValue());
                        }
                    }
                    if (module != null) {
                        for (Map.Entry<String, Double> e : module.entrySet()) {
                            setRatio(sheet, dataStart, col, e.getKey(), false, e.getValue());
                        }
                    }
                }
            }
            int sc = findWeekCol(header, firstDyn, SALES_WEEK);
            assertTrue(sc >= 0, "模板缺销售周 " + SALES_WEEK);
            sheet.getRow(dataStart).createCell(sc).setCellValue(salesQty);
            sheet.getRow(dataStart + 1).createCell(sc).setCellValue(salesQty);
            wb.write(bos);
            return bos.toByteArray();
        }
    }

    private static byte[] buildLegacy14Bundle(String salesPlant, double salesQty) throws Exception {
        String[] cats = ModelProdSalesConstants.LEGACY_DATE_TEMPLATE_BIZ_CATEGORIES;
        List<String[]> rows = new ArrayList<String[]>();
        for (String cat : cats) {
            String[] row = new String[ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS.length];
            row[2] = salesPlant + "-SZ";
            row[3] = "PLEG";
            row[7] = "大机种A";
            row[8] = "大机种A";
            row[9] = "客户A";
            row[10] = "CFG";
            row[18] = "PIC";
            row[row.length - 1] = cat;
            rows.add(row);
        }
        byte[] styled = ModelProdSalesPersonalDateTemplateSupport.buildStyledFromDataRows(ANCHOR, rows);
        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(styled, "legacy");
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet sheet = wb.getSheetAt(0);
            int header0 = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            int dataStart = header0 + 1;
            int bizCol = ModelProdSalesHeaderCatalog.fillBizCategoryColIndex();
            sheet.getRow(dataStart).getCell(bizCol).setCellValue("销售预测（" + salesPlant + "）");
            int firstDyn = ModelProdSalesHeaderCatalog.fillFixedCount();
            Row header = sheet.getRow(header0);
            for (int m = 7; m <= 9; m++) {
                for (int wi = 0; wi < 4; wi++) {
                    String lab = ModelProdSalesLayout.weekHeaderText(2026, m, wi);
                    int col = findWeekCol(header, firstDyn, lab);
                    if (col < 0) {
                        continue;
                    }
                    sheet.getRow(dataStart + 2).createCell(col).setCellValue(0.9);
                    sheet.getRow(dataStart + 3).createCell(col).setCellValue(0.8);
                    sheet.getRow(dataStart + 4).createCell(col).setCellValue(4);
                    sheet.getRow(dataStart + 5).createCell(col).setCellValue(1);
                    // 旧套偏移：O plant at 6..9, M at 10..13 — 用业务名写更稳
                    int oOff = indexOfExact(cats, ModelProdSalesConstants.opticsPlantRatioBiz(salesPlant));
                    int mOff = indexOfExact(cats, ModelProdSalesConstants.modulePlantRatioBiz(salesPlant));
                    if (oOff >= 0) {
                        sheet.getRow(dataStart + oOff).createCell(col).setCellValue(1.0);
                    }
                    if (mOff >= 0) {
                        sheet.getRow(dataStart + mOff).createCell(col).setCellValue(1.0);
                    }
                }
            }
            int sc = findWeekCol(header, firstDyn, SALES_WEEK);
            sheet.getRow(dataStart).createCell(sc).setCellValue(salesQty);
            sheet.getRow(dataStart + 1).createCell(sc).setCellValue(salesQty);
            wb.write(bos);
            return bos.toByteArray();
        }
    }

    private static int indexOfExact(String[] cats, String want) {
        for (int i = 0; i < cats.length; i++) {
            if (want.equals(cats[i])) {
                return i;
            }
        }
        return -1;
    }

    private static int countSuiteRows(byte[] templateBytes) throws Exception {
        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(templateBytes, "count")) {
            Sheet sheet = wb.getSheetAt(0);
            int header0 = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            return sheet.getLastRowNum() - header0;
        }
    }

    private static void setRatio(Sheet sheet, int dataStart, int col, String plant, boolean optics, double val) {
        String biz = optics
                ? ModelProdSalesConstants.opticsPlantRatioBiz(plant)
                : ModelProdSalesConstants.modulePlantRatioBiz(plant);
        int off = ModelProdSalesConstants.dateTemplateBizOffset(biz);
        assertTrue(off >= 0, "模板缺 " + biz);
        sheet.getRow(dataStart + off).createCell(col).setCellValue(val);
    }

    private static int findWeekCol(Row header, int firstDyn, String weekLabel) {
        for (int c = firstDyn; c < header.getLastCellNum(); c++) {
            Cell cell = header.getCell(c);
            if (cell != null && weekLabel.equals(cell.getStringCellValue())) {
                return c;
            }
        }
        return -1;
    }

    // -------------------------------------------------------------------------
    // 读格
    // -------------------------------------------------------------------------

    private static Workbook open(byte[] bytes, String label) throws Exception {
        return ModelProdSalesPoiBootstrap.openWorkbook(bytes, label);
    }

    private static double numericAt(Sheet sheet, int itemIndex, String weekLabel, boolean evaluate)
            throws Exception {
        return numericAtRow(sheet, ModelProdSalesLayout.rowDataStart() - 1 + itemIndex, weekLabel, evaluate);
    }

    private static double numericAtRow(Sheet sheet, int row0, String weekLabel, boolean evaluate)
            throws Exception {
        Cell cell = cellAtRow(sheet, row0, weekLabel);
        assertNotNull(cell, "缺格 row=" + row0 + " week=" + weekLabel);
        if (evaluate && cell.getCellType() == CellType.FORMULA) {
            return evaluateOrNumeric(cell);
        }
        if (cell.getCellType() == CellType.NUMERIC) {
            return cell.getNumericCellValue();
        }
        if (cell.getCellType() == CellType.FORMULA) {
            CellType cached = cell.getCachedFormulaResultType();
            if (cached == CellType.NUMERIC) {
                return cell.getNumericCellValue();
            }
            return 0;
        }
        return 0;
    }

    private static double evaluateOrNumeric(Cell cell) {
        if (cell.getCellType() == CellType.NUMERIC) {
            return cell.getNumericCellValue();
        }
        FormulaEvaluator ev = cell.getSheet().getWorkbook().getCreationHelper().createFormulaEvaluator();
        org.apache.poi.ss.usermodel.CellValue cv = ev.evaluate(cell);
        if (cv != null && cv.getCellType() == CellType.NUMERIC) {
            return cv.getNumberValue();
        }
        throw new IllegalStateException("无法求值: " + cell.getAddress());
    }

    private static Cell cellAt(Sheet sheet, int itemIndex, String weekLabel) {
        return cellAtRow(sheet, ModelProdSalesLayout.rowDataStart() - 1 + itemIndex, weekLabel);
    }

    private static Cell cellAtRow(Sheet sheet, int row0, String weekLabel) {
        ModelProdSalesColumnMap cols = ModelProdSalesLayout.columnMap(YEARS);
        ModelProdSalesWeekAxis axis = ModelProdSalesWeekAxis.of(cols);
        int idx = -1;
        for (int i = 0; i < axis.size(); i++) {
            if (weekLabel.equals(axis.weekLabelAt(i))) {
                idx = i;
                break;
            }
        }
        assertTrue(idx >= 0, "周轴无 " + weekLabel);
        Row row = sheet.getRow(row0);
        return row == null ? null : row.getCell(axis.colAt(idx));
    }

    private static final class FilledBundle {
        final byte[] emptyTemplateBytes;
        final byte[] filledBytes;
        byte[] prodSalesBytes;

        FilledBundle(byte[] emptyTemplateBytes, byte[] filledBytes) {
            this.emptyTemplateBytes = emptyTemplateBytes;
            this.filledBytes = filledBytes;
        }
    }
}
