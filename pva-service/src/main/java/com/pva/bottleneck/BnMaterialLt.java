package com.pva.bottleneck;

import java.util.List;
import java.util.Objects;

/**
 * 分机种块 L/T：
 * <ul>
 *   <li>展示：主/替代交期相同则合并显示一个；不同则各料号行各写各的</li>
 *   <li>计算（风险/缺料天数/订单缺口周列底色）：优先块内料号，再扫 BOM 并集</li>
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

    /** 风险/缺口天数：优先块内料号主数据 L/T，再扫 BOM 并集内有交期的料号。 */
    static int resolveDays(BnIntegrateValues values, String anchorPn, List<String> altMembers) {
        return mainDays(values, lookupPn(values, null, "", anchorPn, altMembers));
    }

    /**
     * 物料主数据 VLOOKUP 用料号：优先块内料号；否则在 BOM 并集内找 Priority=1；再退回并集内有 L/T 的料号。
     */
    static String lookupPn(BnIntegrateValues values, List<String> sheetModels, String planProc,
                           String anchorPn, List<String> bomAltMembers) {
        String anchor = anchorPn == null ? "" : anchorPn.trim();
        if (values == null) {
            return anchor;
        }
        if (mainDays(values, anchor) > 0) {
            return anchor;
        }
        if (sheetModels != null) {
            for (String model : sheetModels) {
                if (model == null || model.isEmpty()) {
                    continue;
                }
                String main = values.bomMainMaterialNoInBomScope(model, planProc, anchor, bomAltMembers);
                if (mainDays(values, main) > 0) {
                    return main;
                }
            }
            for (String model : sheetModels) {
                if (model == null || model.isEmpty()) {
                    continue;
                }
                String main = values.bomMainMaterialNoInBomScope(model, planProc, anchor, bomAltMembers);
                if (main != null && !main.isEmpty()) {
                    return main;
                }
            }
        } else if (!anchor.isEmpty()) {
            String main = values.bomMainMaterialNoInBomScope("", planProc, anchor, bomAltMembers);
            if (mainDays(values, main) > 0) {
                return main;
            }
            if (main != null && !main.isEmpty()) {
                return main;
            }
        }
        if (bomAltMembers != null) {
            for (String pn : bomAltMembers) {
                if (mainDays(values, pn) > 0) {
                    return pn;
                }
            }
        }
        if (!anchor.isEmpty()) {
            return anchor;
        }
        if (bomAltMembers != null && !bomAltMembers.isEmpty()) {
            return bomAltMembers.get(0);
        }
        return anchor;
    }

    /**
     * 主/替代从主数据读到的 L/T 是否一致：无主数据的料号不参与比较；仅一条有交期时也视为可合并。
     */
    static boolean sameLeadTimes(BnIntegrateValues values, List<String> altMembers) {
        if (altMembers == null || altMembers.size() <= 1) {
            return true;
        }
        Integer ref = null;
        for (String pn : altMembers) {
            Integer lt = ltOrZero(values, pn);
            if (lt == 0) {
                continue;
            }
            if (ref == null) {
                ref = lt;
            } else if (!Objects.equals(ref, lt)) {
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
