package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesProdSalesDataSupport;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.YearMonth;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesRollupTopRebuildSupportTest {

    @Test
    void rebuild_rewritesPlantTopTotal_andRecreatesGroup_withoutTouching5001() throws Exception {
        YearMonth prev = ModelProdSalesLayout.periodAnchor();
        YearMonth anchor = YearMonth.of(2026, 6);
        ModelProdSalesLayout.setPeriodAnchor(anchor);
        try {
            byte[] source;
            try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
                Map<String, String> fixed = new LinkedHashMap<String, String>();
                fixed.put("部门", "RD");
                fixed.put("量产PC", "1000-SZ");
                fixed.put("客户", "ACME");
                fixed.put("配置", "CFG");
                fixed.put("大机种", "MAJOR");
                fixed.put("机种-DP/MRP", "MODEL");
                ModelProdSalesRecord rec = new ModelProdSalesRecord(
                        "MAJOR", "MODEL", "ACME", "CFG", "1000",
                        null, null, null, false, fixed);
                java.util.List<Integer> years = ModelProdSalesProdSalesDataSupport
                        .yearsCoveringRollingWindow(anchor);
                ModelProdSalesSheetBuilder.buildOutputSheet(
                        wb, "1000", years, false, true,
                        Arrays.asList(rec),
                        null, null, null, null, null, null, null, null, null, null,
                        null, null, null, null);
                Sheet public5001 = wb.createSheet(ModelProdSalesConstants.SHEET_PUBLIC_5001);
                public5001.createRow(0).createCell(0).setCellValue("KEEP-5001");
                // 旧集团汇总占位，重建时应被换掉
                wb.createSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME)
                        .createRow(0).createCell(0).setCellValue("OLD-GROUP");
                wb.write(bos);
                source = bos.toByteArray();
            }

            byte[] out = ModelProdSalesRollupTopRebuildSupport.rebuild(source, anchor, false);
            try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(out))) {
                assertFalse(wb.isMacroEnabled());
                assertEquals("KEEP-5001",
                        wb.getSheet(ModelProdSalesConstants.SHEET_PUBLIC_5001).getRow(0).getCell(0)
                                .getStringCellValue());
                Sheet group = wb.getSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME);
                assertNotNull(group);
                assertTrue(group.getRow(0) == null
                                || group.getRow(0).getCell(0) == null
                                || !"OLD-GROUP".equals(ModelProdSalesCellReader.read(group, 0, 0)),
                        "旧集团汇总应被重建替换");
                Sheet plant = wb.getSheet("1000");
                assertEquals(CellType.FORMULA, plant.getRow(1).getCell(
                        ModelProdSalesLayout.colItem() + 1).getCellType());
            }
        } finally {
            if (prev != null) {
                ModelProdSalesLayout.setPeriodAnchor(prev);
            } else {
                ModelProdSalesLayout.clearPeriodAnchor();
            }
        }
    }
}
