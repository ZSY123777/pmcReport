package com.poi.bottleneck;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** 与 pva {@link com.pva.bottleneck.BnOutLayout} 投产「生产工厂 → 库存厂区」一致。 */
public final class BottleneckStockPlantRules {

    private static final Set<String> NARROW_PLAN = Set.of(
            BottleneckConstants.STK_FAC_1000,
            BottleneckConstants.STK_FAC_2000,
            BottleneckConstants.STK_FAC_2002);
    private static final Set<String> BROAD_PLAN = Set.of(
            BottleneckConstants.STK_FAC_3000,
            BottleneckConstants.STK_FAC_5000,
            BottleneckConstants.STK_FAC_5001,
            BottleneckConstants.STK_FAC_6000,
            BottleneckConstants.STK_FAC_7000);

    private static final List<String> NARROW_STOCK = List.of(
            BottleneckConstants.STK_FAC_1000,
            BottleneckConstants.STK_FAC_2000,
            BottleneckConstants.STK_FAC_2001,
            BottleneckConstants.STK_FAC_2002);
    private static final List<String> BROAD_STOCK = List.of(
            BottleneckConstants.STK_FAC_1000,
            BottleneckConstants.STK_FAC_2000,
            BottleneckConstants.STK_FAC_2001,
            BottleneckConstants.STK_FAC_2002,
            BottleneckConstants.STK_FAC_3000,
            BottleneckConstants.STK_FAC_5000,
            BottleneckConstants.STK_FAC_5001,
            BottleneckConstants.STK_FAC_6000,
            BottleneckConstants.STK_FAC_7000);

    private BottleneckStockPlantRules() {
    }

    public static List<String> allowedStockPlants(String planFactory) {
        String f = normalize(planFactory);
        if (f.isEmpty()) {
            return BROAD_STOCK;
        }
        if (NARROW_PLAN.contains(f)) {
            return NARROW_STOCK;
        }
        if (BROAD_PLAN.contains(f)) {
            return BROAD_STOCK;
        }
        return BROAD_STOCK;
    }

    public static boolean isNarrowPlanFactory(String planFactory) {
        String f = normalize(planFactory);
        return !f.isEmpty() && NARROW_PLAN.contains(f);
    }

    private static String normalize(String plant) {
        if (plant == null) {
            return "";
        }
        String t = plant.trim();
        if (t.endsWith(".0")) {
            t = t.substring(0, t.length() - 2);
        }
        return t;
    }

    public static List<String> filterPlantsForPlan(String planFactory, List<String> columnPlants) {
        if (columnPlants == null || columnPlants.isEmpty()) {
            return List.of();
        }
        Set<String> allowed = new LinkedHashSet<>(allowedStockPlants(planFactory));
        List<String> out = new ArrayList<>();
        for (String p : columnPlants) {
            String n = normalize(p);
            if (!n.isEmpty() && allowed.contains(n)) {
                out.add(n);
            }
        }
        return out;
    }
}
