package com.pva.mrp;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 库存数据模板列定义：查询页与导出共用。 */
public final class MrpInvColumns {

    public static final class Col {
        public final String key;
        public final String header;
        public final String group;
        public final String plant;
        public final String storage;

        Col(String key, String header, String group) {
            this(key, header, group, null, null);
        }

        Col(String key, String header, String group, String plant, String storage) {
            this.key = key;
            this.header = header;
            this.group = group;
            this.plant = plant;
            this.storage = storage;
        }
    }

    private static final List<Col> COLS;
    private static final List<Col> WH_COLS;

    static {
        List<Col> list = new ArrayList<Col>();
        list.add(new Col("materialNo", "料号", "基础"));
        list.add(new Col("mfgStock", "MFG-库存", "汇总"));
        list.add(new Col("mfgPrpo", "MFG-审核中的PRPO", "汇总"));
        list.add(new Col("mfgPo", "MFG-执行中的PO", "汇总"));
        list.add(new Col("rdStock", "RD-总库存", "汇总"));
        list.add(new Col("rdPrpo", "RD-审核中的PRPO", "汇总"));
        list.add(new Col("rdPo", "RD-执行中的PO", "汇总"));
        list.add(new Col("rdOpr", "PR-Icord审批中", "汇总"));
        list.add(new Col("pixStock", "湃矽-总库存", "汇总"));
        list.add(new Col("pixPrpo", "湃矽-审核中的PRPO", "汇总"));
        list.add(new Col("pixPo", "湃矽-执行中的PO", "汇总"));
        list.add(new Col("rdShipped", "RD-已发货数量", "汇总"));
        list.add(new Col("rdBlocked", "RD禁用库存", "汇总"));
        list.add(new Col("pixBlocked", "湃矽-禁用库存", "汇总"));
        list.add(new Col("mfgBlocked", "MFG-禁用库存", "汇总"));
        list.add(new Col("rdBlockedOpo", "RD禁用OPO", "汇总"));
        list.add(new Col("tempStock", "临时料号Icord-库存", "汇总"));
        list.add(new Col("picOpo", "PIC OPO", "汇总"));
        list.add(new Col("tempOpo", "临时料号-OPO", "汇总"));
        list.add(new Col("rdPnCheck", "料号校验", "汇总"));
        list.add(new Col("lastDiff", "最后差异确认", "汇总"));
        list.add(new Col("stockDiff", "库存差异", "汇总"));
        list.add(new Col("rdSuzhou", "库存-苏州含临时", "RD厂区"));
        list.add(new Col("suzhouQc", "苏州-待验仓", "RD厂区"));
        list.add(new Col("rdBlkSuzhou", "RD禁用-苏州", "RD厂区"));
        list.add(new Col("rdBlkTongling", "RD禁用-铜陵", "RD厂区"));
        list.add(new Col("rdBlkThailand", "RD禁用-泰国", "RD厂区"));
        list.add(new Col("suzhouShipped", "苏州-已发货数量", "RD厂区"));
        list.add(new Col("rdTongling", "库存-铜陵", "RD厂区"));
        list.add(new Col("rdHuaian", "库存-淮安", "RD厂区"));
        list.add(new Col("rdThailand", "库存-泰国", "RD厂区"));
        list.add(new Col("rdSingapore", "库存-新加坡", "RD厂区"));
        list.add(new Col("rdTaiwan", "库存-台湾", "RD厂区"));
        list.add(new Col("mfgSuzhou", "MFG-苏州", "MFG厂区"));
        list.add(new Col("mfgTongling", "MFG-铜陵", "MFG厂区"));
        list.add(new Col("mfgThailand", "MFG-泰国", "MFG厂区"));
        list.add(new Col("mfgTaiwan", "MFG-台湾", "MFG厂区"));
        list.add(new Col("mfgSingapore", "MFG-新加坡", "MFG厂区"));
        list.add(new Col("chengdu", "成都", "MFG厂区"));

        List<Col> wh = new ArrayList<Col>();
        addWh(wh, "苏州-仓库", "1000",
                "9030", "930U", "939U", "936U", "9039", "9035", "1031", "9034", "9027", "VM02");
        addWh(wh, "铜陵-仓库&线边", "2000", "9030", "9039", "9036");
        addWh(wh, "铜陵-仓库&线边", "2002", "9030", "9039", "9036");
        addWh(wh, "苏州/中转仓", "1000", "9036", "903B", "903A", "903C");
        addWh(wh, "苏州/PCBA外协", "1000", "W002", "W001", "W028", "W014");
        addWh(wh, "苏州/其他外协", "1000",
                "W013", "W007", "W004", "W005", "W010", "W011", "W012", "W003", "W006", "W009",
                "W014", "W018", "W020", "W021", "W015", "W019", "1018", "W026");
        addWh(wh, "苏州/成品仓", "1000", "9031", "9033");
        addWh(wh, "泰国-5000", "5000", "9036", "9039", "9030", "930D", "903D", "903E");
        addWh(wh, "泰国-5001", "5001", "9036", "9039", "9030", "930D", "903D", "903E");
        addWh(wh, "台湾-6000", "6000", "9030", "9039");
        addWh(wh, "新加坡-7000", "7000", "9030", "9039", "9036");
        WH_COLS = Collections.unmodifiableList(wh);
        list.addAll(wh);
        list.add(new Col("warehouseSum", "仓库合计", "仓库"));
        COLS = Collections.unmodifiableList(list);
    }

