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
        final String line;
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
            this.line = str(meta == null ? null : meta.get("LineType"));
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
        // 同一线别（Lab/MFG）各自对应同线别 1000 厂的光学；不能跨线别取。
        List<RowRef> opticals = new ArrayList<>();
        RowRef baseModule = null;
        for (RowRef row : rows) {
            if (!self.projectKey.equals(row.projectKey)) {
                continue;
            }
            if ("OPT".equals(row.process) && "PO".equals(row.item)
                    && PpFactoryField.isBaselineFactory(row.factory)) {
                opticals.add(row);
            } else if ("MOD".equals(row.process) && "PI".equals(row.item)) {
                modules.add(row);
                if (PpFactoryField.isBaselineFactory(row.factory)) {
                    baseModule = row;
                }
            }
        }
        RowRef optical = pickOptical(self, opticals);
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
        // 规则：每个 Module Plan Input 都独立取「同线别 1000 厂」的光学 Plan Output，
        // 按自己的制程周期偏移；不做跨线别相减（5000 MFG Module 取 1000 MFG 光学，
        // 5000 Lab Module 取 1000 Lab 光学）。
        boolean selfIsBase = baseModule != null && self.excelRow1 == baseModule.excelRow1;
        if (sameFactory(self.factory, optical.factory)) {
            return guard(ref(weekCol1, optical.excelRow1));
        }
        String opticalCell = ref(weekCol1, optical.excelRow1);
        int row1 = cycleRow(self, rows, optical);
        String kRef = "$" + PpExportTemplateTrim.columnName(self.kCol1) + "$" + row1;
        if (!selfIsBase) {
            return guard("OFFSET(" + opticalCell + ",0," + kRef + ")");
        }
        return guard(opticalCell);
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

    /** 选同线别的光学行：先找线别完全一致的；只有一个光学时直接用它。 */
    private static RowRef pickOptical(RowRef self, List<RowRef> opticals) {
        if (opticals == null || opticals.isEmpty()) {
            return null;
        }
        if (opticals.size() == 1) {
            return opticals.get(0);
        }
        for (RowRef row : opticals) {
            if (sameLine(self, row)) {
                return row;
            }
        }
        return opticals.get(0);
    }

    /** 线别是否一致（Lab / MFG）。 */
    private static boolean sameLine(RowRef a, RowRef b) {
        if (a == null || b == null) {
            return false;
        }
        String la = lineKey(a);
        String lb = lineKey(b);
        return !la.isEmpty() && la.equals(lb);
    }

    private static String lineKey(RowRef row) {
        return row == null || row.line == null ? "" : row.line.trim().toUpperCase(java.util.Locale.ROOT);
    }

    /** 周期写在 Plan Output 行；Plan Input 行通常是空的。 */
    private static int cycleRow(RowRef self, List<RowRef> rows, RowRef optical) {
        for (RowRef row : rows) {
            if (!self.projectKey.equals(row.projectKey)) {
                continue;
            }
            if ("MOD".equals(row.process) && "PO".equals(row.item) && sameFactory(self.factory, row.factory)
                    && sameLine(self, row)) {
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
