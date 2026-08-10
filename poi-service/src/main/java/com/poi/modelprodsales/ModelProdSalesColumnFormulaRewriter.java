package com.poi.modelprodsales;

import org.apache.poi.ss.util.CellReference;

import java.util.Collections;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 滚动下月时按「旧列 → 新列」重写公式中的列字母；行号不变。
 * <p>
 * 支持同表与跨表引用（含 {@code '项目汇总'!$AY$13}）。
 */
public final class ModelProdSalesColumnFormulaRewriter {
    private static final Pattern CELL_REF = Pattern.compile(
            "(?:(?:'((?:[^']|'')+)'|([^'!+\\-*/(),:<>=\"\\s]+))!)?(\\$?)([A-Za-z]{1,3})(\\$?)(\\d+)");

    private ModelProdSalesColumnFormulaRewriter() {
    }

    public static String rewrite(String formula, String currentSheetName,
                                 Map<String, Map<Integer, Integer>> oldColToNewColBySheet) {
        if (formula == null || formula.isEmpty()) {
            return formula;
        }
        Map<String, Map<Integer, Integer>> maps = oldColToNewColBySheet == null
                ? Collections.<String, Map<Integer, Integer>>emptyMap()
                : oldColToNewColBySheet;
        Matcher matcher = CELL_REF.matcher(formula);
        StringBuffer out = new StringBuffer();
        while (matcher.find()) {
            String quotedSheet = matcher.group(1);
            String plainSheet = matcher.group(2);
            String sheetName = quotedSheet != null ? quotedSheet.replace("''", "'") : plainSheet;
            String targetSheet = sheetName != null ? sheetName : currentSheetName;
            String colAbs = matcher.group(3) == null ? "" : matcher.group(3);
            String colLetters = matcher.group(4);
            String rowAbs = matcher.group(5) == null ? "" : matcher.group(5);
            String rowDigits = matcher.group(6);
            int oldCol0 = CellReference.convertColStringToIndex(colLetters.toUpperCase());
            Integer newCol0 = resolveNewCol(targetSheet, oldCol0, maps);
            String newLetters = newCol0 == null
                    ? colLetters
                    : CellReference.convertNumToColString(newCol0);
            if (colLetters.equals(colLetters.toUpperCase())) {
                newLetters = newLetters.toUpperCase();
            }
            String sheetPrefix;
            if (quotedSheet != null) {
                sheetPrefix = "'" + quotedSheet + "'!";
            } else if (plainSheet != null) {
                sheetPrefix = plainSheet + "!";
            } else {
                sheetPrefix = "";
            }
            String replacement = sheetPrefix + colAbs + newLetters + rowAbs + rowDigits;
            matcher.appendReplacement(out, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    private static Integer resolveNewCol(String sheetName, int oldCol0,
                                         Map<String, Map<Integer, Integer>> maps) {
        if (sheetName == null) {
            return null;
        }
        Map<Integer, Integer> map = maps.get(sheetName);
        if (map == null) {
            return null;
        }
        return map.get(oldCol0);
    }
}
