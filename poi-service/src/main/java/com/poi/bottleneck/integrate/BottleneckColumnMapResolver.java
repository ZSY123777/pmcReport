package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Sheet;

import java.util.Locale;

/**
 * 按表头名解析各源表列号（严格对齐 VBA EnsureBomColumnMap / EnsurePlanColumnMap 等）。
 * 公式 XMATCH 用的表头字面量来自此处解析的列号 + 表头行单元格文本，列号错则全部公式错。
 */
public final class BottleneckColumnMapResolver {

    private static final int MAX_SCAN_COL = 200;

    /** 禁止子串匹配的关键词：子串会先命中「制程端/PCBA料号」等复合表头 */
    private static final String[] SUBSTRING_FORBIDDEN = {"料号"};

    private BottleneckColumnMapResolver() {
    }

    public static void prepareAll(BottleneckIntegrateContext ctx) {
        ensureBom(ctx);
        ensurePlan(ctx);
        ensureMat(ctx);
        ensureStock(ctx);
        ensureRd(ctx);
        ensureArrive(ctx);
        loadBlockLabels(ctx);
    }

    public static void loadBlockLabels(BottleneckIntegrateContext ctx) {
        ctx.setLayoutColLead(BottleneckLayoutEmbedEnsurer.detectLayoutEmbedLeadCol(ctx));
        ctx.setLblOther(ctx.layoutCellString(BottleneckConstants.ROW_DATA_START + 1, BottleneckConstants.COL_ITEM));
        ctx.setLblArrive(ctx.layoutCellString(BottleneckConstants.ROW_DATA_START + 2, BottleneckConstants.COL_ITEM));
        ctx.setLblProdGap(ctx.layoutCellString(BottleneckConstants.ROW_DATA_START + 3, BottleneckConstants.COL_ITEM));
        ctx.setLblOrdGap(ctx.layoutCellString(BottleneckConstants.ROW_DATA_START + 4, BottleneckConstants.COL_ITEM));
        if (ctx.getLblOther().isEmpty()) {
            ctx.setLblOther("其他机种");
        }
        if (ctx.getLblArrive().isEmpty()) {
            ctx.setLblArrive("到料计划");
        }
        if (ctx.getLblProdGap().isEmpty()) {
            ctx.setLblProdGap("投产缺口");
        }
        if (ctx.getLblOrdGap().isEmpty()) {
            ctx.setLblOrdGap("订单缺口");
        }
        loadTailColumnMap(ctx);
        ctx.setOutCols(BottleneckOutputColumnMap.resolve(ctx));
    }

