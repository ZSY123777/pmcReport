package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/**
 * 公式批量测试：合成 BOM/物料/RD/投产 源表（列号对齐 {@link BottleneckConstants}）。
 */
final class BottleneckFormulaTestFixtures {

    private BottleneckFormulaTestFixtures() {
    }

    static final class Case {
        final int seed;
        final String model;
        final String pn;
        final String bomProject;
        final String rdProject;
        final double qty;
        final String matSupp;
        final double assemblyScrap;

        Case(int seed) {
            this.seed = seed;
            this.pn = "100-" + String.format("%04d", seed);
            this.model = "MODEL-" + seed + " XPO Test";
            this.bomProject = "PROJ-" + (seed % 23);
            this.rdProject = (seed % 3 == 0) ? bomProject : "RD-OTHER-" + (seed % 7);
            this.qty = 1 + (seed % 9);
            this.matSupp = "SUP-" + (seed % 11);
            this.assemblyScrap = (seed % 100) / 1000.0;
        }
    }

    static BottleneckIntegrateContext buildContext(XSSFWorkbook wb, Case c) {
        Sheet bom = wb.createSheet("BOM清单");
        Sheet mat = wb.createSheet("物料主数据");
        Sheet rd = wb.createSheet("RD总需求");
        Sheet plan = wb.createSheet("投产计划");

        int bomHdr0 = BottleneckConstants.BOM_COL_PROJECT; // 表头行与 VBA 一致用第 4 行
        int bomHdr = 4;
        int bomHdrIdx = bomHdr - 1;
        BottleneckExcelUtils.setCellString(bom, bomHdrIdx, BottleneckConstants.BOM_COL_PROJECT - 1, "项目");
        BottleneckExcelUtils.setCellString(bom, bomHdrIdx, BottleneckConstants.BOM_COL_MODEL - 1, "使用机种");
        BottleneckExcelUtils.setCellString(bom, bomHdrIdx, BottleneckConstants.BOM_COL_PROC - 1, "制程端");
        BottleneckExcelUtils.setCellString(bom, bomHdrIdx, BottleneckConstants.BOM_COL_PN - 1, "BOM料号");
        BottleneckExcelUtils.setCellString(bom, bomHdrIdx, BottleneckConstants.BOM_COL_DESC - 1, "描述");
        BottleneckExcelUtils.setCellString(bom, bomHdrIdx, BottleneckConstants.BOM_COL_QTY - 1, "Qty_BOM");
        BottleneckExcelUtils.setCellString(bom, bomHdrIdx, BottleneckConstants.BOM_COL_SUPP - 1, "Supplier");

        int bomData0 = bomHdr;
        BottleneckExcelUtils.setCellString(bom, bomData0, BottleneckConstants.BOM_COL_PROJECT - 1, c.bomProject);
        BottleneckExcelUtils.setCellString(bom, bomData0, BottleneckConstants.BOM_COL_MODEL - 1, "504-" + c.model);
        BottleneckExcelUtils.setCellString(bom, bomData0, BottleneckConstants.BOM_COL_PROC - 1, "504-2699");
        BottleneckExcelUtils.setCellString(bom, bomData0, BottleneckConstants.BOM_COL_PN - 1, c.pn);
        BottleneckExcelUtils.setCellString(bom, bomData0, BottleneckConstants.BOM_COL_DESC - 1, "desc-" + c.seed);
        BottleneckExcelUtils.setCellNumeric(bom, bomData0, BottleneckConstants.BOM_COL_QTY - 1, c.qty);
        BottleneckExcelUtils.setCellString(bom, bomData0, BottleneckConstants.BOM_COL_SUPP - 1, "BOM-SUP");

        BottleneckExcelUtils.setCellString(mat, 0, BottleneckConstants.MAT_COL_PN - 1, "物料号");
        BottleneckExcelUtils.setCellString(mat, 0, 7, "制造商");
        BottleneckExcelUtils.setCellString(mat, 0, 19, "装配报废率");
        BottleneckExcelUtils.setCellString(mat, 1, BottleneckConstants.MAT_COL_PN - 1, c.pn);
        BottleneckExcelUtils.setCellString(mat, 1, 7, c.matSupp);
        BottleneckExcelUtils.setCellNumeric(mat, 1, 19, c.assemblyScrap);

        BottleneckExcelUtils.setCellString(rd, 0, 0, "料号");
        BottleneckExcelUtils.setCellString(rd, 0, 1, "项目");
        BottleneckExcelUtils.setCellString(rd, 1, 0, c.pn);
        BottleneckExcelUtils.setCellString(rd, 1, 1, c.rdProject);

        BottleneckExcelUtils.setCellString(plan, 0, BottleneckConstants.PLAN_COL_MODEL - 1, "机种");
        BottleneckExcelUtils.setCellString(plan, 0, BottleneckConstants.PLAN_COL_PROC - 1, "制程");
        BottleneckExcelUtils.setCellString(plan, 1, BottleneckConstants.PLAN_COL_MODEL - 1, c.model);
        BottleneckExcelUtils.setCellString(plan, 1, BottleneckConstants.PLAN_COL_PROC - 1, "PCBA");
        seedPlanWeeks(plan, 3, 100 + c.seed);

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

    static BottleneckMaterialItem material(BottleneckIntegrateContext ctx, Case c) {
        BottleneckMaterialItem mat = BottleneckMaterialItem.fromBomRow(ctx, ctx.getWsBom(), 5,
                "k-" + c.seed, "");
        mat.setPn(c.pn);
        return mat;
    }

    /** 投产计划表头行=1、数据行=2；周列从 {@link BottleneckConstants#PLAN_COL_WEEK_START} 起 */
    static void seedPlanWeeks(Sheet plan, int weekCnt, double baseQty) {
        for (int w = 0; w < weekCnt; w++) {
            int col = BottleneckConstants.PLAN_COL_WEEK_START + w;
            BottleneckExcelUtils.setCellString(plan, 0, col - 1, "W" + (w + 1));
            BottleneckExcelUtils.setCellNumeric(plan, 1, col - 1, baseQty + w);
        }
    }

    static final int PLAN_DATA_ROW = 2;
}
