package com.pva.bottleneck;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** 瓶颈汇总料号块：投产计划机种 vs 需求汇总中的其他机种。 */
final class BnSummaryModelPartition {

    static final String OTHER_MODEL_LABEL = "其他机种";

    private final List<String> planModels;
    private final List<String> otherModels;
    private final List<String> allModels;

    private BnSummaryModelPartition(List<String> planModels, List<String> otherModels) {
        this.planModels = List.copyOf(planModels);
        this.otherModels = List.copyOf(otherModels);
        List<String> all = new ArrayList<>(planModels);
        all.addAll(otherModels);
        this.allModels = all;
    }

    static BnSummaryModelPartition partition(BnExportContext ctx, BnDemandSummaryValues demandSummary, String pn) {
        List<String> fromDemand = demandSummary.modelsForBomPn(pn);
        Set<String> planSet = new LinkedHashSet<>(ctx.models());
        Set<String> bomModels = new LinkedHashSet<>(ctx.modelsForMaterial(pn));

        // 投产计划机种：BOM 含该料号或需求汇总有该机种行（即使周量为 0 也展示）
        List<String> plan = new ArrayList<>();
        for (String model : ctx.models()) {
            if (bomModels.contains(model) || fromDemand.contains(model)) {
                plan.add(model);
            }
        }

        List<String> other = new ArrayList<>();
        for (String model : fromDemand) {
            if (!planSet.contains(model)) {
                other.add(model);
            }
        }
        return new BnSummaryModelPartition(plan, other);
    }

    List<String> planModels() {
        return planModels;
    }

    List<String> otherModels() {
        return otherModels;
    }

    List<String> allModels() {
        return allModels;
    }

    int planCount() {
        return planModels.size();
    }

    int otherCount() {
        return otherModels.size();
    }

    boolean hasOtherGroup() {
        return !otherModels.isEmpty();
    }

    boolean isEmpty() {
        return allModels.isEmpty();
    }
}
