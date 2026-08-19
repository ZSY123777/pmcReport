package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BottleneckBomQtySumTest {

    @Test
    void pcbaSamePnDifferentProcEndsAreSummed() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet bom = wb.createSheet("BOM清单");
            bom.createRow(0).createCell(0).setCellValue("hdr");
            bom.createRow(1).createCell(0).setCellValue("使用机种");
            writeBom(bom, 2, "504-2699", "504-A", "PN-1", 2);
            writeBom(bom, 3, "504-2699", "504-B", "PN-1", 3);

            writeBom(bom, 4, "", "504-C", "PN-1", 90);

            BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
            ctx.setWorkbook(wb);
            ctx.setWsBom(bom);
            ctx.setBomColModel(1);
            ctx.setBomColProc(3);
            ctx.setBomColPn(7);
            ctx.setBomColQty(12);
            ctx.setBomHdrRow(2);

            double qty = BottleneckIntegrateLookup.sumBomQtyByPlanProc(ctx, "2699", "PCBA", "PN-1");
            assertEquals(5.0, qty, 1e-9);
        }
    }

    @Test
    void pcbaMatchesProjectCodeWhenModelBlank() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet bom = wb.createSheet("BOM清单");
            bom.createRow(0).createCell(0).setCellValue("hdr");
            org.apache.poi.ss.usermodel.Row hdr = bom.createRow(1);
            hdr.createCell(0).setCellValue("使用机种");
            hdr.createCell(1).setCellValue("项目代码");
            writeBom(bom, 2, "12.8T XPO 8VM8", "504-A", "PN-1", 2);
            bom.getRow(2).createCell(1).setCellValue("500631-1");
            writeBom(bom, 3, "12.8T XPO 8VM8", "504-B", "PN-1", 3);
            bom.getRow(3).createCell(1).setCellValue("OTHER");

            BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
            ctx.setWorkbook(wb);
            ctx.setWsBom(bom);
            ctx.setBomColModel(1);
            ctx.setBomColProc(3);
            ctx.setBomColPn(7);
            ctx.setBomColQty(12);
            ctx.setBomColProject(2);
            ctx.setBomHdrRow(2);

            double qty = BottleneckIntegrateLookup.sumBomQtyByPlanProc(ctx, "12.8T XPO 8VM8", "PCBA", "PN-1");
            assertEquals(5.0, qty, 1e-9);
        }
    }

    @Test
    void otherProcOnlyAddsSameProcEnd() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet bom = wb.createSheet("BOM清单");
            bom.createRow(0).createCell(0).setCellValue("hdr");
            writeBom(bom, 1, "M1", "COC", "PN-1", 2);
            writeBom(bom, 2, "M1", "COC", "PN-1", 4);
            writeBom(bom, 3, "M1", "CB", "PN-1", 9);
            writeBom(bom, 4, "M1", "BOSA", "PN-1", 5);

            BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
            ctx.setWorkbook(wb);
            ctx.setWsBom(bom);
            ctx.setBomColModel(1);
            ctx.setBomColProc(3);
            ctx.setBomColPn(7);
            ctx.setBomColQty(12);
            ctx.setBomHdrRow(1);

            assertEquals(6.0, BottleneckIntegrateLookup.sumBomQtyByPlanProc(ctx, "M1", "COC", "PN-1"), 1e-9);
            assertEquals(9.0, BottleneckIntegrateLookup.sumBomQtyByPlanProc(ctx, "M1", "CB", "PN-1"), 1e-9);
            assertEquals(5.0, BottleneckIntegrateLookup.sumBomQtyByPlanProc(ctx, "M1", "BOSA", "PN-1"), 1e-9);
        }
    }

    @Test
    void otherProcDoesNotIncludePcba504Rows() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet bom = wb.createSheet("BOM清单");
            bom.createRow(0).createCell(0).setCellValue("hdr");
            writeBom(bom, 1, "M1", "COC", "PN-1", 2);
            writeBom(bom, 2, "M1", "CB", "PN-1", 4);
            writeBom(bom, 3, "M1", "504-2699", "PN-1", 90);

            BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
            ctx.setWorkbook(wb);
            ctx.setWsBom(bom);
            ctx.setBomColModel(1);
            ctx.setBomColProc(3);
            ctx.setBomColPn(7);
            ctx.setBomColQty(12);
            ctx.setBomHdrRow(1);

            assertEquals(2.0, BottleneckIntegrateLookup.sumBomQtyByPlanProc(ctx, "M1", "COC", "PN-1"), 1e-9);
            assertEquals(4.0, BottleneckIntegrateLookup.sumBomQtyByPlanProc(ctx, "M1", "CB", "PN-1"), 1e-9);
            assertEquals(90.0, BottleneckIntegrateLookup.sumBomQtyByPlanProc(ctx, "M1", "PCBA", "PN-1"), 1e-9);
            assertEquals(1, BottleneckIntegrateLookup.listBomQtyMatchRows(ctx, "M1", "COC", "PN-1", 10).size());
        }
    }

    private static void writeBom(Sheet bom, int row0, String model, String proc, String pn, double qty) {
        bom.createRow(row0).createCell(0).setCellValue(model);
        BottleneckExcelUtils.setCellString(bom, row0, BottleneckConstants.BOM_COL_PROC - 1, proc);
        // proc col in this test is C = index 2, matching ctx.setBomColProc(3)
        bom.getRow(row0).createCell(2).setCellValue(proc);
        bom.getRow(row0).createCell(6).setCellValue(pn);
        bom.getRow(row0).createCell(11).setCellValue(qty);
    }
}
