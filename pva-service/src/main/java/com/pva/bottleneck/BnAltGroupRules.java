package com.pva.bottleneck;

/**
 * 替代组主料/出块规则（唯一口径，所有分机种表逻辑都从这里取）。
 *
 * <h3>一、无替代组 —— 默认独立成块</h3>
 * <p>BOM 的 {@code AlternateGroup} 为空时，这颗料自己就是一块，
 * <b>Priority 为空也不用管</b>（空值按 {@link Integer#MAX_VALUE} 处理，只用于排序兜底）。
 * 这类料不参与任何替代组比较，也不会被「跨组剔除」影响。</p>
 *
 * <h3>二、有替代组 —— 额外套一道规则</h3>
 * <ol>
 *   <li><b>主料判定</b>：同一替代组内 {@code Priority = 1} 的那颗是主料，排在块首，其它料竖排在其下。</li>
 *   <li><b>跨组剔除</b>：同一颗料若在自己的主料组里 {@code Priority = 1}，
 *       就不能再作为<b>别的组</b>的替代料重复出现 —— 它有独立需求，必须在自己的组里单独成块。</li>
 *   <li><b>零用量剔除</b>：某组用量合计为 0 的整块丢掉。</li>
 *   <li><b>集合一致性</b>：同一组用任一成员算出来的成员集合必须完全相同，
 *       否则这组会被拆成多个块（曾出现「一组写成三组」）。</li>
 * </ol>
 *
 * <h3>现场例子（荐莉莉 / PCBA / 666 机种）</h3>
 * <pre>
 * A1 组：100-0086 P1 256 / 100-0411 P2 / 100-0364 P3 / 100-0399 P4
 * A3 组：100-0757 P1 1184 / 100-0734 P2 / 100-0840 P3 / 100-0086 P4
 * </pre>
 * <p>{@code 100-0086} 在 A1 是主料 → 从 A3 组剔除。最终得到两块：</p>
 * <pre>
 * 块1：[100-0086]                         用量 256   ← 它自己的需求，保留
 * 块2：[100-0757, 100-0734, 100-0840]     用量 1184  ← 主料 100-0757
 * </pre>
 *
 * <p><b>注意</b>：{@code 100-0086} 不是被「跳过」，而是只在 A1 组出现一次；
 * 被剔除的仅是它在 A3 组的那条<b>替代料行</b>。</p>
 */
final class BnAltGroupRules {

    /** 主料的 Priority 值。 */
    static final int MAIN_PRIORITY = 1;

    /** Priority 缺失（空/非数字）时的兜底值：只用于排序，不当作主料。 */
    static final int NO_PRIORITY = Integer.MAX_VALUE;

    private BnAltGroupRules() {
    }

    /** 是否属于某个替代组。 */
    static boolean hasAltGroup(String altGroup) {
        return altGroup != null && !altGroup.trim().isEmpty();
    }

    /** 是否无替代组（默认独立成块，Priority 为空也无所谓）。 */
    static boolean isStandalone(String altGroup) {
        return !hasAltGroup(altGroup);
    }

    /** 在替代组内是否为主料（Priority = 1）。无替代组时永远不是「组内主料」。 */
    static boolean isGroupMain(String altGroup, int priority) {
        return hasAltGroup(altGroup) && priority == MAIN_PRIORITY;
    }

    /**
     * 本块是否应被「跨组剔除」。
     *
     * @param selfAltGroup      本块所属替代组（空 = 无替代组，直接返回 false，走默认独立块）
     * @param isMainInOtherGroup 该料号在<b>别的</b>替代组里是否是 Priority=1 的主料
     */
    static boolean shouldExcludeAsCrossGroupSubstitute(String selfAltGroup, boolean isMainInOtherGroup) {
        // 无替代组的料默认独立成块，绝不剔除
        if (isStandalone(selfAltGroup)) {
            return false;
        }
        return isMainInOtherGroup;
    }

    /** 排序权重：组内主料排最前；无 Priority 的排最后。 */
    static int sortWeight(int priority) {
        return priority <= 0 ? NO_PRIORITY : priority;
    }
}
