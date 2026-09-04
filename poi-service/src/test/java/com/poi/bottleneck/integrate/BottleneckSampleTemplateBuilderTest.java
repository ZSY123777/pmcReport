package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BottleneckSampleTemplateBuilderTest {

    @Test
    void templateHasNoUserClientSheet() throws Exception {
        byte[] bytes = BottleneckSampleTemplateBuilder.buildWorkbookBytes();
        try (ByteArrayInputStream in = new ByteArrayInputStream(bytes);
             Workbook wb = WorkbookFactory.create(in)) {
            assertTrue(wb.getSheet(BottleneckConstants.USER_SHEET_NAME) == null,
                    "下载模板不应含「用户端模板」Sheet（集成时由服务端注入）");
        }
    }

    @Test
    void templatePassesIntegratePreflight() throws Exception {
        byte[] bytes = BottleneckSampleTemplateBuilder.buildWorkbookBytes();
        assertTrue(bytes.length > 3_000, "模板应有示例数据");

        try (ByteArrayInputStream in = new ByteArrayInputStream(bytes);
             Workbook wb = WorkbookFactory.create(in)) {
            BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
            ctx.setWorkbook(wb);
            BottleneckSheetResolver.resolve(ctx);
            BottleneckLayoutEmbedEnsurer.ensureReady(ctx);
            BottleneckLayoutEmbedEnsurer.requireForIntegrate(ctx);
            BottleneckSheetResolver.validateForIntegrate(ctx);

            int[] altStats = new int[3];
            String altErr = BottleneckBomAltGroupRunner.run(ctx.getWsBom(), altStats);
            assertEquals("", altErr, "BOM 替代组预处理应成功");
            assertTrue(altStats[0] >= 9, "BOM 行数应≥9（历史样例 9 料），实际=" + altStats[0]);

            BottleneckColumnMapResolver.prepareAll(ctx);
            assertColumnMaps(ctx);

            BottleneckIntegrateModelRunner runner = new BottleneckIntegrateModelRunner();
            List<String> models = runner.prepareIntegratableModels(ctx, new StringBuilder());
            assertTrue(models.size() >= 1, "历史样例应至少识别 1 个机种，实际=" + models);
            assertTrue(models.contains(BottleneckSampleHistoricalSnapshot.MODEL)
                            || models.stream().anyMatch(m -> m.contains("12.8T")),
                    "应识别历史样例机种 " + BottleneckSampleHistoricalSnapshot.MODEL);
        }
    }

    private static void assertColumnMaps(BottleneckIntegrateContext ctx) {
        assertEquals("料号", headerAt(ctx, ctx.getWsBom(), ctx.getBomHdrRow(), ctx.getBomColPn()));
        assertEquals("供应商", headerAt(ctx, ctx.getWsBom(), ctx.getBomHdrRow(), ctx.getBomColSupp()));
        assertEquals("报废率", headerAt(ctx, ctx.getWsBom(), ctx.getBomHdrRow(), ctx.getBomColScrap()));
        assertEquals("Parent PN", headerAt(ctx, ctx.getWsBom(), ctx.getBomHdrRow(), ctx.getBomColParent()));

        assertEquals("版本", headerAt(ctx, ctx.getWsMat(), ctx.getMatHdrRow(), ctx.getMatColVer()));
        assertEquals("物料号", headerAt(ctx, ctx.getWsMat(), ctx.getMatHdrRow(), ctx.getMatColPn()));

        assertEquals("BOM料号", headerAt(ctx, ctx.getWsRd(), ctx.getRdHdrRow(), ctx.getRdColPn()));
        assertEquals("项目代码", headerAt(ctx, ctx.getWsRd(), ctx.getRdHdrRow(), ctx.getRdColProj()));
        assertEquals("机种", headerAt(ctx, ctx.getWsRd(), ctx.getRdHdrRow(), ctx.getRdColModel()));

        assertEquals("料号", headerAt(ctx, ctx.getWsArrive(), ctx.getArrHdrRow(), ctx.getArrColPn()));
    }

    private static String headerAt(BottleneckIntegrateContext ctx, org.apache.poi.ss.usermodel.Sheet ws,
                                   int hdrRow, int col) {
        return BottleneckExcelUtils.cellString(ws, hdrRow - 1, col - 1);
    }
}
