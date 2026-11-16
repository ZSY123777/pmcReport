package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 投产计划-DP 厂别比例加周：用模拟「项目汇总」数据做读数 + lead 断言。
 */
class ModelProdSalesDpPlantRatioExtraLeadTest {

    private static final List<Integer> YEARS = Arrays.asList(2026);
    private static final String WEEK0 = ModelProdSalesLayout.weekHeaderText(2026, 7, 0); // 26/7/1
    private static final String WEEK1 = ModelProdSalesLayout.weekHeaderText(2026, 7, 1); // 26/7/8
    private static final String WEEK2 = ModelProdSalesLayout.weekHeaderText(2026, 7, 2); // 26/7/15
    private static final String WEEK3 = ModelProdSalesLayout.weekHeaderText(2026, 7, 3); // 26/7/22

    @AfterEach
    void tearDown() {
        ModelProdSalesBundleSheetIndex.clearDpMultiPlantProducts();
        ModelProdSalesLayout.clearPeriodAnchor();
    }


    private static int ratioRow(int suiteStart, String plantId, boolean optics) {
        String biz = optics
                ? ModelProdSalesConstants.opticsPlantRatioBiz(plantId)
                : ModelProdSalesConstants.modulePlantRatioBiz(plantId);
        int off = ModelProdSalesConstants.dateTemplateBizOffset(biz);
        if (off < 0) {
            throw new IllegalStateException("missing " + biz);
        }
        return suiteStart + off;
    }

    @Test
    void pureCompare_matrixFromUserExamples() {
        // 列1–4 用户期望：1000 → 0 + 0 0；2000 → + + 0 +；5000 列4 → +
        assertEquals(0, ModelProdSalesBundleSheetIndex.dpPlanPlantRatioExtraLead(0.50, 0.30)); // 1000 列1
        assertEquals(1, ModelProdSalesBundleSheetIndex.dpPlanPlantRatioExtraLead(0.50, null));  // 1000 列2
        assertEquals(0, ModelProdSalesBundleSheetIndex.dpPlanPlantRatioExtraLead(0.50, 0.50)); // 1000 列3
        assertEquals(0, ModelProdSalesBundleSheetIndex.dpPlanPlantRatioExtraLead(0.30, 0.30)); // 1000 列4

        assertEquals(1, ModelProdSalesBundleSheetIndex.dpPlanPlantRatioExtraLead(0.50, 0.70)); // 2000 列1
        assertEquals(1, ModelProdSalesBundleSheetIndex.dpPlanPlantRatioExtraLead(0.50, null));  // 2000 列2
        assertEquals(0, ModelProdSalesBundleSheetIndex.dpPlanPlantRatioExtraLead(0.50, 0.50)); // 2000 列3
        assertEquals(1, ModelProdSalesBundleSheetIndex.dpPlanPlantRatioExtraLead(0.30, 0.70)); // 2000 列4

        assertEquals(1, ModelProdSalesBundleSheetIndex.dpPlanPlantRatioExtraLead(0.40, null));  // 5000 列4
        assertEquals(0, ModelProdSalesBundleSheetIndex.dpPlanPlantRatioExtraLead(null, 1.00)); // 5000 光学空
        assertEquals(0, ModelProdSalesBundleSheetIndex.dpPlanPlantRatioExtraLead(0.00, 1.00)); // 0%=空
    }

    @Test
    void workbook_userImage_opticsHalfModuleBlank_addsOneWeek() throws Exception {
        // 图例：光 1000/2000=50%，模 5000=100%；比例只在 WEEK0(=26/7/1)
        // 销售在 WEEK0 → 厂别 DP 应落在 WEEK0 往前 base+1；汇总仍 base（本测只断言厂别 resolve）
        try (XSSFWorkbook wb = buildProjectSummary(
                ratioGrid(
                        new Double[]{0.5, null, null, null},
                        new Double[]{0.5, null, null, null},
                        new Double[]{null, null, null, null},
                        new Double[]{null, null, null, null},
                        new Double[]{null, null, null, null},
                        new Double[]{1.0, null, null, null}),
                4, -1)) {
            Sheet sheet = wb.getSheetAt(0);
            ModelProdSalesBundleSheetIndex idx = ModelProdSalesBundleSheetIndex.build(sheet, YEARS);
            List<ModelProdSalesRecord> plants = plantRecords(true, "1000", "2000", "5000");
            ModelProdSalesBundleSheetIndex.installDpMultiPlantProducts(plants);
            ModelProdSalesLayout.setPeriodAnchor(java.time.YearMonth.of(2026, 7));

            ModelProdSalesColumnMap cols = ModelProdSalesLayout.columnMap(YEARS);
            ModelProdSalesWeekAxis axis = ModelProdSalesWeekAxis.of(cols);
            int salesIdx = -1;
            for (int i = 0; i < axis.size(); i++) {
                if (WEEK0.equals(axis.weekLabelAt(i))) {
                    salesIdx = i;
                    break;
                }
            }
            assertTrue(salesIdx >= 0, "应能定位 26/7/1");

            int base = 5; // |4|+|-1|
            // 厂别 1000：应落在 salesIdx - (base+1)
            int expectDpIdx = salesIdx - (base + 1);
            assertTrue(expectDpIdx >= 0);
            int srcFromDp = idx.resolveDpPlanSourceWeekIdx(
                    sheet, plants.get(0), axis, expectDpIdx);
            assertEquals(salesIdx, srcFromDp, "26/5/15 应对准销售 26/7/1");

            // 错误落点 salesIdx-base（26/5/22）：源周要 +1，不应再挂这笔销售
            int wrongDpIdx = salesIdx - base;
            assertEquals(-1, idx.resolveDpPlanSourceWeekIdx(
                    sheet, plants.get(0), axis, wrongDpIdx),
                    "26/5/22 不应再引用已加周的 26/7/1 销售");

            // 5000 光学空：不加周，落在 salesIdx-base
            int src5000 = idx.resolveDpPlanSourceWeekIdx(
                    sheet, plants.get(2), axis, wrongDpIdx);
            assertEquals(salesIdx, src5000);

            // 产销汇总：任一厂应加周 → 与 1000 同周
            Integer suiteStartRow0 = Integer.valueOf(ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW);
            ModelProdSalesRecord project = new ModelProdSalesRecord(
                    "机种A", "机种A", "客户A", "配置A",
                    null, suiteStartRow0, null, -4, true, plants.get(0).getFixedFields());
            assertEquals(1, idx.dpPlanAnyPlantExtraLeadWeeks(sheet, project, WEEK0));
            assertEquals(salesIdx, idx.resolveDpPlanSourceWeekIdx(
                    sheet, project, axis, expectDpIdx),
                    "汇总应与厂别同落到 26/5/15");
            assertEquals(-1, idx.resolveDpPlanSourceWeekIdx(
                    sheet, project, axis, wrongDpIdx),
                    "汇总也不应在 26/5/22 再挂同一笔销售");
        }
    }

