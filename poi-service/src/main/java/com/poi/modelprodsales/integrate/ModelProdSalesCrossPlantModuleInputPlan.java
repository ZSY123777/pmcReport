package com.poi.modelprodsales.integrate;

import org.apache.poi.ss.usermodel.Sheet;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 跨厂模块投入延周计划：全厂比较「临时光学产出 vs 模块投入」，有够有缺时缺厂整格 T→T+1（只判一次）。
 */
public final class ModelProdSalesCrossPlantModuleInputPlan {

    private static final ThreadLocal<ModelProdSalesCrossPlantModuleInputPlan> CURRENT = new ThreadLocal<>();
    private static final double EPS = 1e-9;

    /** suiteInstanceId → targetWeekIdx → plantId → delayed */
    private final Map<String, Map<Integer, Set<String>>> delayedByProductWeekPlant;

    private ModelProdSalesCrossPlantModuleInputPlan(
            Map<String, Map<Integer, Set<String>>> delayedByProductWeekPlant) {
        this.delayedByProductWeekPlant = delayedByProductWeekPlant;
    }

    public static ModelProdSalesCrossPlantModuleInputPlan empty() {
        return new ModelProdSalesCrossPlantModuleInputPlan(
                Collections.<String, Map<Integer, Set<String>>>emptyMap());
    }

    public static void install(ModelProdSalesCrossPlantModuleInputPlan plan) {
        if (plan == null || plan.delayedByProductWeekPlant.isEmpty()) {
            CURRENT.remove();
        } else {
            CURRENT.set(plan);
        }
    }

    public static void clear() {
        CURRENT.remove();
    }

    public static ModelProdSalesCrossPlantModuleInputPlan current() {
        ModelProdSalesCrossPlantModuleInputPlan p = CURRENT.get();
        return p == null ? empty() : p;
    }

    public boolean isEmpty() {
        return delayedByProductWeekPlant.isEmpty();
    }

    /**
     * 该厂在目标周 idx 的「名义模块投入」是否应延到 idx+1。
     */
    public boolean shouldDelay(ModelProdSalesRecord record, int targetWeekIdx) {
        if (record == null || !record.hasPlantRatio() || isEmpty()) {
            return false;
        }
        Map<Integer, Set<String>> byWeek = delayedByProductWeekPlant.get(record.suiteInstanceId());
        if (byWeek == null) {
            return false;
        }
        Set<String> plants = byWeek.get(Integer.valueOf(targetWeekIdx));
        if (plants == null || plants.isEmpty()) {
            return false;
        }
        return plants.contains(record.getRatio());
    }

