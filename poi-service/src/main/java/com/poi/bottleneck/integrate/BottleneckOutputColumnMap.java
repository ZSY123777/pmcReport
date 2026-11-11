package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;

/**
 * 输出表列号：按用户端内嵌版式表头解析，避免硬编码 COL_* 与真实版式列序不一致导致公式写到错列。
 */
public final class BottleneckOutputColumnMap {

    private final int prodRisk;
    private final int ordRisk;
    private final int remark;
    private final int shared;
    private final int category;
    private final int rdStkM5000;
    private final int rdStkM2000;
    private final int mfgStkM5000;
    private final int mfgStkM2000;
    private final int mfgStkM1000;
    private final int rdOpr;
    private final int buy;
    private final int pn;
    private final int ver;
    private final int desc;
    private final int supp;
    private final int lt;
    private final int overIssue;
    private final int rdStk;
    private final int rdOpen;
    private final int item;
    private final int qty;
    private final int weekStart;

    private BottleneckOutputColumnMap(int prodRisk, int ordRisk, int remark, int shared, int category,
                                       int rdStkM5000, int rdStkM2000,
                                       int mfgStkM5000, int mfgStkM2000, int mfgStkM1000,
                                       int rdOpr, int buy,
                                       int pn, int ver, int desc, int supp, int lt, int overIssue,
                                       int rdStk, int rdOpen, int item, int qty, int weekStart) {
        this.prodRisk = prodRisk;
        this.ordRisk = ordRisk;
        this.remark = remark;
        this.shared = shared;
        this.category = category;
        this.rdStkM5000 = rdStkM5000;
        this.rdStkM2000 = rdStkM2000;
        this.mfgStkM5000 = mfgStkM5000;
        this.mfgStkM2000 = mfgStkM2000;
        this.mfgStkM1000 = mfgStkM1000;
        this.rdOpr = rdOpr;
        this.buy = buy;
        this.pn = pn;
        this.ver = ver;
        this.desc = desc;
        this.supp = supp;
        this.lt = lt;
        this.overIssue = overIssue;
        this.rdStk = rdStk;
        this.rdOpen = rdOpen;
        this.item = item;
        this.qty = qty;
        this.weekStart = weekStart;
    }

    public static BottleneckOutputColumnMap resolve(BottleneckIntegrateContext ctx) {
        int lead = ctx.getLayoutColLead() > 0 ? ctx.getLayoutColLead() : 1;
        ctx.setLayoutColLead(lead);
        return new BottleneckOutputColumnMap(
                outCol(ctx, BottleneckConstants.COL_PROD_RISK, "投产风险", "风险"),
                outCol(ctx, BottleneckConstants.COL_ORD_RISK, "订单风险"),
                outCol(ctx, BottleneckConstants.COL_REMARK, "备注"),
                outCol(ctx, BottleneckConstants.COL_SHARED, "公用/专用"),
                outCol(ctx, BottleneckConstants.COL_CATEGORY, "品类", "三级品类"),
                outCol(ctx, BottleneckConstants.COL_RD_STK_M5000, "RD库存-5000/5001", "RD库存-500", "5000 RD库存", "5000RD库存"),
                outCol(ctx, BottleneckConstants.COL_RD_STK_M2000, "RD库存-2000/2002", "RD库存-2000/2001", "库存-20", "2000 RD库存", "2000RD库存"),
                outCol(ctx, BottleneckConstants.COL_MFG_STK_M5000, "MFG库存-5000/5001", "MFG库存-5000"),
                outCol(ctx, BottleneckConstants.COL_MFG_STK_M2000, "MFG库存-2000/2002", "MFG库存-2000"),
                outCol(ctx, BottleneckConstants.COL_MFG_STK_M1000, "MFG库存-1000"),
                outCol(ctx, BottleneckConstants.COL_BUY, "采购", "采购组"),
                outCol(ctx, BottleneckConstants.COL_PN, "BOM料号", "料号"),
                outCol(ctx, BottleneckConstants.COL_VER, "版本", "物料版本"),
                outCol(ctx, BottleneckConstants.COL_DESC, "描述", "Description"),
                outCol(ctx, BottleneckConstants.COL_SUPP, "供应商", "制程商", "Suppier"),
                outCol(ctx, BottleneckConstants.COL_LT, "L/T", "LT"),
                outCol(ctx, BottleneckConstants.COL_OVER_ISSUE, "超领"),
                outCol(ctx, BottleneckConstants.COL_RD_STK, "RD库存-100", "1000 RD库存", "RD库存", "1000RD库存"),
                outCol(ctx, BottleneckConstants.COL_RD_OPEN, "RD未清-总", "RD未清"),
                outCol(ctx, BottleneckConstants.COL_RD_OPR, "RD OPO-总", "RD OPR-总", "RD OPR", "RD OPR总"),
                outCol(ctx, BottleneckConstants.COL_ITEM, "项目", "机型"),
                outCol(ctx, BottleneckConstants.COL_QTY, "用量", "Qty"),
                detectWeekStartOutCol(ctx)
        );
    }

