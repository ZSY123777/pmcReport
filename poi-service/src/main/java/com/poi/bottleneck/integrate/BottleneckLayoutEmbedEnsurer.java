package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;

/**
 * 对齐 VBA {@code EnsureLayoutEmbed} / {@code MaintainLayoutEmbed} / {@code RequireLayoutEmbedForIntegrate}。
 * 版式唯一来源：用户端模板 Sheet 第 130 行 BA 列内嵌区（GetWsLayout = WsUser）。
 */
public final class BottleneckLayoutEmbedEnsurer {

    private BottleneckLayoutEmbedEnsurer() {
    }

    /**
     * 集成入口必调：对齐 {@code EnsureUserLayoutEmbedReady} + {@code RequireLayoutEmbedForIntegrate} 前置步骤。
     */
    public static void ensureReady(BottleneckIntegrateContext ctx) {
        BottleneckBundledUserTemplate.provisionIfMissing(ctx);
        Sheet wsUser = ctx.getWsUser();
        Workbook wb = ctx.getWorkbook();
        BottleneckIntegrateOpLog opLog = ctx.getOpLog();
        if (wsUser == null || wb == null) {
            if (opLog != null) {
                opLog.fail("版式", "用户端模板 Sheet 未找到，无法读取 BA 内嵌版式");
            }
            return;
        }

        if (layoutEmbedReady(ctx)) {
            maintainLayoutEmbed(ctx);
            if (opLog != null) {
                opLog.step("版式", "用户端 BA 内嵌版式已就绪 Z2=" + BottleneckConstants.MARKER_LAYOUT_EMBED
                        + " layoutColLead=" + detectLayoutEmbedLeadCol(ctx));
            }
            return;
        }

        if (layoutEmbedAtBa(ctx)) {
            BottleneckExcelUtils.setCellString(wsUser, 1, 25, BottleneckConstants.MARKER_LAYOUT_EMBED);
            maintainLayoutEmbed(ctx);
            if (opLog != null) {
                opLog.step("版式", "用户端 BA 区已有块标签，已补 Z2 标记");
            }
            if (!embedHeadersReady(ctx)) {
                supplementEmbedHeaders(ctx);
            }
            return;
        }

        Sheet src = findBestLayoutSourceSheet(wb, ctx);
        if (src != null) {
            snapshotLayoutToEmbed(wsUser, src, wb);
            if (opLog != null) {
                opLog.step("版式", "从历史输出「" + src.getSheetName() + "」快照版式到用户端 BA 区");
            }
        }
        if (!embedHeadersReady(ctx)) {
            if (!BottleneckBundledUserTemplate.installBundledEmbedIfPossible(wsUser, wb)) {
                BottleneckBundledLayout.installEmbed(wsUser);
            }
            if (opLog != null) {
                opLog.warn("版式", "用户端 BA 内嵌表头缺失，已写入服务端内置 xlsx 版式");
            }
        } else {
            installDefaultBlockLabels(wsUser);
        }
        BottleneckExcelUtils.setCellString(wsUser, 1, 25, BottleneckConstants.MARKER_LAYOUT_EMBED);
        ctx.setLayoutColLead(detectLayoutEmbedLeadCol(ctx));
        if (opLog != null) {
            opLog.step("版式", "用户端 BA 内嵌版式初始化完成 layoutColLead=" + ctx.getLayoutColLead());
        }
    }

    /** 对齐 {@code RequireLayoutEmbedForIntegrate} */
    public static void requireForIntegrate(BottleneckIntegrateContext ctx) {
        if (ctx.getWsUser() == null) {
            throw new IllegalArgumentException("未找到用户端模板 Sheet，且服务端内置版式注入失败");
        }
        if (!BottleneckSheetResolver.layoutEmbedAtBa(ctx)) {
            throw new IllegalArgumentException("用户端 BA 内嵌版式不可用，请检查上传文件或联系管理员更新内置模板");
        }
    }

