package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesSheetCheckSupportTest {

    @Test
    void projectInfoChangeAndGroupDeltaAreReported() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet project = wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            int header = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            Row head = project.createRow(header);
            head.createCell(0).setCellValue("部门");
            head.createCell(3).setCellValue("项目号");
            head.createCell(ModelProdSalesLayout.COL_ITEM).setCellValue("业务分类");
            Row sales = project.createRow(header + 1);
            sales.createCell(0).setCellValue("RD");
            sales.createCell(3).setCellValue("500");
            sales.createCell(ModelProdSalesLayout.COL_ITEM).setCellValue("销售预测（1000）");

            Sheet plant = wb.createSheet("1000");
            int plantHeader = ModelProdSalesLayout.rowHeader() - 1;
            Row plantHead = plant.createRow(plantHeader);
            for (int c = 0; c < ModelProdSalesLayout.FIXED_HEADERS.length; c++) {
                plantHead.createCell(c).setCellValue(ModelProdSalesLayout.FIXED_HEADERS[c]);
            }
            int data = ModelProdSalesLayout.rowDataStart() - 1;
            for (int i = 0; i < ModelProdSalesLayout.ROWS_PER_BLOCK; i++) {
                Row row = plant.createRow(data + i);
                row.createCell(ModelProdSalesLayout.COL_ITEM).setCellValue(ModelProdSalesLayout.ITEM_LABELS[i]);
            }
            plant.getRow(data).createCell(0).setCellValue("QC");
            plant.getRow(data).createCell(3).setCellValue("500");

            Sheet group = wb.createSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME);
            int groupHeader = ModelProdSalesLayout.groupSummaryHeaderRow0();
            Row groupHead = group.createRow(groupHeader);
            groupHead.createCell(0).setCellValue("部门");
            groupHead.createCell(3).setCellValue("项目号");
            groupHead.createCell(ModelProdSalesLayout.COL_ITEM).setCellValue("类别");
            groupHead.createCell(ModelProdSalesLayout.COL_ITEM + 1).setCellValue("2026-11");
            int groupData = ModelProdSalesLayout.groupSummaryDataStartRow0();
            for (int i = 0; i < ModelProdSalesLayout.ITEM_LABELS.length; i++) {
                Row row = group.createRow(groupData + i);
                row.createCell(0).setCellValue("QC");
                row.createCell(3).setCellValue("500");
                row.createCell(ModelProdSalesLayout.COL_ITEM).setCellValue(ModelProdSalesLayout.ITEM_LABELS[i]);
                row.createCell(ModelProdSalesLayout.COL_ITEM + 1).setCellValue(i == 0 ? 12d : 0d);
            }
            plantHead.createCell(ModelProdSalesLayout.COL_ITEM + 1).setCellValue("2026-11");
            plant.getRow(data).createCell(ModelProdSalesLayout.COL_ITEM + 1).setCellValue(10d);

            Sheet summary = wb.createSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME);
            Row summaryHead = summary.createRow(plantHeader);
            for (int c = 0; c < ModelProdSalesLayout.FIXED_HEADERS.length; c++) {
                summaryHead.createCell(c).setCellValue(ModelProdSalesLayout.FIXED_HEADERS[c]);
            }
            summaryHead.createCell(ModelProdSalesLayout.COL_ITEM + 1).setCellValue("2026-11");
            for (int i = 0; i < ModelProdSalesLayout.ROWS_PER_BLOCK; i++) {
                Row row = summary.createRow(data + i);
                row.createCell(ModelProdSalesLayout.COL_ITEM).setCellValue(ModelProdSalesLayout.ITEM_LABELS[i]);
            }
            summary.getRow(data).createCell(0).setCellValue("别的部门");
            summary.getRow(data).createCell(ModelProdSalesLayout.COL_ITEM + 1).setCellValue(100d);
            wb.setSheetHidden(wb.getSheetIndex(summary), true);

            Map<String, Object> projectCheck = ModelProdSalesSheetCheckSupport.compareProjectToPlants(wb);
            assertTrue(String.valueOf(projectCheck.get("summary")).contains("不一致"));
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> projectRows = (List<Map<String, Object>>) projectCheck.get("rows");
            assertTrue(projectRows.stream().anyMatch(row -> "部门".equals(row.get("column"))
                    && "QC".equals(row.get("plant_value"))));
            assertTrue(projectRows.stream().noneMatch(row ->
                    ModelProdSalesConstants.SUMMARY_SHEET_NAME.equals(row.get("plant"))));

            Map<String, Object> groupCheck = ModelProdSalesSheetCheckSupport.compareGroupToPlants(wb);
            assertTrue(((Number) groupCheck.get("mismatch_count")).intValue() >= 1);
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> groupRows = (List<Map<String, Object>>) groupCheck.get("rows");
            assertEquals("2", groupRows.get(0).get("delta"));
            assertTrue(groupRows.stream().noneMatch(row ->
                    ModelProdSalesConstants.SUMMARY_SHEET_NAME.equals(String.valueOf(row.get("sheet")))));
        }
    }
}
