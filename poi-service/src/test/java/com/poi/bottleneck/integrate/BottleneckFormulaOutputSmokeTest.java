package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 端到端：组头行 + 料号块写入后，抽查 C/L/Q/R 列公式形态（对齐用户反馈行号）。
 */
class BottleneckFormulaOutputSmokeTest {

  private static final String MODEL = "12.8T XPO 8DR8 TRO, Sipho, Ara T, 666";
  private static final String PN = "100-0021";
  private static final String BOM_PROJECT = "500631-2";

  @Test
  void procGroupAndMaterialBlockFormulasMatchContract() throws Exception {
    try (XSSFWorkbook wb = new XSSFWorkbook()) {
      BottleneckIntegrateContext ctx = buildContext(wb);
      Sheet out = wb.createSheet("out");
      ctx.setOutCols(BottleneckOutputColumnMap.resolve(ctx));
      BottleneckOutputHdrColCache.write(ctx, out);

      int hdrRow = BottleneckConstants.OUT_ROW_DATA_START;
      int matRow = hdrRow + BottleneckConstants.GROUP_HDR_ROWS;

      BottleneckProcGroupHeaderFormulaWriter.write(ctx, out, MODEL, hdrRow, "PCBA", 2,
          BottleneckFormulaTestFixtures.PLAN_DATA_ROW);

      BottleneckMaterialItem mat = buildMaterial(ctx);
      BottleneckIntegrateFormulaEngine engine = new BottleneckIntegrateFormulaEngine();
      engine.writeMaterialBlockFormula(ctx, out, matRow, mat, MODEL, "PCBA", 2, hdrRow);

      BottleneckOutputColumnMap cols = ctx.getOutCols();
      int cShared = cols.shared() - 1;
      int cSupp = cols.supp() - 1;
      int cItem = cols.item() - 1;
      int cQty = cols.qty() - 1;

      // 第 3 行 PCBA 黄底：仅 Q=PCBA，元数据列无公式
      assertEquals("PCBA", BottleneckExcelUtils.cellString(out, hdrRow - 1, cItem));
      assertFalse(BottleneckExcelUtils.isFormulaCell(out.getRow(hdrRow - 1).getCell(cShared)),
          "PCBA行C列不应有公式");
      assertFalse(BottleneckExcelUtils.isFormulaCell(out.getRow(hdrRow - 1).getCell(cSupp)),
          "PCBA行L列不应有公式");
      assertFalse(BottleneckExcelUtils.isFormulaCell(out.getRow(hdrRow - 1).getCell(cQty)),
          "PCBA行R列不应有公式");

      int weekCol0 = cols.weekStart() - 1;
      String w1Formula = formulaAt(out, hdrRow - 1, weekCol0);
      assertTrue(w1Formula.contains("投产计划"), "组头周列应直连投产计划: " + w1Formula);
      assertTrue(w1Formula.contains("$" + BottleneckFormulaTestFixtures.PLAN_DATA_ROW),
          "组头周列应锁定投产计划数据行: " + w1Formula);

      // 第 4 行料号主行
      assertEquals(MODEL, BottleneckExcelUtils.cellString(out, matRow - 1, cItem),
          "Q列应为机种常量");
      assertFalse(BottleneckExcelUtils.isFormulaCell(out.getRow(matRow - 1).getCell(cItem)),
          "Q列不应是公式");

      String cFormula = formulaAt(out, matRow - 1, cShared);
            assertTrue(cFormula.contains("proj") && cFormula.contains("XLOOKUP"),
          "C列应动态取BOM项目: " + cFormula);
      assertTrue(cFormula.contains("'RD总需求'!") || cFormula.contains("RD总需求"),
          "C列应直连RD表: " + cFormula);
      assertFalse(cFormula.contains("dRd"), "C列不应再依赖 dRd 矩形区: " + cFormula);
      assertFalse(cFormula.contains(BOM_PROJECT), "C列不应写死项目代码: " + cFormula);

      String lFormula = formulaAt(out, matRow - 1, cSupp);
      assertTrue(lFormula.contains("XLOOKUP("), "L列: " + lFormula);
      assertTrue(lFormula.contains("'BOM清单'!") || lFormula.contains("BOM清单") || lFormula.contains("BOM"),
          "L列供应商应直连BOM: " + lFormula);
      assertFalse(lFormula.contains("'物料主数据'!"), "L列供应商不应再读物料主数据: " + lFormula);
      assertFalse(lFormula.contains("INDEX(d,,"), "L列不应 INDEX 矩形区: " + lFormula);
      assertFalse(lFormula.contains("_L1Meta!$V"), "L列不应走BOM缓存V列: " + lFormula);

      String rFormula = formulaAt(out, matRow - 1, cQty);
      assertTrue(rFormula.contains("MATCH("), "R列应先按料号定位中间表行: " + rFormula);
      assertTrue(rFormula.contains("INDEX("), "R列应按定位行取十列: " + rFormula);
      assertTrue(rFormula.contains("+"), "R列应将定位行十列相加: " + rFormula);
      assertTrue(rFormula.contains("I" + matRow), "R列应引用本行料号: " + rFormula);
      assertFalse(rFormula.contains("$I"), "用量公式输出区料号不应有$: " + rFormula);
      assertTrue(rFormula.contains("Q" + matRow), "R列应引用本行机种: " + rFormula);
      assertFalse(rFormula.contains("$Q"), "用量公式输出区机种不应有$: " + rFormula);
      assertFalse(rFormula.contains("SUMPRODUCT"), "R列不应再用数组SUMPRODUCT: " + rFormula);
    }
  }

