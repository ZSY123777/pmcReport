package com.poi.modelprodsales.rollup;

import java.util.Collections;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 叠加后重定位公式中的行引用。
 * <p>
 * 同来源内「项目汇总 ↔ 产销汇总/产销xxxx」：优先用每套建好的 oldRow→newRow；
 * 直接命中失败时按「套序号 + 套内偏移」在目标 Sheet 映射表上兜底。
 */
public final class ModelProdSalesRollupFormulaRewriter {
    private static final Pattern CELL_REF = Pattern.compile(
            "(?:(?:'((?:[^']|'')+)'|([^'!+\\-*/(),:<>=\"\\s]+))!)?(\\$?[A-Za-z]{1,3})(\\$?)(\\d+)");

    private ModelProdSalesRollupFormulaRewriter() {
    }

    public static final class RewriteResult {
        private final String formula;
        private final boolean incomplete;

        public RewriteResult(String formula, boolean incomplete) {
            this.formula = formula;
            this.incomplete = incomplete;
        }

        public String getFormula() {
            return formula;
        }

        public boolean isIncomplete() {
            return incomplete;
        }
    }

    public static RewriteResult rewrite(String formula, String currentSheetName, int sameSheetRowDelta,
                                        Map<String, Map<Integer, Integer>> oldRowToNewRowBySheet) {
        if (formula == null || formula.isEmpty()) {
            return new RewriteResult(formula, false);
        }
        Map<String, Map<Integer, Integer>> maps = oldRowToNewRowBySheet == null
                ? Collections.<String, Map<Integer, Integer>>emptyMap() : oldRowToNewRowBySheet;
        Matcher matcher = CELL_REF.matcher(formula);
        StringBuffer out = new StringBuffer();
        boolean incomplete = false;
        while (matcher.find()) {
            String quotedSheet = matcher.group(1);
            String plainSheet = matcher.group(2);
            String sheetName = quotedSheet != null ? quotedSheet.replace("''", "'") : plainSheet;
            int oldRow = Integer.parseInt(matcher.group(5));
            Integer newRow = resolveNewRow(sheetName, oldRow, currentSheetName, sameSheetRowDelta, maps);
            if (newRow == null) {
                incomplete = true;
                newRow = oldRow;
            }
            String prefix = matcher.group(0).substring(0,
                    matcher.group(0).length() - matcher.group(5).length()).replace("$", "");
            String replacement = prefix + newRow;
            matcher.appendReplacement(out, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(out);
        return new RewriteResult(out.toString(), incomplete);
    }

    private static Integer resolveNewRow(String refSheetName, int oldRow, String currentSheetName,
                                         int sameSheetRowDelta,
                                         Map<String, Map<Integer, Integer>> maps) {
        String targetSheet = refSheetName != null ? refSheetName : currentSheetName;
        Map<Integer, Integer> direct = maps.get(targetSheet);
        if (direct != null && direct.containsKey(oldRow)) {
            return direct.get(oldRow);
        }
        Integer bySuite = mapBySuiteOnSheet(targetSheet, oldRow, maps);
        if (bySuite != null) {
            return bySuite;
        }
        if (refSheetName == null) {
            return oldRow + sameSheetRowDelta;
        }
        return null;
    }

    /**
     * 目标 Sheet 上：旧行属于第 k 套第 o 行时，用「该套起始旧行」的映射 + 偏移还原新行。
     * 用于 map 缺个别行、或行号刚好落在套边界附近的兜底。
     */
    private static Integer mapBySuiteOnSheet(String sheetName, int oldRow,
                                            Map<String, Map<Integer, Integer>> maps) {
        Map<Integer, Integer> map = maps.get(sheetName);
        if (map == null || map.isEmpty()) {
            return null;
        }
        int suiteIdx = ModelProdSalesRollupSuiteSupport.suiteIndexOfRow(sheetName, oldRow);
        int offset = ModelProdSalesRollupSuiteSupport.offsetInSuite(sheetName, oldRow);
        if (suiteIdx < 0 || offset < 0) {
            return null;
        }
        int mapStart = ModelProdSalesRollupSuiteSupport.dataStartRow1(sheetName);
        int mapSuiteSize = ModelProdSalesRollupSuiteSupport.rowsPerSuite(sheetName);
        int oldSuiteStart = mapStart + suiteIdx * mapSuiteSize;
        Integer newSuiteStart = map.get(oldSuiteStart);
        if (newSuiteStart == null) {
            return null;
        }
        return newSuiteStart + offset;
    }
}