    /** 写入操作日志：各源表列号 + 表头行实际单元格文本（用于核对 XMATCH 字面量） */
    public static void logAllColumnMaps(BottleneckIntegrateContext ctx) {
        BottleneckIntegrateOpLog opLog = ctx.getOpLog();
        if (opLog == null) {
            return;
        }
        opLog.step("表头行", "开始记录所有 Sheet 表头行及列名");
        logSheetHeaderRow(ctx, ctx.getWsPlan());
        logSheetHeaderRow(ctx, ctx.getWsBom());
        logSheetHeaderRow(ctx, ctx.getWsMat());
        logSheetHeaderRow(ctx, ctx.getWsRd());
        logSheetHeaderRow(ctx, ctx.getWsStock());
        logSheetHeaderRow(ctx, ctx.getWsArrive());
        if (ctx.getWsBom() != null) {
            opLog.step("列映射", formatSheetMap(ctx, ctx.getWsBom(), ctx.getBomHdrRow(),
                    "机种", ctx.getBomColModel(),
                    "制程", ctx.getBomColProc(),
                    "料号", ctx.getBomColPn(),
                    "项目", ctx.getBomColProject(),
                    "用量", ctx.getBomColQty(),
                    "描述", ctx.getBomColDesc(),
                    "供应商", ctx.getBomColSupp(),
                    "报废率", ctx.getBomColScrap(),
                    "DO", ctx.getBomColDo()));
        }
        if (ctx.getWsPlan() != null) {
            Sheet wsPlan = ctx.getWsPlan();
            int hdr = ctx.getPlanHdrRow();
            opLog.step("列映射", formatSheetMap(ctx, wsPlan, hdr,
                    "机种", ctx.getPlanColModel(),
                    "制程", ctx.getPlanColProc(),
                    "工厂", ctx.getPlanColFactory(),
                    "周起点", ctx.getPlanColWeekStart())
                    + " XMATCH机种=" + BottleneckExcelUtils.headerCellFormulaLit(wsPlan, hdr, ctx.getPlanColModel())
                    + " XMATCH制程=" + BottleneckExcelUtils.headerCellFormulaLit(wsPlan, hdr, ctx.getPlanColProc())
                    + " 表头行引用=$" + hdr + ":$" + hdr);
        }
        if (ctx.getWsMat() != null) {
            opLog.step("列映射", formatSheetMap(ctx, ctx.getWsMat(), ctx.getMatHdrRow(),
                    "物料号", ctx.getMatColPn(),
                    "版本", ctx.getMatColVer(),
                    "描述", ctx.getMatColDesc(),
                    "采购", ctx.getMatColBuy(),
                    "L/T", ctx.getMatColLt(),
                    "品类", ctx.getMatColCategory(),
                    "装配报废率", ctx.getMatColAssemblyScrap(),
                    "MOQ", ctx.getMatColMoq(),
                    "制造商", ctx.getMatColSupp()));
        }
        if (ctx.getWsStock() != null) {
            opLog.step("列映射", formatSheetMap(ctx, ctx.getWsStock(), ctx.getStkHdrRow(),
                    "物料号", ctx.getStkColPn(),
                    "库存汇总", ctx.getStkColRdStk(),
                    "OPO汇总", ctx.getStkColRdOpen(),
                    "RD OPR", ctx.getStkColRdOpr(),
                    "工厂", ctx.getStkColFactory(),
                    "线边", ctx.getStkColLineSide()));
        }
        if (ctx.getWsRd() != null) {
            opLog.step("列映射", formatSheetMap(ctx, ctx.getWsRd(), ctx.getRdHdrRow(),
                    "BOM料号", ctx.getRdColPn(),
                    "项目代码", ctx.getRdColProj(),
                    "机种", ctx.getRdColModel()));
        }
        if (ctx.getWsArrive() != null) {
            opLog.step("列映射", formatSheetMap(ctx, ctx.getWsArrive(), ctx.getArrHdrRow(),
                    "料号", ctx.getArrColPn()));
        }
        opLog.step("列映射", "尾部输出列 gapDays=" + ctx.getColGapDays()
                + " moq=" + ctx.getColMoq()
                + " projLt=" + ctx.getColProjLt()
                + " totalLt=" + ctx.getColTotalLt()
                + " embedTail=" + ctx.getEmbedTailStartLc() + "-" + ctx.getEmbedTailLastLc()
                + " tailEnd=" + ctx.getTailEndOut());
        opLog.step("列映射", "尾部表头映射 " + BottleneckTailColumnRegistry.formatTailHeaderMap(ctx));
        opLog.step("块标签", "其他机种=" + ctx.getLblOther()
                + " 到料计划=" + ctx.getLblArrive()
                + " 投产缺口=" + ctx.getLblProdGap()
                + " 订单缺口=" + ctx.getLblOrdGap());
        if (ctx.getOutCols() != null) {
            opLog.step("列映射", "输出表元数据列 " + ctx.getOutCols().formatForLog()
                    + " layoutColLead=" + ctx.getLayoutColLead());
        }
    }

    private static void logSheetHeaderRow(BottleneckIntegrateContext ctx, Sheet ws) {
        if (ws == null || ctx.getOpLog() == null) {
            return;
        }
        int hdr = ctx.getSheetHeaderRow(ws);
        int lastC = BottleneckExcelUtils.lastColWithData(ws, hdr - 1);
        int cap = Math.min(Math.max(lastC + 1, 1), 50);
        StringBuilder buf = new StringBuilder();
        buf.append("「").append(ws.getSheetName()).append("」表头行=").append(hdr);
        for (int c = 1; c <= cap; c++) {
            String h = headerCell(ctx, ws, hdr, c);
            if (!h.isEmpty()) {
                buf.append("|").append(BottleneckExcelUtils.colLetter(c)).append("=").append(h);
            }
        }
        if (lastC + 1 > cap) {
            buf.append("|…+").append(lastC + 1 - cap).append("列");
        }
        ctx.getOpLog().step(ws.getSheetName(), buf.toString());
    }

