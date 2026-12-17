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
    private final String[][] deptLabelSets;

    private ModelProdSalesTopLayout(String[] groupLabels, String[] deptNames, String[][] deptLabelSets) {
        this.groupLabels = groupLabels;
        this.deptNames = deptNames;
        this.deptLabelSets = deptLabelSets;
        this.deptLabels = deptLabelSets.length == 0 ? new String[0] : deptLabelSets[0];
    }

    public static ModelProdSalesTopLayout defaults() {
        String[] names = ModelProdSalesLayout.DEPT_TOTAL_NAMES.clone();
        return new ModelProdSalesTopLayout(
                ModelProdSalesLayout.GROUP_TOTAL_LABELS.clone(),
                names,
                copyLabels(names.length, ModelProdSalesLayout.DEPT_TOTAL_LABELS));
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
        return new ModelProdSalesTopLayout(groupLabels, depts.toArray(new String[0]),
                copyLabels(depts.size(), deptLabels));
    }

    /** 每个部门一套类别。顺序仍按套内目录。旧的共用一份类别走上面的方法。 */
    public static ModelProdSalesTopLayout normalizeEach(List<String> rawGroup, List<String> rawDepts,
                                                        List<List<String>> rawSets) {
        ModelProdSalesTopLayout named = normalize(rawGroup, rawDepts,
                Arrays.asList(ModelProdSalesLayout.DEPT_TOTAL_LABELS));
        String[] names = named.deptNames();
        if (rawSets == null || rawSets.size() != names.length) {
            throw new IllegalArgumentException("每个部门都要有自己的类别");
        }
        String[][] sets = new String[names.length][];
        for (int i = 0; i < names.length; i++) {
            sets[i] = orderCatalog(rawSets.get(i),
                    "部门「" + names[i] + "」至少勾选一个类别", "部门类别不在套内：");
        }
        return new ModelProdSalesTopLayout(named.groupLabels(), names, sets);
    }

    private static String[][] copyLabels(int count, String[] labels) {
        String[][] sets = new String[count][];
        for (int i = 0; i < count; i++) {
            sets[i] = labels.clone();
        }
        return sets;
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

    public String[] labelsForDept(int deptIndex) {
        if (deptIndex < 0 || deptIndex >= deptLabelSets.length) {
            return new String[0];
        }
        return deptLabelSets[deptIndex].clone();
    }

    public int groupRows() {
        return groupLabels.length;
    }

    public int deptBlockRows() {
        return deptLabels.length;
    }

    public int rowsForDept(int deptIndex) {
        return labelsForDept(deptIndex).length;
    }

    /** Excel 行号。集团从第 2 行开始。各部门行数可以不同。 */
    public int reconcileExcel() {
        int rows = groupRows();
        for (int i = 0; i < deptNames.length; i++) {
            rows += rowsForDept(i);
        }
        return 2 + rows;
    }

    /** 上部末行之下两行空白，再组合行。 */
    public int weekGroupExcel() {
        return reconcileExcel() + 2;
    }

    public int headerExcel() {
        return reconcileExcel() + 3;
    }

    public int dataStartExcel() {
        return reconcileExcel() + 4;
    }

    /** 0-based。第 d 个部门块的第一行。 */
    public int deptStart0(int deptIndex) {
        int row0 = 1 + groupRows();
        int last = deptIndex;
        if (last > deptNames.length) {
            last = deptNames.length;
        }
        for (int i = 0; i < last; i++) {
            row0 += rowsForDept(i);
        }
        return row0;
    }

    public List<int[]> blocks() {
        List<int[]> out = new ArrayList<int[]>();
        out.add(new int[] {2, groupRows()});
        int row = 2 + groupRows();
        for (int i = 0; i < deptNames.length; i++) {
            int rows = rowsForDept(i);
            out.add(new int[] {row, rows});
            row += rows;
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
        if (!Arrays.equals(groupLabels, ModelProdSalesLayout.GROUP_TOTAL_LABELS)
                || !Arrays.equals(deptNames, ModelProdSalesLayout.DEPT_TOTAL_NAMES)) {
            return false;
        }
        if (deptLabelSets.length != ModelProdSalesLayout.DEPT_TOTAL_NAMES.length) {
            return false;
        }
        for (String[] set : deptLabelSets) {
            if (!Arrays.equals(set, ModelProdSalesLayout.DEPT_TOTAL_LABELS)) {
                return false;
            }
        }
        return true;
    }
}
