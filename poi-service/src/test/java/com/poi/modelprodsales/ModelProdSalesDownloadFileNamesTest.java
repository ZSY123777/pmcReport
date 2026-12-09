package com.poi.modelprodsales;

import org.junit.jupiter.api.Test;

import java.time.YearMonth;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ModelProdSalesDownloadFileNamesTest {

    @Test
    void forMasterBlankTemplate() {
        assertEquals("空模板.xlsm", ModelProdSalesDownloadFileNames.forMasterBlankTemplate());
    }

    @Test
    void forProdFillTemplate_usesMonthOnly() {
        assertEquals("产销填写_11月.xlsx",
                ModelProdSalesDownloadFileNames.forProdFillTemplate(YearMonth.of(2026, 11)));
    }

    @Test
    void forFormulaAndData() {
        YearMonth ym = YearMonth.of(2026, 12);
        assertEquals("产销_公式_12月.xlsm", ModelProdSalesDownloadFileNames.forFormula(ym));
        assertEquals("产销_数据_12月.xlsm", ModelProdSalesDownloadFileNames.forData(ym));
        assertEquals("产销_公式_12月.xlsm",
                ModelProdSalesDownloadFileNames.forFormulaOrData(ym, true));
        assertEquals("产销_数据_12月.xlsm",
                ModelProdSalesDownloadFileNames.forFormulaOrData(ym, false));
    }

    @Test
    void forRollupAndBundle() {
        YearMonth ym = YearMonth.of(2027, 1);
        assertEquals("产销汇总_1月.xlsm", ModelProdSalesDownloadFileNames.forRollup(ym));
        assertEquals("月集成_1月.xlsm", ModelProdSalesDownloadFileNames.forBundle(ym));
    }

    @Test
    void forPublicUsesSlot() {
        assertEquals("PCS_DP_DETAIL填写模板.xlsx",
                ModelProdSalesDownloadFileNames.forPublic("PCS_DP_DETAIL"));
    }

    @Test
    void forStoredFile_uploadSourcesKeepOriginalName() {
        assertEquals("我的主数据.xlsx", ModelProdSalesDownloadFileNames.forStoredFile(
                ModelProdSalesService.FILE_CATEGORY_MASTER, "u", null, "我的主数据.xlsx"));
        assertEquals("pcs.xlsx", ModelProdSalesDownloadFileNames.forStoredFile(
                ModelProdSalesService.FILE_CATEGORY_PUBLIC, "u", "PCS_DP_DETAIL", "pcs.xlsx"));
        assertEquals("填报.xlsx", ModelProdSalesDownloadFileNames.forStoredFile(
                ModelProdSalesService.FILE_CATEGORY_PERSONAL, "alice", "2026-07", "填报.xlsx"));
        assertEquals("手改回传.xlsx", ModelProdSalesDownloadFileNames.forStoredFile(
                ModelProdSalesService.FILE_CATEGORY_EDITED, "alice", "2026-07", "手改回传.xlsx"));
    }

    @Test
    void forStoredFile_generatedCategories() {
        assertEquals("产销_数据_7月.xlsx", ModelProdSalesDownloadFileNames.forStoredFile(
                ModelProdSalesService.FILE_CATEGORY_DATA, "u", "2026-07", "x.xlsx"));
        assertEquals("产销_数据_7月.xlsm", ModelProdSalesDownloadFileNames.forStoredFile(
                ModelProdSalesService.FILE_CATEGORY_DATA, "u", "2026-07", "x.xlsm"));
        assertEquals("产销_公式_7月.xlsx", ModelProdSalesDownloadFileNames.forStoredFile(
                ModelProdSalesService.FILE_CATEGORY_FORMULA, "u", "2026-07", "x.xlsx"));
        assertEquals("产销_公式_7月.xlsm", ModelProdSalesDownloadFileNames.forStoredFile(
                ModelProdSalesService.FILE_CATEGORY_FORMULA, "u", "2026-07", "x.xlsm"));
        assertEquals("月集成_7月.xlsx", ModelProdSalesDownloadFileNames.forStoredFile(
                ModelProdSalesService.FILE_CATEGORY_PERSONAL_BUNDLE, "u", "2026-07", "x.xlsx"));
        assertEquals("月集成_7月.xlsm", ModelProdSalesDownloadFileNames.forStoredFile(
                ModelProdSalesService.FILE_CATEGORY_PERSONAL_BUNDLE, "u", "2026-07", "x.xlsm"));
        assertEquals("产销汇总_7月.xlsx", ModelProdSalesDownloadFileNames.forStoredFile(
                ModelProdSalesService.FILE_CATEGORY_ROLLUP, "u", "2026-07", "x.xlsx"));
        assertEquals("产销汇总_7月.xlsm", ModelProdSalesDownloadFileNames.forStoredFile(
                ModelProdSalesService.FILE_CATEGORY_ROLLUP, "u", "2026-07", "RD.xlsm"));
        assertEquals("产销_公式_8月.xlsx", ModelProdSalesDownloadFileNames.forStoredFile(
                ModelProdSalesService.FILE_CATEGORY_CONFIRMED, "u", "2026-08",
                "产销_公式_8月.xlsx"));
    }

    @Test
    void alignToWorkbook_followsMacroBytes() {
        byte[] plain = new byte[] {'P', 'K', 3, 4, 0, 0};
        byte[] macro = "PKvbaProject.bin".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        assertEquals("产销汇总_12月.xlsx",
                ModelProdSalesDownloadFileNames.alignToWorkbook("产销汇总_12月.xlsx", plain));
        assertEquals("产销汇总_12月.xlsm",
                ModelProdSalesDownloadFileNames.alignToWorkbook("产销汇总_12月.xlsx", macro));
        assertEquals("拆分_马敏.xlsm",
                ModelProdSalesDownloadFileNames.alignToWorkbook("拆分_马敏.xlsm", macro));
        assertEquals("手改回传.xlsx",
                ModelProdSalesDownloadFileNames.alignToWorkbook("手改回传.xlsm", plain));
    }

    @Test
    void periodFromSheetName() {
        assertEquals(YearMonth.of(2026, 11),
                ModelProdSalesDownloadFileNames.periodFromSheetName("2026-11"));
        assertEquals(YearMonth.of(2026, 7),
                ModelProdSalesDownloadFileNames.periodFromSheetName("2026-07|c:1"));
    }

    @Test
    void sanitizeUploaderBlankBecomesUnknown() {
        assertEquals("未知", ModelProdSalesDownloadFileNames.sanitizeUploader("  "));
    }

    @Test
    void keepOriginalStripsPath() {
        assertEquals("a.xlsx", ModelProdSalesDownloadFileNames.keepOriginalUploadName("C:\\\\tmp\\\\a.xlsx"));
        assertEquals("b.xlsx", ModelProdSalesDownloadFileNames.keepOriginalUploadName("/tmp/b.xlsx"));
    }
}