    private static String formatSheetMap(BottleneckIntegrateContext ctx, Sheet ws, int hdrRow,
                                          Object... labelColPairs) {
        StringBuilder sb = new StringBuilder();
        sb.append("「").append(ws.getSheetName()).append("」表头行=").append(hdrRow);
        for (int i = 0; i + 1 < labelColPairs.length; i += 2) {
            String label = String.valueOf(labelColPairs[i]);
            int col = (Integer) labelColPairs[i + 1];
            if (col < 1) {
                continue;
            }
            sb.append(" ").append(label).append("=")
                    .append(BottleneckExcelUtils.colLetter(col))
                    .append("「").append(headerCell(ctx, ws, hdrRow, col)).append("」");
        }
        return sb.toString();
    }

    static String headerCell(BottleneckIntegrateContext ctx, Sheet ws, int hdrRow, int col) {
        if (ws == null || hdrRow < 1 || col < 1) {
            return "";
        }
        return BottleneckExcelUtils.cellString(ws, hdrRow - 1, col - 1);
    }

    private static void loadTailColumnMap(BottleneckIntegrateContext ctx) {
        int tailStartLc = getEmbedTailStartLc(ctx);
        int tailLastLc = getEmbedTailLastLc(ctx, tailStartLc);
        ctx.setEmbedTailStartLc(tailStartLc);
        ctx.setEmbedTailLastLc(tailLastLc);

        ctx.setColGapDays(capOutputCol(ctx.outColFromEmbed(tailStartLc)));
        ctx.setColMoq(outColFromLayoutHeader(ctx, BottleneckTailHeaders.MOQ, BottleneckTailHeaders.MOQ_LEGACY,
                BottleneckConstants.COL_TAIL_START + 1));
        ctx.setColProjLt(outColFromLayoutHeader(ctx, BottleneckTailHeaders.PROJ_LT,
                BottleneckConstants.COL_TAIL_START + 2));
        ctx.setColTotalLt(outColFromLayoutHeader(ctx, BottleneckTailHeaders.TOTAL_LT,
                BottleneckConstants.COL_TAIL_START + 3));
        ctx.setColProjRepl(outColFromLayoutHeader(ctx, BottleneckTailHeaders.PROJ_REPL,
                BottleneckConstants.COL_TAIL_AX));
        ctx.setColTotalRepl(outColFromLayoutHeader(ctx, BottleneckTailHeaders.TOTAL_REPL,
                BottleneckConstants.COL_TAIL_AY));
        int replenLc = layoutEmbedColByHeader(ctx, BottleneckTailHeaders.REPLEN_QTY);
        if (replenLc < 1) {
            replenLc = layoutEmbedColByHeader(ctx, BottleneckTailHeaders.REPLEN_QTY_AFTER);
        }
        ctx.setColReplenQty(replenLc > 0 ? ctx.outColFromEmbed(replenLc)
                : ctx.outColFromEmbed(BottleneckConstants.COL_TAIL_START + 6));
        ctx.setColStockKit(outColFromLayoutHeader(ctx, BottleneckTailHeaders.STOCK_KIT,
                BottleneckConstants.COL_TAIL_START + 7));
        ctx.setColRatio(outColFromLayoutHeader(ctx, BottleneckTailHeaders.LT_RATIO,
                BottleneckConstants.COL_TAIL_START + 8));
        ctx.setColOrderNote(outColFromLayoutHeader(ctx, BottleneckTailHeaders.ORDER_NOTE,
                BottleneckConstants.COL_TAIL_END));
        ctx.setTailEndOut(capOutputCol(ctx.outColFromEmbed(Math.min(tailLastLc, BottleneckConstants.COL_TAIL_END))));
    }

    /** 对齐 VBA GetEmbedTailStartLc */
    private static int getEmbedTailStartLc(BottleneckIntegrateContext ctx) {
        int c = layoutEmbedColByHeader(ctx, BottleneckTailHeaders.GAP_DAYS);
        return c > 0 ? c : BottleneckConstants.COL_TAIL_START;
    }