    @Test
    void workbook_fourWeekMatrix_matchesExpectedPlusMinus() throws Exception {
        /*
         * 用户第一张对照表：
         *         1    2    3    4
         * 1000    0    +    0    0
         * 2000    +    +    0    +
         * 5000              +
         */
        try (XSSFWorkbook wb = buildProjectSummary(
                ratioGrid(
                        new Double[]{0.5, 0.5, 0.5, 0.3},   // optics 1000
                        new Double[]{0.5, 0.5, 0.5, 0.3},   // optics 2000
                        new Double[]{null, null, null, 0.4}, // optics 5000
                        new Double[]{0.3, null, 0.5, 0.3},  // module 1000
                        new Double[]{0.7, null, 0.5, 0.7},  // module 2000
                        new Double[]{null, 1.0, null, null} // module 5000
                ),
                -2, -2)) {
            Sheet sheet = wb.getSheetAt(0);
            ModelProdSalesBundleSheetIndex idx = ModelProdSalesBundleSheetIndex.build(sheet, YEARS);
            List<ModelProdSalesRecord> plants = plantRecords(true, "1000", "2000", "5000");
            ModelProdSalesBundleSheetIndex.installDpMultiPlantProducts(plants);

            String[] weeks = {WEEK0, WEEK1, WEEK2, WEEK3};
            int[] expect1000 = {0, 1, 0, 0};
            int[] expect2000 = {1, 1, 0, 1};
            int[] expect5000 = {0, 0, 0, 1};

            for (int i = 0; i < 4; i++) {
                assertEquals(expect1000[i],
                        idx.dpPlanPlantRatioExtraLeadWeeks(sheet, plants.get(0), weeks[i]),
                        "1000 week" + i);
                assertEquals(expect2000[i],
                        idx.dpPlanPlantRatioExtraLeadWeeks(sheet, plants.get(1), weeks[i]),
                        "2000 week" + i);
                assertEquals(expect5000[i],
                        idx.dpPlanPlantRatioExtraLeadWeeks(sheet, plants.get(2), weeks[i]),
                        "5000 week" + i);
            }
        }
    }

    @Test
    void workbook_singlePlant_neverAddsExtra() throws Exception {
        try (XSSFWorkbook wb = buildProjectSummary(
                ratioGrid(
                        new Double[]{0.5, 0.5, 0.5, 0.5},
                        new Double[]{null, null, null, null},
                        new Double[]{null, null, null, null},
                        new Double[]{null, null, null, null},
                        new Double[]{null, null, null, null},
                        new Double[]{null, null, null, null}),
                -4, 0)) {
            Sheet sheet = wb.getSheetAt(0);
            ModelProdSalesBundleSheetIndex idx = ModelProdSalesBundleSheetIndex.build(sheet, YEARS);
            List<ModelProdSalesRecord> plants = plantRecords(false, "1000");
            ModelProdSalesBundleSheetIndex.installDpMultiPlantProducts(plants);

            assertEquals(0, idx.dpPlanPlantRatioExtraLeadWeeks(sheet, plants.get(0), WEEK0));
            assertEquals(4, idx.dpPlanLeadWeeksForLabel(sheet, plants.get(0), WEEK0));
        }
    }

