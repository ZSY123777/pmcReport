package com.poi.modelprodsales;

import com.poi.modelprodsales.integrate.ModelProdSalesLayout;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * 上部 Total 的行位。第 1 行是表头副本。
 * 集团一块用一套类别，每个部门一块用另一套类别。
 * 两套都可以勾选。对账、周分组、表头、数据区按勾选后的行数往后排。
 */
public final class ModelProdSalesTopLayout {

    private static final ThreadLocal<ModelProdSalesTopLayout> TEST = new ThreadLocal<ModelProdSalesTopLayout>();

    private final String[] groupLabels;
    private final String[] deptNames;
    private final String[] deptLabels;

    private ModelProdSalesTopLayout(String[] groupLabels, String[] deptNames, String[] deptLabels) {
        this.groupLabels = groupLabels;
        this.deptNames = deptNames;
        this.deptLabels = deptLabels;
    }

    public static ModelProdSalesTopLayout defaults() {
        return new ModelProdSalesTopLayout(
                ModelProdSalesLayout.GROUP_TOTAL_LABELS.clone(),
                ModelProdSalesLayout.DEPT_TOTAL_NAMES.clone(),
                ModelProdSalesLayout.DEPT_TOTAL_LABELS.clone());
    }

    public static ModelProdSalesTopLayout current() {
        ModelProdSalesTopLayout test = TEST.get();
        if (test != null) {
            return test;
        }
        ModelProdSalesTopLayoutSupport support = ModelProdSalesTopLayoutSupport.tryGet();
        if (support != null) {
            return support.cachedOrDefault();
        }
        return defaults();
    }

    /** 单测注入。传 null 恢复。 */
    public static void useForTest(ModelProdSalesTopLayout layout) {
        if (layout == null) {
            TEST.remove();
        } else {
            TEST.set(layout);
        }
    }

    /** 部门类别不传时用完整的 10 行。 */
    public static ModelProdSalesTopLayout normalize(List<String> rawGroup, List<String> rawDepts) {
        return normalize(rawGroup, rawDepts, null);
    }

    public static ModelProdSalesTopLayout normalize(List<String> rawGroup, List<String> rawDepts,
                                                     List<String> rawDeptLabels) {
        String[] groupLabels = orderCatalog(rawGroup, "集团至少勾选一个类别", "集团类别不在套内：");
        String[] deptLabels = rawDeptLabels == null
                ? ModelProdSalesLayout.DEPT_TOTAL_LABELS.clone()
                : orderCatalog(rawDeptLabels, "部门至少勾选一个类别", "部门类别不在套内：");
        if (rawDepts == null || rawDepts.isEmpty()) {
            throw new IllegalArgumentException("至少配置一个上部部门");
        }
        LinkedHashSet<String> depts = new LinkedHashSet<String>();
        for (String item : rawDepts) {
            String text = item == null ? "" : item.trim();
            if (text.isEmpty()) {
                continue;
            }
            if (text.length() > 32) {
                throw new IllegalArgumentException("部门名称过长：" + text);
            }
            if (ModelProdSalesLayout.GROUP_TOTAL_DEPT.equals(text)) {
                throw new IllegalArgumentException("上部部门不要再写「集团」，集团是第一块");
            }
            if (!depts.add(text)) {
                throw new IllegalArgumentException("上部部门重复：" + text);
            }
        }
        if (depts.isEmpty()) {
            throw new IllegalArgumentException("至少配置一个上部部门");
        }
        if (depts.size() > 12) {
            throw new IllegalArgumentException("上部部门最多 12 个");
        }
        return new ModelProdSalesTopLayout(groupLabels, depts.toArray(new String[0]), deptLabels);
    }

    private static String[] orderCatalog(List<String> raw, String emptyMessage, String unknownPrefix) {
        String[] catalog = ModelProdSalesLayout.DEPT_TOTAL_LABELS;
        LinkedHashSet<String> picked = new LinkedHashSet<String>();
        if (raw != null) {
            for (String item : raw) {
                String text = item == null ? "" : item.trim();
                if (!text.isEmpty()) {
                    picked.add(text);
                }
            }
        }
        if (picked.isEmpty()) {
            throw new IllegalArgumentException(emptyMessage);
        }
        List<String> ordered = new ArrayList<String>();
        for (String label : catalog) {
            if (picked.contains(label)) {
                ordered.add(label);
                picked.remove(label);
            }
        }
        if (!picked.isEmpty()) {
            throw new IllegalArgumentException(unknownPrefix + picked.iterator().next());
        }
        return ordered.toArray(new String[0]);
    }

    public String[] groupLabels() {
        return groupLabels.clone();
    }

    public String[] deptNames() {
        return deptNames.clone();
    }

    public String[] deptLabels() {
        return deptLabels.clone();
    }

    public int groupRows() {
        return groupLabels.length;
    }

    public int deptBlockRows() {
        return deptLabels.length;
    }

    /** Excel 行号。集团从第 2 行开始。 */
    public int reconcileExcel() {
        return 2 + groupRows() + deptNames.length * deptBlockRows();
    }

    public int weekGroupExcel() {
        return reconcileExcel() + 1;
    }

    public int headerExcel() {
        return reconcileExcel() + 2;
    }

    public int dataStartExcel() {
        return reconcileExcel() + 3;
    }

    /** 0-based。第 d 个部门块的第一行。 */
    public int deptStart0(int deptIndex) {
        return 1 + groupRows() + deptIndex * deptBlockRows();
    }

    public List<int[]> blocks() {
        List<int[]> out = new ArrayList<int[]>();
        out.add(new int[] {2, groupRows()});
        int row = 2 + groupRows();
        for (int i = 0; i < deptNames.length; i++) {
            out.add(new int[] {row, deptBlockRows()});
            row += deptBlockRows();
        }
        return out;
    }

    public List<String> blockNames() {
        List<String> names = new ArrayList<String>();
        names.add(ModelProdSalesLayout.GROUP_TOTAL_DEPT);
        Collections.addAll(names, deptNames);
        return names;
    }

    public boolean sameAsDefault() {
        return Arrays.equals(groupLabels, ModelProdSalesLayout.GROUP_TOTAL_LABELS)
                && Arrays.equals(deptNames, ModelProdSalesLayout.DEPT_TOTAL_NAMES)
                && Arrays.equals(deptLabels, ModelProdSalesLayout.DEPT_TOTAL_LABELS);
    }
}
