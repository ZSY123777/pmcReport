package com.pva.bottleneck;

import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 导出 workbook 默认手动计算、打开时不全表重算（公式与结果逻辑不变，用户 F9 仍可重算）。
 */
final class BnWorkbookCalcPrPatcher {

    private static final Pattern CALC_PR = Pattern.compile("<calcPr\\b[^>]*/>");
    private static final String MANUAL_CALC_PR =
            "<calcPr calcMode=\"manual\" fullCalcOnLoad=\"0\" forceFullCalc=\"0\"/>";

    private BnWorkbookCalcPrPatcher() {
    }

    static byte[] patch(byte[] xml) {
        if (xml == null || xml.length == 0) {
            return xml;
        }
        String s = new String(xml, StandardCharsets.UTF_8);
        if (!s.contains("<workbook")) {
            return xml;
        }
        Matcher m = CALC_PR.matcher(s);
        String out;
        if (m.find()) {
            out = m.replaceFirst(MANUAL_CALC_PR);
        } else {
            int ins = s.indexOf("<sheets>");
            if (ins < 0) {
                return xml;
            }
            out = s.substring(0, ins) + MANUAL_CALC_PR + s.substring(ins);
        }
        return out.equals(s) ? xml : out.getBytes(StandardCharsets.UTF_8);
    }
}
