package com.pva.proddemand;

import java.util.List;

/** INPUT 周必须存在：制程周期 -4 时 OUTPUT 周往前 4 个周列取 INPUT。 */
final class PpDetailWeekOffsetGuard {

    private PpDetailWeekOffsetGuard() {
    }

    static boolean sourceWeekExists(int destWeekCol1, List<Integer> weekColsOrdered, int cycle) {
        if (weekColsOrdered == null || weekColsOrdered.isEmpty()) {
            return true;
        }
        int destIdx = weekColsOrdered.indexOf(destWeekCol1);
        if (destIdx < 0) {
            return false;
        }
        int srcIdx = destIdx + cycle;
        return srcIdx >= 0 && srcIdx < weekColsOrdered.size();
    }

    static boolean columnOffsetStaysInWeeks(int weekCol1, List<Integer> weekColsOrdered, int cycle) {
        return sourceWeekExists(weekCol1, weekColsOrdered, cycle);
    }

    static int cycleColumns(Object processSub) {
        return PpProcessCycle.excelColumnOffset(processSub);
    }

    static boolean allowPlanOutputFormula(int weekCol1, List<Integer> weekColsOrdered, Object processSub) {
        return sourceWeekExists(weekCol1, weekColsOrdered, cycleColumns(processSub));
    }

    static boolean allowPlanOutputFormula(int weekCol1, List<Integer> weekColsOrdered, int weekIndexOffset) {
        return sourceWeekExists(weekCol1, weekColsOrdered, weekIndexOffset);
    }
}
