package com.pva.bottleneck;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A1 公式引用平移（不依赖 POI）。 */
final class BnFormulaRefShift {

    private static final Pattern CELL_REF = Pattern.compile(
            "(\\$?)([A-Z]{1,3})(\\$?)(\\d+)", Pattern.CASE_INSENSITIVE);

    private BnFormulaRefShift() {
    }

    static String shift(String formula, int colDelta, int rowDelta) {
        if (formula == null || formula.isEmpty()) {
            return formula;
        }
        Matcher m = CELL_REF.matcher(formula);
        StringBuilder sb = new StringBuilder();
        int last = 0;
        while (m.find()) {
            sb.append(formula, last, m.start());
            String colAbs = m.group(1);
            String colLetters = m.group(2).toUpperCase(Locale.ROOT);
            String rowAbs = m.group(3);
            int rowNum = Integer.parseInt(m.group(4));
            int colNum = colLetterToNum(colLetters);
            if (colAbs.isEmpty() && colDelta != 0) {
                colNum = Math.max(1, colNum + colDelta);
            }
            if (rowAbs.isEmpty() && rowDelta != 0) {
                rowNum = Math.max(1, rowNum + rowDelta);
            }
            sb.append(colAbs).append(BnExcelRef.colLetter(colNum)).append(rowAbs).append(rowNum);
            last = m.end();
        }
        sb.append(formula.substring(last));
        return sb.toString();
    }

    static int colLetterToNum(String letters) {
        int n = 0;
        String up = letters.toUpperCase(Locale.ROOT);
        for (int i = 0; i < up.length(); i++) {
            n = n * 26 + (up.charAt(i) - 'A' + 1);
        }
        return Math.max(n, 1);
    }

    static int[] parseCell(String addr) {
        if (addr == null || addr.isEmpty()) {
            return new int[]{1, 1};
        }
        int i = 0;
        while (i < addr.length() && Character.isLetter(addr.charAt(i))) {
            i++;
        }
        int col = colLetterToNum(addr.substring(0, i));
        int row = Integer.parseInt(addr.substring(i));
        return new int[]{col, row};
    }
}
