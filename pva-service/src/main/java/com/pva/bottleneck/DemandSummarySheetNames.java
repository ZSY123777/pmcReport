package com.pva.bottleneck;

/**
 * RD 需求汇总相关 Sheet 名（workbook.xml 里 &amp; 与 POI 读出的 & 需统一）。
 */
public final class DemandSummarySheetNames {

    private DemandSummarySheetNames() {
    }

    public static String normalize(String sheetName) {
        if (sheetName == null) {
            return "";
        }
        return sheetName.replace("&amp;", "&").trim();
    }

    public static boolean isBomDemandDp(String sheetName) {
        return DemandSummaryLayout.UPLOAD_SHEET_RD_BOM.equals(normalize(sheetName));
    }
}