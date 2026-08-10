package com.poi.modelprodsales;

import org.junit.jupiter.api.Test;

import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesDownloadFileNamesTest {

    /** 例：8-6、12-31 */
    private static final Pattern MD = Pattern.compile("\\d{1,2}-\\d{1,2}");

    @Test
    void forPublicUsesSlotAndMdStamp() {
        String name = ModelProdSalesDownloadFileNames.forPublic("PCS_DP_DETAIL");
        assertTrue(name.startsWith("PCS_DP_DETAIL填写模板_"));
        assertTrue(name.endsWith(".xlsx"));
        assertTrue(MD.matcher(name).find());
    }

    @Test
    void forMasterBlankTemplate() {
        String name = ModelProdSalesDownloadFileNames.forMasterBlankTemplate();
        assertTrue(name.startsWith("项目数据填写模板_"));
        assertTrue(name.endsWith(".xlsx"));
        assertTrue(MD.matcher(name).find());
    }

    @Test
    void forProdFillTemplate() {
        String name = ModelProdSalesDownloadFileNames.forProdFillTemplate();
        assertTrue(name.startsWith("产销填写_"));
        assertTrue(name.endsWith(".xlsx"));
        assertTrue(MD.matcher(name).find());
    }

    @Test
    void forAutoIncludesUploader() {
        String name = ModelProdSalesDownloadFileNames.forAuto("jinrong.lai");
        assertTrue(name.startsWith("产销_自动_jinrong.lai_"));
        assertTrue(name.endsWith(".xlsx"));
        assertTrue(MD.matcher(name).find());
    }

    @Test
    void forHandEditIncludesUploader() {
        String name = ModelProdSalesDownloadFileNames.forHandEdit("a/b:c");
        assertTrue(name.startsWith("产销_手改_a_b_c_"));
        assertTrue(name.endsWith(".xlsx"));
    }

    @Test
    void forFinal() {
        String name = ModelProdSalesDownloadFileNames.forFinal();
        assertTrue(name.startsWith("产销最终_带公式_"));
        assertTrue(name.endsWith(".xlsx"));
        assertTrue(MD.matcher(name).find());
        String data = ModelProdSalesDownloadFileNames.forFinal(false);
        assertTrue(data.startsWith("产销最终_纯数据_"));
    }

    @Test
    void forStoredFile_uploadSourcesKeepOriginalName() {
        assertEquals("我的主数据.xlsx", ModelProdSalesDownloadFileNames.forStoredFile(
                ModelProdSalesService.FILE_CATEGORY_MASTER, "u", null, "我的主数据.xlsx"));
        assertEquals("pcs.xlsx", ModelProdSalesDownloadFileNames.forStoredFile(
                ModelProdSalesService.FILE_CATEGORY_PUBLIC, "u", "PCS_DP_DETAIL", "pcs.xlsx"));
        assertEquals("填报.xlsx", ModelProdSalesDownloadFileNames.forStoredFile(
                ModelProdSalesService.FILE_CATEGORY_PERSONAL, "alice", "2026-07", "填报.xlsx"));
        assertEquals("旧版.xlsx", ModelProdSalesDownloadFileNames.forStoredFile(
                ModelProdSalesService.FILE_CATEGORY_PERSONAL_HIST, "bob", "2026-07|c:1", "旧版.xlsx"));
        assertEquals("手改回传.xlsx", ModelProdSalesDownloadFileNames.forStoredFile(
                ModelProdSalesService.FILE_CATEGORY_EDITED, "alice", "2026-07", "手改回传.xlsx"));
    }

    @Test
    void forStoredFile_generatedCategories() {
        assertTrue(ModelProdSalesDownloadFileNames.forStoredFile(
                ModelProdSalesService.FILE_CATEGORY_DATA, "u", null, "x.xlsx")
                .startsWith("产销_自动_u_"));
        assertTrue(ModelProdSalesDownloadFileNames.forStoredFile(
                ModelProdSalesService.FILE_CATEGORY_FORMULA, "u", null, "x.xlsx")
                .startsWith("产销_自动_u_"));
        assertTrue(ModelProdSalesDownloadFileNames.forStoredFile(
                ModelProdSalesService.FILE_CATEGORY_PERSONAL_BUNDLE, "u", "2026-07", "x.xlsx")
                .startsWith("产销_自动_u_"));
        assertTrue(ModelProdSalesDownloadFileNames.forStoredFile(
                ModelProdSalesService.FILE_CATEGORY_ROLLUP, "u", "2026-07", "x.xlsx")
                .startsWith("产销最终_"));
    }

    @Test
    void sanitizeUploaderBlankBecomesUnknown() {
        assertEquals("未知", ModelProdSalesDownloadFileNames.sanitizeUploader("  "));
    }

    @Test
    void stampMdIsMonthDashDay() {
        String stamp = ModelProdSalesDownloadFileNames.stampMdNow();
        assertTrue(MD.matcher(stamp).matches(), () -> "unexpected stamp: " + stamp);
    }

    @Test
    void keepOriginalStripsPath() {
        assertEquals("a.xlsx", ModelProdSalesDownloadFileNames.keepOriginalUploadName("C:\\\\tmp\\\\a.xlsx"));
        assertEquals("b.xlsx", ModelProdSalesDownloadFileNames.keepOriginalUploadName("/tmp/b.xlsx"));
    }
}