    /**
     * 用户例：9/8 销售 1100；周期 4+1；仅厂 1000=100%；空厂别行不参与。
     * DP 应落在 26/8/1（lead=5），源周对准 26/9/8。
     */
    @Test
    void workbook_sep8Sales_landsOnAug1_singlePlant100pct() throws Exception {
        String salesWeek = ModelProdSalesLayout.weekHeaderText(2026, 9, 1); // 26/9/8
        String dpWeek = ModelProdSalesLayout.weekHeaderText(2026, 8, 0);    // 26/8/1
        ModelProdSalesLayout.setPeriodAnchor(java.time.YearMonth.of(2026, 8));
        try (XSSFWorkbook wb = buildAugSepProjectSummary(4, 1)) {
            Sheet sheet = wb.getSheetAt(0);
            ModelProdSalesBundleSheetIndex idx = ModelProdSalesBundleSheetIndex.build(sheet, YEARS);
            List<ModelProdSalesRecord> plants = plantRecords(false, "1000");
            ModelProdSalesBundleSheetIndex.installDpMultiPlantProducts(plants);

            assertEquals(0, idx.dpPlanPlantRatioExtraLeadWeeks(sheet, plants.get(0), salesWeek),
                    "单厂且光=模=100% 不加周");
            assertEquals(5, idx.dpPlanLeadWeeksForLabel(sheet, plants.get(0), salesWeek));

            ModelProdSalesColumnMap cols = ModelProdSalesLayout.columnMap(YEARS);
            ModelProdSalesWeekAxis axis = ModelProdSalesWeekAxis.of(cols);
            int salesIdx = -1;
            int dpIdx = -1;
            for (int i = 0; i < axis.size(); i++) {
                if (salesWeek.equals(axis.weekLabelAt(i))) {
                    salesIdx = i;
                }
                if (dpWeek.equals(axis.weekLabelAt(i))) {
                    dpIdx = i;
                }
            }
            assertTrue(salesIdx >= 0 && dpIdx >= 0);
            assertEquals(salesIdx, dpIdx + 5);
            assertEquals(salesIdx, idx.resolveDpPlanSourceWeekIdx(
                    sheet, plants.get(0), axis, dpIdx),
                    "26/8/1 应对准销售 26/9/8");
        }
    }

    /**
     * 用户例：A 列厂区-DP=5000（需求）；Optics/Module 比例 100% 只在 1000（投产）；不算跨厂。
     * 销售 26/9/8、周期 4+1 → lead=5 → DP 落在 1000 厂的 26/8/1。
     */
    @Test
    void workbook_plantDp5000_ratioOnly1000_sep8Sales_landsOnAug1() throws Exception {
        String salesWeek = ModelProdSalesLayout.weekHeaderText(2026, 9, 1); // 26/9/8
        String dpWeek = ModelProdSalesLayout.weekHeaderText(2026, 8, 0);    // 26/8/1
        ModelProdSalesLayout.setPeriodAnchor(java.time.YearMonth.of(2026, 8));
        try (XSSFWorkbook wb = buildSinglePlantA5000Ratio1000Summary()) {
            Sheet sheet = wb.getSheetAt(0);
            ModelProdSalesBundleSheetIndex idx = ModelProdSalesBundleSheetIndex.build(sheet, YEARS);
            Map<String, String> fixed = new HashMap<String, String>();
            fixed.put("量产PC", "5000-TL");
            fixed.put("客户", "客户A");
            fixed.put("机种-DP/MRP", "机种A");
            fixed.put("大机种", "机种A");
            fixed.put("项目号", "P001");
            fixed.put("配置", "配置A");
            fixed.put("PIC版本", "PIC");
            Integer suiteStart = Integer.valueOf(ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW);
            ModelProdSalesRecord plant1000 = new ModelProdSalesRecord(
                    "机种A", "机种A", "客户A", "配置A",
                    "1000", suiteStart, null, -4, false, fixed, "1000");
            List<ModelProdSalesRecord> plants = new ArrayList<ModelProdSalesRecord>();
            plants.add(plant1000);
            ModelProdSalesBundleSheetIndex.installDpMultiPlantProducts(plants);

            assertFalse(plant1000.plantDpFuzzyMatchesRatio(),
                    "A=5000 不命中投产厂 1000（销售仍可按 A 落 5000）");
            assertEquals(0, idx.dpPlanPlantRatioExtraLeadWeeks(sheet, plant1000, salesWeek),
                    "单厂不跨厂加周");
            assertEquals(5, idx.dpPlanLeadWeeksForLabel(sheet, plant1000, salesWeek),
                    "4+1=5");

            ModelProdSalesColumnMap cols = ModelProdSalesLayout.columnMap(YEARS);
            ModelProdSalesWeekAxis axis = ModelProdSalesWeekAxis.of(cols);
            int salesIdx = -1;
            int dpIdx = -1;
            for (int i = 0; i < axis.size(); i++) {
                if (salesWeek.equals(axis.weekLabelAt(i))) {
                    salesIdx = i;
                }
                if (dpWeek.equals(axis.weekLabelAt(i))) {
                    dpIdx = i;
                }
            }
            assertTrue(salesIdx >= 0 && dpIdx >= 0);
            assertEquals(salesIdx, dpIdx + 5);
            assertEquals(salesIdx, idx.resolveDpPlanSourceWeekIdx(
                    sheet, plant1000, axis, dpIdx),
                    "26/8/1 应对准销售 26/9/8");
        }
    }

