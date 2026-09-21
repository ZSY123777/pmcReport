package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 本地诊断：对结果文件跑预览同款流水线，打印 Gen1.1 被过滤原因。
 * 默认跳过；文件存在时再跑：{@code -Dbn.debug.result=d:/report/_bn_debug/result_4428.xlsm}
 */
class BottleneckResultPreviewDebugTest {

    @Test
    void diagnoseGen11FilterOnResultFile() throws Exception {
        String path = System.getProperty("bn.debug.result", "d:/report/_bn_debug/result_4428.xlsm");
        Path p = Path.of(path);
        if (!Files.isRegularFile(p)) {
            return;
        }
        org.apache.poi.openxml4j.util.ZipSecureFile.setMinInflateRatio(0);
        org.apache.poi.util.IOUtils.setByteArrayMaxOverride(512 * 1024 * 1024);
        try (InputStream in = Files.newInputStream(p); Workbook wb = WorkbookFactory.create(in)) {
            BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
            ctx.setWorkbook(wb);
            BottleneckSheetResolver.resolve(ctx);
            BottleneckLayoutEmbedEnsurer.ensureReady(ctx);
            BottleneckLayoutEmbedEnsurer.requireForIntegrate(ctx);
            BottleneckSheetResolver.validateForIntegrate(ctx);
            int[] bomStats = new int[3];
            String bomErr = BottleneckBomAltGroupRunner.run(ctx.getWsBom(), bomStats);
            assertTrue(bomErr == null || bomErr.isEmpty(), bomErr);
            BottleneckColumnMapResolver.prepareAll(ctx);

            BottleneckIntegrateModelRunner runner = new BottleneckIntegrateModelRunner();
            StringBuilder skip = new StringBuilder();
            List<String> models = runner.prepareIntegratableModels(ctx, skip);

            Path out = Path.of("d:/report/_bn_debug/diag_out.txt");
            StringBuilder sb = new StringBuilder();
            sb.append("PLAN_SHEET=").append(name(ctx.getWsPlan())).append('\n');
            sb.append("BOM_SHEET=").append(name(ctx.getWsBom())).append('\n');
            sb.append("planColModel=").append(ctx.getPlanColModel())
                    .append(" bomColModel=").append(ctx.getBomColModel())
                    .append(" bomColProc=").append(ctx.getBomColProc())
                    .append(" bomColPn=").append(ctx.getBomColPn()).append('\n');
            sb.append("planModels(").append(ctx.getPlanModelDataset().size()).append(")=\n");
            for (String m : ctx.getPlanModelDataset()) {
                String sheetKey = BottleneckExcelUtils.sanitizeSheetName(m);
                sb.append("  - [").append(m).append("] sheetKey=[").append(sheetKey)
                        .append("] len=").append(m.length()).append('\n');
            }
            sb.append("integratable(").append(models.size()).append(")=").append(models).append('\n');
            sb.append("skipLog=\n").append(skip).append('\n');

            // 对每个计划机种：BOM 制程分布 + findPlanDataRow 命中
            Sheet bom = ctx.getWsBom();
            int last = BottleneckExcelUtils.lastRowWithData(bom, ctx.getBomColPn() - 1) + 1;
            for (String planModel : ctx.getPlanModelDataset()) {
                Map<String, Integer> bomProcHits = new LinkedHashMap<>();
                Map<String, Integer> planRowHits = new LinkedHashMap<>();
                int owned = 0, ownedWithPlanRow = 0;
                for (int r = ctx.sheetDataStartRow(bom); r <= last; r++) {
                    String bomModel = BottleneckExcelUtils.cellString(bom, r - 1, ctx.getBomColModel() - 1);
                    String pn = BottleneckExcelUtils.cellString(bom, r - 1, ctx.getBomColPn() - 1);
                    String proc = BottleneckExcelUtils.cellString(bom, r - 1, ctx.getBomColProc() - 1);
                    if (pn == null || pn.isEmpty() || bomModel == null || bomModel.isEmpty()) {
                        continue;
                    }
                    String owner = BottleneckExcelUtils.resolveBestPlanModelOwner(
                            bomModel, ctx.getPlanModelDataset());
                    if (owner == null || !owner.equals(planModel)) {
                        continue;
                    }
                    owned++;
                    String planProc = BottleneckExcelUtils.resolvePlanProcForBom(proc);
                    bomProcHits.merge(planProc == null || planProc.isEmpty() ? "<empty>" : planProc, 1, Integer::sum);
                    int planRow = runner.findPlanDataRow(ctx, planModel, planProc);
                    planRowHits.merge(planProc + "→row" + planRow, 1, Integer::sum);
                    if (planRow >= 1) {
                        ownedWithPlanRow++;
                    }
                }
                boolean inIntegratable = models.contains(planModel);
                sb.append("MODEL [").append(planModel).append("] ownedBomPn=").append(owned)
                        .append(" withPlanRow=").append(ownedWithPlanRow)
                        .append(" inIntegratable=").append(inIntegratable).append('\n');
                sb.append("  bomProcHits=").append(bomProcHits).append('\n');
                sb.append("  planRowHits=").append(planRowHits).append('\n');
            }

            String gen11 = null;
            for (String m : ctx.getPlanModelDataset()) {
                if (m != null && m.contains("Gen1.1")) {
                    gen11 = m;
                    break;
                }
            }
            sb.append("gen11Plan=[").append(gen11).append("]\n");
            if (gen11 != null) {
                // BOM 列样例（含列字母）
                int samples = 0;
                for (int r = ctx.sheetDataStartRow(bom); r <= last && samples < 8; r++) {
                    String bomModel = BottleneckExcelUtils.cellString(bom, r - 1, ctx.getBomColModel() - 1);
                    if (bomModel == null || !bomModel.contains("Gen1.1")) {
                        continue;
                    }
                    String pn = BottleneckExcelUtils.cellString(bom, r - 1, ctx.getBomColPn() - 1);
                    String proc = BottleneckExcelUtils.cellString(bom, r - 1, ctx.getBomColProc() - 1);
                    // 左右邻列，确认是否列错位
                    String c1 = BottleneckExcelUtils.cellString(bom, r - 1, Math.max(0, ctx.getBomColProc() - 2));
                    String c3 = BottleneckExcelUtils.cellString(bom, r - 1, ctx.getBomColProc());
                    sb.append("BOM_SAMPLE r=").append(r)
                            .append(" model=[").append(bomModel).append("]")
                            .append(" procCol=[").append(proc).append("]")
                            .append(" left=[").append(c1).append("]")
                            .append(" right=[").append(c3).append("]")
                            .append(" pn=[").append(pn).append("]\n");
                    samples++;
                }
                Sheet plan = ctx.getWsPlan();
                int pLast = BottleneckExcelUtils.lastRowWithData(plan, ctx.getPlanColModel() - 1) + 1;
                int planRows = 0;
                for (int r = ctx.sheetDataStartRow(plan); r <= pLast; r++) {
                    String mdl = BottleneckExcelUtils.cellString(plan, r - 1, ctx.getPlanColModel() - 1);
                    if (!BottleneckExcelUtils.modelEquals(mdl, gen11)) {
                        continue;
                    }
                    planRows++;
                    String proc = BottleneckExcelUtils.cellString(plan, r - 1, ctx.getPlanColProc() - 1);
                    sb.append("PLAN_ROW r=").append(r).append(" proc=[").append(proc)
                            .append("] model=[").append(mdl).append("]\n");
                }
                sb.append("planRowsForGen11=").append(planRows).append('\n');
            }
            Files.writeString(out, sb.toString(), java.nio.charset.StandardCharsets.UTF_8);
            System.out.println("WROTE " + out.toAbsolutePath());
        }
    }

    private static String name(Sheet s) {
        return s == null ? "<null>" : s.getSheetName();
    }

    private static String bytes(String s) {
        if (s == null) {
            return "null";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            if (i > 0) {
                sb.append(' ');
            }
            sb.append(String.format("%04X", (int) s.charAt(i)));
        }
        return sb.toString();
    }
}
