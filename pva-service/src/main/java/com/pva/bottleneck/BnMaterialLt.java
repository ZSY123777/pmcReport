package com.pva.bottleneck;

import java.util.List;

/** 分机种块 L/T（天）：主料 + 大替代组取首个有效值。 */
final class BnMaterialLt {

    private BnMaterialLt() {
    }

    static int resolveDays(BnIntegrateValues values, String anchorPn, List<String> altMembers) {
        Integer lt = values.matLtDays(anchorPn);
        if (lt != null && lt > 0) {
            return lt;
        }
        if (altMembers != null) {
            for (String pn : altMembers) {
                lt = values.matLtDays(pn);
                if (lt != null && lt > 0) {
                    return lt;
                }
            }
        }
        return 0;
    }
}
