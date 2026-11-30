package com.poi.modelprodsales.rollup;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.integrate.ModelProdSalesLayout;
import com.poi.modelprodsales.integrate.ModelProdSalesPlantBottleneckDpValidateSupport;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.time.YearMonth;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 手改上传路径前置：表头通过后，BN&gt;DP（含空≡0）必须能检出，供 need_bn_dp_confirm 闸门使用。
 */
class ModelProdSalesEditedUploadBnDpGateTest {

    private static final YearMonth PERIOD = YearMonth.of(2026, 9);

    @Test
    void headerOkThenBnExceedsDpYieldsWarningsForConfirmGate() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet project = wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            int projHeader = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            writeHeaders(project, projHeader,
                    ModelProdSalesRollupHeaderValidator.expectedProjectActiveHeaders(PERIOD));

            Sheet plant = wb.createSheet("1000");
            writePlantBnExceed(plant, 120.0, null); // DP 空→0，瓶颈 120 → 应超限

            assertTrue(ModelProdSalesRollupHeaderValidator.validate(wb, "手改.xlsx", PERIOD).isEmpty(),
                    "表头须先通过，才能走到 BN-DP");

            List<String> warnings =
                    ModelProdSalesPlantBottleneckDpValidateSupport.validateAfterEvaluate(wb, null, PERIOD);
            assertFalse(warnings.isEmpty(), "应触发 need_bn_dp_confirm 同源警告");
            assertTrue(warnings.get(0).contains("瓶颈投产-物料"));

            // 模拟 Service：未 accept 则确认闸门；accept 后可入库
            boolean acceptBnDpWarning = false;
            boolean needConfirm = !warnings.isEmpty() && !acceptBnDpWarning;
            assertTrue(needConfirm);

            acceptBnDpWarning = true;
            needConfirm = !warnings.isEmpty() && !acceptBnDpWarning;
            assertFalse(needConfirm);
        }
    }

    @Test
    void emptyBnAndEmptyDpNoWarning() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet project = wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            writeHeaders(project, ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1,
                    ModelProdSalesRollupHeaderValidator.expectedProjectActiveHeaders(PERIOD));
            Sheet plant = wb.createSheet("1000");
            writePlantBnExceed(plant, null, null);
            assertEquals(0,
                    ModelProdSalesPlantBottleneckDpValidateSupport
                            .validateAfterEvaluate(wb, null, PERIOD).size());
        }
    }

    private static void writeHeaders(Sheet sheet, int rowIndex, List<String> headers) {
        Row row = sheet.createRow(rowIndex);
        for (int i = 0; i < headers.size(); i++) {
            row.createCell(i).setCellValue(headers.get(i));
        }
    }

    private static void writePlantBnExceed(Sheet sheet, Double bn, Double dp) {
        int header0 = ModelProdSalesLayout.rowHeader() - 1;
        int catCol = ModelProdSalesLayout.colItem();
        // 用标准厂别表头中的一周列，避免表头校验报多余/缺失
        List<String> plantHeaders =
                ModelProdSalesRollupHeaderValidator.expectedPlantHeaders(PERIOD);
        Row header = sheet.createRow(header0);
        for (int i = 0; i < plantHeaders.size(); i++) {
            header.createCell(i).setCellValue(plantHeaders.get(i));
        }
        // 找「已选月及之后」的一周列，避免落在历史周被月界过滤掉
        int dynCol = -1;
        for (int i = 0; i < plantHeaders.size(); i++) {
            String h = plantHeaders.get(i);
            int[] week = com.poi.modelprodsales.integrate.ModelProdSalesBundleAlignedLayout
                    .parseWeekLabel(h);
            if (week == null) {
                continue;
            }
            YearMonth weekYm = YearMonth.of(week[0], week[1]);
            if (!weekYm.isBefore(PERIOD)) {
                dynCol = i;
                break;
            }
        }
        if (dynCol < 0) {
            dynCol = catCol + 1;
            header.createCell(dynCol).setCellValue("26/9/1");
        }

        int dataStart = ModelProdSalesLayout.rowDataStart() - 1;
        for (int i = 0; i < ModelProdSalesLayout.ITEM_LABELS.length; i++) {
            Row row = sheet.createRow(dataStart + i);
            row.createCell(0).setCellValue("P1");
            row.createCell(catCol).setCellValue(ModelProdSalesLayout.ITEM_LABELS[i]);
            if (i == ModelProdSalesLayout.ITEM_DP_PLAN && dp != null) {
                row.createCell(dynCol).setCellValue(dp);
            } else if (i == ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL && bn != null) {
                row.createCell(dynCol).setCellValue(bn);
            }
        }
    }
}