    /** Optics/Module 1000 = 100%；无 5000 比例；周期 4+1；A=5000。 */
    private static XSSFWorkbook buildSinglePlantA5000Ratio1000Summary() {
        XSSFWorkbook wb = new XSSFWorkbook();
        Sheet sheet = createBareSheet(wb);
        int header = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
        int firstDyn = ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS.length;
        Row hr = sheet.getRow(header);
        String[] weeks = {
                ModelProdSalesLayout.weekHeaderText(2026, 7, 0),
                ModelProdSalesLayout.weekHeaderText(2026, 7, 1),
                ModelProdSalesLayout.weekHeaderText(2026, 7, 2),
                ModelProdSalesLayout.weekHeaderText(2026, 7, 3),
                ModelProdSalesLayout.weekHeaderText(2026, 8, 0),
                ModelProdSalesLayout.weekHeaderText(2026, 8, 1),
                ModelProdSalesLayout.weekHeaderText(2026, 8, 2),
                ModelProdSalesLayout.weekHeaderText(2026, 8, 3),
                ModelProdSalesLayout.weekHeaderText(2026, 9, 0),
                ModelProdSalesLayout.weekHeaderText(2026, 9, 1), // 26/9/8
                ModelProdSalesLayout.weekHeaderText(2026, 9, 2),
                ModelProdSalesLayout.weekHeaderText(2026, 9, 3)
        };
        for (int i = 0; i < weeks.length; i++) {
            hr.createCell(firstDyn + i).setCellValue(weeks[i]);
        }
        int start = header + 1;
        writeBizBlock(sheet, start, 4, 1);
        for (int i = 0; i < ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES.length; i++) {
            sheet.getRow(start + i).getCell(2).setCellValue("5000-TL");
        }
        sheet.getRow(start).createCell(firstDyn + 9).setCellValue(1100);
        for (int w = 0; w < weeks.length; w++) {
            sheet.getRow(start + 2).createCell(firstDyn + w).setCellValue(0.9);
            sheet.getRow(start + 3).createCell(firstDyn + w).setCellValue(0.8);
            sheet.getRow(start + 4).createCell(firstDyn + w).setCellValue(4);
            sheet.getRow(start + 5).createCell(firstDyn + w).setCellValue(1);
            sheet.getRow(ratioRow(start, "1000", true)).createCell(firstDyn + w).setCellValue(1.0);  // O1000
            sheet.getRow(ratioRow(start, "1000", false)).createCell(firstDyn + w).setCellValue(1.0); // M1000
        }
        return wb;
    }

    /**
     * 真实事故回归：销售 9/8=1100、10/22=3200；Module1000 至 9/8、Module5000 自 9/15。
     * 8/1 必须能解析到 9/8（lead5→1528），不能只剩空销量的 9/15（lead6）；
     * 9/8 应对准 10/22（lead6→4444）。
     */
    @Test
    void workbook_multiSource_emptyHighLead_mustNotStealAug1() throws Exception {
        String sep8 = ModelProdSalesLayout.weekHeaderText(2026, 9, 1);
        String sep15 = ModelProdSalesLayout.weekHeaderText(2026, 9, 2);
        String oct22 = ModelProdSalesLayout.weekHeaderText(2026, 10, 3);
        String aug1 = ModelProdSalesLayout.weekHeaderText(2026, 8, 0);
        ModelProdSalesLayout.setPeriodAnchor(java.time.YearMonth.of(2026, 8));
        try (XSSFWorkbook wb = buildMultiSourceCollisionSummary()) {
            Sheet sheet = wb.getSheetAt(0);
            ModelProdSalesBundleSheetIndex idx = ModelProdSalesBundleSheetIndex.build(sheet, YEARS);
            Map<String, String> fixed = new HashMap<String, String>();
            fixed.put("量产PC", "5000-TL");
            fixed.put("客户", "客户A");
            fixed.put("机种-DP/MRP", "机种A");
            fixed.put("大机种", "机种A");
            fixed.put("项目号", "P001");
            fixed.put("配置", "配置A");
            fixed.put("PIC版本", "PIC");
            Integer suiteStart = Integer.valueOf(ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW);
            List<ModelProdSalesRecord> plants = new ArrayList<ModelProdSalesRecord>();
            plants.add(new ModelProdSalesRecord(
                    "机种A", "机种A", "客户A", "配置A",
                    "1000", suiteStart, null, -4, true, fixed));
            plants.add(new ModelProdSalesRecord(
                    "机种A", "机种A", "客户A", "配置A",
                    "5000", suiteStart, null, -4, true, fixed));
            ModelProdSalesBundleSheetIndex.installDpMultiPlantProducts(plants);
            ModelProdSalesRecord plant1000 = plants.get(0);

            assertEquals(5, idx.dpPlanLeadWeeksForLabel(sheet, plant1000, sep8));
            assertEquals(6, idx.dpPlanLeadWeeksForLabel(sheet, plant1000, oct22));

            ModelProdSalesWeekAxis axis = ModelProdSalesWeekAxis.of(ModelProdSalesLayout.columnMap(YEARS));
            int iSep8 = indexOfWeek(axis, sep8);
            int iSep15 = indexOfWeek(axis, sep15);
            int iOct22 = indexOfWeek(axis, oct22);
            int iAug1 = indexOfWeek(axis, aug1);
            assertTrue(iSep8 >= 0 && iOct22 >= 0 && iAug1 >= 0);

            int[] aug1All = idx.resolveAllDpPlanSourceWeekIndices(sheet, plant1000, axis, iAug1);
            assertTrue(containsIdx(aug1All, iSep8),
                    "8/1 候选必须含 9/8；旧逻辑只取 lead 最大会丢掉它");
            assertTrue(containsIdx(aug1All, iSep15),
                    "8/1 也可能命中 9/15（lead6），但该周无销量");

            ModelProdSalesBundleWeekNumericFacts nums =
                    ModelProdSalesBundleWeekNumericFacts.of(idx, sheet);
            assertEquals(1100.0, nums.quantity(plant1000, "销售预测", sep8), 0.001);
            assertEquals(0.0, nums.quantity(plant1000, "销售预测", sep15), 0.001);
            assertEquals(3200.0, nums.quantity(plant1000, "销售预测", oct22), 0.001);

            java.util.ArrayList<Integer> withSales = new java.util.ArrayList<Integer>();
            for (int s : aug1All) {
                if (nums.quantity(plant1000, "销售预测", axis.weekLabelAt(s)) > 0) {
                    withSales.add(Integer.valueOf(s));
                }
            }
            assertEquals(1, withSales.size(), "写格时应只保留有销量源周");
            assertEquals(iSep8, withSales.get(0).intValue());
            assertEquals(1528L, Math.round(1100 / (0.9 * 0.8)));

            int[] sep8All = idx.resolveAllDpPlanSourceWeekIndices(sheet, plant1000, axis, iSep8);
            assertTrue(containsIdx(sep8All, iOct22), "9/8 DP 应对准销售 10/22（lead6）");
            assertEquals(4444L, Math.round(3200 / (0.9 * 0.8)));
        }
    }