    /**
     * 按项目汇总数值，对所有跨厂产品 × 目标周生成延周标记。
     */
    public static ModelProdSalesCrossPlantModuleInputPlan build(
            List<ModelProdSalesRecord> plantRecords,
            ModelProdSalesWeekAxis weekAxis,
            ModelProdSalesBundleSheetIndex bundle,
            Sheet bundleSheet) {
        if (plantRecords == null || plantRecords.isEmpty() || weekAxis == null || weekAxis.size() == 0
                || bundle == null || bundle.isEmpty() || bundleSheet == null) {
            return empty();
        }
        Map<String, List<ModelProdSalesRecord>> bySuite = new LinkedHashMap<String, List<ModelProdSalesRecord>>();
        for (ModelProdSalesRecord r : plantRecords) {
            if (r == null || !r.hasPlantRatio()) {
                continue;
            }
            String sid = r.suiteInstanceId();
            List<ModelProdSalesRecord> list = bySuite.get(sid);
            if (list == null) {
                list = new ArrayList<ModelProdSalesRecord>();
                bySuite.put(sid, list);
            }
            list.add(r);
        }
        ModelProdSalesBundleWeekNumericFacts nums = ModelProdSalesBundleWeekNumericFacts.of(bundle, bundleSheet);
        Map<String, Map<Integer, Set<String>>> out = new HashMap<String, Map<Integer, Set<String>>>();
        for (Map.Entry<String, List<ModelProdSalesRecord>> e : bySuite.entrySet()) {
            List<ModelProdSalesRecord> plants = e.getValue();
            if (plants.size() < 2) {
                continue;
            }
            // 同套多厂：用本套任一行定位项目汇总（勿按唯一键串到其它套）
            ModelProdSalesRecord keyRec = plants.get(0);
            Map<Integer, Set<String>> weekDelays = new HashMap<Integer, Set<String>>();
            Map<String, Integer> cycleByTargetLabel = new HashMap<String, Integer>();
            Map<String, Double> numCache = new HashMap<String, Double>();
            for (int idx = 0; idx < weekAxis.size(); idx++) {
                if (idx + 1 >= weekAxis.size()) {
                    // 无法落到 T+1 则不延
                    continue;
                }
                String targetWeekLabel = weekAxis.weekLabelAt(idx);
                Integer processCycleObj = cycleByTargetLabel.get(targetWeekLabel);
                if (processCycleObj == null) {
                    processCycleObj = Integer.valueOf(bundle.processCycleWeeksForLabel(
                            bundleSheet, keyRec, ModelProdSalesBundleSheetIndex.BIZ_OPTICS_CYCLE, targetWeekLabel));
                    cycleByTargetLabel.put(targetWeekLabel, processCycleObj);
                }
                int processCycle = processCycleObj.intValue();
                int srcIdx = idx + ModelProdSalesLayout.moduleSourceWeekShift(processCycle);
                String srcWeekLabel = weekAxis.weekLabelAt(srcIdx);
                if (srcWeekLabel == null) {
                    continue;
                }
                double bn = cachedQuantity(numCache, nums, keyRec,
                        ModelProdSalesBundleSheetIndex.BIZ_BOTTLENECK, srcWeekLabel);
                double yield = cachedRatio(numCache, nums, keyRec,
                        ModelProdSalesBundleSheetIndex.BIZ_OPTICS_YIELD, srcWeekLabel, 1.0);

                int n = plants.size();
                double[] optical = new double[n];
                double[] moduleIn = new double[n];
                String[] plantIds = new String[n];
                for (int i = 0; i < n; i++) {
                    ModelProdSalesRecord p = plants.get(i);
                    plantIds[i] = p.getRatio();
                    double opticsRatio = cachedRatio(numCache, nums, keyRec,
                            "Optics \u6295\u4ea7\u5382\u522b (" + plantIds[i] + ")", srcWeekLabel, 0.0);
                    double moduleRatio = cachedRatio(numCache, nums, keyRec,
                            "Module \u6295\u4ea7\u5382\u522b (" + plantIds[i] + ")", srcWeekLabel, 0.0);
                    optical[i] = bn * yield * opticsRatio;
                    moduleIn[i] = bn * yield * moduleRatio;
                }
                boolean[] delay = decideDelayFlags(optical, moduleIn);
                Set<String> delayedPlants = new HashSet<String>();
                for (int i = 0; i < n; i++) {
                    if (delay[i]) {
                        delayedPlants.add(plantIds[i]);
                    }
                }
                if (!delayedPlants.isEmpty()) {
                    weekDelays.put(Integer.valueOf(idx), delayedPlants);
                }
            }
            if (!weekDelays.isEmpty()) {
                out.put(e.getKey(), weekDelays);
            }
        }
        if (out.isEmpty()) {
            return empty();
        }
        return new ModelProdSalesCrossPlantModuleInputPlan(out);
    }

    /**
     * 有够有缺 → 缺厂延周；全够或全缺 → 不延。
     * 够：模块投入 ≤ 临时光学产出。
     */
    static boolean[] decideDelayFlags(double[] opticalOut, double[] moduleInput) {
        int n = opticalOut == null ? 0 : opticalOut.length;
        boolean[] delay = new boolean[n];
        if (n == 0 || moduleInput == null || moduleInput.length != n) {
            return delay;
        }
        boolean anyEnough = false;
        boolean anyDeficit = false;
        boolean[] deficit = new boolean[n];
        for (int i = 0; i < n; i++) {
            if (moduleInput[i] <= opticalOut[i] + EPS) {
                anyEnough = true;
            } else {
                deficit[i] = true;
                anyDeficit = true;
            }
        }
        if (anyEnough && anyDeficit) {
            System.arraycopy(deficit, 0, delay, 0, n);
        }
        return delay;
    }

    private static double cachedQuantity(Map<String, Double> cache, ModelProdSalesBundleWeekNumericFacts nums,
                                         ModelProdSalesRecord record, String biz, String weekLabel) {
        String key = "Q|" + biz + "|" + weekLabel;
        Double hit = cache.get(key);
        if (hit != null) {
            return hit.doubleValue();
        }
        double v = nums.quantity(record, biz, weekLabel);
        cache.put(key, Double.valueOf(v));
        return v;
    }

    private static double cachedRatio(Map<String, Double> cache, ModelProdSalesBundleWeekNumericFacts nums,
                                      ModelProdSalesRecord record, String biz, String weekLabel,
                                      double whenMissing) {
        String key = "R|" + biz + "|" + weekLabel + "|" + whenMissing;
        Double hit = cache.get(key);
        if (hit != null) {
            return hit.doubleValue();
        }
        double v = nums.ratio(record, biz, weekLabel, whenMissing);
        cache.put(key, Double.valueOf(v));
        return v;
    }
}
