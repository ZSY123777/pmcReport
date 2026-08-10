package com.poi.modelprodsales;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesPublicSheetSupportTest {

    @Test
    void extractSheetForSlot_rejectsWhenPcsSheetMissing() throws Exception {
        byte[] bytes = workbookWithSheets("Sheet1", "其它数据");
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> ModelProdSalesPublicSheetSupport.extractSheetForSlot(
                        bytes, ModelProdSalesConstants.SHEET_PCS_DP_DETAIL));
        String msg = ex.getMessage();
        assertTrue(msg.contains("【缺少必需 Sheet】"), msg);
        assertTrue(msg.contains("PCS_DP_DETAIL"), msg);
        assertTrue(msg.contains("Sheet1"), msg);
        assertTrue(msg.contains("其它数据"), msg);
    }

    @Test
    void extractSheetForSlot_rejectsSingleUnnamedSheet() throws Exception {
        byte[] bytes = workbookWithSheets("随便起名");
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> ModelProdSalesPublicSheetSupport.extractSheetForSlot(
                        bytes, ModelProdSalesConstants.SHEET_PCS_DP_DETAIL));
        assertTrue(ex.getMessage().contains("【缺少必需 Sheet】"));
    }

    @Test
    void extractSheetForSlot_acceptsExactName() throws Exception {
        byte[] bytes = workbookWithSheets("PCS_DP_DETAIL", "其它");
        ModelProdSalesPublicSheetSupport.SheetBlob blob =
                ModelProdSalesPublicSheetSupport.extractSheetForSlot(
                        bytes, ModelProdSalesConstants.SHEET_PCS_DP_DETAIL);
        assertTrue("PCS_DP_DETAIL".equals(blob.getSheetName()));
        assertTrue(blob.getBytes().length > 0);
    }

    @Test
    void missingSlotSheetMessageListsFound() {
        String msg = ModelProdSalesPublicSheetSupport.missingSlotSheetMessage(
                "PCS_DP_DETAIL", List.of("A", "B"));
        assertTrue(msg.contains("A、B"));
        assertTrue(msg.contains("【缺少必需 Sheet】"));
    }

    private static byte[] workbookWithSheets(String... names) throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook();
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            for (String name : names) {
                wb.createSheet(name);
            }
            wb.write(bos);
            return bos.toByteArray();
        }
    }
}