    private static int indexOfWeek(ModelProdSalesWeekAxis axis, String label) {
        for (int i = 0; i < axis.size(); i++) {
            if (label.equals(axis.weekLabelAt(i))) {
                return i;
            }
        }
        return -1;
    }

    private static boolean containsIdx(int[] arr, int v) {
        for (int x : arr) {
            if (x == v) {
                return true;
            }
        }
        return false;
    }

    /** Jul–Oct；销售 9/8+10/22；O1000 全程；M1000 至 9/8；M5000 自 9/15。 */
    private static XSSFWorkbook buildMultiSourceCollisionSummary() {
        XSSFWorkbook wb = new XSSFWorkbook();
        Sheet sheet = createBareSheet(wb);
        int header = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
        int firstDyn = ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS.length;
        Row hr = sheet.getRow(header);
        java.util.ArrayList<String> weeks = new java.util.ArrayList<String>();
        for (int m = 7; m <= 10; m++) {
            for (int w = 0; w < 4; w++) {
                weeks.add(ModelProdSalesLayout.weekHeaderText(2026, m, w));
            }
        }
        for (int i = 0; i < weeks.size(); i++) {
            hr.createCell(firstDyn + i).setCellValue(weeks.get(i));
        }
        int start = header + 1;
        writeBizBlock(sheet, start, 4, 1);
        for (int i = 0; i < ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES.length; i++) {
            sheet.getRow(start + i).getCell(2).setCellValue("5000-TL");
        }
        int cSep8 = -1;
        int cOct22 = -1;
        for (int i = 0; i < weeks.size(); i++) {
            if ("26/9/8".equals(weeks.get(i))) {
                cSep8 = firstDyn + i;
            }
            if ("26/10/22".equals(weeks.get(i))) {
                cOct22 = firstDyn + i;
            }
        }
        sheet.getRow(start).createCell(cSep8).setCellValue(1100);
        sheet.getRow(start).createCell(cOct22).setCellValue(3200);
        for (int w = 0; w < weeks.size(); w++) {
            int c = firstDyn + w;
            String lab = weeks.get(w);
            sheet.getRow(start + 2).createCell(c).setCellValue(0.9);
            sheet.getRow(start + 3).createCell(c).setCellValue(0.8);
            sheet.getRow(start + 4).createCell(c).setCellValue(4);
            sheet.getRow(start + 5).createCell(c).setCellValue(1);
            sheet.getRow(ratioRow(start, "1000", true)).createCell(c).setCellValue(1.0);
            if (compareWeekLabel(lab, "26/9/8") <= 0) {
                sheet.getRow(ratioRow(start, "1000", false)).createCell(c).setCellValue(1.0);
            }
            if (compareWeekLabel(lab, "26/9/15") >= 0) {
                sheet.getRow(ratioRow(start, "5000", false)).createCell(c).setCellValue(1.0);
            }
        }
        return wb;
    }

    private static int compareWeekLabel(String a, String b) {
        String[] pa = a.split("/");
        String[] pb = b.split("/");
        int ya = 2000 + Integer.parseInt(pa[0]);
        int yb = 2000 + Integer.parseInt(pb[0]);
        if (ya != yb) {
            return Integer.compare(ya, yb);
        }
        int ma = Integer.parseInt(pa[1]);
        int mb = Integer.parseInt(pb[1]);
        if (ma != mb) {
            return Integer.compare(ma, mb);
        }
        return Integer.compare(Integer.parseInt(pa[2]), Integer.parseInt(pb[2]));
    }

