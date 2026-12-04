package com.pva.materialplan;

import java.time.LocalDate;
import java.util.Arrays;

/**
 * 纯逻辑自测：周版本号格式 + 旧版本兼容。
 */
public final class MpVersionNoProbe {

    private MpVersionNoProbe() {
    }

    public static void main(String[] args) {
        check(LocalDate.of(2026, 11, 23), "202611W48");
        check(LocalDate.of(2026, 11, 30), "202611W49");
        // 跨月周（12/3 所在周的周一是 11/30）归到周一所属月
        check(LocalDate.of(2026, 12, 3), "202611W49");
        check(LocalDate.of(2026, 12, 7), "202612W50");

        // 旧格式兼容：本周版本应认得 2026-11-WK49 与 .3
        String cur = MpMaintainService.versionNoOf(LocalDate.of(2026, 11, 30));
        boolean legacyOk = MpMaintainService.isSameWeekVersion("2026-11-WK49", cur)
                && MpMaintainService.isSameWeekVersion("2026-11-WK49.3", cur)
                && !MpMaintainService.isSameWeekVersion("2026-11-WK48", cur);
        System.out.println("legacy compat = " + legacyOk + " (current=" + cur + ")");
        if (!legacyOk) {
            throw new IllegalStateException("旧版本号兼容判断错误");
        }
        System.out.println("OK");
    }

    private static void check(LocalDate date, String expect) {
        String actual = MpMaintainService.versionNoOf(date);
        System.out.println(date + " -> " + actual);
        if (!expect.equals(actual)) {
            throw new IllegalStateException(
                    "版本号错误: " + date + " 期望 " + expect + " 实际 " + actual
                            + "（现有规则：" + Arrays.toString(new String[]{expect}) + "）");
        }
    }
}
