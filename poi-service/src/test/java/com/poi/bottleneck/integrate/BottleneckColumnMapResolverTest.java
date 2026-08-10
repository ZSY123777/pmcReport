package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BottleneckColumnMapResolverTest {

    @Test
    void matAssemblyScrapResolvesFromMatSheet() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet mat = wb.createSheet("物料主数据");
            BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
            ctx.setWorkbook(wb);
            ctx.setWsMat(mat);
            ctx.setMatHdrRow(1);
            BottleneckExcelUtils.setCellString(mat, 0, 19, "装配报废率");

            BottleneckColumnMapResolver.prepareAll(ctx);

            assertEquals(20, ctx.getMatColAssemblyScrap());
        }
    }

    @Test
    void bomScrapDoesNotUseAssemblyScrapAlias() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet bom = wb.createSheet("BOM清单");
            BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
            ctx.setWorkbook(wb);
            ctx.setWsBom(bom);
            ctx.setBomHdrRow(4);
            BottleneckExcelUtils.setCellString(bom, 3, 12, "装配报废率");

            BottleneckColumnMapResolver.prepareAll(ctx);

            assertEquals(16, ctx.getBomColScrap());
            assertEquals(0, ctx.getMatColAssemblyScrap());
        }
    }

    @Test
    void bomScrapPrefersExactScrapRateHeader() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet bom = wb.createSheet("BOM清单");
            BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
            ctx.setWorkbook(wb);
            ctx.setWsBom(bom);
            ctx.setBomHdrRow(4);
            BottleneckExcelUtils.setCellString(bom, 3, 12, "报废率");

            BottleneckColumnMapResolver.prepareAll(ctx);

            assertEquals(13, ctx.getBomColScrap());
        }
    }
}