    /**
     * 旧跨厂样例表（Module 9/15 起切到 5000）：确认不再因 A 列给需求厂 +1；
     * 投产厂在销售周光=模=100% 时 lead 仍为 5。
     */
    @Test
    void workbook_plantDp5000_crossPlant_noAColumnExtraLead() throws Exception {
        String salesWeek = ModelProdSalesLayout.weekHeaderText(2026, 9, 1);
        ModelProdSalesLayout.setPeriodAnchor(java.time.YearMonth.of(2026, 8));
        try (XSSFWorkbook wb = buildCrossPlantA5000Summary()) {
            Sheet sheet = wb.getSheetAt(0);
            ModelProdSalesBundleSheetIndex idx = ModelProdSalesBundleSheetIndex.build(sheet, YEARS);
            Map<String, String> fixed = new HashMap<String, String>();
            fixed.put("量产PC", "5000-TL");
            fixed.put("客户", "客户A");
            fixed.put("机种-DP/MRP", "机种A");
            fixed.put("大机种", "机种A");
            fixed.put("项目号", "P001");
            fixed.put("配置", "配置A");
            fixed.put("PIC版本", "PIC");
            Integer suiteStart = Integer.valueOf(ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW);
            List<ModelProdSalesRecord> plants = new ArrayList<ModelProdSalesRecord>();
            plants.add(new ModelProdSalesRecord(
                    "机种A", "机种A", "客户A", "配置A",
                    "1000", suiteStart, null, -4, true, fixed));
            plants.add(new ModelProdSalesRecord(
                    "机种A", "机种A", "客户A", "配置A",
                    "5000", suiteStart, null, -4, true, fixed));
            ModelProdSalesBundleSheetIndex.installDpMultiPlantProducts(plants);

            assertEquals(0, idx.dpPlanPlantRatioExtraLeadWeeks(sheet, plants.get(1), salesWeek),
                    "需求厂光学空：不再因 A 列命中加周");
            assertEquals(0, idx.dpPlanPlantRatioExtraLeadWeeks(sheet, plants.get(0), salesWeek),
                    "投产厂在销售周光=模=100% 不加周");
            assertEquals(5, idx.dpPlanLeadWeeksForLabel(sheet, plants.get(0), salesWeek));
        }
    }

    /** Optics1000 全周 100%；Module1000 至 9/8；Module5000 自 9/15；周期 4+1。 */
    private static XSSFWorkbook buildCrossPlantA5000Summary() {
        XSSFWorkbook wb = new XSSFWorkbook();
        Sheet sheet = createBareSheet(wb);
        int header = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
        int firstDyn = ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS.length;
        Row hr = sheet.getRow(header);
        String[] weeks = {
                ModelProdSalesLayout.weekHeaderText(2026, 7, 0),
                ModelProdSalesLayout.weekHeaderText(2026, 7, 1),
                ModelProdSalesLayout.weekHeaderText(2026, 7, 2),
                ModelProdSalesLayout.weekHeaderText(2026, 7, 3),
                ModelProdSalesLayout.weekHeaderText(2026, 8, 0),
                ModelProdSalesLayout.weekHeaderText(2026, 8, 1),
                ModelProdSalesLayout.weekHeaderText(2026, 8, 2),
                ModelProdSalesLayout.weekHeaderText(2026, 8, 3),
                ModelProdSalesLayout.weekHeaderText(2026, 9, 0),
                ModelProdSalesLayout.weekHeaderText(2026, 9, 1), // 26/9/8 index 9
                ModelProdSalesLayout.weekHeaderText(2026, 9, 2),
                ModelProdSalesLayout.weekHeaderText(2026, 9, 3)
        };
        for (int i = 0; i < weeks.length; i++) {
            hr.createCell(firstDyn + i).setCellValue(weeks[i]);
        }
        int start = header + 1;
        writeBizBlock(sheet, start, 4, 1);
        // 厂区-DP = 5000
        for (int i = 0; i < ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES.length; i++) {
            sheet.getRow(start + i).getCell(2).setCellValue("5000-TL");
        }
        // 销售 26/9/8
        sheet.getRow(start).createCell(firstDyn + 9).setCellValue(1100);
        for (int w = 0; w < weeks.length; w++) {
            sheet.getRow(start + 2).createCell(firstDyn + w).setCellValue(0.9);
            sheet.getRow(start + 3).createCell(firstDyn + w).setCellValue(0.8);
            sheet.getRow(start + 4).createCell(firstDyn + w).setCellValue(4);
            sheet.getRow(start + 5).createCell(firstDyn + w).setCellValue(1);
            // Optics 1000 = 100%
            sheet.getRow(ratioRow(start, "1000", true)).createCell(firstDyn + w).setCellValue(1.0);
            // Module 1000：至 9/8（w<=9）；Module 5000：自 9/15（w>=10）
            if (w <= 9) {
                sheet.getRow(ratioRow(start, "1000", false)).createCell(firstDyn + w).setCellValue(1.0);
            } else {
                sheet.getRow(ratioRow(start, "5000", false)).createCell(firstDyn + w).setCellValue(1.0);
            }
        }
        return wb;
    }

