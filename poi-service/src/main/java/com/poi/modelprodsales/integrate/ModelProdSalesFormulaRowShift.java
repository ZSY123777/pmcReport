package com.poi.modelprodsales.integrate;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;

import java.util.HashSet;
import java.util.Set;

/**
 * 按行号改公式原文，不走 POI FormulaParser。
 * LET 公式一解析就会打出不认识的函数警告，整表扫一遍就会把日志写成数 GB。
 */
final class ModelProdSalesFormulaRowShift {

    private ModelProdSalesFormulaRowShift() {
    }

    /**
     * 删行之后改引用。{@code newRow0[旧行]} 是新的 0 基行号，被删的行是 -1。
     * 比表还长的行号减去被删掉的行数。区域里还留着行就收成剩下的行，整段都删了才写成 #REF!。
     */
    static String shiftDeleted(String formula, String formulaSheet, String movedSheet,
                                int[] newRow0, int deletedCount) {
        if (formula == null || formula.isEmpty() || newRow0 == null || deletedCount <= 0) {
            return formula;
        }
        return rewrite(formula, formulaSheet, movedSheet, newRow0, deletedCount, false, 0, -1, 0);
    }

    /**
     * 把一套复制到新位置。只平移源区间里的相对行，带 $ 的行号不动。
     */
    static String shiftCopied(String formula, String formulaSheet, String movedSheet,
                               int srcStart0, int srcEnd0, int delta) {
        if (formula == null || formula.isEmpty() || delta == 0 || srcEnd0 < srcStart0) {
            return formula;
        }
        return rewrite(formula, formulaSheet, movedSheet, null, 0, true, srcStart0, srcEnd0, delta);
    }

