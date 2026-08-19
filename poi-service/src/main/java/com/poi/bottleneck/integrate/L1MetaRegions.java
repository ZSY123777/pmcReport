package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckExcelUtils;

/**
 * {@code _L1Meta} 历史列布局常量（已废弃：公式不再读 H:AJ 缓存区，仅保留表头落盘）。
 */
public final class L1MetaRegions {

    /** 隐藏辅助 Sheet 名称（勿与 {@link BottleneckCacheSheetWriter#SHEET_META} 循环引用） */
    public static final String SHEET = "_L1Meta";

    /** H:K 库存 factory|pn|lineSide */
    public static final int STK_KEY = 7;
    public static final int STK_RD = 8;
    public static final int STK_OPEN = 9;
    public static final int STK_OPR = 10;

    /** M:N BOM DO */
    public static final int BOM_DO_KEY = 12;
    public static final int BOM_DO_VAL = 13;

    /** P:Q 到料 pn|weekHdr */
    public static final int ARR_KEY = 15;
    public static final int ARR_VAL = 16;

    /** S:T RD 其他需求 pn|weekHdr */
    public static final int RD_KEY = 18;
    public static final int RD_VAL = 19;

    /** V:Z 区历史位；用量改为 V=键，W 起连续 10 列各指向一条 BOM Qty */
    public static final int BOM_KEY = 21;
    public static final int BOM_QTY = 22;
    public static final int BOM_QTY_PART_START = 22;
    public static final int BOM_QTY_PART_COUNT = 10;
    public static final int BOM_DESC = 23;
    public static final int BOM_SUPP = 24;
    public static final int BOM_SCRAP = 25;

    /** AA:AF 物料主数据 pn */
    public static final int MAT_KEY = 26;
    public static final int MAT_DESC = 27;
    public static final int MAT_VER = 28;
    public static final int MAT_BUY = 29;
    public static final int MAT_LT = 30;
    public static final int MAT_CATEGORY = 31;
    public static final int MAT_MOQ = 32;
    public static final int MAT_SUPP = 33;

    /** AG:AH 库存 RD(+Do→MFG) 预合计 model|proc|pn|factory|metric */
    public static final int STK_RD_MFG_KEY = 34;
    public static final int STK_RD_MFG_VAL = 35;

    private L1MetaRegions() {
    }

    public static String colLetter(int col0) {
        return BottleneckExcelUtils.colLetter(col0 + 1);
    }

    /** 整列绝对引用，如 {@code '_L1Meta'!$V:$V} */
    public static String colRef(int col0) {
        String c = colLetter(col0);
        return "'" + SHEET + "'!$" + c + ":$" + c;
    }
}
