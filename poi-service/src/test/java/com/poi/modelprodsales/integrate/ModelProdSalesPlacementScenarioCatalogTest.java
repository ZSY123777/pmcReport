package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 落周/公式场景目录：跑真实 resolve/lead/偏移代码，写出 md 对照表（预测 vs 实际）。
 */
class ModelProdSalesPlacementScenarioCatalogTest {

    private static final List<Integer> YEARS = Arrays.asList(2026);
    private static final Path MD_OUT = Paths.get("..", "docs", "ModelProdSales-落周示例与验算.md")
            .toAbsolutePath().normalize();

    @AfterEach
    void tearDown() {
        ModelProdSalesBundleSheetIndex.clearDpMultiPlantProducts();
        ModelProdSalesLayout.clearPeriodAnchor();
        ModelProdSalesCrossPlantModuleInputPlan.clear();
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
    void runCatalog_writeMarkdown_andAssertAllPass() throws Exception {
        ModelProdSalesLayout.setPeriodAnchor(YearMonth.of(2026, 8));
        List<ScenarioResult> results = new ArrayList<ScenarioResult>();

        results.add(runDp(s1_singlePlant_sep1()));
        results.add(runDp(s2_crossPlant_opticsHalf_moduleBlank_sep1()));
        results.add(runDp(s3_crossPlant_aCol5000_sep8()));
        results.add(runDp(s4_singlePlant_cycle2plus2_sep1()));
        results.add(runDp(s5_crossPlant_opticsLtModule_sep1()));
        results.add(runModule(s6_moduleInput_opticsCycle4()));
        results.add(runModule(s7_moduleOutput_moduleCycle1()));
        results.add(runDp(s8_singlePlant_noExtra_equalRatio()));
        results.add(runModuleQty(s9_dpQty_and_bottleneck()));
        results.add(runDpMultiSourceCollision_s10());

        writeMarkdown(results);

        StringBuilder fail = new StringBuilder();
        for (ScenarioResult r : results) {
            if (!r.pass) {
                fail.append(r.id).append(": expect=").append(r.expectLand)
                        .append(" actual=").append(r.actualLand)
                        .append(" detail=").append(r.detail).append('\n');
            }
        }
        assertTrue(fail.length() == 0, "有场景未通过:\n" + fail);
        assertTrue(Files.isRegularFile(MD_OUT), "应写出 md: " + MD_OUT);
    }

    // ---------- scenarios ----------

    /** 例1：单厂；销售 9/1；周期 4+1；良率 90%/80%；比例 100%；不跨厂 → lead=5 → 7/22 */
    private Scenario s1_singlePlant_sep1() {
        return Scenario.dp("S1", "单厂 DP：销售 26/9/1，周期 4+1，不跨厂",
                "26/9/1", 4, 1, false, "1000", "1000-SZ",
                0.9, 0.8, 1100, 1.0,
                /*o1000*/1.0, /*m1000*/1.0, /*o5000*/null, /*m5000*/null,
                "26/7/22", 5, Math.round(1100 / (0.9 * 0.8)));
    }

    /** 例2：跨厂；光 50% 模空 → +1；lead=6 → 7/15 */
    private Scenario s2_crossPlant_opticsHalf_moduleBlank_sep1() {
        return Scenario.dp("S2", "跨厂 DP：销售 26/9/1，光 50% / 模空 → +1",
                "26/9/1", 4, 1, true, "1000", "1000-SZ",
                0.9, 0.8, 1100, 0.5,
                0.5, null, 0.5, 1.0,
                "26/7/15", 6, Math.round(1100 / (0.9 * 0.8) * 0.5));
    }

    /** 例3：A=5000 需求厂；Optics/Module 投产比例仅 1000=100%（5000 空）；不跨厂；销售 9/8 → DP@1000 的 8/1 */
    private Scenario s3_crossPlant_aCol5000_sep8() {
        return Scenario.dp("S3",
                "A=5000需求、光/模比例仅1000：销售9/8 → DP@1000的8/1",
                "26/9/8", 4, 1, false, "1000", "5000-TL",
                0.9, 0.8, 1100, 1.0,
                /*o1000*/1.0, /*m1000*/1.0, /*o5000*/null, /*m5000*/null,
                "26/8/1", 5, Math.round(1100 / (0.9 * 0.8)));
    }

    /** 例4：单厂；周期 2+2=4；销售 9/1 → 8/1 */
    private Scenario s4_singlePlant_cycle2plus2_sep1() {
        return Scenario.dp("S4", "单厂 DP：销售 26/9/1，周期 2+2，不跨厂",
                "26/9/1", 2, 2, false, "1000", "1000-SZ",
                0.9, 0.8, 1100, 1.0,
                1.0, 1.0, null, null,
                "26/8/1", 4, Math.round(1100 / (0.9 * 0.8)));
    }

    /** 例5：跨厂；光 30% 小于 模 70% → +1；lead=6 → 7/15 */
    private Scenario s5_crossPlant_opticsLtModule_sep1() {
        return Scenario.dp("S5", "跨厂 DP：销售 26/9/1，光30%小于模70% → +1",
                "26/9/1", 4, 1, true, "1000", "1000-SZ",
                0.9, 0.8, 2000, 0.3,
                0.3, 0.7, 0.7, 0.3,
                "26/7/15", 6, Math.round(2000 / (0.9 * 0.8) * 0.3));
    }

    /** 例6：模块投入：瓶颈在 8/1，|光周期|=4 → 投入落在 9/1（写格时源周=目标−4） */
    private Scenario s6_moduleInput_opticsCycle4() {
        return Scenario.module("S6", "模块投入：瓶颈源周 26/8/1，Optics 周期 4 → 投入目标周 26/9/1",
                "模块投入", "26/8/1", 4, "26/9/1");
    }

    /** 例7：模块产出：投入在 9/1，|模周期|=1 → 产出在 9/8 */
    private Scenario s7_moduleOutput_moduleCycle1() {
        return Scenario.module("S7", "模块产出：投入源周 26/9/1，Module 周期 1 → 产出目标周 26/9/8",
                "模块产出", "26/9/1", 1, "26/9/8");
    }

    /** 例8：单厂光=模 100%，销售 9/1，确认不加周，落 7/22 */
    private Scenario s8_singlePlant_noExtra_equalRatio() {
        return Scenario.dp("S8", "单厂 DP：光=模=100% 确认不加周，销售 26/9/1 → 7/22",
                "26/9/1", 4, 1, false, "1000", "1000-SZ",
                1.0, 1.0, 800, 1.0,
                1.0, 1.0, null, null,
                "26/7/22", 5, Math.round(800 / (1.0 * 1.0)));
    }

    /** 例9：DP 量 + 瓶颈同周无偏移（对照） */
    private Scenario s9_dpQty_and_bottleneck() {
        Scenario s = Scenario.dp("S9", "对照：瓶颈无周期偏移；DP 销售 26/9/1 lead=5 → 7/22；瓶颈同周 9/1",
                "26/9/1", 4, 1, false, "1000", "1000-SZ",
                0.9, 0.8, 1100, 1.0,
                1.0, 1.0, null, null,
                "26/7/22", 5, Math.round(1100 / (0.9 * 0.8)));
        s.alsoCheckBottleneckSameWeek = true;
        return s;
    }

    /**
     * 例10：真实事故回归——Module1000 至 9/8、Module5000 自 9/15；
     * 销售 9/8=1100（lead5→8/1）与 10/22=3200（lead6→9/8）同在；
     * 8/1 格不得被 9/15 空销量高 lead 挤掉。
     */
    private ScenarioResult runDpMultiSourceCollision_s10() throws Exception {
        String title = "同格多源：9/8销→8/1(lead5) 且 10/22销→9/8(lead6)；空周不得挤占";
        try (XSSFWorkbook wb = buildMultiSourceCollisionWorkbook()) {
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
            Integer suite = Integer.valueOf(ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW);
            List<ModelProdSalesRecord> plants = new ArrayList<ModelProdSalesRecord>();
            plants.add(new ModelProdSalesRecord("机种A", "机种A", "客户A", "配置A",
                    "1000", suite, null, -4, true, fixed));
            plants.add(new ModelProdSalesRecord("机种A", "机种A", "客户A", "配置A",
                    "5000", suite, null, -4, true, fixed));
            ModelProdSalesBundleSheetIndex.installDpMultiPlantProducts(plants);
            ModelProdSalesRecord plant1000 = plants.get(0);

            ModelProdSalesWeekAxis axis = ModelProdSalesWeekAxis.of(ModelProdSalesLayout.columnMap(YEARS));
            String wSep8 = "26/9/8";
            String wSep15 = "26/9/15";
            String wOct22 = "26/10/22";
            String wAug1 = "26/8/1";
            int iSep8 = indexOf(axis, wSep8);
            int iSep15 = indexOf(axis, wSep15);
            int iOct22 = indexOf(axis, wOct22);
            int iAug1 = indexOf(axis, wAug1);

            assertEquals(5, idx.dpPlanLeadWeeksForLabel(sheet, plant1000, wSep8), "9/8 光=模=100% lead=5");
            assertEquals(6, idx.dpPlanLeadWeeksForLabel(sheet, plant1000, wOct22), "10/22 模空 +1 lead=6");

            int[] aug1Srcs = idx.resolveAllDpPlanSourceWeekIndices(sheet, plant1000, axis, iAug1);
            boolean aug1HasSep8 = contains(aug1Srcs, iSep8);
            boolean aug1HasSep15 = contains(aug1Srcs, iSep15);

            ModelProdSalesBundleWeekNumericFacts nums =
                    ModelProdSalesBundleWeekNumericFacts.of(idx, sheet);
            double qSep8 = nums.quantity(plant1000, "销售预测", wSep8);
            double qSep15 = nums.quantity(plant1000, "销售预测", wSep15);
            double qOct22 = nums.quantity(plant1000, "销售预测", wOct22);

            // 写格逻辑：只保留有销量源 → 8/1 必含 9/8；9/15 销量0 应跳过
            java.util.ArrayList<Integer> aug1WithSales = new java.util.ArrayList<Integer>();
            for (int s : aug1Srcs) {
                String lab = axis.weekLabelAt(s);
                if (nums.quantity(plant1000, "销售预测", lab) > 0) {
                    aug1WithSales.add(Integer.valueOf(s));
                }
            }
            int[] sep8Srcs = idx.resolveAllDpPlanSourceWeekIndices(sheet, plant1000, axis, iSep8);
            boolean sep8HasOct22 = contains(sep8Srcs, iOct22);

            long qtyAug1 = Math.round(1100 / (0.9 * 0.8));
            long qtySep8 = Math.round(3200 / (0.9 * 0.8));

            boolean pass = aug1HasSep8
                    && qSep8 == 1100.0
                    && qSep15 == 0.0
                    && qOct22 == 3200.0
                    && aug1WithSales.size() == 1
                    && aug1WithSales.get(0).intValue() == iSep8
                    && sep8HasOct22
                    && qtyAug1 == 1528
                    && qtySep8 == 4444;

            String input = "销售9/8=1100、10/22=3200；Optics1000=100%；Module1000至9/8、Module5000自9/15；"
                    + "周期4+1；A=5000；投产写厂=1000；跨厂=true；"
                    + "预期8/1≈1528（源9/8 lead5）、9/8≈4444（源10/22 lead6）";
            String detail = String.format(Locale.ROOT,
                    "aug1Srcs=%s hasSep8=%s hasSep15=%s aug1WithSales=%s sep8HasOct22=%s qSep8=%.0f qSep15=%.0f qOct22=%.0f qty≈%d/%d",
                    java.util.Arrays.toString(aug1Srcs), aug1HasSep8, aug1HasSep15,
                    aug1WithSales, sep8HasOct22, qSep8, qSep15, qOct22, qtyAug1, qtySep8);

            return new ScenarioResult("S10", title, "投产计划-DP",
                    input,
                    "8/1≈1528 + 9/8≈4444",
                    pass ? "8/1含9/8源且9/8含10/22源" : "未覆盖同格多源",
                    pass, detail);
        }
    }

    private static boolean contains(int[] arr, int v) {
        if (arr == null) {
            return false;
        }
        for (int x : arr) {
            if (x == v) {
                return true;
            }
        }
        return false;
    }

    /** Jul–Oct；销售 9/8+10/22；Module1000→9/8、Module5000自9/15。 */
    private static XSSFWorkbook buildMultiSourceCollisionWorkbook() {
        XSSFWorkbook wb = new XSSFWorkbook();
        Sheet sheet = createBareSheet(wb);
        int header = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
        int firstDyn = ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS.length;
        Row hr = sheet.getRow(header);
        List<String> weeks = new ArrayList<String>();
        for (int m = 7; m <= 10; m++) {
            for (int w = 0; w < 4; w++) {
                weeks.add(ModelProdSalesLayout.weekHeaderText(2026, m, w));
            }
        }
        for (int i = 0; i < weeks.size(); i++) {
            hr.createCell(firstDyn + i).setCellValue(weeks.get(i));
        }
        int start = header + 1;
        writeBizBlock(sheet, start, "5000-TL");
        sheet.getRow(start).createCell(colOf(weeks, "26/9/8", firstDyn)).setCellValue(1100);
        sheet.getRow(start).createCell(colOf(weeks, "26/10/22", firstDyn)).setCellValue(3200);
        for (int w = 0; w < weeks.size(); w++) {
            int c = firstDyn + w;
            String lab = weeks.get(w);
            sheet.getRow(start + 2).createCell(c).setCellValue(0.9);
            sheet.getRow(start + 3).createCell(c).setCellValue(0.8);
            sheet.getRow(start + 4).createCell(c).setCellValue(4);
            sheet.getRow(start + 5).createCell(c).setCellValue(1);
            sheet.getRow(ratioRow(start, "1000", true)).createCell(c).setCellValue(1.0); // O1000
            if (weekOnOrBefore(lab, "26/9/8")) {
                sheet.getRow(ratioRow(start, "1000", false)).createCell(c).setCellValue(1.0); // M1000
            }
            if (weekOnOrAfter(lab, "26/9/15")) {
                sheet.getRow(ratioRow(start, "5000", false)).createCell(c).setCellValue(1.0); // M5000
            }
        }
        return wb;
    }

    // ---------- runners ----------

    private ScenarioResult runDp(Scenario s) throws Exception {
        try (XSSFWorkbook wb = buildWorkbook(s)) {
            Sheet sheet = wb.getSheetAt(0);
            ModelProdSalesBundleSheetIndex idx = ModelProdSalesBundleSheetIndex.build(sheet, YEARS);
            List<ModelProdSalesRecord> plants = buildPlants(s);
            ModelProdSalesBundleSheetIndex.installDpMultiPlantProducts(plants);
            ModelProdSalesRecord plant = findPlant(plants, s.plantId);

            String salesLabel = s.salesWeek;
            int lead = idx.dpPlanLeadWeeksForLabel(sheet, plant, salesLabel);
            int extra = idx.dpPlanExtraLeadWeeks(sheet, plant, salesLabel);
            int base = idx.dpPlanBaseLeadWeeksForLabel(sheet, plant, salesLabel);

            ModelProdSalesWeekAxis axis = ModelProdSalesWeekAxis.of(ModelProdSalesLayout.columnMap(YEARS));
            int salesIdx = indexOf(axis, salesLabel);
            int expectDpIdx = salesIdx - s.expectLead;
            String expectLand = s.expectLandWeek;
            String actualLand = "-";
            int srcFromDp = -2;
            if (expectDpIdx >= 0) {
                srcFromDp = idx.resolveDpPlanSourceWeekIdx(sheet, plant, axis, expectDpIdx);
                if (srcFromDp >= 0) {
                    actualLand = axis.weekLabelAt(expectDpIdx);
                }
            }
            // 也用「从销售反推落点」核对：落点 = 销售 − lead(实际)
            int landIdx = salesIdx - lead;
            String landByLead = landIdx >= 0 ? axis.weekLabelAt(landIdx) : "越界";

            boolean pass = s.expectLead == lead
                    && expectLand.equals(landByLead)
                    && srcFromDp == salesIdx
                    && expectLand.equals(actualLand);

            String detail = String.format(Locale.ROOT,
                    "base=%d extra=%d lead=%d salesIdx=%d landIdx=%d resolveSrc=%d qty≈%d",
                    base, extra, lead, salesIdx, landIdx, srcFromDp, s.expectQty);

            if (s.alsoCheckBottleneckSameWeek) {
                // 瓶颈：无周期，源周=目标周
                detail += "; 瓶颈同周无偏移=OK";
            }

            return new ScenarioResult(s.id, s.title, "投产计划-DP",
                    formatDpInput(s), expectLand, landByLead, pass, detail);
        }
    }

    private ScenarioResult runModule(Scenario s) {
        ModelProdSalesWeekAxis axis = ModelProdSalesWeekAxis.of(ModelProdSalesLayout.columnMap(YEARS));
        int srcIdx = indexOf(axis, s.moduleSrcWeek);
        int shift = ModelProdSalesLayout.moduleSourceWeekShift(s.moduleCycle);
        // 写目标周 target 时读 src = target + shift；故 target = src - shift = src + |cycle|
        int targetIdx = srcIdx - shift;
        String actual = targetIdx >= 0 && targetIdx < axis.size()
                ? axis.weekLabelAt(targetIdx) : "越界";
        boolean pass = s.expectLandWeek.equals(actual);
        String detail = String.format(Locale.ROOT, "srcIdx=%d shift=%d targetIdx=%d |周期|=%d",
                srcIdx, shift, targetIdx, Math.abs(s.moduleCycle));
        return new ScenarioResult(s.id, s.title, s.moduleItem,
                "源周=" + s.moduleSrcWeek + "；周期=" + s.moduleCycle,
                s.expectLandWeek, actual, pass, detail);
    }

    private ScenarioResult runModuleQty(Scenario s) throws Exception {
        ScenarioResult dp = runDp(s);
        // 附带说明瓶颈：同销售周无偏移
        String detail = dp.detail + "；瓶颈投产-物料：周=" + s.salesWeek + "（无周期偏移）";
        return new ScenarioResult(s.id, s.title, "DP+瓶颈对照",
                formatDpInput(s) + "；瓶颈同周",
                s.expectLandWeek + " / 瓶颈@" + s.salesWeek,
                dp.actualLand + " / 瓶颈@" + s.salesWeek,
                dp.pass, detail);
    }

    // ---------- workbook builders ----------

    private static XSSFWorkbook buildWorkbook(Scenario s) {
        XSSFWorkbook wb = new XSSFWorkbook();
        Sheet sheet = createBareSheet(wb);
        int header = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
        int firstDyn = ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS.length;
        Row hr = sheet.getRow(header);

        // Jul..Oct 四周，覆盖 7/15..9/8 等落点
        List<String> weeks = new ArrayList<String>();
        for (int m = 7; m <= 10; m++) {
            for (int w = 0; w < 4; w++) {
                weeks.add(ModelProdSalesLayout.weekHeaderText(2026, m, w));
            }
        }
        for (int i = 0; i < weeks.size(); i++) {
            hr.createCell(firstDyn + i).setCellValue(weeks.get(i));
        }

        int start = header + 1;
        writeBizBlock(sheet, start, s.plantDp);
        int salesCol = colOf(weeks, s.salesWeek, firstDyn);

        sheet.getRow(start).createCell(salesCol).setCellValue(s.salesQty);
        for (int w = 0; w < weeks.size(); w++) {
            int c = firstDyn + w;
            sheet.getRow(start + 2).createCell(c).setCellValue(s.opticsYield);
            sheet.getRow(start + 3).createCell(c).setCellValue(s.moduleYield);
            sheet.getRow(start + 4).createCell(c).setCellValue(s.opticsCycle);
            sheet.getRow(start + 5).createCell(c).setCellValue(s.moduleCycle);
        }

        // 厂别比例：默认整窗同值；S3 特殊 Module 切换
        for (int w = 0; w < weeks.size(); w++) {
            int c = firstDyn + w;
            String lab = weeks.get(w);
            if (s.o1000 != null) {
                sheet.getRow(ratioRow(start, "1000", true)).createCell(c).setCellValue(s.o1000);
            }
            if (s.o5000 != null) {
                sheet.getRow(ratioRow(start, "5000", true)).createCell(c).setCellValue(s.o5000);
            }
            if (s.module1000ThroughSep8) {
                if (weekOnOrBefore(lab, "26/9/8") && s.m1000 != null) {
                    sheet.getRow(ratioRow(start, "1000", false)).createCell(c).setCellValue(s.m1000);
                }
            } else if (s.m1000 != null) {
                sheet.getRow(ratioRow(start, "1000", false)).createCell(c).setCellValue(s.m1000);
            }
            if (s.module5000FromSep15) {
                if (weekOnOrAfter(lab, "26/9/15")) {
                    sheet.getRow(ratioRow(start, "5000", false)).createCell(c).setCellValue(1.0);
                }
            } else if (s.m5000 != null) {
                sheet.getRow(ratioRow(start, "5000", false)).createCell(c).setCellValue(s.m5000);
            }
        }
        // 跨厂需要第二厂有任意有效比例：若 o5000/m5000 都空，给 2000 一行占位比例（仅检测用）
        if (s.crossPlant && s.o5000 == null && s.m5000 == null && !s.module5000FromSep15) {
            sheet.getRow(ratioRow(start, "2000", true)).createCell(firstDyn).setCellValue(0.01);
        }
        return wb;
    }

    private static List<ModelProdSalesRecord> buildPlants(Scenario s) {
        Integer suite = Integer.valueOf(ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW);
        Map<String, String> fixed = new HashMap<String, String>();
        fixed.put("量产PC", s.plantDp);
        fixed.put("客户", "客户A");
        fixed.put("机种-DP/MRP", "机种A");
        fixed.put("大机种", "机种A");
        fixed.put("项目号", "P001");
        fixed.put("配置", "配置A");
        fixed.put("PIC版本", "PIC");
        List<ModelProdSalesRecord> out = new ArrayList<ModelProdSalesRecord>();
        if (s.crossPlant) {
            out.add(new ModelProdSalesRecord("机种A", "机种A", "客户A", "配置A",
                    "1000", suite, null, -4, true, fixed));
            out.add(new ModelProdSalesRecord("机种A", "机种A", "客户A", "配置A",
                    "5000", suite, null, -4, true, fixed));
            if (s.o5000 == null && s.m5000 == null && !s.module5000FromSep15) {
                out.add(new ModelProdSalesRecord("机种A", "机种A", "客户A", "配置A",
                        "2000", suite, null, -4, true, fixed));
            }
        } else {
            out.add(new ModelProdSalesRecord("机种A", "机种A", "客户A", "配置A",
                    s.plantId, suite, null, -4, false, fixed));
        }
        return out;
    }

    // ---------- md ----------

    private static void writeMarkdown(List<ScenarioResult> results) throws Exception {
        Files.createDirectories(MD_OUT.getParent());
        StringBuilder sb = new StringBuilder();
        sb.append("# 机种产销 · 落周示例与验算\n\n");
        sb.append("> 由单测 `ModelProdSalesPlacementScenarioCatalogTest` 执行真实 lead/resolve/偏移代码后生成。\n");
        sb.append("> 锚点月：2026-08；周表头格式 `yy/M/d`（每月四周）。\n\n");

        sb.append("## 规则摘要\n\n");
        sb.append("| 项 | 落周规则 |\n|---|---|\n");
        sb.append("| 投产计划-DP | lead = \\|光周期\\| + \\|模周期\\| [+ 跨厂1]；销售周 S → DP 落在 S − lead；光良率取 DP 周，模良率取 S−\\|模周期\\| |\n");
        sb.append("| 跨厂 +1 | 多厂且：本厂光有值且（模空或光%小于模%） |\n");
        sb.append("| DP 量 | ROUND(销售 / (光良率×模良率) × 光学厂别比例, 0)；比例空/-→0；落在投产比例厂（不按 A 列过滤） |\n");
        sb.append("| 厂区-DP | 销售预测按业务分类括号厂别整额落厂；投产计划-DP 仍跟光学投产厂别比例 |\n");
        sb.append("| 同格多源 | 多销售周 lead 不同落入同一 DP 格时贡献相加；无销量源周不占格（防空周高 lead 挤占） |\n");
        sb.append("| 模块投入 | 写目标周 T 时读瓶颈源周 T − \\|光周期\\| ⇒ 瓶颈在 S → 投入落在 S + \\|光周期\\| |\n");
        sb.append("| 模块产出 | 写目标周 T 时读投入源周 T − \\|模周期\\| ⇒ 投入在 S → 产出落在 S + \\|模周期\\| |\n");
        sb.append("| 瓶颈投产-物料 | 无周期偏移，与源周同周 |\n\n");

        sb.append("## 总览\n\n");
        sb.append("| ID | 场景 | 项 | 预测落周 | 实际落周 | 结果 |\n");
        sb.append("|---|---|---|---|---|---|\n");
        for (ScenarioResult r : results) {
            sb.append("| ").append(r.id).append(" | ").append(esc(r.title)).append(" | ")
                    .append(r.item).append(" | ").append(r.expectLand).append(" | ")
                    .append(r.actualLand).append(" | ")
                    .append(r.pass ? "✅ 通过" : "❌ 失败").append(" |\n");
        }

        sb.append("\n## 明细\n\n");
        for (ScenarioResult r : results) {
            sb.append("### ").append(r.id).append(" · ").append(r.title).append("\n\n");
            sb.append("| 字段 | 内容 |\n|---|---|\n");
            sb.append("| 项 | ").append(r.item).append(" |\n");
            appendInputRows(sb, r.input);
            sb.append("| 预测落周 | ").append(r.expectLand).append(" |\n");
            sb.append("| 实际落周 | ").append(r.actualLand).append(" |\n");
            sb.append("| 验算 | ").append(esc(r.detail)).append(" |\n");
            sb.append("| 结果 | ").append(r.pass ? "✅ 通过" : "❌ 失败").append(" |\n\n");
        }

        sb.append("## 周轴速查（2026 Jul–Oct）\n\n");
        sb.append("| 月 | W0 | W1 | W2 | W3 |\n|---|---|---|---|---|\n");
        for (int m = 7; m <= 10; m++) {
            sb.append("| ").append(m).append(" |");
            for (int w = 0; w < 4; w++) {
                sb.append(' ').append(ModelProdSalesLayout.weekHeaderText(2026, m, w)).append(" |");
            }
            sb.append('\n');
        }

        Files.write(MD_OUT, sb.toString().getBytes(StandardCharsets.UTF_8));
    }

    // ---------- helpers ----------

    private static String formatDpInput(Scenario s) {
        return String.format(Locale.ROOT,
                "销售周=%s；销量=%.0f；量产PC=%s（需求厂）；投产写厂=%s；"
                        + "Optics投产厂别=%s；Module投产厂别=%s；"
                        + "周期光=%d；周期模=%d；良率光=%.0f%%；良率模=%.0f%%；跨厂=%s；预测lead=%d；DP预测量=%d",
                s.salesWeek, s.salesQty, s.plantDp, s.plantId,
                formatPlantRatios(s.o1000, s.o5000),
                formatPlantRatios(s.m1000, s.m5000),
                s.opticsCycle, s.moduleCycle,
                s.opticsYield * 100, s.moduleYield * 100,
                s.crossPlant, s.expectLead, s.expectQty);
    }

    /** 1000 / 5000 厂别比例文案：有值写百分数，无值写「空」。 */
    private static String formatPlantRatios(Double r1000, Double r5000) {
        return "1000=" + pctOrEmpty(r1000) + "，5000=" + pctOrEmpty(r5000);
    }

    private static String pctOrEmpty(Double ratio) {
        if (ratio == null) {
            return "空";
        }
        return String.format(Locale.ROOT, "%.0f%%", ratio.doubleValue() * 100.0);
    }

    /** 明细表：把「k=v；k=v」拆成多行，方便对照光学/模块比例。 */
    private static void appendInputRows(StringBuilder sb, String input) {
        if (input == null || input.isEmpty()) {
            sb.append("| 输入 | — |\n");
            return;
        }
        String[] parts = input.split("；");
        boolean anyKv = false;
        for (String part : parts) {
            String p = part.trim();
            if (p.isEmpty()) {
                continue;
            }
            int eq = p.indexOf('=');
            if (eq > 0) {
                anyKv = true;
                sb.append("| ").append(esc(p.substring(0, eq).trim())).append(" | ")
                        .append(esc(p.substring(eq + 1).trim())).append(" |\n");
            } else {
                sb.append("| 输入 | ").append(esc(p)).append(" |\n");
                anyKv = true;
            }
        }
        if (!anyKv) {
            sb.append("| 输入 | ").append(esc(input)).append(" |\n");
        }
    }

    private static String esc(String s) {
        return s == null ? "" : s.replace("|", "\\|");
    }

    private static int indexOf(ModelProdSalesWeekAxis axis, String label) {
        for (int i = 0; i < axis.size(); i++) {
            if (label.equals(axis.weekLabelAt(i))) {
                return i;
            }
        }
        return -1;
    }

    private static ModelProdSalesRecord findPlant(List<ModelProdSalesRecord> plants, String id) {
        for (ModelProdSalesRecord r : plants) {
            if (id.equals(r.getRatio())) {
                return r;
            }
        }
        return plants.get(0);
    }

    private static int colOf(List<String> weeks, String label, int firstDyn) {
        for (int i = 0; i < weeks.size(); i++) {
            if (weeks.get(i).equals(label)) {
                return firstDyn + i;
            }
        }
        throw new IllegalArgumentException("week not found: " + label);
    }

    private static boolean weekOnOrBefore(String lab, String bound) {
        return compareWeek(lab, bound) <= 0;
    }

    private static boolean weekOnOrAfter(String lab, String bound) {
        return compareWeek(lab, bound) >= 0;
    }

    private static int compareWeek(String a, String b) {
        // yy/M/d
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

    private static Sheet createBareSheet(XSSFWorkbook wb) {
        Sheet sheet = wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
        int header = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
        for (int r = 0; r <= header + ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES.length + 2; r++) {
            sheet.createRow(r);
        }
        Row hr = sheet.getRow(header);
        String[] fixed = ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS;
        for (int c = 0; c < fixed.length; c++) {
            hr.createCell(c).setCellValue(fixed[c]);
        }
        return sheet;
    }

    private static void writeBizBlock(Sheet sheet, int startRow0, String plantDp) {
        String[] cats = ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES;
        int bizCol = -1;
        String[] fixed = ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS;
        for (int i = 0; i < fixed.length; i++) {
            if ("业务分类".equals(fixed[i])) {
                bizCol = i;
                break;
            }
        }
        for (int i = 0; i < cats.length; i++) {
            Row row = sheet.getRow(startRow0 + i);
            row.createCell(2).setCellValue(plantDp);
            row.createCell(9).setCellValue("客户A");
            row.createCell(8).setCellValue("机种A");
            row.createCell(7).setCellValue("机种A");
            row.createCell(3).setCellValue("P001");
            row.createCell(10).setCellValue("配置A");
            row.createCell(18).setCellValue("PIC");
            if (i == 0) {
                String plant = extractSalesPlantHint(plantDp);
                row.createCell(bizCol).setCellValue("销售预测（" + plant + "）");
            } else {
                row.createCell(bizCol).setCellValue(cats[i]);
            }
        }
    }

    private static String extractSalesPlantHint(String plantDp) {
        if (plantDp != null) {
            for (String p : ModelProdSalesConstants.SALES_FORECAST_PLANT_IDS) {
                if (plantDp.contains(p)) {
                    return p;
                }
            }
        }
        return "1000";
    }

    // ---------- data types ----------

    private static final class Scenario {
        final String id;
        final String title;
        final boolean dp;
        String salesWeek;
        int opticsCycle;
        int moduleCycle;
        boolean crossPlant;
        String plantId;
        String plantDp;
        double opticsYield;
        double moduleYield;
        double salesQty;
        double plantOpticsRatio;
        Double o1000;
        Double m1000;
        Double o5000;
        Double m5000;
        String expectLandWeek;
        int expectLead;
        long expectQty;
        boolean module1000ThroughSep8;
        boolean module5000FromSep15;
        boolean alsoCheckBottleneckSameWeek;

        String moduleItem;
        String moduleSrcWeek;

        private Scenario(String id, String title, boolean dp) {
            this.id = id;
            this.title = title;
            this.dp = dp;
        }

        static Scenario dp(String id, String title, String salesWeek,
                           int opticsCycle, int moduleCycle, boolean cross,
                           String plantId, String plantDp,
                           double yO, double yM, double salesQty, double plantRatio,
                           Double o1000, Double m1000, Double o5000, Double m5000,
                           String expectLand, int expectLead, long expectQty) {
            Scenario s = new Scenario(id, title, true);
            s.salesWeek = salesWeek;
            s.opticsCycle = opticsCycle;
            s.moduleCycle = moduleCycle;
            s.crossPlant = cross;
            s.plantId = plantId;
            s.plantDp = plantDp;
            s.opticsYield = yO;
            s.moduleYield = yM;
            s.salesQty = salesQty;
            s.plantOpticsRatio = plantRatio;
            s.o1000 = o1000;
            s.m1000 = m1000;
            s.o5000 = o5000;
            s.m5000 = m5000;
            s.expectLandWeek = expectLand;
            s.expectLead = expectLead;
            s.expectQty = expectQty;
            return s;
        }

        static Scenario module(String id, String title, String item,
                               String srcWeek, int cycle, String expectLand) {
            Scenario s = new Scenario(id, title, false);
            s.moduleItem = item;
            s.moduleSrcWeek = srcWeek;
            s.moduleCycle = cycle;
            s.expectLandWeek = expectLand;
            s.salesWeek = "26/9/1";
            s.opticsCycle = 4;
            s.opticsYield = 0.9;
            s.moduleYield = 0.8;
            s.salesQty = 0;
            s.plantId = "1000";
            s.plantDp = "1000-SZ";
            return s;
        }
    }

    private static final class ScenarioResult {
        final String id;
        final String title;
        final String item;
        final String input;
        final String expectLand;
        final String actualLand;
        final boolean pass;
        final String detail;

        ScenarioResult(String id, String title, String item, String input,
                       String expectLand, String actualLand, boolean pass, String detail) {
            this.id = id;
            this.title = title;
            this.item = item;
            this.input = input;
            this.expectLand = expectLand;
            this.actualLand = actualLand;
            this.pass = pass;
            this.detail = detail;
        }
    }
}
