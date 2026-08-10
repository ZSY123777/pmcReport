package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BottleneckMaterialItemTest {

    @Test
    void appendRow_samePnKeepsFirstQty() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            XSSFSheet bom = wb.createSheet("BOM");
            Row hdr = bom.createRow(0);
            hdr.createCell(0).setCellValue("机种");
            hdr.createCell(2).setCellValue("制程端");
            hdr.createCell(6).setCellValue("料号");
            hdr.createCell(11).setCellValue("Qty");

            Row row1 = bom.createRow(1);
            row1.createCell(0).setCellValue("M1");
            row1.createCell(2).setCellValue("PCBA");
            row1.createCell(6).setCellValue("PN-1");
            row1.createCell(11).setCellValue(2);

            Row row2 = bom.createRow(2);
            row2.createCell(0).setCellValue("M1");
            row2.createCell(2).setCellValue("PCBA");
            row2.createCell(6).setCellValue("PN-1");
            row2.createCell(11).setCellValue(3);

            BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
            ctx.setWsBom(bom);
            ctx.setBomColModel(1);
            ctx.setBomColProc(3);
            ctx.setBomColPn(7);
            ctx.setBomColQty(12);
            ctx.setBomHdrRow(1);

            BottleneckMaterialItem item = BottleneckMaterialItem.fromBomRow(
                    ctx, bom, 2, "PCBA|P|PN-1", "");
            assertEquals("PN-1", item.getMembers().get(0).getPn());
            assertEquals(2.0, item.getMembers().get(0).getQty(), 1e-9);

            item.appendRow(ctx, bom, 3);

            assertEquals(2.0, item.getQty(), 1e-9);
            assertEquals(1, item.getMembers().size());
            assertEquals(2.0, item.getMembers().get(0).getQty(), 1e-9);
        }
    }
}