    private MrpInvColumns() {
    }

    public static List<Col> all() {
        return COLS;
    }

    public static List<Col> warehouses() {
        return WH_COLS;
    }

    public static List<Map<String, Object>> toMaps() {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (Col c : COLS) {
            Map<String, Object> m = new LinkedHashMap<String, Object>();
            m.put("key", c.key);
            m.put("header", c.header);
            m.put("group", c.group);
            m.put("row1", row1(c));
            m.put("row2", row2(c));
            m.put("row3", row3(c));
            m.put("row4", row4(c));
            m.put("tone", tone(c));
            m.put("collapseGroup", collapseGroup(c));
            if (c.plant != null) {
                m.put("plant", c.plant);
                m.put("storage", c.storage);
            }
            out.add(m);
        }
        return out;
    }

    public static String[] headers() {
        String[] h = new String[COLS.size()];
        for (int i = 0; i < COLS.size(); i++) {
            Col c = COLS.get(i);
            if (c.plant != null) {
                h[i] = c.plant + "/" + c.storage;
            } else {
                h[i] = c.header;
            }
        }
        return h;
    }

    public static String[] keys() {
        String[] k = new String[COLS.size()];
        for (int i = 0; i < COLS.size(); i++) {
            k[i] = COLS.get(i).key;
        }
        return k;
    }

    /** 导出用四行表头，对齐库存数据模板第 1～4 行。 */
    public static String[][] headerRows() {
        String[][] rows = new String[4][COLS.size()];
        for (int i = 0; i < COLS.size(); i++) {
            Col c = COLS.get(i);
            rows[0][i] = row1(c);
            rows[1][i] = row2(c);
            rows[2][i] = row3(c);
            rows[3][i] = row4(c);
        }
        return rows;
    }

    private static String row1(Col c) {
        if (c.plant != null) {
            return c.group;
        }
        if ("rdSuzhou".equals(c.key)) {
            return "库存-苏州含临时";
        }
        if ("suzhouQc".equals(c.key)) {
            return "苏州-待验仓";
        }
        if ("rdBlkSuzhou".equals(c.key) || "rdBlkTongling".equals(c.key) || "rdBlkThailand".equals(c.key)) {
            return "RD禁用库存";
        }
        if ("suzhouShipped".equals(c.key)) {
            return "苏州-已发货数量";
        }
        if ("rdTongling".equals(c.key)) {
            return "库存-铜陵";
        }
        if ("rdHuaian".equals(c.key)) {
            return "库存-淮安";
        }
        if ("rdThailand".equals(c.key)) {
            return "库存-泰国";
        }
        if ("rdSingapore".equals(c.key)) {
            return "库存-新加坡";
        }
        if ("rdTaiwan".equals(c.key)) {
            return "库存-台湾";
        }
        if ("warehouseSum".equals(c.key)) {
            return "";
        }
        if ("基础".equals(c.group) || "汇总".equals(c.group)) {
            return "";
        }
        return c.group;
    }

