package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesItemCommentSupportTest {

    @Test
    void plantSheetKind_routesSummaryAndPlant() {
        assertEquals(Boolean.FALSE, ModelProdSalesItemCommentSupport.plantSheetKind(ModelProdSalesConstants.SUMMARY_SHEET_NAME));
        assertEquals(Boolean.FALSE, ModelProdSalesItemCommentSupport.plantSheetKind("产销汇总"));
        assertEquals(Boolean.TRUE, ModelProdSalesItemCommentSupport.plantSheetKind("1000"));
        assertEquals(Boolean.TRUE, ModelProdSalesItemCommentSupport.plantSheetKind("产销1000"));
        assertNull(ModelProdSalesItemCommentSupport.plantSheetKind("项目汇总"));
        assertNull(ModelProdSalesItemCommentSupport.plantSheetKind(
                ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME));
        assertNull(ModelProdSalesItemCommentSupport.plantSheetKind("产销数据"));
    }

    @Test
    void dpPlanComment_summaryIsSumOfPlants() {
        String plant = ModelProdSalesItemCommentSupport.commentFor(
                ModelProdSalesLayout.ITEM_DP_PLAN, true);
        String summary = ModelProdSalesItemCommentSupport.commentFor(
                ModelProdSalesLayout.ITEM_DP_PLAN, false);
        assertTrue(plant.contains("销售 ÷ (光学良率 × 模块良率)"));
        assertTrue(plant.contains("比例空/-按0") || plant.contains("光学投产厂别比例"), plant);
        assertTrue(summary.startsWith("公式计算方式：= SUM(各产销xxxx"));
        assertTrue(summary.contains("投产计划-DP"));
        assertFalse(summary.contains("销售=本表「销售预测」"));
        assertTrue(plant.contains("制程周期：往前"));
        assertTrue(summary.contains("制程周期：汇总"));
    }

    @Test
    void moduleInputComment_summaryIsSumOfPlants() {
        String plant = ModelProdSalesItemCommentSupport.commentFor(
                ModelProdSalesLayout.ITEM_MODULE_INPUT, true);
        String summary = ModelProdSalesItemCommentSupport.commentFor(
                ModelProdSalesLayout.ITEM_MODULE_INPUT, false);
        assertTrue(plant.contains("瓶颈") || plant.contains("Optics良率"), plant);
        assertTrue(plant.contains("Module投产厂别比例"));
        assertTrue(plant.contains("按0%") || plant.contains("空/-"), plant);
        assertTrue(summary.startsWith("公式计算方式：= SUM(各产销xxxx"));
    }

    @Test
    void bottleneckComment_distinguishesPlantRatio() {
        String plant = ModelProdSalesItemCommentSupport.commentFor(
                ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL, true);
        String summary = ModelProdSalesItemCommentSupport.commentFor(
                ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL, false);
        assertTrue(plant.contains("Optics投产厂别比例"));
        assertFalse(summary.contains("Optics投产厂别比例"));
        assertTrue(summary.startsWith("公式计算方式：= SUM(各产销xxxx"));
        assertTrue(summary.contains("瓶颈投产-物料"));
    }
}