  @Test
  void valueWriterPreserveFormulaDoesNotReplaceLetFormulas() throws Exception {
    try (XSSFWorkbook wb = new XSSFWorkbook()) {
      BottleneckIntegrateContext ctx = buildContext(wb);
      Sheet out = wb.createSheet("out");
      ctx.setOutCols(BottleneckOutputColumnMap.resolve(ctx));
      BottleneckOutputHdrColCache.write(ctx, out);

      int matRow = BottleneckConstants.OUT_ROW_DATA_START + BottleneckConstants.GROUP_HDR_ROWS;
      BottleneckMaterialItem mat = buildMaterial(ctx);
      BottleneckIntegrateFormulaEngine engine = new BottleneckIntegrateFormulaEngine();
      engine.writeMaterialBlockFormula(ctx, out, matRow, mat, MODEL, "PCBA", 2,
          BottleneckConstants.OUT_ROW_DATA_START);

      new BottleneckMaterialBlockValueWriter().write(ctx, out, matRow, mat, MODEL, "PCBA", 2, true);

      BottleneckOutputColumnMap cols = ctx.getOutCols();
      String lFormula = formulaAt(out, matRow - 1, cols.supp() - 1);
      assertTrue(lFormula.contains("'BOM清单'!") || lFormula.contains("BOM清单") || lFormula.contains("BOM"), lFormula);
      assertFalse(lFormula.contains("'物料主数据'!"), lFormula);
      assertFalse(lFormula.contains("INDEX(d,,"), lFormula);
      assertEquals(MODEL, BottleneckExcelUtils.cellString(out, matRow - 1, cols.item() - 1),
          "写回后Q列机种常量不能被覆盖");
    }
  }

  @Test
  void planWeekCellRefLinksPlanSheetAbsoluteCell() throws Exception {
    try (XSSFWorkbook wb = new XSSFWorkbook()) {
      BottleneckIntegrateContext ctx = buildContext(wb);
      ctx.setOutCols(BottleneckOutputColumnMap.resolve(ctx));
      String ref = BottleneckFormulaBuilder.planWeekCellRef(ctx,
          BottleneckFormulaTestFixtures.PLAN_DATA_ROW, ctx.getOutCols().weekStart());
      assertEquals("'投产计划'!$D$2", ref);
    }
  }

