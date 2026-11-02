package com.pva.bottleneck;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** 分机种风险：纯 Java 缺口（{@link BnModelGapCalculator}），不 POI 求值。 */
@SpringBootTest
class BnModelRiskGapLogicTest {

    private static final String USER = "admin";

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void referenceMaterialsRiskLevels() {
        BnIntegrateExportData data = BnIntegrateExportData.load(jdbcTemplate, USER);
        assumeTrue(!data.ctx.periodLabels().isEmpty());

        assertRisk(data, "100-0024", "潜在风险监控");
        assertRisk(data, "100-0038", "潜在风险监控");
        assertRisk(data, "100-0062", "潜在风险监控");
        assertRisk(data, "100-0086", "潜在风险监控");
    }

    @Test
    void material1000086FirstNegativeInLtWithArrivalInOrderGap() {
        BnIntegrateExportData data = BnIntegrateExportData.load(jdbcTemplate, USER);
        BlockCtx ctx = blockForPn(data, "100-0086");
        assumeTrue(ctx != null, "100-0086");
        List<String> periods = data.ctx.periodLabels();
        Map<String, BigDecimal> gaps = gaps(data, ctx);
        int lt = BnMaterialLt.resolveDays(data.values, ctx.anchorPn, ctx.altMembers);
        String firstNeg = firstNegInLt(periods, gaps, lt, LocalDate.now());
        assertEquals("2月-27", firstNeg);
        assertEquals("潜在风险监控", BnRiskEvaluator.evaluate(periods, gaps, lt, LocalDate.now()));
    }

    private static void assertRisk(BnIntegrateExportData data, String pn, String expected) {
        BlockCtx ctx = blockForPn(data, pn);
        assumeTrue(ctx != null, pn + " not in BOM export ctx");
        List<String> periods = data.ctx.periodLabels();
        Map<String, BigDecimal> gaps = gaps(data, ctx);
        int lt = BnMaterialLt.resolveDays(data.values, ctx.anchorPn, ctx.altMembers);
        assertEquals(expected, BnRiskEvaluator.evaluate(periods, gaps, lt, LocalDate.now()), pn);
    }

    private static Map<String, BigDecimal> gaps(BnIntegrateExportData data, BlockCtx ctx) {
        return BnModelGapCalculator.orderGapByPeriod(
                data.ctx, data.values, data.periodQty, data.demandSummary, ctx.model, ctx.planStage, ctx.planExcelRow,
                ctx.factory, ctx.anchorPn, ctx.bomQty, ctx.scrap, data.ctx.periodLabels(), ctx.altMembers,
                ctx.altSiblings);
    }

    private static String firstNegInLt(List<String> periods, Map<String, BigDecimal> gaps, int lt,
                                       LocalDate today) {
        for (int i = 0; i < periods.size(); i++) {
            BigDecimal g = gaps.get(periods.get(i));
            if (g != null && g.compareTo(BigDecimal.ZERO) < 0
                    && BnOrdGapWeekStyle.withinLt(i, lt, periods, today)) {
                return periods.get(i);
            }
        }
        return "";
    }

    /** 与 {@link BnIntegrateExporter#writeMaterialBlock} 同一 planProc / planExcelRow。 */
    private static BlockCtx blockForPn(BnIntegrateExportData data, String pn) {
        BnExportContext ctx = data.ctx;
        for (String model : ctx.models()) {
            Map<String, List<BnExportContext.MaterialBlock>> byProc = groupByPlanProc(model, ctx);
            for (String planProc : fullProcOrder(ctx, model, byProc)) {
                List<BnExportContext.MaterialBlock> blocks = byProc.get(planProc);
                if (blocks == null) {
                    continue;
                }
                for (BnExportContext.MaterialBlock b : blocks) {
                    if (!data.values.altGroupExportKey(b.materialNo).equals(
                            data.values.altGroupExportKey(pn))) {
                        continue;
                    }
                    BnExportContext.PlanRow plan = ctx.planRow(model, planProc);
                    if (plan == null) {
                        continue;
                    }
                    BlockCtx out = new BlockCtx();
                    out.model = model;
                    out.anchorPn = b.materialNo;
                    out.planStage = plan.processStage;
                    out.planExcelRow = plan.excelRow;
                    out.factory = plan.factory.isEmpty() ? BnOutLayout.STK_FAC_1000 : plan.factory;
                    out.altMembers = data.values.altGroupMembers(b.materialNo);
                    out.altSiblings = data.values.hasAltGroupSiblings(b.materialNo);
                    out.bomQty = data.values.bomQty(model, planProc, b.materialNo);
                    out.scrap = data.values.resolveScrapNumeric(model, planProc, b.materialNo);
                    return out;
                }
            }
        }
        return null;
    }

    private static Map<String, List<BnExportContext.MaterialBlock>> groupByPlanProc(
            String model, BnExportContext ctx) {
        java.util.Map<String, List<BnExportContext.MaterialBlock>> map = new java.util.LinkedHashMap<>();
        for (BnExportContext.MaterialBlock m : ctx.materialsForModel(model)) {
            String planProc = BnOutLayout.resolvePlanProc(m.processOrPcba);
            map.computeIfAbsent(planProc, k -> new java.util.ArrayList<>()).add(m);
        }
        return map;
    }

    private static List<String> fullProcOrder(BnExportContext ctx, String model,
                                              Map<String, List<BnExportContext.MaterialBlock>> byProc) {
        java.util.LinkedHashSet<String> ordered = new java.util.LinkedHashSet<>();
        for (String p : ctx.planProcsInOrder(model)) {
            if (byProc.containsKey(p)) {
                ordered.add(p);
            }
        }
        for (String canon : BnOutLayout.canonPlanProcs()) {
            if (byProc.containsKey(canon)) {
                ordered.add(canon);
            }
        }
        return List.copyOf(ordered);
    }

    private static final class BlockCtx {
        String model;
        String anchorPn;
        String planStage;
        int planExcelRow;
        String factory;
        List<String> altMembers;
        boolean altSiblings;
        BigDecimal bomQty;
        BigDecimal scrap;
    }
}
