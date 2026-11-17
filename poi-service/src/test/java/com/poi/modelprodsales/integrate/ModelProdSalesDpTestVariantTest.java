package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesDownloadFileNames;
import org.junit.jupiter.api.Test;

import java.time.YearMonth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 投产-DP 测试 A/B/C 入口与跨份额静态规则。 */
class ModelProdSalesDpTestVariantTest {

    @Test
    void modeHelpers_recognizeAbc() {
        assertTrue(ModelProdSalesConstants.isFormulaDpTestMode("formula-dp-test"));
        assertTrue(ModelProdSalesConstants.isFormulaDpTestMode("DP-TEST"));
        assertTrue(ModelProdSalesConstants.isFormulaDpTestBMode("formula-dp-test-b"));
        assertTrue(ModelProdSalesConstants.isFormulaDpTestCMode("formula-dp-test-c"));
        assertTrue(ModelProdSalesConstants.isFormulaDpTestWeekMode("formula-dp-test-week"));
        assertTrue(ModelProdSalesConstants.isAnyFormulaDpTestMode("formula-dp-test-b"));
        assertTrue(ModelProdSalesConstants.isAnyFormulaDpTestMode("formula-dp-test-week"));
        assertFalse(ModelProdSalesConstants.isFormulaDpTestMode("formula"));
        assertFalse(ModelProdSalesConstants.isFormulaDpTestBMode("formula-dp-test"));
        assertFalse(ModelProdSalesConstants.isDataMode("formula-dp-test"));
        assertTrue(ModelProdSalesConstants.isDataMode("data"));
    }

    @Test
    void downloadName_marksAbc() {
        YearMonth ym = YearMonth.of(2026, 11);
        assertTrue(ModelProdSalesDownloadFileNames.forFormulaDpTest(ym).contains("DP测试A"));
        assertTrue(ModelProdSalesDownloadFileNames.forFormulaDpTestB(ym).contains("DP测试B"));
        assertTrue(ModelProdSalesDownloadFileNames.forFormulaDpTestC(ym).contains("DP测试C"));
        assertTrue(ModelProdSalesDownloadFileNames.forFormulaDpTestWeek(ym).contains("DP落点周测试"));
    }

    @Test
    void crossCondition_atCandidateWeek_unchangedForA() {
        // A：W_cross 上仍用现网比例规则：光有且（模空或光<模）→ +1
        assertEquals(1, ModelProdSalesBundleSheetIndex.dpPlanPlantRatioExtraLead(0.25, 0.45));
        assertEquals(0, ModelProdSalesBundleSheetIndex.dpPlanPlantRatioExtraLead(0.75, 0.55));
        assertEquals(1, ModelProdSalesBundleSheetIndex.dpPlanPlantRatioExtraLead(0.40, null));
    }

    @Test
    void crossShareFraction_forBC() {
        // 例5：2000 光60%模40% → 跨 20%；1000 光40%模60% → 0
        assertEquals(0.20, ModelProdSalesBundleSheetIndex.dpPlanCrossShareFraction(0.60, 0.40), 1e-9);
        assertEquals(0.0, ModelProdSalesBundleSheetIndex.dpPlanCrossShareFraction(0.40, 0.60), 1e-9);
        // 例1：光50%模空 → 跨 50%
        assertEquals(0.50, ModelProdSalesBundleSheetIndex.dpPlanCrossShareFraction(0.50, null), 1e-9);
        assertEquals(0.0, ModelProdSalesBundleSheetIndex.dpPlanCrossShareFraction(null, 0.50), 1e-9);
    }

    @Test
    void threadLocal_dpTestVariant_enum() {
        try {
            ModelProdSalesBlockFormulaWriter.clearDpTestVariant();
            assertFalse(ModelProdSalesBlockFormulaWriter.isDpTestVariant());
            assertEquals(ModelProdSalesBlockFormulaWriter.DpTestVariant.OFF,
                    ModelProdSalesBlockFormulaWriter.getDpTestVariant());

            ModelProdSalesBlockFormulaWriter.setDpTestVariant(
                    ModelProdSalesBlockFormulaWriter.DpTestVariant.A);
            assertTrue(ModelProdSalesBlockFormulaWriter.isDpTestVariant());
            assertEquals(ModelProdSalesBlockFormulaWriter.DpTestVariant.A,
                    ModelProdSalesBlockFormulaWriter.getDpTestVariant());

            ModelProdSalesBlockFormulaWriter.setDpTestVariant(
                    ModelProdSalesBlockFormulaWriter.DpTestVariant.B);
            assertEquals(ModelProdSalesBlockFormulaWriter.DpTestVariant.B,
                    ModelProdSalesBlockFormulaWriter.getDpTestVariant());

            ModelProdSalesBlockFormulaWriter.setDpTestVariant(
                    ModelProdSalesBlockFormulaWriter.DpTestVariant.C);
            assertEquals(ModelProdSalesBlockFormulaWriter.DpTestVariant.C,
                    ModelProdSalesBlockFormulaWriter.getDpTestVariant());
            ModelProdSalesBlockFormulaWriter.setDpTestVariant(
                    ModelProdSalesBlockFormulaWriter.DpTestVariant.W);
            assertEquals(ModelProdSalesBlockFormulaWriter.DpTestVariant.W,
                    ModelProdSalesBlockFormulaWriter.getDpTestVariant());
            assertEquals(2, ModelProdSalesDpWeekLandingWriter.landingBackWeeks(1)[0]);
            assertEquals(1, ModelProdSalesDpWeekLandingWriter.landingBackWeeks(1)[1]);
        } finally {
            ModelProdSalesBlockFormulaWriter.clearDpTestVariant();
        }
        assertFalse(ModelProdSalesBlockFormulaWriter.isDpTestVariant());
    }
}