  private static String formulaAt(Sheet sh, int row0, int col0) {
    return BottleneckExcelUtils.cellFormulaText(sh, row0, col0);
  }

  private static BottleneckMaterialItem buildMaterial(BottleneckIntegrateContext ctx) {
    BottleneckMaterialItem mat = BottleneckMaterialItem.fromBomRow(ctx, ctx.getWsBom(), 5, "k1", "");
    mat.setPn(PN);
    return mat;
  }

  private static BottleneckIntegrateContext buildContext(XSSFWorkbook wb) {
    Sheet bom = wb.createSheet("BOM清单");
    Sheet mat = wb.createSheet("物料主数据");
    Sheet rd = wb.createSheet("RD总需求");
    Sheet plan = wb.createSheet("投产计划");

    int bomHdr = 4;
    BottleneckExcelUtils.setCellString(bom, bomHdr - 1, 3, "项目");
    BottleneckExcelUtils.setCellString(bom, bomHdr - 1, 4, "使用机种");
    BottleneckExcelUtils.setCellString(bom, bomHdr - 1, 6, "制程端");
    BottleneckExcelUtils.setCellString(bom, bomHdr - 1, 9, "BOM料号");
    BottleneckExcelUtils.setCellString(bom, bomHdr - 1, 14, "描述");
    BottleneckExcelUtils.setCellString(bom, bomHdr - 1, 15, "Qty_BOM");
    BottleneckExcelUtils.setCellString(bom, bomHdr - 1, 17, "Supplier");
    BottleneckExcelUtils.setCellString(bom, 4, 3, BOM_PROJECT);
    BottleneckExcelUtils.setCellString(bom, 4, 4, "504-" + MODEL);
    BottleneckExcelUtils.setCellString(bom, 4, 6, "504-2699");
    BottleneckExcelUtils.setCellString(bom, 4, 9, PN);
    BottleneckExcelUtils.setCellString(bom, 4, 14, "cap 0402");
    BottleneckExcelUtils.setCellNumeric(bom, 4, 15, 2);
    BottleneckExcelUtils.setCellString(bom, 4, 17, "MFG-A");

    BottleneckExcelUtils.setCellString(mat, 0, 2, "物料号");
    BottleneckExcelUtils.setCellString(mat, 0, 7, "制造商");
    BottleneckExcelUtils.setCellString(mat, 0, 19, "装配报废率");
    BottleneckExcelUtils.setCellString(mat, 1, 2, PN);
    BottleneckExcelUtils.setCellString(mat, 1, 7, "供应商X");
    BottleneckExcelUtils.setCellNumeric(mat, 1, 19, 0.05);

    BottleneckExcelUtils.setCellString(rd, 0, 0, "料号");
    BottleneckExcelUtils.setCellString(rd, 0, 1, "项目");
    BottleneckExcelUtils.setCellString(rd, 1, 0, PN);
    BottleneckExcelUtils.setCellString(rd, 1, 1, "OTHER-PROJ");

    BottleneckExcelUtils.setCellString(plan, 0, 1, "机种");
    BottleneckExcelUtils.setCellString(plan, 0, 2, "制程");
    BottleneckExcelUtils.setCellString(plan, 1, 1, MODEL);
    BottleneckExcelUtils.setCellString(plan, 1, 2, "PCBA");
    BottleneckFormulaTestFixtures.seedPlanWeeks(plan, 2, 50);

    BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
    ctx.setWorkbook(wb);
    ctx.setWsBom(bom);
    ctx.setWsMat(mat);
    ctx.setWsRd(rd);
    ctx.setWsPlan(plan);
    ctx.setBomHdrRow(bomHdr);
    ctx.setMatHdrRow(1);
    ctx.setRdHdrRow(1);
    BottleneckColumnMapResolver.prepareAll(ctx);
    return ctx;
  }
}
