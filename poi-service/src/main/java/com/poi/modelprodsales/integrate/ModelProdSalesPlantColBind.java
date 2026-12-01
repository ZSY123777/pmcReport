package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesHeaderNames;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * 厂别/汇总固定列下标：生成时从库表头（或回退常量）自动绑定。
 * <p>改库列名/顺序后无需手改 {@link ModelProdSalesLayout} 常量；
 * 语义列（客户、类别等）按表头名在当前固定列数组中定位一次。</p>
 */
public final class ModelProdSalesPlantColBind {

    private static final ThreadLocal<Bound> BOUND = new ThreadLocal<>();

    /** 语义键 → 默认表头名（可有别名） */
    private static final String[][] SEMANTIC_HEADERS = {
            {"dept", "部门"},
            {"rate", "速率"},
            {"massPc", "量产PC"},
            {"projectNo", "项目号"},
            {"rdPc", "RD/智禾 PC"},
            {"smMm", "SM/MM"},
            {"platform", "平台"},
            {"majorModel", "大机种"},
            {"model", "机种-DP/MRP"},
            {"customer", "客户"},
            {"config", "配置"},
            {"lastMonthOpen", "上月未开工单"},
            {"wipModule", "WIP(换算成模块产出)"},
            {"moduleStock", "Module 库存"},
            {"vimStock", "VIM库存"},
            {"openSalesPo", "未清销售PO"},
            {"totalYield", "Total良率"},
            {"picVersion", "PIC版本"},
            {"item", "类别"},
    };

    private ModelProdSalesPlantColBind() {
    }

    public static final class Bound {
        public final String[] headers;
        public final int fixedCount;
        public final int colDept;
        public final int colRate;
        public final int colMassPc;
        public final int colProjectNo;
        public final int colRdPc;
        public final int colSmMm;
        public final int colPlatform;
        public final int colMajorModel;
        public final int colModel;
        public final int colCustomer;
        public final int colConfig;
        public final int colLastMonthOpen;
        public final int colWipModule;
        public final int colModuleStock;
        public final int colVimStock;
        public final int colOpenSalesPc;
        public final int colTotalYield;
        public final int colPicVersion;
        public final int colItem;
        public final int colPlantDp;
        public final int colCoreEnd;

        Bound(String[] headers) {
            this.headers = headers == null ? new String[0] : Arrays.copyOf(headers, headers.length);
            this.fixedCount = this.headers.length;
            Map<String, Integer> byName = new HashMap<>();
            for (int i = 0; i < this.headers.length; i++) {
                String h = this.headers[i];
                if (h != null && !h.trim().isEmpty()) {
                    byName.put(h.trim(), i);
                }
            }
            this.colDept = idx(byName, "部门", 0);
            this.colRate = idx(byName, "速率", 1);
            this.colMassPc = idxMassPc(byName, 2);
            this.colProjectNo = idx(byName, "项目号", 3);
            this.colRdPc = idx(byName, "RD/智禾 PC", 4);
            this.colSmMm = idx(byName, "SM/MM", 5);
            this.colPlatform = idx(byName, "平台", 6);
            this.colMajorModel = idx(byName, "大机种", 7);
            this.colModel = idx(byName, "机种-DP/MRP", 8);
            this.colCustomer = idx(byName, "客户", 9);
            this.colConfig = idx(byName, "配置", 10);
            this.colLastMonthOpen = idx(byName, "上月未开工单", 11);
            this.colWipModule = idx(byName, "WIP(换算成模块产出)", 12);
            this.colModuleStock = idx(byName, "Module 库存", 13);
            this.colVimStock = idx(byName, "VIM库存", 14);
            Integer openSales = byName.get("未清销售PO");
            if (openSales == null) {
                openSales = byName.get("未清销售PC");
            }
            this.colOpenSalesPc = openSales != null ? openSales.intValue() : 15;
            this.colTotalYield = idx(byName, "Total良率", 16);
            this.colPicVersion = idx(byName, "PIC版本", 18);
            this.colItem = idx(byName, "类别", Math.max(0, this.fixedCount - 1));
            this.colPlantDp = this.colMassPc;
            this.colCoreEnd = this.colItem > 0 ? this.colItem - 1 : Math.max(0, this.fixedCount - 1);
        }

        private static int idx(Map<String, Integer> byName, String name, int fallback) {
            Integer v = byName.get(name);
            if (v != null) {
                return v.intValue();
            }
            String want = ModelProdSalesHeaderNames.canonical(name);
            for (Map.Entry<String, Integer> entry : byName.entrySet()) {
                if (entry.getKey() != null && want.equals(ModelProdSalesHeaderNames.canonical(entry.getKey()))) {
                    return entry.getValue().intValue();
                }
            }
            return fallback;
        }

        /** 「量产PC」优先；改名和旧表头「厂区-DP」都按当前名对上。 */
        private static int idxMassPc(Map<String, Integer> byName, int fallback) {
            return idx(byName, "量产PC", fallback);
        }

        public String describe() {
            return "fixedCount=" + fixedCount
                    + ", 类别@" + colItem
                    + ", 客户@" + colCustomer
                    + ", 项目号@" + colProjectNo;
        }
    }

    /** 用当前厂别固定表头安装绑定（库优先，失败回退 Layout 常量） */
    public static Bound install(String[] plantFixedHeaders) {
        String[] headers = plantFixedHeaders;
        if (headers == null || headers.length == 0) {
            headers = ModelProdSalesLayout.FIXED_HEADERS;
        }
        Bound b = new Bound(headers);
        BOUND.set(b);
        return b;
    }

    public static void clear() {
        BOUND.remove();
    }

    public static Bound currentOrDefault() {
        Bound b = BOUND.get();
        if (b != null) {
            return b;
        }
        return new Bound(ModelProdSalesLayout.FIXED_HEADERS);
    }

    public static boolean isInstalled() {
        return BOUND.get() != null;
    }

    /** 仅供诊断：语义键列表 */
    static String[][] semanticHeaders() {
        return SEMANTIC_HEADERS;
    }
}
