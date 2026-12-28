package com.pva.bottleneck;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

/** 查询页料号：单个模糊匹配；粘贴多个时按完整料号精确筛选。 */
public final class BnMaterialNoFilter {

    public static final int MAX_EXACT = 2000;

    private BnMaterialNoFilter() {
    }

    public static List<String> parse(String raw) {
        LinkedHashSet<String> out = new LinkedHashSet<String>();
        if (raw == null || raw.trim().isEmpty()) {
            return new ArrayList<String>();
        }
        String[] parts = raw.split("[,，;；\\s]+");
        for (String part : parts) {
            String pn = part == null ? "" : part.trim();
            if (!pn.isEmpty()) {
                out.add(pn);
            }
        }
        return new ArrayList<String>(out);
    }

    public static void apply(StringBuilder where, List<Object> args, String raw) {
        List<String> pns = parse(raw);
        if (pns.isEmpty()) {
            return;
        }
        if (pns.size() == 1) {
            where.append(" AND MaterialNo LIKE ?");
            args.add("%" + pns.get(0) + "%");
            return;
        }
        if (pns.size() > MAX_EXACT) {
            throw new IllegalArgumentException("一次最多筛选 " + MAX_EXACT + " 个料号，当前 " + pns.size() + " 个");
        }
        where.append(" AND UPPER(LTRIM(RTRIM(MaterialNo))) IN (");
        for (int i = 0; i < pns.size(); i++) {
            if (i > 0) {
                where.append(',');
            }
            where.append('?');
            args.add(pns.get(i).toUpperCase(Locale.ROOT));
        }
        where.append(')');
    }
}