    /** 从内嵌版式第 2 行找第一个周/月表头列（对齐实际版式，不单靠 COL_WEEK_START） */
    private static int detectWeekStartOutCol(BottleneckIntegrateContext ctx) {
        for (int c = 1; c <= BottleneckConstants.COL_OUTPUT_MAX; c++) {
            String h = ctx.layoutCellString(BottleneckConstants.ROW_HDR, c);
            if (h.isEmpty()) {
                continue;
            }
            String norm = BottleneckPlanWeekHdr.normalizeOutputWeekHdrText(h);
            if (!norm.isEmpty() && BottleneckPlanWeekHdr.isPlanWeekHeaderText(norm)) {
                return ctx.outColFromEmbed(c);
            }
        }
        return outCol(ctx, BottleneckConstants.COL_WEEK_START, "周1");
    }

    private static int outCol(BottleneckIntegrateContext ctx, int defaultEmbedCol, String... hdrs) {
        int lc = layoutEmbedColByAnyHeader(ctx, hdrs);
        if (lc < 1) {
            lc = defaultEmbedCol;
        }
        return ctx.outColFromEmbed(lc);
    }

    private static int layoutEmbedColByAnyHeader(BottleneckIntegrateContext ctx, String... hdrs) {
        if (hdrs == null) {
            return 0;
        }
        for (String h : hdrs) {
            int c = layoutEmbedColByHeader(ctx, h);
            if (c > 0) {
                return c;
            }
        }
        return 0;
    }

    private static int layoutEmbedColByHeader(BottleneckIntegrateContext ctx, String hdr) {
        if (hdr == null || hdr.isEmpty()) {
            return 0;
        }
        String want = BottleneckExcelUtils.normHdr(hdr);
        for (int c = 1; c <= BottleneckConstants.COL_OUTPUT_MAX; c++) {
            String cell = BottleneckExcelUtils.normHdr(
                    ctx.layoutCellString(BottleneckConstants.ROW_HDR, c));
            if (want.equalsIgnoreCase(cell)) {
                return c;
            }
        }
        return 0;
    }

    public String formatForLog() {
        return "描述=" + BottleneckExcelUtils.colLetter(desc)
                + " 供应商=" + BottleneckExcelUtils.colLetter(supp)
                + " L/T=" + BottleneckExcelUtils.colLetter(lt)
                + " 超领=" + BottleneckExcelUtils.colLetter(overIssue)
                + " 用量=" + BottleneckExcelUtils.colLetter(qty)
                + " 料号=" + BottleneckExcelUtils.colLetter(pn)
                + " 项目=" + BottleneckExcelUtils.colLetter(item);
    }

  /** 投产风险列（输出表 1-based 列号）。 */
    public int prodRisk() { return prodRisk; }

    /** 订单风险列。 */
    public int ordRisk() { return ordRisk; }

    /** @deprecated 使用 {@link #prodRisk()} */
    public int risk() { return prodRisk; }
    public int remark() { return remark; }
    public int shared() { return shared; }
    public int category() { return category; }
    public int rdStkM5000() { return rdStkM5000; }
    public int rdStkM2000() { return rdStkM2000; }
    public int mfgStkM5000() { return mfgStkM5000; }
    public int mfgStkM2000() { return mfgStkM2000; }
    public int mfgStkM1000() { return mfgStkM1000; }
    public int rdOpr() { return rdOpr; }
    public int buy() { return buy; }
    public int pn() { return pn; }
    public int ver() { return ver; }
    public int desc() { return desc; }
    public int supp() { return supp; }
    public int lt() { return lt; }
    public int overIssue() { return overIssue; }
    public int rdStk() { return rdStk; }
    public int rdOpen() { return rdOpen; }
    public int item() { return item; }
    public int qty() { return qty; }
    public int weekStart() { return weekStart; }
}
