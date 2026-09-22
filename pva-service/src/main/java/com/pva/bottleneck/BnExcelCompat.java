package com.pva.bottleneck;

/**
 * Excel 公式兼容层：用 INDEX/MATCH 替代 XLOOKUP/LET，避免旧版 Excel 出现 #NAME?。
 */
final class BnExcelCompat {

    private BnExcelCompat() {
    }

    static String xlookup(String lookup, String lookupArray, String returnArray, String ifNotFound) {
        return "IFERROR(INDEX(" + returnArray + ",MATCH(" + lookup + "," + lookupArray + ",0))," + ifNotFound + ")";
    }

    static String xlookupOne(String matchArray, String returnArray, String ifNotFound) {
        return "IFERROR(INDEX(" + returnArray + ",MATCH(1," + matchArray + ",0))," + ifNotFound + ")";
    }
}
