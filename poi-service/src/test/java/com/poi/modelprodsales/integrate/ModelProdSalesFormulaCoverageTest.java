package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 公式版：业务行月/周格必须有公式；手填产能周为公式 0，月/Total 为 SUM。瓶颈物料周在项目套路径上仍是数值。
 */
class ModelProdSalesFormulaCoverageTest {

  private static final int[] FORMULA_ITEM_INDICES = {
          ModelProdSalesLayout.ITEM_SALES_FORECAST,
          ModelProdSalesLayout.ITEM_PMC_REPLY,
          ModelProdSalesLayout.ITEM_DP_PLAN,
          ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL,
          ModelProdSalesLayout.ITEM_MODULE_INPUT,
          ModelProdSalesLayout.ITEM_MODULE_OUTPUT
  };

  private static final int[] DASH_ITEM_INDICES = {
          ModelProdSalesLayout.ITEM_MODULE_CAPACITY
  };

  @Test
  void formulaMode_allBusinessRowsHaveMonthAndWeekFormulas() throws Exception {
    XSSFWorkbook wb = new XSSFWorkbook();
    List<Integer> years = Arrays.asList(2026);

    XSSFSheet sfSheet = wb.createSheet(ModelProdSalesConstants.SHEET_SALES_FORECAST);
    writeSalesForecastHeader(sfSheet, years);
    sfSheet.createRow(1).createCell(16).setCellValue(100);

    XSSFSheet plantSheet = wb.createSheet(ModelProdSalesConstants.SHEET_PLANT_MASTER);
    writePlantHeader(plantSheet);
    org.apache.poi.ss.usermodel.Row plantRow = plantSheet.createRow(1);
    plantRow.createCell(0).setCellValue("M1");
    plantRow.createCell(1).setCellValue("DP1");
    plantRow.createCell(2).setCellValue("C1");
    plantRow.createCell(3).setCellValue("CFG1");
    plantRow.createCell(4).setCellValue("1000");
    plantRow.createCell(16).setCellValue(50);
    plantRow.createCell(20).setCellValue(12);

    XSSFSheet yieldSheet = wb.createSheet(ModelProdSalesConstants.SHEET_YIELD_CYCLE);
    writeYieldHeader(yieldSheet);
    org.apache.poi.ss.usermodel.Row yieldRow = yieldSheet.createRow(1);
    yieldRow.createCell(0).setCellValue("M1");
    yieldRow.createCell(1).setCellValue("DP1");
    yieldRow.createCell(2).setCellValue("C1");
    yieldRow.createCell(3).setCellValue("CFG1");
    yieldRow.createCell(4).setCellValue(ModelProdSalesConstants.YIELD_ITEM_LABEL);
    yieldRow.createCell(6).setCellValue(0.9);
    yieldRow.createCell(7).setCellValue(0.85);

    ModelProdSalesDatasetBuilder.BuildResult dataset =
            ModelProdSalesDatasetBuilder.build(wb, years, new ModelProdSalesIntegrateLog());
    ModelProdSalesRecord record = dataset.recordsForPlant("1000").get(0);

    ModelProdSalesSheetBuilder.buildOutputSheet(wb, "1000", years, false, true,
            Arrays.asList(record),
            dataset.salesForecastLayout(), sfSheet, dataset.getSalesForecastIndex(),
            dataset.getPlantMasterLayout(), plantSheet, dataset.getPlantMasterIndex(),
            dataset.getYieldCycleLayout(), yieldSheet, dataset.getYieldCycleIndex(),
            dataset.getYieldProcessIndex());

    XSSFSheet out = wb.getSheet("1000");
    ModelProdSalesColumnMap cols = ModelProdSalesLayout.columnMap(years);
    int blockStart = ModelProdSalesLayout.rowDataStart() - 1;

    for (int itemIdx : FORMULA_ITEM_INDICES) {
      int row0 = blockStart + itemIdx;
      for (int month = 1; month <= 12; month++) {
        int monthCol = cols.monthCol(0, month);
        assertCellIsFormula(out, row0, monthCol,
                "项" + itemIdx + " 月" + month);
        int weekFirst = cols.weekCol(0, month, 0);
        int weekLast = cols.weekColEnd(0, month);
        for (int wc = weekFirst; wc <= weekLast; wc++) {
          assertCellIsFormula(out, row0, wc,
                  "项" + itemIdx + " 月" + month + " 周列" + wc);
        }
      }
    }

    for (int itemIdx : DASH_ITEM_INDICES) {
      int row0 = blockStart + itemIdx;
      Cell c = out.getRow(row0).getCell(cols.monthCol(0, 1));
      assertEquals(CellType.FORMULA, c.getCellType(), "产能项月应为 SUM");
      assertTrue(c.getCellFormula().contains("SUM("), c.getCellFormula());
    }

    int capRow = blockStart + ModelProdSalesLayout.ITEM_MODULE_CAPACITY;
    Cell capWeek = out.getRow(capRow).getCell(cols.weekCol(0, 1, 0));
    assertEquals(CellType.FORMULA, capWeek.getCellType());
    assertEquals("0", capWeek.getCellFormula());
    String capMonth = out.getRow(capRow).getCell(cols.monthCol(0, 1)).getCellFormula();
    assertTrue(capMonth.startsWith("SUM("), capMonth);
    String capTotal = out.getRow(capRow).getCell(cols.bridgeTotalCol()).getCellFormula();
    assertTrue(capTotal.startsWith("SUM("), capTotal);

    int dpRow = blockStart + ModelProdSalesLayout.ITEM_DP_PLAN;
    int bnRow = blockStart + ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL;
    assertTrue(out.getRow(dpRow).getCell(cols.monthCol(0, 1)).getCellFormula().contains("SUM("),
            "之前月（1月）DP 应为 SUM");
    assertTrue(out.getRow(bnRow).getCell(cols.monthCol(0, 1)).getCellFormula().contains("SUM("),
            "之前月瓶颈应为 SUM");
    assertTrue(out.getRow(dpRow).getCell(cols.monthCol(0, 6)).getCellFormula().contains("SUM("),
            "DP 月应为 SUM");
    String total = out.getRow(dpRow).getCell(cols.bridgeTotalCol()).getCellFormula();
    assertTrue(total.contains("SUM("), total);

    int topRow = 1;
    String topTotal = out.getRow(topRow).getCell(cols.bridgeTotalCol()).getCellFormula();
    assertTrue(topTotal.contains("SUM("), topTotal);
    String topPrevMonth = out.getRow(topRow).getCell(cols.monthCol(0, 1)).getCellFormula();
    assertTrue(topPrevMonth.contains("SUMIF("), topPrevMonth);

    String dpWeek = out.getRow(dpRow).getCell(cols.weekCol(0, 6, 0)).getCellFormula();
    assertFalse(dpWeek.contains("<="), dpWeek);
    assertFalse(dpWeek.contains("瓶颈"), dpWeek);

    wb.close();
  }

