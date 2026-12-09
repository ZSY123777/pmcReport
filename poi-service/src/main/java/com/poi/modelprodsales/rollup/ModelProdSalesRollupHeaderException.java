package com.poi.modelprodsales.rollup;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 汇总/手改来源与所选月版本表头不一致时抛出（优先提示选错月份）。 */
public final class ModelProdSalesRollupHeaderException extends IllegalArgumentException {
    private final List<ModelProdSalesRollupHeaderIssues> issues;
    private final YearMonth selectedPeriod;
    private final YearMonth suggestedPeriod;

    public ModelProdSalesRollupHeaderException(List<ModelProdSalesRollupHeaderIssues> issues) {
        this(issues, null, null);
    }

    public ModelProdSalesRollupHeaderException(List<ModelProdSalesRollupHeaderIssues> issues,
                                               YearMonth selectedPeriod,
                                               YearMonth suggestedPeriod) {
        super(formatMessage(issues, selectedPeriod, suggestedPeriod));
        this.issues = Collections.unmodifiableList(new ArrayList<ModelProdSalesRollupHeaderIssues>(
                issues == null ? Collections.<ModelProdSalesRollupHeaderIssues>emptyList() : issues));
        this.selectedPeriod = selectedPeriod;
        this.suggestedPeriod = suggestedPeriod;
    }

    public List<ModelProdSalesRollupHeaderIssues> getIssues() {
        return issues;
    }

    public YearMonth getSelectedPeriod() {
        return selectedPeriod;
    }

    public YearMonth getSuggestedPeriod() {
        return suggestedPeriod;
    }

    static String formatMessage(List<ModelProdSalesRollupHeaderIssues> issues,
                                YearMonth selectedPeriod,
                                YearMonth suggestedPeriod) {
        if (issues == null || issues.isEmpty()) {
            return "该文件的表头不对。";
        }
        // 结构性问题 / 各文件表头不对齐：直接说清楚，不强行猜月份
        for (ModelProdSalesRollupHeaderIssues issue : issues) {
            if (issue == null) {
                continue;
            }
            String note = issue.getNote();
            if (note != null && (note.contains("项目汇总") || note.contains("缺少「项目」")
                    || note.contains("工作簿为空")
                    || note.contains("找不到可用的表头")
                    || note.contains("表头不一致"))) {
                return note.startsWith("表头不对") ? note.replaceFirst("表头不对：?", "").trim()
                        : note;
            }
        }
        String fileLabel = issues.get(0).getFileLabel();
        String selectedLabel = periodVersionLabel(selectedPeriod);
        if (suggestedPeriod != null
                && (selectedPeriod == null || !suggestedPeriod.equals(selectedPeriod))) {
            String suggestedLabel = periodVersionLabel(suggestedPeriod);
            return "目标月选错了。当前选择的是「" + selectedLabel
                    + "」，根据文件「" + fileLabel + "」里的表头反推，建议改选「"
                    + suggestedLabel + "」后再上传。";
        }
        return "该文件的表头不对。当前选择的是「" + selectedLabel
                + "」，文件「" + fileLabel + "」的表头与该月不一致。";
    }

    private static String periodVersionLabel(YearMonth ym) {
        if (ym == null) {
            return "当前月版本";
        }
        return ym.getYear() + "年" + ym.getMonthValue() + "月版本";
    }
}
