package com.poi.modelprodsales;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 产销厂别配置：入参规范化与校验（不依赖 Spring / DB）。 */
class ModelProdSalesPlantConfigSupportTest {

    @Test
    void normalizeKeepsOrderAndTrims() {
        List<String> out = ModelProdSalesPlantConfigSupport.normalizeAndValidate(
                Arrays.asList(" 1000 ", "2000", "5000"));
        assertEquals(Arrays.asList("1000", "2000", "5000"), out);
    }

    @Test
    void acceptChinesePlantName() {
        List<String> out = ModelProdSalesPlantConfigSupport.normalizeAndValidate(
                Arrays.asList("深圳厂", "东莞厂", "1000"));
        assertEquals(Arrays.asList("深圳厂", "东莞厂", "1000"), out);
    }

    @Test
    void rejectEmpty() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> ModelProdSalesPlantConfigSupport.normalizeAndValidate(Collections.emptyList()));
        assertTrue(ex.getMessage().contains("至少配置"));
    }

    @Test
    void cleanFormersKeepsOldNameAndDropsCurrent() {
        List<String> out = ModelProdSalesPlantConfigSupport.cleanFormers(
                "苏州", Arrays.asList("1000", "苏州", " 1000 "),
                Arrays.asList("苏州", "2000"));
        assertEquals(Arrays.asList("1000"), out);
    }

    @Test
    void cleanFormersRejectsNameStillInUse() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> ModelProdSalesPlantConfigSupport.cleanFormers(
                        "苏州", Arrays.asList("2000"), Arrays.asList("苏州", "2000")));
        assertTrue(ex.getMessage().contains("仍是当前厂别"));
    }

    @Test
    void rejectDuplicate() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> ModelProdSalesPlantConfigSupport.normalizeAndValidate(
                        Arrays.asList("深圳厂", "东莞厂", "深圳厂")));
        assertTrue(ex.getMessage().contains("重复"));
    }

    @Test
    void rejectPublicSlot5001() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> ModelProdSalesPlantConfigSupport.normalizeAndValidate(
                        Arrays.asList("1000", "5001")));
        assertTrue(ex.getMessage().contains("5001"));
    }

    @Test
    void rejectParenInName() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> ModelProdSalesPlantConfigSupport.normalizeAndValidate(
                        Arrays.asList("深圳(一厂)")));
        assertTrue(ex.getMessage().contains("括号"));
    }

    @Test
    void rejectReservedSheetName() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> ModelProdSalesPlantConfigSupport.normalizeAndValidate(
                        Arrays.asList("项目")));
        assertTrue(ex.getMessage().contains("系统表名"));
    }

    @Test
    void rejectIllegalSheetChar() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> ModelProdSalesPlantConfigSupport.normalizeAndValidate(
                        Arrays.asList("深圳/厂")));
        assertTrue(ex.getMessage().contains("不能包含"));
    }
}