    /** 对齐 VBA GetEmbedTailLastLc */
    private static int getEmbedTailLastLc(BottleneckIntegrateContext ctx, int tailStartLc) {
        int lastCol = tailStartLc;
        for (int c = tailStartLc; c <= BottleneckConstants.COL_OUTPUT_MAX; c++) {
            String h = layoutHdrRaw(ctx, c);
            if (!h.isEmpty()) {
                lastCol = c;
            }
        }
        return lastCol >= tailStartLc ? lastCol : BottleneckConstants.COL_TAIL_END;
    }

    private static int outColFromLayoutHeader(BottleneckIntegrateContext ctx, String primary, int fallbackLc) {
        int lc = layoutEmbedColByHeader(ctx, primary);
        if (lc < 1) {
            lc = fallbackLc;
        }
        return ctx.outColFromEmbed(lc);
    }

    private static int outColFromLayoutHeader(BottleneckIntegrateContext ctx, String primary, String secondary, int fallbackLc) {
        int lc = layoutEmbedColByHeader(ctx, primary);
        if (lc < 1) {
            lc = layoutEmbedColByHeader(ctx, secondary);
        }
        if (lc < 1) {
            lc = fallbackLc;
        }
        return ctx.outColFromEmbed(lc);
    }

    private static int capOutputCol(int col) {
        return Math.min(Math.max(col, 1), BottleneckConstants.COL_OUTPUT_MAX);
    }

    /** 对齐 VBA LayoutColByHeader：Trim(Value2) 精确匹配 */
    private static String layoutHdrRaw(BottleneckIntegrateContext ctx, int layoutCol) {
        return BottleneckExcelUtils.normalizeText(ctx.layoutCellString(BottleneckConstants.ROW_HDR, layoutCol));
    }

    private static int layoutEmbedColByHeader(BottleneckIntegrateContext ctx, String hdr) {
        if (hdr == null || hdr.isEmpty()) {
            return 0;
        }
        String want = BottleneckExcelUtils.normalizeText(hdr);
        for (int c = 1; c <= BottleneckConstants.COL_OUTPUT_MAX; c++) {
            if (want.equalsIgnoreCase(layoutHdrRaw(ctx, c))) {
                return c;
            }
        }
        return 0;
    }

    private static int firstOutCol(BottleneckIntegrateContext ctx, int embedCol, int fallbackEmbedCol) {
        int lc = embedCol > 0 ? embedCol : fallbackEmbedCol;
        return ctx.outColFromEmbed(lc);
    }

    private static int firstOutCol(BottleneckIntegrateContext ctx, int c1, int c2, int defaultLc) {
        int lc = c1 > 0 ? c1 : (c2 > 0 ? c2 : defaultLc);
        return ctx.outColFromEmbed(lc);
    }

    private static void ensureBom(BottleneckIntegrateContext ctx) {
        Sheet ws = ctx.getWsBom();
        if (ws == null) {
            return;
        }
        int hdr = ctx.getSheetHeaderRow(ws);
        ctx.setBomHdrRow(hdr);
        ctx.setBomColModel(findBomModelCol(ws, hdr));
        ctx.setBomColProc(findBomProcCol(ws, hdr));
        ctx.setBomColPn(findBomPnCol(ws, hdr));
        ctx.setBomColTop(findColExactInRow(ws, hdr, "Top PN"));
        ctx.setBomColParent(firstPositive(
                findColExactInRow(ws, hdr, "Parent PN"),
                BottleneckConstants.BOM_COL_PARENT));
        ctx.setBomColDesc(firstPositive(
                findColExactInRow(ws, hdr, "Description"),
                findColExactInRow(ws, hdr, "描述"),
                BottleneckConstants.BOM_COL_DESC));
        ctx.setBomColQty(firstPositive(
                findColExactInRow(ws, hdr, "Qty_BOM"),
                findColExactInRow(ws, hdr, "Qty"),
                findColExactInRow(ws, hdr, "用量"),
                findColContainsInRow(ws, hdr, "Qty_BOM"),
                findColContainsInRow(ws, hdr, "用量"),
                BottleneckConstants.BOM_COL_QTY));
        ctx.setBomColSupp(firstPositive(
                findColExactInRow(ws, hdr, "Suppier"),
                findColExactInRow(ws, hdr, "供应商"),
                BottleneckConstants.BOM_COL_SUPP));
        ctx.setBomColGroup(findBomGroupCol(ws, hdr));
        ctx.setBomColAlt(firstPositive(
                findColExactInRow(ws, hdr, "AlternateGroup"),
                findColExactInRow(ws, hdr, "替代组")));
        ctx.setBomColProject(firstPositive(
                findBomProjectCol(ws, hdr, ctx.getBomColModel(), ctx.getBomColProc(), ctx.getBomColPn()),
                BottleneckConstants.BOM_COL_PROJECT));
        ctx.setBomColDo(findColInSheet(ws, hdr, "是否DO", "是否 DO"));
        ctx.setBomColScrap(firstPositive(
                findColExactInRow(ws, hdr, "报废率"),
                findColExactInRow(ws, hdr, "scrap_rate"),
                BottleneckConstants.BOM_COL_SCRAP));
    }