    /** Aug–Sep 四周 + 仅 Optics/Module(1000)=100%；周期写满四周。 */
    private static XSSFWorkbook buildAugSepProjectSummary(int opticsCycle, int moduleCycle) {
        XSSFWorkbook wb = new XSSFWorkbook();
        Sheet sheet = createBareSheet(wb);
        int header = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
        int firstDyn = ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS.length;
        Row hr = sheet.getRow(header);
        String[] weeks = {
                ModelProdSalesLayout.weekHeaderText(2026, 8, 0),
                ModelProdSalesLayout.weekHeaderText(2026, 8, 1),
                ModelProdSalesLayout.weekHeaderText(2026, 8, 2),
                ModelProdSalesLayout.weekHeaderText(2026, 8, 3),
                ModelProdSalesLayout.weekHeaderText(2026, 9, 0),
                ModelProdSalesLayout.weekHeaderText(2026, 9, 1),
                ModelProdSalesLayout.weekHeaderText(2026, 9, 2),
                ModelProdSalesLayout.weekHeaderText(2026, 9, 3)
        };
        for (int i = 0; i < weeks.length; i++) {
            hr.createCell(firstDyn + i).setCellValue(weeks[i]);
        }
        int start = header + 1;
        writeBizBlock(sheet, start, opticsCycle, moduleCycle);
        String[] cats = ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES;
        // 销售 26/9/8 = weeks[5]
        sheet.getRow(start).createCell(firstDyn + 5).setCellValue(1100);
        // Optics/Module 良率
        for (int w = 0; w < weeks.length; w++) {
            sheet.getRow(start + 2).createCell(firstDyn + w).setCellValue(0.9);
            sheet.getRow(start + 3).createCell(firstDyn + w).setCellValue(0.8);
            sheet.getRow(start + 4).createCell(firstDyn + w).setCellValue(opticsCycle);
            sheet.getRow(start + 5).createCell(firstDyn + w).setCellValue(moduleCycle);
            // Optics/Module 1000 = 100%；其它厂别行保持空
            sheet.getRow(ratioRow(start, "1000", true)).createCell(firstDyn + w).setCellValue(1.0);
            sheet.getRow(ratioRow(start, "1000", false)).createCell(firstDyn + w).setCellValue(1.0);
        }
        // 空厂别行写 "-"，不得被 detectPlants 收录
        for (int rowOff : new int[]{7, 8, 9, 11, 12, 13}) {
            sheet.getRow(start + rowOff).createCell(firstDyn).setCellValue("-");
        }
        return wb;
    }

    @Test
    void workbook_numericPercentCells_readableAsHalf() throws Exception {
        try (XSSFWorkbook wb = buildProjectSummary(
                ratioGrid(
                        new Double[]{0.5, null, null, null},
                        new Double[]{null, null, null, null},
                        new Double[]{null, null, null, null},
                        new Double[]{null, null, null, null},
                        new Double[]{null, null, null, null},
                        new Double[]{null, null, null, null}),
                0, 0)) {
            Sheet sheet = wb.getSheetAt(0);
            ModelProdSalesBundleSheetIndex idx = ModelProdSalesBundleSheetIndex.build(sheet, YEARS);
            List<ModelProdSalesRecord> plants = plantRecords(true, "1000", "2000");
            ModelProdSalesBundleSheetIndex.installDpMultiPlantProducts(plants);

            ModelProdSalesBundleWeekNumericFacts nums =
                    ModelProdSalesBundleWeekNumericFacts.of(idx, sheet);
            Double o = nums.ratioIfPresent(plants.get(0), "Optics 投产厂别 (1000)", WEEK0);
            assertEquals(0.5, o, 1e-9);
            Double m = nums.ratioIfPresent(plants.get(0), "Module 投产厂别 (1000)", WEEK0);
            assertEquals(null, m);
            assertEquals(1, ModelProdSalesBundleSheetIndex.dpPlanPlantRatioExtraLead(o, m));
        }
    }

