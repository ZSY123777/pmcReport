package com.pva.bottleneck;

import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** SXSSF 落盘常把 {@code dimension} 留在 {@code A1}，Excel 打开会报内容损坏。 */
final class BnWorksheetDimensionFixer {

    private static final Pattern CELL_R = Pattern.compile("\\br=\"([A-Z]+)(\\d+)\"");
    private static final Pattern DIMENSION = Pattern.compile(
            "<dimension\\s+ref=\"[^\"]*\"\\s*(?:/>|></dimension>)");

    private BnWorksheetDimensionFixer() {
    }

    static byte[] fix(byte[] xml) {
        if (xml == null || xml.length == 0) {
            return xml;
        }
        String s = new String(xml, StandardCharsets.UTF_8);
        if (!s.contains("<dimension") || !s.contains("<c ")) {
            return xml;
        }
        int minCol = Integer.MAX_VALUE;
        int maxCol = 0;
        int minRow = Integer.MAX_VALUE;
        int maxRow = 0;
        // 只在 <sheetData>…</sheetData> 窗口内扫 r="A1"，不要扫整篇（100MB+ sheet 会非常慢）
        int dataStart = s.indexOf("<sheetData");
        int dataEnd = dataStart < 0 ? -1 : s.indexOf("</sheetData>", dataStart);
        if (dataStart < 0 || dataEnd < 0) {
            return xml;
        }
        Matcher m = CELL_R.matcher(s);
        m.region(dataStart, dataEnd);
        while (m.find()) {
            int col = colToIndex(m.group(1));
            int row = Integer.parseInt(m.group(2));
            if (col <= 0 || row <= 0) {
                continue;
            }
            minCol = Math.min(minCol, col);
            maxCol = Math.max(maxCol, col);
            minRow = Math.min(minRow, row);
            maxRow = Math.max(maxRow, row);
        }
        if (maxCol <= 0 || maxRow <= 0) {
            return xml;
        }
        String ref = BnExcelRef.addr(minCol, minRow) + ":" + BnExcelRef.addr(maxCol, maxRow);
        Matcher dm = DIMENSION.matcher(s);
        if (!dm.find()) {
            return xml;
        }
        String replaced = dm.replaceFirst("<dimension ref=\"" + ref + "\"/>");
        if (replaced.equals(s)) {
            return xml;
        }
        return replaced.getBytes(StandardCharsets.UTF_8);
    }

    private static int colToIndex(String letters) {
        int col = 0;
        for (int i = 0; i < letters.length(); i++) {
            col = col * 26 + (letters.charAt(i) - 'A' + 1);
        }
        return col;
    }
}