    private static void ensurePlan(BottleneckIntegrateContext ctx) {
        Sheet ws = ctx.getWsPlan();
        if (ws == null) {
            return;
        }
        int hdr = ctx.getSheetHeaderRow(ws);
        ctx.setPlanHdrRow(hdr);
        ctx.setPlanColModel(findPlanModelCol(ws, hdr));
        ctx.setPlanColProc(findPlanProcCol(ws, hdr));
        int planFac = findColInSheet(ws, hdr, "生产工厂");
        if (planFac < 1) {
            planFac = findColInSheet(ws, hdr, "工厂");
        }
        ctx.setPlanColFactory(planFac);
        int weekStart = findPlanWeekStartCol(ws, hdr, ctx.getPlanColModel(), ctx.getPlanColProc());
        ctx.setPlanColWeekStart(weekStart > 0 ? weekStart : BottleneckConstants.PLAN_COL_WEEK_START);
    }

    private static void ensureMat(BottleneckIntegrateContext ctx) {
        Sheet ws = ctx.getWsMat();
        if (ws == null) {
            return;
        }
        int hdr = ctx.getSheetHeaderRow(ws);
        ctx.setMatHdrRow(hdr);
        ctx.setMatColPn(firstPositive(
                findColInSheet(ws, hdr, "物料号"),
                BottleneckConstants.MAT_COL_PN));
        ctx.setMatColVer(firstPositive(
                findColInSheet(ws, hdr, "版本"),
                findColInSheet(ws, hdr, "物料版本"),
                BottleneckConstants.MAT_COL_VER));
        ctx.setMatColDesc(firstPositive(
                findColExactInRow(ws, hdr, "Description"),
                findColInSheet(ws, hdr, "描述"),
                BottleneckConstants.MAT_COL_DESC));
        ctx.setMatColSupp(firstPositive(
                findColExactInRow(ws, hdr, "制程商"),
                findColInSheet(ws, hdr, "制程商", "供应商", "Suppier", "制造商")));
        ctx.setMatColBuy(firstPositive(
                findColExactInRow(ws, hdr, "采购"),
                findColExactInRow(ws, hdr, "采购组"),
                findColExactInRow(ws, hdr, "采购组描述"),
                findColInSheet(ws, hdr, "采购"),
                BottleneckConstants.MAT_COL_BUY));
        ctx.setMatColLt(firstPositive(
                findColInSheet(ws, hdr, "L/T"),
                BottleneckConstants.MAT_COL_LT));
        ctx.setMatColCategory(firstPositive(
                findColInSheet(ws, hdr, "三级品类"),
                BottleneckConstants.MAT_COL_CATEGORY));
        ctx.setMatColMoq(firstPositive(
                findColInSheet(ws, hdr, "最小包装量"),
                findColInSheet(ws, hdr, "最小起订量"),
                BottleneckConstants.MAT_COL_MOQ));
        ctx.setMatColAssemblyScrap(firstPositive(
                findColExactInRow(ws, hdr, "装配报废率"),
                findColInSheet(ws, hdr, "装配报废率"),
                0));
    }

    private static void ensureStock(BottleneckIntegrateContext ctx) {
        Sheet ws = ctx.getWsStock();
        if (ws == null) {
            return;
        }
        int hdr = ctx.getSheetHeaderRow(ws);
        ctx.setStkHdrRow(hdr);
        ctx.setStkColPn(firstPositive(
                findColInSheet(ws, hdr, "物料号"),
                2));
        ctx.setStkColRdOpr(firstPositive(
                findColInSheet(ws, hdr, "RD OPR"),
                14));
        ctx.setStkColRdStk(firstPositive(
                findColInSheet(ws, hdr, "库存汇总"),
                11));
        ctx.setStkColRdOpen(firstPositive(
                findColInSheet(ws, hdr, "OPO汇总"),
                22));
        ctx.setStkColFactory(findColInSheet(ws, hdr, "工厂"));
        ctx.setStkColLineSide(findColInSheet(ws, hdr, "线边"));
    }