    /**
     * 在 {@code insertAt0} 处插入 {@code count} 行之后改引用。
     * 只改指向这张表、且行号落在插入点及更下面的引用。不走 FormulaParser。
     */
    static void rewriteInsertedRows(Workbook wb, String movedSheet, int insertAt0, int count) {
        if (wb == null || movedSheet == null || count <= 0 || insertAt0 < 0) {
            return;
        }
        ModelProdSalesExcelFormula.expandSharedFormulas(wb);
        int[] identity = new int[insertAt0];
        for (int i = 0; i < identity.length; i++) {
            identity[i] = i;
        }
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (sheet == null || skipFormulaRewriteSheet(sheet.getSheetName())) {
                continue;
            }
            String formulaSheet = sheet.getSheetName();
            int last = sheet.getLastRowNum();
            for (int r = 0; r <= last; r++) {
                Row row = sheet.getRow(r);
                if (row == null) {
                    continue;
                }
                short n = row.getLastCellNum();
                for (int c = 0; c < n; c++) {
                    Cell cell = row.getCell(c);
                    if (cell == null || cell.getCellType() != CellType.FORMULA) {
                        continue;
                    }
                    String formula;
                    try {
                        formula = ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(cell);
                    } catch (RuntimeException ex) {
                        continue;
                    }
                    if (formula == null || formula.isEmpty()) {
                        continue;
                    }
                    String next = rewrite(formula, formulaSheet, movedSheet, identity, -count, false, 0, -1, 0);
                    if (!formula.equals(next)) {
                        ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(cell, next);
                    }
                }
            }
        }
    }

    static void rewriteDeletedRows(Workbook wb, String movedSheet, int[] newRow0, int deletedCount) {
        rewriteDeletedRows(wb, movedSheet, newRow0, deletedCount, null);
    }

    /** includeSheet 非空时只改这些表。空则沿用原来的跳过公共坑位。 */
    static void rewriteDeletedRows(Workbook wb, String movedSheet, int[] newRow0, int deletedCount,
                                   java.util.function.Predicate<String> includeSheet) {
        if (wb == null || movedSheet == null || newRow0 == null || deletedCount <= 0) {
            return;
        }
        if (includeSheet == null) {
            ModelProdSalesExcelFormula.expandSharedFormulas(wb);
        } else {
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                Sheet sheet = wb.getSheetAt(i);
                if (sheet != null && includeSheet.test(sheet.getSheetName())) {
                    ModelProdSalesExcelFormula.expandSharedFormulas(sheet);
                }
            }
        }
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (sheet == null) {
                continue;
            }
            if (includeSheet != null) {
                if (!includeSheet.test(sheet.getSheetName())) {
                    continue;
                }
            } else if (skipFormulaRewriteSheet(sheet.getSheetName())) {
                continue;
            }
            String formulaSheet = sheet.getSheetName();
            int last = sheet.getLastRowNum();
            for (int r = 0; r <= last; r++) {
                Row row = sheet.getRow(r);
                if (row == null) {
                    continue;
                }
                short n = row.getLastCellNum();
                for (int c = 0; c < n; c++) {
                    Cell cell = row.getCell(c);
                    if (cell == null || cell.getCellType() != CellType.FORMULA) {
                        continue;
                    }
                    String formula = ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(cell);
                    if (formula == null || formula.isEmpty()) {
                        continue;
                    }
                    String next = shiftDeleted(formula, formulaSheet, movedSheet, newRow0, deletedCount);
                    if (!formula.equals(next)) {
                        ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(cell, next);
                    }
                }
            }
        }
    }

    /** 5001 等公共透传：删/插行时整表公式一律不改写。 */
    private static boolean skipFormulaRewriteSheet(String sheetName) {
        return com.poi.modelprodsales.ModelProdSalesConstants.isPublicTailSheet(sheetName)
                || com.poi.modelprodsales.ModelProdSalesConstants.isPublicSheetSlot(sheetName);
    }

    /** 单元格地址里的行号，例如 AB12 → AB3。 */
    static String replaceRow(String a1, int newRow1) {
        if (a1 == null || a1.isEmpty()) {
            return a1;
        }
        int i = 0;
        while (i < a1.length() && !isDigit(a1.charAt(i))) {
            i++;
        }
        if (i >= a1.length()) {
            return a1;
        }
        return a1.substring(0, i) + newRow1;
    }

    private static String rewrite(String formula, String formulaSheet, String movedSheet,
                                   int[] newRow0, int deletedCount, boolean copy,
                                   int srcStart0, int srcEnd0, int delta) {
        StringBuilder out = new StringBuilder(formula.length() + 8);
        int i = 0;
        int n = formula.length();
        boolean changed = false;
        while (i < n) {
            char ch = formula.charAt(i);
            if (ch == '"') {
                int j = skipString(formula, i);
                out.append(formula, i, j);
                i = j;
                continue;
            }
            if (canStart(formula, i)) {
                Ref first = readRef(formula, i);
                if (first != null) {
                    int end = first.end;
                    Ref second = null;
                    if (end < n && formula.charAt(end) == ':') {
                        Ref next = readRef(formula, end + 1);
                        if (next != null && next.sheet == null) {
                            second = next;
                            end = next.end;
                        }
                    }
                    String repl = second == null
                            ? replaceOne(first, formulaSheet, movedSheet, newRow0, deletedCount,
                            copy, srcStart0, srcEnd0, delta)
                            : replaceArea(first, second, formulaSheet, movedSheet, newRow0, deletedCount,
                            copy, srcStart0, srcEnd0, delta);
                    // 识别到合法引用但无需改写（如删分厂时看到的 项目!A51）：必须整段跳过，
                    // 否则后面的 A51 会被当成「本表」引用再扫一遍，变成 项目!#REF!。
                    if (repl != null) {
                        out.append(repl);
                        changed = true;
                    } else {
                        out.append(formula, i, end);
                    }
                    i = end;
                    continue;
                }
            }
            out.append(ch);
            i++;
        }
        return changed ? out.toString() : formula;
    }

    private static String replaceOne(Ref ref, String formulaSheet, String movedSheet,
                                      int[] newRow0, int deletedCount, boolean copy,
                                      int srcStart0, int srcEnd0, int delta) {
        if (!targets(ref.sheet, formulaSheet, movedSheet)) {
            return null;
        }
        int mapped = copy
                ? mapCopied(ref, srcStart0, srcEnd0, delta)
                : mapDeleted(ref.row0, newRow0, deletedCount);
        if (mapped == ref.row0) {
            return null;
        }
        if (mapped < 0) {
            // 保留 项目! 前缀，避免整段引用消失后更难看清
            return (ref.head == null ? "" : ref.head) + "#REF!";
        }
        return ref.head + ref.col + (ref.rowAbs ? "$" : "") + (mapped + 1);
    }

    /**
     * 收集公式里指向 {@code targetSheet} 的行号（0 基）。拆分删「项目」套前用来判断哪些套还被分厂引用。
     */
    static Set<Integer> collectRowsPointingAt(Workbook wb, String targetSheet) {
        return collectRowsPointingAt(wb, targetSheet, null);
    }

    /** includeSheet 非空时只扫这些表上的公式。 */
    static Set<Integer> collectRowsPointingAt(Workbook wb, String targetSheet,
                                              java.util.function.Predicate<String> includeSheet) {
        Set<Integer> rows = new HashSet<Integer>();
        if (wb == null || targetSheet == null || targetSheet.isEmpty()) {
            return rows;
        }
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (sheet == null) {
                continue;
            }
            String formulaSheet = sheet.getSheetName();
            if (includeSheet != null && !includeSheet.test(formulaSheet)) {
                continue;
            }
            if (targetSheet.equalsIgnoreCase(formulaSheet)) {
                continue;
            }
            int last = sheet.getLastRowNum();
            for (int r = 0; r <= last; r++) {
                Row row = sheet.getRow(r);
                if (row == null) {
                    continue;
                }
                short n = row.getLastCellNum();
                for (int c = 0; c < n; c++) {
                    Cell cell = row.getCell(c);
                    if (cell == null || cell.getCellType() != CellType.FORMULA) {
                        continue;
                    }
                    String formula;
                    try {
                        formula = ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(cell);
                    } catch (RuntimeException ex) {
                        continue;
                    }
                    collectRowsFromFormula(formula, formulaSheet, targetSheet, rows);
                }
            }
        }
        return rows;
    }

    static void collectRowsFromFormula(String formula, String formulaSheet, String targetSheet,
                                       Set<Integer> rows) {
        if (formula == null || formula.isEmpty() || rows == null) {
            return;
        }
        int i = 0;
        int n = formula.length();
        while (i < n) {
            char ch = formula.charAt(i);
            if (ch == '"') {
                i = skipString(formula, i);
                continue;
            }
            if (canStart(formula, i)) {
                Ref first = readRef(formula, i);
                if (first != null) {
                    int end = first.end;
                    Ref second = null;
                    if (end < n && formula.charAt(end) == ':') {
                        Ref next = readRef(formula, end + 1);
                        if (next != null && next.sheet == null) {
                            second = next;
                            end = next.end;
                        }
                    }
                    if (targets(first.sheet, formulaSheet, targetSheet)) {
                        if (second == null) {
                            rows.add(Integer.valueOf(first.row0));
                        } else {
                            int a = Math.min(first.row0, second.row0);
                            int b = Math.max(first.row0, second.row0);
                            for (int r = a; r <= b; r++) {
                                rows.add(Integer.valueOf(r));
                            }
                        }
                    }
                    i = end;
                    continue;
                }
            }
            i++;
        }
    }

    private static String replaceArea(Ref first, Ref second, String formulaSheet, String movedSheet,
                                       int[] newRow0, int deletedCount, boolean copy,
                                       int srcStart0, int srcEnd0, int delta) {
        if (!targets(first.sheet, formulaSheet, movedSheet)) {
            return null;
        }
        boolean firstTowardSecond = first.row0 <= second.row0;
        int a = copy
                ? mapCopied(first, srcStart0, srcEnd0, delta)
                : mapAreaEnd(first.row0, second.row0, newRow0, deletedCount, firstTowardSecond);
        int b = copy
                ? mapCopied(second, srcStart0, srcEnd0, delta)
                : mapAreaEnd(second.row0, first.row0, newRow0, deletedCount, !firstTowardSecond);
        if (a == first.row0 && b == second.row0) {
            return null;
        }
        if (a < 0 || b < 0) {
            return "#REF!";
        }
        return first.head + first.col + (first.rowAbs ? "$" : "") + (a + 1)
                + ":" + second.col + (second.rowAbs ? "$" : "") + (b + 1);
    }

    private static int mapCopied(Ref ref, int srcStart0, int srcEnd0, int delta) {
        if (ref.rowAbs || ref.row0 < srcStart0 || ref.row0 > srcEnd0) {
            return ref.row0;
        }
        int mapped = ref.row0 + delta;
        return mapped < 0 ? -1 : mapped;
    }

    private static int mapDeleted(int row0, int[] newRow0, int deletedCount) {
        if (row0 < 0) {
            return row0;
        }
        if (row0 < newRow0.length) {
            return newRow0[row0];
        }
        return row0 - deletedCount;
    }

    /** 端点被删掉时，往区域里面找到还留着的那一行。 */
    private static int mapAreaEnd(int row0, int other, int[] newRow0, int deletedCount, boolean downward) {
        int mapped = mapDeleted(row0, newRow0, deletedCount);
        if (mapped >= 0) {
            return mapped;
        }
        int step = downward ? 1 : -1;
        int r = row0;
        int guard = 0;
        while (r != other && guard++ < 100000) {
            r += step;
            mapped = mapDeleted(r, newRow0, deletedCount);
            if (mapped >= 0) {
                return mapped;
            }
        }
        mapped = mapDeleted(other, newRow0, deletedCount);
        return mapped;
    }

    private static boolean targets(String refSheet, String formulaSheet, String movedSheet) {
        String name = refSheet == null ? formulaSheet : refSheet;
        return name != null && movedSheet != null && name.equalsIgnoreCase(movedSheet);
    }

    private static boolean canStart(String formula, int i) {
        if (i <= 0) {
            return true;
        }
        char prev = formula.charAt(i - 1);
        return !isLetter(prev) && !isDigit(prev) && prev != '_' && prev != '.';
    }

    private static int skipString(String formula, int i) {
        int j = i + 1;
        int n = formula.length();
        while (j < n) {
            if (formula.charAt(j) == '"') {
                if (j + 1 < n && formula.charAt(j + 1) == '"') {
                    j += 2;
                    continue;
                }
                return j + 1;
            }
            j++;
        }
        return n;
    }

    private static Ref readRef(String formula, int i) {
        int n = formula.length();
        int j = i;
        String sheet = null;
        if (j < n && formula.charAt(j) == '\'') {
            int nameStart = j + 1;
            int k = nameStart;
            while (k < n) {
                if (formula.charAt(k) == '\'') {
                    if (k + 1 < n && formula.charAt(k + 1) == '\'') {
                        k += 2;
                        continue;
                    }
                    break;
                }
                k++;
            }
            if (k >= n || formula.charAt(k) != '\'' || k + 1 >= n || formula.charAt(k + 1) != '!') {
                return null;
            }
            sheet = formula.substring(nameStart, k).replace("''", "'");
            j = k + 2;
        } else {
            int k = j;
            while (k < n && isSheetChar(formula.charAt(k))) {
                k++;
            }
            if (k > j && k + 1 < n && formula.charAt(k) == '!' && isRefStart(formula.charAt(k + 1))) {
                sheet = formula.substring(j, k);
                j = k + 1;
            }
        }
        int headEnd = j;
        if (j >= n || !isRefStart(formula.charAt(j))) {
            return null;
        }
        int colStart = j;
        if (formula.charAt(j) == '$') {
            j++;
        }
        int letters = j;
        while (j < n && isLetter(formula.charAt(j))) {
            j++;
        }
        if (j == letters || j - letters > 3) {
            return null;
        }
        boolean rowAbs = false;
        if (j < n && formula.charAt(j) == '$') {
            rowAbs = true;
            j++;
        }
        int digits = j;
        while (j < n && isDigit(formula.charAt(j))) {
            j++;
        }
        if (j == digits || j - digits > 7) {
            return null;
        }
        int row1;
        try {
            row1 = Integer.parseInt(formula.substring(digits, j));
        } catch (NumberFormatException ex) {
            return null;
        }
        if (row1 <= 0) {
            return null;
        }
        Ref ref = new Ref();
        ref.end = j;
        ref.sheet = sheet;
        ref.head = formula.substring(i, headEnd);
        ref.col = formula.substring(colStart, rowAbs ? digits - 1 : digits);
        ref.rowAbs = rowAbs;
        ref.row0 = row1 - 1;
        return ref;
    }

    private static boolean isRefStart(char ch) {
        return ch == '$' || isLetter(ch);
    }

    private static boolean isSheetChar(char ch) {
        return isLetter(ch) || isDigit(ch) || ch == '_' || ch > 127;
    }

    private static boolean isLetter(char ch) {
        return (ch >= 'A' && ch <= 'Z') || (ch >= 'a' && ch <= 'z');
    }

    private static boolean isDigit(char ch) {
        return ch >= '0' && ch <= '9';
    }

    private static final class Ref {
        private int end;
        private String sheet;
        private String head;
        private String col;
        private boolean rowAbs;
        private int row0;
    }
}