    /** Z2 标记 + BA 区块标签（对齐 LayoutEmbedReady） */
    public static boolean layoutEmbedReady(BottleneckIntegrateContext ctx) {
        if (ctx == null || ctx.getWsUser() == null) {
            return false;
        }
        String z2 = BottleneckExcelUtils.cellString(ctx.getWsUser(), 1, 25);
        return BottleneckConstants.MARKER_LAYOUT_EMBED.equals(z2) && layoutEmbedAtBa(ctx);
    }

    private static boolean layoutEmbedAtBa(BottleneckIntegrateContext ctx) {
        return BottleneckSheetResolver.layoutEmbedAtBa(ctx);
    }

    /** 对齐 {@code MaintainLayoutEmbed}（集成时只维护内嵌区，不改用户可见 A 区） */
    private static void maintainLayoutEmbed(BottleneckIntegrateContext ctx) {
        Sheet wsUser = ctx.getWsUser();
        if (wsUser == null) {
            return;
        }
        if (layoutEmbedAtBa(ctx)) {
            String z2 = BottleneckExcelUtils.cellString(wsUser, 1, 25);
            if (!BottleneckConstants.MARKER_LAYOUT_EMBED.equals(z2)) {
                BottleneckExcelUtils.setCellString(wsUser, 1, 25, BottleneckConstants.MARKER_LAYOUT_EMBED);
            }
        }
        if (!embedHeadersReady(ctx)) {
            supplementEmbedHeaders(ctx);
        }
        String item = ctx.layoutCellString(BottleneckConstants.ROW_DATA_START, BottleneckConstants.COL_ITEM);
        if (item.isEmpty()) {
            installDefaultBlockLabels(wsUser);
        }
        ctx.setLayoutColLead(detectLayoutEmbedLeadCol(ctx));
    }

    public static boolean embedHeadersReady(BottleneckIntegrateContext ctx) {
        if (ctx == null || ctx.getWsUser() == null) {
            return false;
        }
        String prodRisk = ctx.layoutCellString(BottleneckConstants.ROW_HDR, BottleneckConstants.COL_PROD_RISK);
        String ordRisk = ctx.layoutCellString(BottleneckConstants.ROW_HDR, BottleneckConstants.COL_ORD_RISK);
        String pnHdr = ctx.layoutCellString(BottleneckConstants.ROW_HDR, BottleneckConstants.COL_PN);
        String itemHdr = ctx.layoutCellString(BottleneckConstants.ROW_HDR, BottleneckConstants.COL_ITEM);
        return !prodRisk.isEmpty() && !ordRisk.isEmpty() && !pnHdr.isEmpty() && !itemHdr.isEmpty();
    }

    private static void supplementEmbedHeaders(BottleneckIntegrateContext ctx) {
        Sheet wsUser = ctx.getWsUser();
        if (wsUser == null) {
            return;
        }
        if (ctx.layoutCellString(BottleneckConstants.ROW_HDR, BottleneckConstants.COL_PROD_RISK).isEmpty()) {
            setLayoutCell(wsUser, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_PROD_RISK, "投产风险");
        }
        String ordRiskHdr = ctx.layoutCellString(BottleneckConstants.ROW_HDR, BottleneckConstants.COL_ORD_RISK);
        if (ordRiskHdr.isEmpty() || "订单缺口风险".equals(ordRiskHdr)) {
            setLayoutCell(wsUser, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_ORD_RISK, "订单风险");
        }
        if (ctx.layoutCellString(BottleneckConstants.ROW_HDR, BottleneckConstants.COL_PN).isEmpty()) {
            setLayoutCell(wsUser, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_PN, "BOM料号");
        }
        if (ctx.layoutCellString(BottleneckConstants.ROW_HDR, BottleneckConstants.COL_ITEM).isEmpty()) {
            setLayoutCell(wsUser, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_ITEM, "项目");
        }
    }

    public static int detectLayoutEmbedLeadCol(BottleneckIntegrateContext ctx) {
        for (int c = 1; c <= 30; c++) {
            if (!ctx.layoutCellString(BottleneckConstants.ROW_HDR, c).isEmpty()) {
                return c;
            }
        }
        return 1;
    }