    @Test
    void workbook_monthFallback_whenWeekBlank() throws Exception {
        ModelProdSalesLayout.setPeriodAnchor(java.time.YearMonth.of(2026, 7));
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = createBareSheet(wb);
            int header = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            int firstDyn = ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS.length;
            // 只写月列 Jul-26，四周留空
            String month = ModelProdSalesLayout.monthHeaderText(2026, 7);
            Row hr = sheet.getRow(header);
            hr.createCell(firstDyn).setCellValue(month);
            hr.createCell(firstDyn + 1).setCellValue(WEEK0);
            hr.createCell(firstDyn + 2).setCellValue(WEEK1);
            hr.createCell(firstDyn + 3).setCellValue(WEEK2);
            hr.createCell(firstDyn + 4).setCellValue(WEEK3);

            writeBizBlock(sheet, header + 1, -3, -1);
            // Optics1000 只填月 50%；Module1000 空；再造 2000 使多厂
            int start = header + 1;
            sheet.getRow(ratioRow(start, "1000", true)).createCell(firstDyn).setCellValue(0.5); // month
            sheet.getRow(ratioRow(start, "2000", true)).createCell(firstDyn).setCellValue(0.5); // optics2000 month
            // module 两侧空

            ModelProdSalesBundleSheetIndex idx = ModelProdSalesBundleSheetIndex.build(sheet, YEARS);
            List<ModelProdSalesRecord> plants = plantRecords(true, "1000", "2000");
            ModelProdSalesBundleSheetIndex.installDpMultiPlantProducts(plants);

            assertEquals(1, idx.dpPlanPlantRatioExtraLeadWeeks(sheet, plants.get(0), WEEK0),
                    "周空应回退月比例再判加周");
        }
    }

    // --- helpers ---

    private static Map<String, Double[]> ratioGrid(
            Double[] o1000, Double[] o2000, Double[] o5000,
            Double[] m1000, Double[] m2000, Double[] m5000) {
        Map<String, Double[]> m = new LinkedHashMap<String, Double[]>();
        m.put("Optics 投产厂别 (1000)", o1000);
        m.put("Optics 投产厂别 (2000)", o2000);
        m.put("Optics 投产厂别 (5000)", o5000);
        m.put("Module 投产厂别 (1000)", m1000);
        m.put("Module 投产厂别 (2000)", m2000);
        m.put("Module 投产厂别 (5000)", m5000);
        return m;
    }

    private static List<ModelProdSalesRecord> plantRecords(boolean cross, String... plantIds) {
        Map<String, String> fixed = new HashMap<String, String>();
        fixed.put("量产PC", "1000-SZ");
        fixed.put("客户", "客户A");
        fixed.put("机种-DP/MRP", "机种A");
        fixed.put("大机种", "机种A");
        fixed.put("项目号", "P001");
        fixed.put("配置", "配置A");
        fixed.put("PIC版本", "PIC");
        Integer suiteStartRow0 = Integer.valueOf(ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW);
        List<ModelProdSalesRecord> out = new ArrayList<ModelProdSalesRecord>();
        for (String p : plantIds) {
            out.add(new ModelProdSalesRecord(
                    "机种A", "机种A", "客户A", "配置A",
                    p, suiteStartRow0, null, -4, cross, fixed, p));
        }
        return out;
    }

    private static XSSFWorkbook buildProjectSummary(
            Map<String, Double[]> ratiosByBiz, int opticsCycle, int moduleCycle) {
        XSSFWorkbook wb = new XSSFWorkbook();
        Sheet sheet = createBareSheet(wb);
        int header = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
        int firstDyn = ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS.length;
        Row hr = sheet.getRow(header);
        hr.createCell(firstDyn).setCellValue(WEEK0);
        hr.createCell(firstDyn + 1).setCellValue(WEEK1);
        hr.createCell(firstDyn + 2).setCellValue(WEEK2);
        hr.createCell(firstDyn + 3).setCellValue(WEEK3);

        int start = header + 1;
        writeBizBlock(sheet, start, opticsCycle, moduleCycle);

        String[] cats = ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES;
        for (int i = 0; i < cats.length; i++) {
            Double[] vals = ratiosByBiz.get(cats[i]);
            if (vals == null) {
                continue;
            }
            Row row = sheet.getRow(start + i);
            for (int w = 0; w < 4; w++) {
                if (vals[w] != null) {
                    row.createCell(firstDyn + w).setCellValue(vals[w].doubleValue());
                }
            }
        }
        // 周期写到四周，保证 processCycleWeeksForLabel 能读到
        for (int w = 0; w < 4; w++) {
            if (opticsCycle != 0) {
                sheet.getRow(start + 4).createCell(firstDyn + w).setCellValue(opticsCycle);
            }
            if (moduleCycle != 0) {
                sheet.getRow(start + 5).createCell(firstDyn + w).setCellValue(moduleCycle);
            }
        }
        return wb;
    }

    private static Sheet createBareSheet(XSSFWorkbook wb) {
        Sheet sheet = wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
        int header = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
        for (int r = 0; r <= header + ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES.length; r++) {
            sheet.createRow(r);
        }
        Row hr = sheet.getRow(header);
        String[] fixed = ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS;
        for (int c = 0; c < fixed.length; c++) {
            hr.createCell(c).setCellValue(fixed[c]);
        }
        return sheet;
    }

    private static void writeBizBlock(Sheet sheet, int startRow0, int opticsCycle, int moduleCycle) {
        String[] cats = ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES;
        int bizCol = -1;
        String[] fixed = ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS;
        for (int i = 0; i < fixed.length; i++) {
            if ("业务分类".equals(fixed[i])) {
                bizCol = i;
                break;
            }
        }
        assertTrue(bizCol >= 0);
        for (int i = 0; i < cats.length; i++) {
            Row row = sheet.getRow(startRow0 + i);
            if (row == null) {
                row = sheet.createRow(startRow0 + i);
            }
            // 量产PC / 客户 / 机种-DP/MRP / 项目号 / 配置 / PIC版本 / 业务分类
            row.createCell(2).setCellValue("1000-SZ");
            row.createCell(9).setCellValue("客户A");
            row.createCell(8).setCellValue("机种A");
            row.createCell(7).setCellValue("机种A");
            row.createCell(3).setCellValue("P001");
            row.createCell(10).setCellValue("配置A");
            row.createCell(17).setCellValue("PIC");
            if (i == 0) {
                row.createCell(bizCol).setCellValue("销售预测（1000）");
            } else {
                row.createCell(bizCol).setCellValue(cats[i]);
            }
        }
    }
}
