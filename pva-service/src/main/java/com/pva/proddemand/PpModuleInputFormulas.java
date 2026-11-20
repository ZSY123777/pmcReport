package com.pva.proddemand;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 同一机种（项目名称+项目代码），不看线别。没有手填数才写公式。
 * 只有一个厂区的 Module：同厂等于同周光学 Plan Output，不再偏移。
 * 不同厂才按制程周期列偏移（-4 往前四周，-1 往前一周），周期取该制程 Plan Output 行。
 * 两个厂区：另一个厂的空 Plan Input = 光学 Plan Output − 1000 厂 Module Plan Input。
 * 两个厂区都不填时，光学 Plan Output 全部给同厂区 Module 的 Plan Input。
 * 同厂区不偏移；不同厂区按该 Module 的制程周期偏移。
 */
final class PpModuleInputFormulas {

    static final class RowRef {
        final int excelRow1;
        final String projectKey;
        final String factory;
        final String process;
        final String item;
        final Set<Integer> manualWeekCols;
        /** 制程周期列（1-based），用于 OFFSET 列偏移。 */
        final int kCol1;
        /** 本行制程周期值（负数表示回推周数，没有则 0）。 */
        final int cycle;
        /** 业务行号（RowNo），用于与页面联动结果对齐。 */
        final int exportRowNo;

        RowRef(int excelRow1, Map<String, Object> meta, Set<Integer> manualWeekCols, int kCol1) {
            this(excelRow1, meta, manualWeekCols, kCol1, 0);
        }

        RowRef(int excelRow1, Map<String, Object> meta, Set<Integer> manualWeekCols, int kCol1, int exportRowNo) {
            this.excelRow1 = excelRow1;
            this.projectKey = projectKey(meta);
            this.factory = PpFactoryField.factoryKey(meta == null ? null : meta.get("BatchQty"));
            this.process = processKind(meta == null ? null : meta.get("ProcessStage"));
            this.item = itemKind(meta == null ? null : meta.get("Item"));
            this.manualWeekCols = manualWeekCols == null ? Set.of() : manualWeekCols;
            this.kCol1 = kCol1 > 0 ? kCol1 : 11;
            Integer c = PpModulePlanInputCalc.cycleOf(meta == null ? null : meta.get("ProcessSub"));
            this.cycle = c == null ? 0 : c;
            this.exportRowNo = exportRowNo;
        }
    }

    private PpModuleInputFormulas() {
    }

    static String formula(RowRef self, int weekCol1, List<RowRef> rows, List<Integer> ignoredWeekOrder) {
        if (self == null || !"PI".equals(self.item) || !"MOD".equals(self.process)) {
            return null;
        }
        if (self.manualWeekCols.contains(weekCol1) || self.projectKey.isEmpty()) {
            return null;
        }
        List<RowRef> modules = new ArrayList<>();
        RowRef optical = null;
        RowRef baseModule = null;
        for (RowRef row : rows) {
            if (!self.projectKey.equals(row.projectKey)) {
                continue;
            }
            if ("OPT".equals(row.process) && "PO".equals(row.item)
                    && PpFactoryField.isBaselineFactory(row.factory)) {
                optical = row;
            } else if ("MOD".equals(row.process) && "PI".equals(row.item)) {
                modules.add(row);
                if (PpFactoryField.isBaselineFactory(row.factory)) {
                    baseModule = row;
                }
            }
        }
        if (optical == null) {
            return null;
        }
        if (modules.size() == 1 && modules.get(0).excelRow1 == self.excelRow1) {
            String cell = ref(weekCol1, optical.excelRow1);
            if (sameFactory(self.factory, optical.factory)) {
                return guard(cell);
            }
            int cycleRow = cycleRow(self, rows, optical);
            String kRef = "$" + PpExportTemplateTrim.columnName(self.kCol1) + "$" + cycleRow;
            return guard("OFFSET(" + cell + ",0," + kRef + ")");
        }
        if (modules.size() == 2 && baseModule != null) {
            RowRef other = null;
            for (RowRef row : modules) {
                if (row.excelRow1 != baseModule.excelRow1) {
                    other = row;
                    break;
                }
            }
            if (other == null) {
                return null;
            }
            boolean selfIsBase = self.excelRow1 == baseModule.excelRow1;
            boolean baseManual = baseModule.manualWeekCols.contains(weekCol1);
            boolean otherManual = other.manualWeekCols.contains(weekCol1);
            if (selfIsBase) {
                if (otherManual || !sameFactory(self.factory, optical.factory)) {
                    return null;
                }
                return guard(ref(weekCol1, optical.excelRow1));
            }
            if (!baseManual) {
                return null;
            }
            String opticalRef = opticalRef(self, weekCol1, optical, rows);
            return "IFERROR(" + opticalRef + "-" + ref(weekCol1, baseModule.excelRow1) + ",\"-\")";
        }
        return null;
    }

    private static String opticalRef(RowRef self, int weekCol1, RowRef optical, List<RowRef> rows) {
        String cell = ref(weekCol1, optical.excelRow1);
        if (sameFactory(self.factory, optical.factory)) {
            return cell;
        }
        int cycleRow = cycleRow(self, rows, optical);
        String kRef = "$" + PpExportTemplateTrim.columnName(self.kCol1) + "$" + cycleRow;
        return "OFFSET(" + cell + ",0," + kRef + ")";
    }

    /** 周期写在 Plan Output 行；Plan Input 行通常是空的。 */
    private static int cycleRow(RowRef self, List<RowRef> rows, RowRef optical) {
        for (RowRef row : rows) {
            if (!self.projectKey.equals(row.projectKey)) {
                continue;
            }
            if ("MOD".equals(row.process) && "PO".equals(row.item) && sameFactory(self.factory, row.factory)) {
                return row.excelRow1;
            }
        }
        return optical.excelRow1;
    }

    private static boolean sameFactory(String a, String b) {
        if (a == null || b == null || a.isEmpty() || b.isEmpty()) {
            return false;
        }
        if (a.equalsIgnoreCase(b)) {
            return true;
        }
        return PpFactoryField.isBaselineFactory(a) && PpFactoryField.isBaselineFactory(b);
    }

    private static String guard(String cellRef) {
        return "IF(OR(" + cellRef + "=\"\",ISNA(" + cellRef + ")),\"\"," + cellRef + ")";
    }

    private static String ref(int col1, int row1) {
        return PpExportTemplateTrim.columnName(col1) + row1;
    }

    static String projectKey(Map<String, Object> meta) {
        if (meta == null) {
            return "";
        }
        return str(meta.get("ProjectName")) + "|" + str(meta.get("ProjectCode"));
    }

    static String processKind(Object process) {
        String t = str(process).toLowerCase();
        if (t.contains("module") || t.contains("模块")) {
            return "MOD";
        }
        if (t.contains("光学") || t.contains("optical")) {
            return "OPT";
        }
        return "";
    }

    static String itemKind(Object item) {
        String t = str(item).toLowerCase();
        if (t.contains("plan") && t.contains("input")) {
            return "PI";
        }
        if (t.contains("plan") && t.contains("output")) {
            return "PO";
        }
        if (t.contains("real") && t.contains("input")) {
            return "RI";
        }
        return "";
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }
}
