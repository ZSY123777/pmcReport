package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
    void arrivePnColUsesPartNumberNotAuxiliaryColumn() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet arrive = wb.createSheet("到料计划");
            BottleneckExcelUtils.setCellString(arrive, 0, 0, "辅助列");
            BottleneckExcelUtils.setCellString(arrive, 0, 2, "料号");
            BottleneckExcelUtils.setCellString(arrive, 0, 4, "8/8~8/14");
            BottleneckExcelUtils.setCellString(arrive, 1, 0, "到料计划-140-1731");
            BottleneckExcelUtils.setCellString(arrive, 1, 2, "140-1731");
            BottleneckExcelUtils.setCellNumeric(arrive, 1, 4, 200);

            BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
            ctx.setWorkbook(wb);
            ctx.setWsArrive(arrive);

            BottleneckColumnMapResolver.prepareAll(ctx);

            assertEquals(1, ctx.getArrHdrRow());
            assertEquals(3, ctx.getArrColPn());
        }
    }

    @Test
    void bomQtyPrefersQtyBomOverFallbackOwnerCol() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet bom = wb.createSheet("BOM清单");
            String[] headers = {
                    "工厂", "大制程", "项目清单名称", "项目组", "物料类型", "使用机种", "项目代码", "年份",
                    "制程端/PCBA料号", "PCBA/EVB版本", "Top_PN", "Parent_PN", "BOM料号", "版本",
                    "Owner", "Part_Type", "描述", "Qty_BOM"
            };
            for (int i = 0; i < headers.length; i++) {
                BottleneckExcelUtils.setCellString(bom, 3, i, headers[i]);
            }

            BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
            ctx.setWorkbook(wb);
            ctx.setWsBom(bom);
            ctx.setBomHdrRow(4);
            BottleneckColumnMapResolver.prepareAll(ctx);

            assertEquals(6, ctx.getBomColModel());
            assertEquals(9, ctx.getBomColProc());
            assertEquals(13, ctx.getBomColPn());
            assertEquals(18, ctx.getBomColQty());
            assertEquals(7, ctx.getBomColProject());
        }
    }

    @Test
    void bomPnPrefersBomPnOverTopPnAndLoose料号() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet bom = wb.createSheet("BOM清单");
            BottleneckExcelUtils.setCellString(bom, 3, 0, "使用机种");
            BottleneckExcelUtils.setCellString(bom, 3, 2, "制程端/PCBA料号");
            BottleneckExcelUtils.setCellString(bom, 3, 6, "Top_PN");
            BottleneckExcelUtils.setCellString(bom, 3, 8, "料号");
            BottleneckExcelUtils.setCellString(bom, 3, 11, "用量");
            BottleneckExcelUtils.setCellString(bom, 3, 16, "Qty");

            BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
            ctx.setWorkbook(wb);
            ctx.setWsBom(bom);
            ctx.setBomHdrRow(4);
            BottleneckColumnMapResolver.prepareAll(ctx);

            assertEquals(1, ctx.getBomColModel());
            assertEquals(3, ctx.getBomColProc());
            assertEquals(9, ctx.getBomColPn());
            assertEquals(17, ctx.getBomColQty());
        }
    }

    @Test
    void bomProjectUsesColumnBetweenModelAndProcWhenHeaderMissing() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet bom = wb.createSheet("BOM清单");
            BottleneckExcelUtils.setCellString(bom, 3, 0, "机种");
            BottleneckExcelUtils.setCellString(bom, 3, 2, "制程端/PCBA料号");
            BottleneckExcelUtils.setCellString(bom, 3, 6, "料号");
            BottleneckExcelUtils.setCellString(bom, 3, 11, "Qty");

            BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
            ctx.setWorkbook(wb);
            ctx.setWsBom(bom);
            ctx.setBomHdrRow(4);
            BottleneckColumnMapResolver.prepareAll(ctx);

            assertEquals(1, ctx.getBomColModel());
            assertEquals(2, ctx.getBomColProject());
            assertEquals(3, ctx.getBomColProc());
            assertTrue(BottleneckColumnMapResolver.bomProjectUsableForQty(ctx));
        }
    }

    @Test
    void arrivePnColRejectsAuxiliaryColumnEvenWhenHdrRowWrong() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet arrive = wb.createSheet("到料计划");
            BottleneckExcelUtils.setCellString(arrive, 0, 0, "辅助列");
            BottleneckExcelUtils.setCellString(arrive, 0, 2, "料号");
            BottleneckExcelUtils.setCellString(arrive, 1, 0, "到料计划-140-1731");
            BottleneckExcelUtils.setCellString(arrive, 1, 2, "140-1731");

            int[] pnAt = BottleneckColumnMapResolver.findArrivePnColumn(arrive, null);
            assertEquals(1, pnAt[0]);
            assertEquals(3, pnAt[1]);
            assertEquals(true, BottleneckColumnMapResolver.isAuxiliaryArriveColumn(arrive, 1, 1));
            assertEquals(false, BottleneckColumnMapResolver.isAuxiliaryArriveColumn(arrive, 1, 3));
        }
    }
}