    private static void ensureRd(BottleneckIntegrateContext ctx) {
        Sheet ws = ctx.getWsRd();
        if (ws == null) {
            return;
        }
        int hdr = ctx.getSheetHeaderRow(ws);
        ctx.setRdHdrRow(hdr);
        ctx.setRdColPn(firstPositive(
                findColInSheet(ws, hdr, "BOM料号"),
                7));
        ctx.setRdColProj(firstPositive(
                findColInSheet(ws, hdr, "项目代码"),
                2));
        ctx.setRdColModel(firstPositive(
                findColExactInRow(ws, hdr, "机型"),
                findColExactInRow(ws, hdr, "机种"),
                findColInSheet(ws, hdr, "机种"),
                0));
    }

    private static void ensureArrive(BottleneckIntegrateContext ctx) {
        Sheet ws = ctx.getWsArrive();
        if (ws == null) {
            return;
        }
        int[] pnAt = findArrivePnColumn(ws, ctx);
        if (pnAt != null) {
            ctx.setArrHdrRow(pnAt[0]);
            ctx.setArrColPn(pnAt[1]);
            return;
        }
        int hdr = BottleneckSheetHeaderResolver.resolveHeaderRow(ctx, ws);
        ctx.setArrHdrRow(hdr);
        ctx.setArrColPn(0);
    }

    /**
     * 到料计划料号列：必须对齐「料号/物料号」表头，禁止回退 A 列「辅助列」
     * （辅助列为「到料计划-xxx」，与输出区 $I 裸料号无法 XLOOKUP 匹配）。
     *
     * @return int[]{表头行(1-based), 料号列(1-based)}，未找到则 null
     */
    static int[] findArrivePnColumn(Sheet ws, BottleneckIntegrateContext ctx) {
        if (ws == null) {
            return null;
        }
        int preferredHdr = 0;
        if (ctx != null) {
            if (ctx.getArrHdrRow() > 0) {
                preferredHdr = ctx.getArrHdrRow();
            } else {
                preferredHdr = BottleneckSheetHeaderResolver.resolveHeaderRow(ctx, ws);
            }
        }
        for (int hdr : orderedHdrCandidates(preferredHdr)) {
            for (String name : new String[]{"料号", "物料号", "BOM料号", "PN"}) {
                int col = findColExactInRow(ws, hdr, name);
                if (col > 0 && !isAuxiliaryArriveColumn(ws, hdr, col)) {
                    return new int[]{hdr, col};
                }
            }
        }
        return null;
    }

    private static int[] orderedHdrCandidates(int preferredHdr) {
        java.util.LinkedHashSet<Integer> set = new java.util.LinkedHashSet<>();
        if (preferredHdr > 0) {
            set.add(preferredHdr);
        }
        for (int r = 1; r <= 15; r++) {
            set.add(r);
        }
        int[] out = new int[set.size()];
        int i = 0;
        for (Integer v : set) {
            out[i++] = v;
        }
        return out;
    }

    /** A 列「辅助列」或数据形如「到料计划-140-1731」时不得当料号查找列 */
    static boolean isAuxiliaryArriveColumn(Sheet ws, int hdrRow, int col) {
        if (ws == null || hdrRow < 1 || col < 1) {
            return true;
        }
        String hdr = BottleneckExcelUtils.normHdr(
                BottleneckExcelUtils.cellString(ws, hdrRow - 1, col - 1));
        if (hdr.contains("辅助")) {
            return true;
        }
        String sample = BottleneckExcelUtils.cellString(ws, hdrRow, col - 1).trim();
        return sample.startsWith("到料计划-");
    }

    /** 对齐 VBA FindHeaderColInSheet：先精确再包含；「料号」仅精确匹配 */
    static int findColInSheet(Sheet ws, int hdrRow, String... headers) {
        int exact = findColExactInRow(ws, hdrRow, headers);
        if (exact > 0) {
            return exact;
        }
        for (String h : headers) {
            if (isSubstringForbidden(h)) {
                continue;
            }
        }
        return findColContainsInRow(ws, hdrRow, filterContainsAllowed(headers));
    }

