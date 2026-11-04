package com.pva.bottleneck;

import java.util.List;
import java.util.Objects;

/**
 * 分机种块 L/T：
 * <ul>
 *   <li>展示：主/替代交期相同则合并显示一个；不同则各料号行各写各的</li>
 *   <li>计算（风险/缺口天数/订单缺口周样式）：只按主料</li>
 * </ul>
 */
final class BnMaterialLt {

    private BnMaterialLt() {
    }

    /** 计算用：仅主料交期（天）；主料无主数据时为 0。 */
    static int mainDays(BnIntegrateValues values, String mainPn) {
        if (values == null || mainPn == null || mainPn.isEmpty()) {
            return 0;
        }
        Integer lt = values.matLtDays(mainPn);
        return lt == null || lt <= 0 ? 0 : lt;
    }

    /**
     * 兼容旧调用：优先主料，主料无交期时再扫替代组（仅用于无显式主料场景）。
     * 分机种导出计算请用 {@link #mainDays}。
     */
    static int resolveDays(BnIntegrateValues values, String anchorPn, List<String> altMembers) {
        int main = mainDays(values, anchorPn);
        if (main > 0) {
            return main;
        }
        if (altMembers != null) {
            for (String pn : altMembers) {
                int d = mainDays(values, pn);
                if (d > 0) {
                    return d;
                }
            }
        }
        return 0;
    }

    /** 替代组各料号交期是否全部相同（含都为空/0）。单料或空组视为相同。 */
    static boolean sameLeadTimes(BnIntegrateValues values, List<String> altMembers) {
        if (altMembers == null || altMembers.size() <= 1) {
            return true;
        }
        Integer first = ltOrZero(values, altMembers.get(0));
        for (int i = 1; i < altMembers.size(); i++) {
            if (!Objects.equals(first, ltOrZero(values, altMembers.get(i)))) {
                return false;
            }
        }
        return true;
    }

    private static Integer ltOrZero(BnIntegrateValues values, String pn) {
        if (values == null || pn == null || pn.isEmpty()) {
            return 0;
        }
        Integer lt = values.matLtDays(pn);
        return lt == null || lt <= 0 ? 0 : lt;
    }
}
