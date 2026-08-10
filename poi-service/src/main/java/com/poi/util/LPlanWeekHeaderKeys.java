package com.poi.util;

import java.time.Year;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * LPlan 周列：与需求计划页一致，使用「年/月/日」锚点（每月 1、8、15、22 共 48 列），
 * 与数据库 period_xxxx 字段顺序一一对应（仍为 48 个物理列，仅 API/前端字段名变更）。
 */
public final class LPlanWeekHeaderKeys {

    private LPlanWeekHeaderKeys() {
    }

    /**
     * API / 导入 JSON 中的「周锚点」字段名：YYYY/M/D，月 1–12，日仅 1、8、15、22。
     * 与前端 {@code isDemandPlanWeekAnchorProp} 一致；避免把含 “/” 的自由文案（如项目名称）误写入 period 或误当周列。
     */
    private static final Pattern API_WEEK_ANCHOR = Pattern.compile("^(\\d{4})/(\\d{1,2})/(1|8|15|22)$");

    public static boolean isApiWeekAnchorKey(String key) {
        if (key == null) {
            return false;
        }
        String s = key.trim();
        Matcher m = API_WEEK_ANCHOR.matcher(s);
        if (!m.matches()) {
            return false;
        }
        int month = Integer.parseInt(m.group(2), 10);
        return month >= 1 && month <= 12;
    }

    /** 与 {@link com.poi.entity.LPlanBasicData} 周期字段顺序一致 */
    public static final String[] PERIOD_BACKEND_FIELDS = new String[]{
            "period01010107", "period01080114", "period01150121", "period01220131",
            "period02010207", "period02080214", "period02150221", "period02220228",
            "period03010307", "period03080314", "period03150321", "period03220331",
            "period04010407", "period04080414", "period04150421", "period04220430",
            "period05010507", "period05080514", "period05150521", "period05220531",
            "period06010607", "period06080614", "period06150621", "period06220630",
            "period07010707", "period07080714", "period07150721", "period07220731",
            "period08010807", "period08080814", "period08150821", "period08220831",
            "period09010907", "period09080914", "period09150921", "period09220930",
            "period10011007", "period10081014", "period10151021", "period10221031",
            "period11011107", "period11081114", "period11151121", "period11221130",
            "period12011207", "period12081214", "period12151221", "period12221231"
    };

    public static String anchorKey(int year, int month, int day) {
        return year + "/" + month + "/" + day;
    }

    /**
     * 某公历年 48 个周锚点键（顺序与 PERIOD_BACKEND_FIELDS 一致）。
     */
    public static String[] anchorKeysForYear(int year) {
        String[] keys = new String[48];
        int idx = 0;
        for (int m = 1; m <= 12; m++) {
            keys[idx++] = anchorKey(year, m, 1);
            keys[idx++] = anchorKey(year, m, 8);
            keys[idx++] = anchorKey(year, m, 15);
            keys[idx++] = anchorKey(year, m, 22);
        }
        return keys;
    }

    /**
     * 前端字段名与 period 列映射：flat 数组 [k0,f0,k1,f1,...]，长度 96。
     */
    public static String[] periodMappingFlat(int year) {
        String[] keys = anchorKeysForYear(year);
        String[] out = new String[96];
        for (int i = 0; i < 48; i++) {
            out[i * 2] = keys[i];
            out[i * 2 + 1] = PERIOD_BACKEND_FIELDS[i];
        }
        return out;
    }

    public static int resolveYear(Integer year) {
        if (year == null || year <= 0) {
            return Year.now().getValue();
        }
        return year;
    }
}
