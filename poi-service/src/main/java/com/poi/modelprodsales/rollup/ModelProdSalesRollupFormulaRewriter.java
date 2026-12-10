package com.poi.modelprodsales.rollup;

import com.poi.modelprodsales.ModelProdSalesConstants;

import java.util.Collections;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 叠加后重定位公式中的行引用。
 * <p>
 * 同来源内「项目 ↔ 汇总/产销xxxx」：优先用每套建好的 oldRow→newRow；
 * 直接命中失败时按「套序号 + 套内偏移」在目标 Sheet 映射表上兜底。
 * 源公式若仍写「项目汇总」，一并改成「项目」。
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
        // '项目'!AB40:AM40 的冒号后面不再写表名。末格仍按起始格那张表换行，
        // 不能用当前分厂的行偏移，否则第二个人叠进来后周区域会指错行。
        String rangeSheet = null;
        while (matcher.find()) {
            String quotedSheet = matcher.group(1);
            String plainSheet = matcher.group(2);
            String sheetName = quotedSheet != null ? quotedSheet.replace("''", "'") : plainSheet;
            boolean rangeTail = sheetName == null
                    && matcher.start() > 0
                    && formula.charAt(matcher.start() - 1) == ':';
            String mapSheet = rangeTail ? rangeSheet : sheetName;
            int oldRow = Integer.parseInt(matcher.group(5));
            Integer newRow = resolveNewRow(mapSheet, oldRow, currentSheetName, sameSheetRowDelta, maps);
            if (newRow == null) {
                incomplete = true;
                newRow = oldRow;
            }
            String colPart = matcher.group(3).replace("$", "") + matcher.group(4).replace("$", "");
            String sheetPrefix = sheetPrefixForOutput(quotedSheet, plainSheet, sheetName);
            String replacement = sheetPrefix + colPart + newRow;
            matcher.appendReplacement(out, Matcher.quoteReplacement(replacement));
            if (sheetName != null) {
                rangeSheet = sheetName;
            } else if (!rangeTail) {
                rangeSheet = null;
            }
        }
        matcher.appendTail(out);
        return new RewriteResult(out.toString(), incomplete);
    }

    /** 输出 Sheet 前缀；「项目汇总」统一为「项目」。 */
    private static String sheetPrefixForOutput(String quotedSheet, String plainSheet, String sheetName) {
        if (sheetName == null) {
            return "";
        }
        String outName = ModelProdSalesConstants.isProjectSummarySheetName(sheetName)
                ? ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME
                : sheetName;
        if (quotedSheet != null || ModelProdSalesConstants.isProjectSummarySheetName(sheetName)
                || !isSimpleSheetIdent(outName)) {
            return "'" + outName.replace("'", "''") + "'!";
        }
        if (plainSheet != null) {
            return outName + "!";
        }
        return "";
    }

    /** Excel 可不加引号的表名：ASCII 字母或下划线开头。数字厂号、中文厂名必须加引号。 */
    private static boolean isSimpleSheetIdent(String name) {
        if (name == null || name.isEmpty()) {
            return false;
        }
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            boolean ok = (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || c == '_'
                    || (i > 0 && ((c >= '0' && c <= '9') || c == '.'));
            if (!ok) {
                return false;
            }
        }
        return true;
    }

    private static Integer resolveNewRow(String refSheetName, int oldRow, String currentSheetName,
                                         int sameSheetRowDelta,
                                         Map<String, Map<Integer, Integer>> maps) {
        String targetSheet = refSheetName != null ? refSheetName : currentSheetName;
        Map<Integer, Integer> direct = rowMapForSheet(targetSheet, maps);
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

    private static Map<Integer, Integer> rowMapForSheet(String sheetName,
                                                        Map<String, Map<Integer, Integer>> maps) {
        if (sheetName == null || maps == null) {
            return null;
        }
        Map<Integer, Integer> direct = maps.get(sheetName);
        if (direct != null) {
            return direct;
        }
        if (ModelProdSalesConstants.isProjectSummarySheetName(sheetName)) {
            Map<Integer, Integer> modern = maps.get(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            if (modern != null) {
                return modern;
            }
            return maps.get(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME_LEGACY);
        }
        return null;
    }

    /**
     * 目标 Sheet 上：旧行属于第 k 套第 o 行时，用「该套起始旧行」的映射 + 偏移还原新行。
     * 用于 map 缺个别行、或行号刚好落在套边界附近的兜底。
     */
    private static Integer mapBySuiteOnSheet(String sheetName, int oldRow,
                                            Map<String, Map<Integer, Integer>> maps) {
        Map<Integer, Integer> map = rowMapForSheet(sheetName, maps);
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
