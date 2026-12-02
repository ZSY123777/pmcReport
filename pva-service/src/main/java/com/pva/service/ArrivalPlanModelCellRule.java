package com.pva.service;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 到料计划「机种」列的允许改动规则。
 *
 * <p>采购只能改机种格里的<b>数量/编号</b>，不能改名字本身。允许的形态：</p>
 * <ul>
 *   <li>{@code 到料计划} → {@code 到料计划&C8}（追加 {@code &} + 料号后缀）</li>
 *   <li>{@code 到料计划} → {@code 到料计划180-2223}（追加料号）</li>
 *   <li>{@code 到料计划180-2223} → {@code 到料计划180-2224}（只改后面的数字）</li>
 * </ul>
 *
 * <p>不允许：把名字改成别的（{@code 到料计划} → {@code 停产}）、清空、删掉前缀。</p>
 *
 * <p>判定口径：去掉所有空白后，**新值必须以「到料计划」开头**。这样
 * {@code 到料计划&C8}、{@code 到料计划180-2223} 都通过，
 * 而 {@code 到料计划2} 改成 {@code 到料计划3} 也算通过（改数字是允许的）。</p>
 */
public final class ArrivalPlanModelCellRule {

    /** 机种格必须以这个开头（到料计划行才可编辑）。 */
    static final String ARRIVAL_PREFIX = "到料计划";

    /**
     * 纯「到料计划」+ 可选后缀。
     *
     * <p>后缀允许：料号（数字/字母/连字符/斜杠/点）、{@code &}、
     * <b>以及中文与全角括号</b> —— 真实数据里有
     * {@code 到料计划-160-2204（UMT）}、{@code 到料计划-160-2204（AVA）}，
     * 只放行 ASCII 会把用户正常改编号判成「改成别的名字」而拒绝。</p>
     */
    private static final Pattern ALLOWED_SHAPE = Pattern.compile(
            "^" + ARRIVAL_PREFIX + "[&＆]?[0-9A-Za-z\\-_/.\\(\\)（）\\u4e00-\\u9fa5]*$");
    private ArrivalPlanModelCellRule() {
    }

    /** 去空白（含全角空格、不换行空格），统一全角 &。 */
    static String normalize(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replace('\u00A0', ' ').replace('\u3000', ' ')
                .replaceAll("\\s+", "")
                .replace('＆', '&');
    }

    /**
     * 这个值是不是「到料计划行」的机种格（可编辑行判定用）。
     * 与 {@link ArrivalPlanSheetService#isArrivalPlanModel(String)} 同口径：只要求包含前缀。
     */
    public static boolean isArrivalPlanModel(String raw) {
        String s = normalize(raw);
        return !s.isEmpty() && s.contains(ARRIVAL_PREFIX);
    }

    /**
     * 机种格的改动是否被允许。
     *
     * @param oldValue 原值（主文件里的机种格）
     * @param newValue 用户改后的值
     * @return true=允许写入；false=拒绝（调用方应记入 skipped 并提示用户）
     */
    public static boolean isAllowedChange(String oldValue, String newValue) {
        String oldNorm = normalize(oldValue);
        String newNorm = normalize(newValue);

        // 1) 清空：不允许。机种格清空后这行就不再是「到料计划行」，
        //    下次打开会整行消失（被当成别人的行隐藏），等于数据丢失。
        if (newNorm.isEmpty()) {
            return false;
        }
        // 2) 原值本来就是到料计划行：新值也必须以「到料计划」开头。
        if (isArrivalPlanModel(oldNorm)) {
            return newNorm.startsWith(ARRIVAL_PREFIX) && ALLOWED_SHAPE.matcher(newNorm).matches();
        }
        // 3) 原值不是到料计划行：不允许把它变成到料计划行（那是新增语义，归管理员）。
        return false;
    }

    /**
     * 从机种值里取出后缀「编号」，用于提示文案（没有后缀返回空串）。
     * 例如 {@code 到料计划&C8} → {@code &C8}，{@code 到料计划180-2223} → {@code 180-2223}。
     */
    public static String suffixOf(String raw) {
        String s = normalize(raw);
        if (!s.startsWith(ARRIVAL_PREFIX)) {
            return "";
        }
        return s.substring(ARRIVAL_PREFIX.length());
    }
}