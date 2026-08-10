package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Sheet;

/**
 * 对齐宏对用户端模板 Sheet 的读取：Z1/Z2 标记、D 列源表清单、G 列表头行号。
 */
public final class BottleneckUserSheetCatalog {

    private BottleneckUserSheetCatalog() {
    }

    /** 集成前记录用户端模板状态（对齐 ValidateIntegrateLocalRequiredSheets / OpLogIntegrateSourceHeaders） */
    public static void logTemplateAndBindings(BottleneckIntegrateContext ctx) {
        BottleneckIntegrateOpLog opLog = ctx.getOpLog();
        if (opLog == null) {
            return;
        }
        Sheet wsUser = ctx.getWsUser();
        if (wsUser == null) {
            opLog.warn("用户端", "未找到用户端模板 Sheet（Z1=USER_CLIENT_TEMPLATE_V2 或表名「用户端模板」），将尝试注入内置版式");
            return;
        }
        String z1 = BottleneckExcelUtils.cellString(wsUser, 0, 25);
        String z2 = BottleneckExcelUtils.cellString(wsUser, 1, 25);
        boolean embedBa = BottleneckSheetResolver.layoutEmbedAtBa(ctx);
        opLog.step("用户端", "模板「" + wsUser.getSheetName() + "」Z1=" + z1 + " Z2=" + z2
                + " BA内嵌=" + (embedBa ? "就绪" : "缺失")
                + " 物理行=" + BottleneckConstants.LAYOUT_EMBED_ROW
                + " 物理列=" + BottleneckExcelUtils.colLetter(BottleneckConstants.LAYOUT_EMBED_COL));
        logSourceListRows(ctx);
        logResolvedBindings(ctx);
    }

    private static void logSourceListRows(BottleneckIntegrateContext ctx) {
        Sheet wsUser = ctx.getWsUser();
        BottleneckIntegrateOpLog opLog = ctx.getOpLog();
        if (wsUser == null || opLog == null) {
            return;
        }
        StringBuilder buf = new StringBuilder();
        int n = 0;
        for (int r = BottleneckConstants.UI_LIST_START_ROW; r <= BottleneckConstants.UI_LIST_MAX_ROW; r++) {
            String sheetName = BottleneckExcelUtils.cellString(wsUser, r - 1,
                    BottleneckConstants.UI_COL_NAME - 1);
            if (sheetName.isEmpty()) {
                continue;
            }
            String hdr = BottleneckExcelUtils.cellString(wsUser, r - 1,
                    BottleneckConstants.UI_COL_HDR_ROW - 1);
            if (buf.length() > 0) {
                buf.append(" | ");
            }
            buf.append(sheetName);
            if (!hdr.isEmpty()) {
                buf.append("(表头=").append(hdr).append(")");
            }
            n++;
            if (n >= 12) {
                buf.append(" | …");
                break;
            }
        }
        if (buf.length() == 0) {
            opLog.warn("用户端", "源数据列表(D12起)为空，表头行将按锚点扫描");
        } else {
            opLog.step("用户端", "源数据列表 " + n + " 项: " + buf);
        }
    }

    private static void logResolvedBindings(BottleneckIntegrateContext ctx) {
        BottleneckIntegrateOpLog opLog = ctx.getOpLog();
        if (opLog == null) {
            return;
        }
        logOneBinding(opLog, ctx, "投产计划", ctx.getWsPlan());
        logOneBinding(opLog, ctx, "BOM", ctx.getWsBom());
        logOneBinding(opLog, ctx, "物料", ctx.getWsMat());
        logOneBinding(opLog, ctx, "RD", ctx.getWsRd());
        logOneBinding(opLog, ctx, "库存", ctx.getWsStock());
        logOneBinding(opLog, ctx, "到料", ctx.getWsArrive());
    }

    private static void logOneBinding(BottleneckIntegrateOpLog opLog, BottleneckIntegrateContext ctx,
                                       String label, Sheet ws) {
        if (ws == null) {
            opLog.warn("用户端", label + " 未绑定");
            return;
        }
        int hdr = BottleneckSheetHeaderResolver.resolveHeaderRow(ctx, ws);
        opLog.step("用户端", label + " → 「" + ws.getSheetName() + "」表头行=" + hdr);
    }
}
