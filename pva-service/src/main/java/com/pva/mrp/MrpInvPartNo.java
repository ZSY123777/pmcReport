package com.pva.mrp;

import org.springframework.util.StringUtils;

/**
 * 库存模板「物料号-去尾缀」：先截 # 前，再截 V0?? / V0? / x0? 版次尾缀。
 */
public final class MrpInvPartNo {

    private MrpInvPartNo() {
    }

    public static boolean usable(String raw) {
        if (!StringUtils.hasText(raw)) {
            return false;
        }
        String s = raw.trim();
        if (s.startsWith("#") || s.startsWith("=")) {
            return false;
        }
        return !"行标签".equals(s) && !"(空白)".equals(s) && !"物料号".equals(s) && !"PartNo".equalsIgnoreCase(s);
    }

    public static String strip(String raw) {
        if (!usable(raw)) {
            return "";
        }
        String s = raw.trim();
        int hash = s.indexOf('#');
        if (hash > 0) {
            return s.substring(0, hash);
        }
        String cut = cutAfterMark(s, "V0", 2);
        if (cut != null) {
            return cut;
        }
        cut = cutAfterMark(s, "V0", 1);
        if (cut != null) {
            return cut;
        }
        cut = cutAfterMark(s, "x0", 1);
        if (cut != null) {
            return cut;
        }
        return s;
    }

    /** 临时料号 PO：物料号空时从物料描述取 # 或逗号前一段。 */
    public static String fromPoDesc(String materialNo, String desc) {
        if (StringUtils.hasText(materialNo) && !materialNo.trim().startsWith("=")) {
            return strip(materialNo);
        }
        if (!StringUtils.hasText(desc)) {
            return "";
        }
        String d = desc.trim();
        int hash = d.indexOf('#');
        if (hash > 0) {
            return d.substring(0, hash).trim();
        }
        int comma = indexOfComma(d);
        if (comma > 0) {
            return d.substring(0, comma).trim();
        }
        return strip(d);
    }

    public static String plantOfTempStock(String plant, String stockName) {
        if (StringUtils.hasText(plant) && !plant.trim().startsWith("=")) {
            return plant.trim();
        }
        if (!StringUtils.hasText(stockName)) {
            return "";
        }
        String name = stockName.trim();
        if ("RD中转仓".equals(name)) {
            return "苏州";
        }
        if ("RD成都调拨仓".equals(name) || "RD成都".equals(name)) {
            return "成都";
        }
        return "";
    }

    private static String cutAfterMark(String s, String mark, int extra) {
        int i = s.indexOf(mark);
        if (i < 0) {
            return null;
        }
        int end = i + mark.length() + extra;
        if (end > s.length()) {
            return s;
        }
        return s.substring(0, end);
    }

    private static int indexOfComma(String d) {
        int a = d.indexOf(',');
        int b = d.indexOf('，');
        if (a < 0) {
            return b;
        }
        if (b < 0) {
            return a;
        }
        return Math.min(a, b);
    }
}