    public static void snapshotLayoutToEmbed(Sheet wsUser, Sheet wsSrc, Workbook wb) {
        int lastCol = resolveSourceLayoutLastCol(wsSrc);
        if (lastCol < BottleneckConstants.COL_WEEK_START) {
            lastCol = BottleneckConstants.COL_TAIL_END;
        }
        BottleneckExcelUtils.copySheetRangeToEmbed(wsSrc, wsUser, 0, 0, 3, lastCol - 1,
                1, 1, wb);
        int blockR1 = BottleneckConstants.ROW_DATA_START - 1;
        int blockR2 = blockR1 + BottleneckConstants.BLOCK_SIZE - 1;
        BottleneckExcelUtils.copySheetRangeToEmbed(wsSrc, wsUser, blockR1, 0, blockR2, lastCol - 1,
                BottleneckConstants.ROW_DATA_START, 1, wb);
        for (int c = 1; c <= lastCol; c++) {
            int srcPhys = c - 1;
            int embedPhys = BottleneckExcelUtils.layoutCol(c) - 1;
            int w = wsSrc.getColumnWidth(srcPhys);
            if (w > 0) {
                wsUser.setColumnWidth(embedPhys, w);
            }
        }
    }

    /** 从用户端 BA 内嵌区复制表头到输出表（对齐 PrepareOutputSheet 的 LrRg.Copy） */
    public static void copyLayoutHeaderToOutput(BottleneckIntegrateContext ctx, Sheet wsOut, int layoutLast, Workbook wb) {
        Sheet wsUser = ctx.getWsUser();
        if (wsUser == null) {
            return;
        }
        int lead = ctx.getLayoutColLead() > 0 ? ctx.getLayoutColLead() : detectLayoutEmbedLeadCol(ctx);
        ctx.setLayoutColLead(lead);
        int weekStartLc = ctx.getOutCols() != null
                ? embedColFromOutCol(ctx, ctx.getOutCols().weekStart())
                : BottleneckConstants.COL_WEEK_START;
        // 第 1 行：仅复制周列左侧（如「天数」标签）；周列天数公式由 buildOutputWeekHeaders 按第 2 行表头写入
        if (weekStartLc > lead) {
            BottleneckExcelUtils.copyLayoutEmbedRange(wsUser, wsOut,
                    BottleneckConstants.ROW_LT_DAYS, lead,
                    BottleneckConstants.ROW_LT_DAYS, weekStartLc - 1,
                    BottleneckConstants.ROW_LT_DAYS, 1, wb, true, true, false);
        }
        // 第 2 行表头（含静态列；周区间由 buildOutputWeekHeaders 从投产计划覆盖）
        BottleneckExcelUtils.copyLayoutEmbedRange(wsUser, wsOut,
                BottleneckConstants.ROW_HDR, lead, BottleneckConstants.ROW_HDR, layoutLast,
                BottleneckConstants.ROW_HDR, 1, wb, true, true, false);
        copyTailHeaderRowFromEmbed(ctx, wsOut, wb);
        if (outputHeaderReady(wsOut)) {
            return;
        }
        BottleneckIntegrateOpLog opLog = ctx.getOpLog();
        if (opLog != null) {
            opLog.warn("版式", "用户端 BA 内嵌表头复制后仍为空，请检查用户端模板是否已烘焙版式");
        }
    }