    private static String row2(Col c) {
        if (c.storage != null) {
            return c.storage;
        }
        if ("rdSuzhou".equals(c.key) || "suzhouQc".equals(c.key) || "rdBlkSuzhou".equals(c.key)
                || "suzhouShipped".equals(c.key) || "mfgSuzhou".equals(c.key)) {
            return "1000";
        }
        if ("rdBlkTongling".equals(c.key)) {
            return "2000";
        }
        if ("rdBlkThailand".equals(c.key)) {
            return "5000&50001";
        }
        if ("rdTongling".equals(c.key) || "mfgTongling".equals(c.key)) {
            return "2000&2002";
        }
        if ("rdHuaian".equals(c.key)) {
            return "MZ02";
        }
        if ("rdThailand".equals(c.key) || "mfgThailand".equals(c.key)) {
            return "5000&5001";
        }
        if ("rdSingapore".equals(c.key) || "mfgSingapore".equals(c.key)) {
            return "7000";
        }
        if ("rdTaiwan".equals(c.key) || "mfgTaiwan".equals(c.key)) {
            return "6000";
        }
        if ("chengdu".equals(c.key)) {
            return "9000&9003";
        }
        return "";
    }

    private static String row3(Col c) {
        if ("rdStock".equals(c.key)) {
            return "仅扣除禁用，不含待验仓";
        }
        if ("rdPo".equals(c.key)) {
            return "扣除禁用+PIC OPO+临时料号PO";
        }
        if ("pixStock".equals(c.key)) {
            return "未扣除禁用";
        }
        if ("rdShipped".equals(c.key)) {
            return "多厂区";
        }
        if ("tempStock".equals(c.key)) {
            return "默认苏州";
        }
        if (c.key.startsWith("rd") || "suzhouQc".equals(c.key) || "suzhouShipped".equals(c.key)) {
            if (c.key.startsWith("rdS") || c.key.startsWith("rdT") || c.key.startsWith("rdH")
                    || "rdSingapore".equals(c.key) || "suzhouQc".equals(c.key) || "suzhouShipped".equals(c.key)) {
                return "RD";
            }
        }
        if (c.key.startsWith("mfg") && !"mfgStock".equals(c.key) && !"mfgPrpo".equals(c.key)
                && !"mfgPo".equals(c.key) && !"mfgBlocked".equals(c.key)) {
            return "MFG";
        }
        return "";
    }

    private static String row4(Col c) {
        if (c.plant != null) {
            return c.plant;
        }
        return c.header;
    }

    static String tone(Col c) {
        if (c.plant != null) {
            return "wh";
        }
        if ("rdStock".equals(c.key) || "rdPrpo".equals(c.key) || "rdPo".equals(c.key) || "tempStock".equals(c.key)) {
            return "rd";
        }
        if ("rdOpr".equals(c.key)) {
            return "opr";
        }
        if ("pixStock".equals(c.key) || "pixPrpo".equals(c.key) || "pixPo".equals(c.key)) {
            return "pix";
        }
        if ("rdShipped".equals(c.key)) {
            return "yellow";
        }
        if ("rdBlocked".equals(c.key) || "pixBlocked".equals(c.key) || "mfgBlocked".equals(c.key)
                || "rdBlockedOpo".equals(c.key)) {
            return "block";
        }
        if ("picOpo".equals(c.key)) {
            return "pic";
        }
        if ("tempOpo".equals(c.key) || "rdPnCheck".equals(c.key) || "stockDiff".equals(c.key)
                || "lastDiff".equals(c.key)) {
            return "gray";
        }
        if ("RD厂区".equals(c.group) || "MFG厂区".equals(c.group)) {
            return "site";
        }
        return "mfg";
    }

    static String collapseGroup(Col c) {
        if ("mfgSuzhou".equals(c.key) || "mfgTongling".equals(c.key) || "mfgThailand".equals(c.key)
                || "mfgTaiwan".equals(c.key) || "mfgSingapore".equals(c.key) || "chengdu".equals(c.key)) {
            return "mfgSite";
        }
        int idx = COLS.indexOf(c);
        if (idx >= 44 && idx <= 54) {
            return "whMid";
        }
        if (idx >= 56 && idx <= 80) {
            return "whOut";
        }
        return "";
    }

    private static void addWh(List<Col> wh, String group, String plant, String... storages) {
        for (String loc : storages) {
            String key = "wh_" + plant + "_" + loc + "_" + wh.size();
            wh.add(new Col(key, plant + "/" + loc, group, plant, loc));
        }
    }
}