    private static String[] filterContainsAllowed(String[] headers) {
        int n = 0;
        for (String h : headers) {
            if (!isSubstringForbidden(h)) {
                n++;
            }
        }
        if (n == headers.length) {
            return headers;
        }
        String[] out = new String[n];
        int i = 0;
        for (String h : headers) {
            if (!isSubstringForbidden(h)) {
                out[i++] = h;
            }
        }
        return out;
    }

    private static boolean isSubstringForbidden(String keyword) {
        if (keyword == null) {
            return true;
        }
        String k = BottleneckExcelUtils.normHdr(keyword);
        for (String forbidden : SUBSTRING_FORBIDDEN) {
            if (forbidden.equalsIgnoreCase(k)) {
                return true;
            }
        }
        return false;
    }

    static int findColExactInRow(Sheet ws, int hdrRow, String... headers) {
        if (ws == null || hdrRow < 1 || headers == null) {
            return 0;
        }
        int hdr = hdrRow - 1;
        int lastCol = Math.max(BottleneckExcelUtils.lastColWithData(ws, hdr), MAX_SCAN_COL);
        for (String want : headers) {
            if (want == null) {
                continue;
            }
            String wantNorm = BottleneckExcelUtils.normHdr(want);
            if (wantNorm.isEmpty()) {
                continue;
            }
            for (int c = 0; c <= lastCol; c++) {
                String v = BottleneckExcelUtils.normHdr(BottleneckExcelUtils.cellString(ws, hdr, c));
                if (!v.isEmpty() && wantNorm.equalsIgnoreCase(v)) {
                    return c + 1;
                }
            }
        }
        return 0;
    }

    static int findColContainsInRow(Sheet ws, int hdrRow, String... keywords) {
        if (ws == null || hdrRow < 1 || keywords == null || keywords.length == 0) {
            return 0;
        }
        int hdr = hdrRow - 1;
        int lastCol = Math.max(BottleneckExcelUtils.lastColWithData(ws, hdr), MAX_SCAN_COL);
        for (String want : keywords) {
            if (want == null) {
                continue;
            }
            String wantNorm = BottleneckExcelUtils.normHdr(want);
            if (wantNorm.isEmpty() || isSubstringForbidden(wantNorm)) {
                continue;
            }
            for (int c = 0; c <= lastCol; c++) {
                String v = BottleneckExcelUtils.normHdr(BottleneckExcelUtils.cellString(ws, hdr, c));
                if (!v.isEmpty() && v.toUpperCase(Locale.ROOT).contains(wantNorm.toUpperCase(Locale.ROOT))) {
                    return c + 1;
                }
            }
        }
        return 0;
    }

    /**
     * 用量匹配用的项目代码列：必须是表头「项目代码/项目」，且不能与机种/制程端/料号撞列。
     * 找不到时返回 0（调用方再回退默认列，仅供公用/专用使用）。
     */
    static int findBomProjectCol(Sheet ws, int hdrRow, int modelCol, int procCol, int pnCol) {
        int col = findColExactInRow(ws, hdrRow, "项目代码");
        if (col < 1) {
            col = findColContainsInRow(ws, hdrRow, "项目代码");
        }
        if (col < 1) {
            col = findColExactInRow(ws, hdrRow, "项目");
        }
        if (col > 0 && (col == modelCol || col == procCol || col == pnCol)) {
            return 0;
        }
        if (col < 1 && modelCol > 0 && procCol == modelCol + 2) {
            return modelCol + 1;
        }
        return col;
    }

