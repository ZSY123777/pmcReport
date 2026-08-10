package com.poi.modelprodsales.rollup;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 汇总来源未使用指定月版本标准表头时抛出。 */
public final class ModelProdSalesRollupHeaderException extends IllegalArgumentException {
    private final List<ModelProdSalesRollupHeaderIssues> issues;

    public ModelProdSalesRollupHeaderException(List<ModelProdSalesRollupHeaderIssues> issues) {
        super(formatMessage(issues));
        this.issues = Collections.unmodifiableList(new ArrayList<ModelProdSalesRollupHeaderIssues>(
                issues == null ? Collections.<ModelProdSalesRollupHeaderIssues>emptyList() : issues));
    }

    public List<ModelProdSalesRollupHeaderIssues> getIssues() {
        return issues;
    }

    static String formatMessage(List<ModelProdSalesRollupHeaderIssues> issues) {
        if (issues == null || issues.isEmpty()) {
            return "表头不对：与当前月版本不一致，请按该月标准模板修正后再试。";
        }
        StringBuilder sb = new StringBuilder("表头不对，请先改表头再继续：");
        for (int i = 0; i < issues.size(); i++) {
            if (i > 0) {
                sb.append("\n");
            }
            sb.append(i + 1).append(") ").append(issues.get(i).describe());
        }
        return sb.toString();
    }
}