    /**
     * 尾部列表头（缺料天数等）从 BA 内嵌 ROW_HDR 行复制到输出表，对齐 VBA AppendLayoutTailHeaderRows。
     */
    public static void copyTailHeaderRowFromEmbed(BottleneckIntegrateContext ctx, Sheet wsOut, Workbook wb) {
        Sheet wsUser = ctx.getWsUser();
        if (wsUser == null || wsOut == null) {
            return;
        }
        int embTailStart = ctx.getEmbedTailStartLc() > 0
                ? ctx.getEmbedTailStartLc() : BottleneckConstants.COL_TAIL_START;
        int embTailEnd = ctx.getEmbedTailLastLc() > 0
                ? ctx.getEmbedTailLastLc() : BottleneckConstants.COL_TAIL_END;
        if (embTailEnd < embTailStart) {
            return;
        }
        int tailStartOut = ctx.getColGapDays() > 0
                ? ctx.getColGapDays() : ctx.outColFromEmbed(embTailStart);
        BottleneckExcelUtils.copyLayoutEmbedRange(wsUser, wsOut,
                BottleneckConstants.ROW_HDR, embTailStart,
                BottleneckConstants.ROW_HDR, embTailEnd,
                BottleneckConstants.ROW_HDR, tailStartOut, wb, true, true, false);
    }

    private static boolean outputHeaderReady(Sheet wsOut) {
        return !BottleneckExcelUtils.cellString(wsOut, BottleneckConstants.ROW_HDR - 1,
                BottleneckConstants.COL_RISK - 1).isEmpty()
                && !BottleneckExcelUtils.cellString(wsOut, BottleneckConstants.ROW_HDR - 1,
                BottleneckConstants.COL_PN - 1).isEmpty();
    }

    private static Sheet findBestLayoutSourceSheet(Workbook wb, BottleneckIntegrateContext ctx) {
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet ws = wb.getSheetAt(i);
            if (BottleneckSheetResolver.isKnownSourceSheet(ctx, ws)) {
                continue;
            }
            if (BottleneckSheetResolver.isOutputSheet(ws) && sheetHasLayoutStructure(ws)) {
                return ws;
            }
        }
        return null;
    }

    private static boolean sheetHasLayoutStructure(Sheet ws) {
        return !BottleneckExcelUtils.cellString(ws, BottleneckConstants.ROW_HDR - 1,
                BottleneckConstants.COL_PN - 1).isEmpty();
    }

    private static int resolveSourceLayoutLastCol(Sheet ws) {
        int mx = BottleneckConstants.COL_TAIL_END;
        for (int c = 1; c <= BottleneckConstants.COL_OUTPUT_MAX; c++) {
            if (!BottleneckExcelUtils.cellString(ws, BottleneckConstants.ROW_HDR - 1, c - 1).isEmpty()) {
                mx = Math.max(mx, c);
            }
            if (!BottleneckExcelUtils.cellString(ws, BottleneckConstants.ROW_PCBA - 1, c - 1).isEmpty()) {
                mx = Math.max(mx, c);
            }
        }
        return Math.min(mx, BottleneckConstants.COL_OUTPUT_MAX);
    }

    private static void installDefaultBlockLabels(Sheet wsUser) {
        setLayoutCell(wsUser, BottleneckConstants.ROW_DATA_START, BottleneckConstants.COL_ITEM, "机型");
        setLayoutCell(wsUser, BottleneckConstants.ROW_DATA_START + 1, BottleneckConstants.COL_ITEM, "其他机种");
        setLayoutCell(wsUser, BottleneckConstants.ROW_DATA_START + 2, BottleneckConstants.COL_ITEM, "到料计划");
        setLayoutCell(wsUser, BottleneckConstants.ROW_DATA_START + 3, BottleneckConstants.COL_ITEM, "投产缺口");
        setLayoutCell(wsUser, BottleneckConstants.ROW_DATA_START + 4, BottleneckConstants.COL_ITEM, "订单缺口");
    }

    private static void setLayoutCell(Sheet wsUser, int layoutRow, int layoutCol, String value) {
        BottleneckExcelUtils.setCellString(wsUser,
                BottleneckExcelUtils.layoutRow(layoutRow) - 1,
                BottleneckExcelUtils.layoutCol(layoutCol) - 1,
                value);
    }

    /** 输出列号 → BA 内嵌逻辑列（{@link BottleneckIntegrateContext#outColFromEmbed} 的逆映射） */
    private static int embedColFromOutCol(BottleneckIntegrateContext ctx, int outCol) {
        return outCol + ctx.getLayoutColLead() - 1;
    }
}