    /** 用量公式是否把项目代码列加入匹配（表头对、且与制程端不是同一列） */
    public static boolean bomProjectUsableForQty(BottleneckIntegrateContext ctx) {
        if (ctx == null || ctx.getWsBom() == null) {
            return false;
        }
        int c = ctx.getBomColProject();
        if (c < 1 || c == ctx.getBomColModel() || c == ctx.getBomColProc()
                || c == ctx.getBomColPn() || c == ctx.getBomColQty()) {
            return false;
        }
        if (c == ctx.getBomColModel() + 1 && ctx.getBomColProc() == c + 1) {
            return true;
        }
        int hdr = ctx.getBomHdrRow() > 0 ? ctx.getBomHdrRow() : ctx.getSheetHeaderRow(ctx.getWsBom());
        String h = BottleneckExcelUtils.normHdr(
                BottleneckExcelUtils.cellString(ctx.getWsBom(), hdr - 1, c - 1));
        if (h.isEmpty()) {
            return false;
        }
        String u = h.toUpperCase(Locale.ROOT);
        return "项目代码".equals(h) || "项目".equals(h) || u.contains("项目代码");
    }

    private static int findBomPnCol(Sheet ws, int hdrRow) {
        int col = findColExactInRow(ws, hdrRow, "BOM料号");
        if (col < 1) {
            col = findColExactInRow(ws, hdrRow, "料号");
        }
        if (col < 1) {
            col = findColContainsInRow(ws, hdrRow, "BOM料号");
        }
        return col > 0 ? col : BottleneckConstants.BOM_COL_PN;
    }

    private static int findBomModelCol(Sheet ws, int hdrRow) {
        int col = findColExactInRow(ws, hdrRow, "使用机种", "机种", "机型");
        if (col < 1) {
            col = findColContainsInRow(ws, hdrRow, "使用机种", "机种", "机型");
        }
        return col > 0 ? col : BottleneckConstants.BOM_COL_MODEL;
    }

    private static int findBomProcCol(Sheet ws, int hdrRow) {
        int col = findColExactInRow(ws, hdrRow, "制程端/PCBA料号", "制程端");
        if (col < 1) {
            col = findColContainsInRow(ws, hdrRow, "制程端");
        }
        return col > 0 ? col : BottleneckConstants.BOM_COL_PROC;
    }

    private static int findPlanModelCol(Sheet ws, int hdrRow) {
        int col = findColExactInRow(ws, hdrRow, "机型");
        if (col < 1) {
            col = findColExactInRow(ws, hdrRow, "机种");
        }
        if (col < 1) {
            col = findColContainsInRow(ws, hdrRow, "机型");
        }
        if (col < 1) {
            col = findColContainsInRow(ws, hdrRow, "机种");
        }
        return col > 0 ? col : BottleneckConstants.PLAN_COL_MODEL;
    }

    private static int findPlanProcCol(Sheet ws, int hdrRow) {
        int col = findColExactInRow(ws, hdrRow, "制程端");
        if (col < 1) {
            col = findColExactInRow(ws, hdrRow, "制程端/PCBA料号");
        }
        if (col < 1) {
            col = findColContainsInRow(ws, hdrRow, "制程端");
        }
        if (col < 1) {
            col = findColContainsInRow(ws, hdrRow, "制程");
        }
        return col > 0 ? col : BottleneckConstants.PLAN_COL_PROC;
    }

    private static int findBomGroupCol(Sheet ws, int hdrRow) {
        if (ws == null || hdrRow < 1) {
            return 0;
        }
        int hdr = hdrRow - 1;
        for (int c = 0; c < MAX_SCAN_COL; c++) {
            String h = BottleneckExcelUtils.normHdr(BottleneckExcelUtils.cellString(ws, hdr, c));
            if (h.isEmpty()) {
                continue;
            }
            if ("分组".equalsIgnoreCase(h) || "组号".equalsIgnoreCase(h)) {
                return c + 1;
            }
        }
        return 0;
    }

    private static int findPlanWeekStartCol(Sheet ws, int hdrRow, int modelCol, int procCol) {
        int startC = Math.max(modelCol, procCol) + 1;
        if (startC < BottleneckConstants.PLAN_COL_WEEK_START) {
            startC = BottleneckConstants.PLAN_COL_WEEK_START;
        }
        int lastCol = BottleneckExcelUtils.lastColWithData(ws, hdrRow - 1) + 1;
        for (int c = startC; c <= lastCol; c++) {
            if (!BottleneckPlanWeekHdr.textAt(ws, hdrRow, c).isEmpty()) {
                return c;
            }
        }
        return BottleneckConstants.PLAN_COL_WEEK_START;
    }

    private static int firstPositive(int... values) {
        for (int v : values) {
            if (v > 0) {
                return v;
            }
        }
        return 0;
    }
}