  private static void assertCellIsFormula(XSSFSheet sheet, int row0, int col0, String label) {
    Row row = sheet.getRow(row0);
    assertTrue(row != null, label + " 行不存在");
    Cell cell = row.getCell(col0);
    assertTrue(cell != null, label + " 格不存在");
    assertEquals(CellType.FORMULA, cell.getCellType(), label + " 应为公式");
    String f = cell.getCellFormula();
    assertTrue(f != null && !f.isEmpty(), label + " 公式为空");
    assertTrue(!f.equals("\"-\""), label + " 不应仅为常量 \"-\"");
    assertFalse(f.contains("$"), label + " 公式不应带绝对引用 $: " + f);
  }

  private static void writeSalesForecastHeader(XSSFSheet sheet, List<Integer> years) {
    org.apache.poi.ss.usermodel.Row header = sheet.createRow(0);
    header.createCell(0).setCellValue("大机种");
    header.createCell(1).setCellValue("机种-DP/MRP");
    header.createCell(2).setCellValue("客户");
    header.createCell(3).setCellValue("配置");
    header.createCell(4).setCellValue("Item");
    for (int m = 1; m <= 12; m++) {
      header.createCell(15 + m).setCellValue(ModelProdSalesLayout.monthHeaderText(years.get(0), m));
    }
  }

  private static void writePlantHeader(XSSFSheet sheet) {
    org.apache.poi.ss.usermodel.Row header = sheet.createRow(0);
    header.createCell(0).setCellValue("大机种");
    header.createCell(1).setCellValue("机种-DP/MRP");
    header.createCell(2).setCellValue("客户");
    header.createCell(3).setCellValue("配置");
    header.createCell(4).setCellValue("比例");
    header.createCell(16).setCellValue("Jan-26");
    header.createCell(20).setCellValue("26/1/1");
  }

  private static void writeYieldHeader(XSSFSheet sheet) {
    org.apache.poi.ss.usermodel.Row header = sheet.createRow(0);
    header.createCell(0).setCellValue("大机种");
    header.createCell(1).setCellValue("机种-DP/MRP");
    header.createCell(2).setCellValue("客户");
    header.createCell(3).setCellValue("配置");
    header.createCell(4).setCellValue("Item");
    header.createCell(5).setCellValue("AVG");
    header.createCell(6).setCellValue("2026/6/1");
    header.createCell(7).setCellValue("2026/7/1");
  }
}
