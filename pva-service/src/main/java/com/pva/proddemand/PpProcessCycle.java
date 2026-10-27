package com.pva.proddemand;

import java.util.Collection;
import java.util.Locale;
import java.util.Map;

/** 制程周期按分组原值偏移，不改正负。PO 空则取同组 cycleOfGroup。 */
final class PpProcessCycle {

    private PpProcessCycle() {
    }

    /** 周序号偏移：第 i 周 + cycle → 源周，原值如 -4 或 4。 */
    static int weekIndexOffset(Object processSub) {
        Integer n = PpModulePlanInputCalc.cycleOf(processSub);
        return n == null ? 0 : n;
    }

    /** Excel OFFSET 列参数 = 分组制程周期原值。 */
    static int excelColumnOffset(Object processSub) {
        return weekIndexOffset(processSub);
    }

    static String excelCellText(Object processSub) {
        if (processSub == null) {
            return "";
        }
        return String.valueOf(processSub).trim();
    }

    /**
     * Plan Output 行制程周期为空时，同组 Plan Input / Real Input 上取值（与页面 cycleOfGroup 一致）。
     */
    static int resolveWeekIndexOffset(Map<String, Object> poRow, Collection<Map<String, Object>> scopeRows) {
        int c = weekIndexOffset(poRow == null ? null : poRow.get("ProcessSub"));
        if (c != 0) {
            return c;
        }
        if (scopeRows == null || poRow == null) {
            return 0;
        }
        String trio = trioKey(poRow);
        for (Map<String, Object> r : scopeRows) {
            if (r == null || !trio.equals(trioKey(r))) {
                continue;
            }
            c = weekIndexOffset(r.get("ProcessSub"));
            if (c != 0) {
                return c;
            }
        }
        return 0;
    }

    static int excelColumnOffsetFromWeekIndex(int weekIndexOffset) {
        return weekIndexOffset;
    }

    static String excelCellTextForPo(Map<String, Object> poRow, Collection<Map<String, Object>> scopeRows) {
        int week = resolveWeekIndexOffset(poRow, scopeRows);
        if (week != 0) {
            return String.valueOf(week);
        }
        return poRow == null ? "" : excelCellText(poRow.get("ProcessSub"));
    }

    /** 仅当 PO 制程周期为空时写入同组原值，已有值不改。 */
    static void normalizeProcessSubForExcel(Map<String, Object> row, Collection<Map<String, Object>> scopeRows) {
        if (row == null) {
            return;
        }
        String item = str(row.get("Item")).toLowerCase(Locale.ROOT);
        if (!(item.contains("plan") && item.contains("output"))) {
            return;
        }
        if (weekIndexOffset(row.get("ProcessSub")) != 0) {
            return;
        }
        String fromGroup = excelCellTextForPo(row, scopeRows);
        if (!fromGroup.isEmpty()) {
            row.put("ProcessSub", fromGroup);
        }
    }

    static String trioKey(Map<String, Object> row) {
        if (row == null) {
            return "";
        }
        return str(row.get("PC")) + "\u0001" + str(row.get("ProductFamily")) + "\u0001"
                + str(row.get("PM")) + "\u0001" + str(row.get("ProjectName")) + "\u0001"
                + str(row.get("ProjectCode")) + "\u0001" + str(row.get("BatchQty")) + "\u0001"
                + str(row.get("LineType")) + "\u0001" + str(row.get("ProcessStage"));
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }
}
