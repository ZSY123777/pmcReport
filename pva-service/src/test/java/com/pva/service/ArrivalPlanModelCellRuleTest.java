package com.pva.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 机种格改动规则：真实数据里的合法形态必须全部放行。
 *
 * <p>回归背景：主表实测存在 {@code 到料计划-160-2204（UMT）}（含全角括号），
 * 早期正则只放行 ASCII，导致用户只改编号也被判「改成别的名字」而拒绝。</p>
 */
class ArrivalPlanModelCellRuleTest {

    @Test
    void realWorldValuesAreAllowed() {
        // 纯前缀（组首行常见）
        assertTrue(ArrivalPlanModelCellRule.isAllowedChange("到料计划", "到料计划"),
                "原样不应算改动被拒");

        // 带料号
        assertTrue(ArrivalPlanModelCellRule.isAllowedChange("到料计划", "到料计划160-2297"));
        assertTrue(ArrivalPlanModelCellRule.isAllowedChange("到料计划160-2297", "到料计划160-2384"),
                "只改后面编号必须放行");

        // 带全角括号 + 字母（真实数据）
        assertTrue(ArrivalPlanModelCellRule.isAllowedChange(
                        "到料计划-160-2204（UMT）", "到料计划-160-2204（UMT）"),
                "全角括号的值原样保存必须放行");
        assertTrue(ArrivalPlanModelCellRule.isAllowedChange(
                        "到料计划-160-2204（UMT）", "到料计划-160-2205（UMT）"),
                "带全角括号时只改编号必须放行");
        assertTrue(ArrivalPlanModelCellRule.isAllowedChange(
                        "到料计划-160-2204（AVA）", "到料计划-160-2204（UMT）"),
                "括号内切换型号也应放行（同属到料计划语义）");

        // & 后缀
        assertTrue(ArrivalPlanModelCellRule.isAllowedChange("到料计划", "到料计划&C8"));

        // 中文说明（若业务上会加）
        assertTrue(ArrivalPlanModelCellRule.isAllowedChange("到料计划", "到料计划160-2297备注"),
                "中文后缀不应被拒（真实表里出现过中文括注）");
    }

    @Test
    void illegalChangesAreRejected() {
        // 清空 → 拒绝（否则这行不再是到料行，下次打开整行消失）
        assertFalse(ArrivalPlanModelCellRule.isAllowedChange("到料计划160-2297", ""));
        assertFalse(ArrivalPlanModelCellRule.isAllowedChange("到料计划160-2297", "   "));

        // 改成别的名字 → 拒绝
        assertFalse(ArrivalPlanModelCellRule.isAllowedChange("到料计划160-2297", "停产"));
        assertFalse(ArrivalPlanModelCellRule.isAllowedChange("到料计划160-2297", "160-2384"),
                "去掉「到料计划」前缀应拒绝");

        // 原本不是到料行 → 不允许改成到料行（那是管理员新增语义）
        assertFalse(ArrivalPlanModelCellRule.isAllowedChange("总需求", "到料计划160-2297"));
    }

    @Test
    void suffixOfExtractsPartNo() {
        assertTrue("160-2297".equals(ArrivalPlanModelCellRule.suffixOf("到料计划160-2297")));
        assertTrue("&C8".equals(ArrivalPlanModelCellRule.suffixOf("到料计划&C8")));
        assertTrue("".equals(ArrivalPlanModelCellRule.suffixOf("到料计划")));
        assertTrue("".equals(ArrivalPlanModelCellRule.suffixOf("停产")));
    }
}
