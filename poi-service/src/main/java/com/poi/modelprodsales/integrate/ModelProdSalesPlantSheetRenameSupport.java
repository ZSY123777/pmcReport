package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesPlantConfigSupport;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Name;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCellFormula;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * 产销配置里厂别改过名时，生成结果把旧页签改成新名称，并改公式里的页签引用。
 * 格子里的文字、项目号不改。新旧两张表都在时不动这一对，避免盖掉其中一份。
 */
public final class ModelProdSalesPlantSheetRenameSupport {

    private ModelProdSalesPlantSheetRenameSupport() {
    }

    public static void apply(Workbook wb) {
        apply(wb, ModelProdSalesPlantConfigSupport.formerToCurrent());
    }

    public static void apply(Workbook wb, Map<String, String> formerToCurrent) {
        if (wb == null || formerToCurrent == null || formerToCurrent.isEmpty()) {
            return;
        }
        List<String[]> pairs = new ArrayList<String[]>();
        for (Map.Entry<String, String> e : formerToCurrent.entrySet()) {
            String oldName = e.getKey() == null ? "" : e.getKey().trim();
            String newName = e.getValue() == null ? "" : e.getValue().trim();
            if (oldName.isEmpty() || newName.isEmpty() || oldName.equals(newName)) {
                continue;
            }
            if (wb.getSheet(oldName) != null && wb.getSheet(newName) != null) {
                continue;
            }
            pairs.add(new String[] { oldName, newName });
        }
        if (pairs.isEmpty()) {
            return;
        }
        pairs.sort(new Comparator<String[]>() {
            @Override
            public int compare(String[] a, String[] b) {
                return Integer.compare(b[0].length(), a[0].length());
            }
        });
        for (String[] pair : pairs) {
            if (wb.getSheet(pair[0]) != null && wb.getSheet(pair[1]) == null) {
                renameSheet(wb, pair[0], pair[1]);
            }
        }
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            rewriteSheet(wb.getSheetAt(i), pairs);
        }
        List<? extends Name> names = wb.getAllNames();
        if (names != null) {
            for (Name name : names) {
                if (name == null) {
                    continue;
                }
                String refers;
                try {
                    refers = name.getRefersToFormula();
                } catch (Exception ex) {
                    continue;
                }
                String next = replaceSheetRefs(refers, pairs);
                if (next != null && !next.equals(refers)) {
                    try {
                        name.setRefersToFormula(next);
                    } catch (Exception ex) {
                        // 名称公式写不回去时保留原文
                    }
                }
            }
        }
    }

    /**
     * 新旧两张厂别表都在时不改名、不删表。
     * 公式和名称里还指向旧页签的，改指向新页签。
     */
    public static void retargetWhenBothPresent(Workbook wb) {
        retargetWhenBothPresent(wb, ModelProdSalesPlantConfigSupport.formerToCurrent());
    }

    public static void retargetWhenBothPresent(Workbook wb, Map<String, String> formerToCurrent) {
        if (wb == null || formerToCurrent == null || formerToCurrent.isEmpty()) {
            return;
        }
        List<String[]> pairs = new ArrayList<String[]>();
        for (Map.Entry<String, String> e : formerToCurrent.entrySet()) {
            String oldName = e.getKey() == null ? "" : e.getKey().trim();
            String newName = e.getValue() == null ? "" : e.getValue().trim();
            if (oldName.isEmpty() || newName.isEmpty() || oldName.equals(newName)) {
                continue;
            }
            if (wb.getSheet(oldName) != null && wb.getSheet(newName) != null) {
                pairs.add(new String[] { oldName, newName });
            }
        }
        if (pairs.isEmpty()) {
            return;
        }
        pairs.sort(new Comparator<String[]>() {
            @Override
            public int compare(String[] a, String[] b) {
                return Integer.compare(b[0].length(), a[0].length());
            }
        });
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            rewriteSheet(wb.getSheetAt(i), pairs);
        }
        List<? extends Name> names = wb.getAllNames();
        if (names != null) {
            for (Name name : names) {
                if (name == null) {
                    continue;
                }
                String refers;
                try {
                    refers = name.getRefersToFormula();
                } catch (Exception ex) {
                    continue;
                }
                String next = replaceSheetRefs(refers, pairs);
                if (next != null && !next.equals(refers)) {
                    try {
                        name.setRefersToFormula(next);
                    } catch (Exception ex) {
                        // 名称公式写不回去时保留原文
                    }
                }
            }
        }
    }

    private static void rewriteSheet(Sheet sheet, List<String[]> pairs) {
        if (sheet == null) {
            return;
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
                    formula = formulaText(cell);
                } catch (Exception ex) {
                    continue;
                }
                String next = replaceSheetRefs(formula, pairs);
                if (next == null || next.equals(formula)) {
                    continue;
                }
                try {
                    cell.setCellFormula(next);
                } catch (Exception ex) {
                    writeFormulaText(cell, next);
                }
            }
        }
    }

    /**
     * 安全改页签名：只改 CT 名，并按原文替换公式里的页签引用。
     * 不要用 {@link Workbook#setSheetName}——POI 会整本 FormulaParser，
     * 碰到 LET 局部名 {@code _xlpm.*} 会直接失败。
     */
    public static void renameSheetKeepingFormulas(Workbook wb, String oldName, String newName) {
        if (wb == null || oldName == null || newName == null) {
            return;
        }
        String from = oldName.trim();
        String to = newName.trim();
        if (from.isEmpty() || to.isEmpty() || from.equals(to)) {
            return;
        }
        if (wb.getSheet(from) == null) {
            return;
        }
        if (wb.getSheet(to) != null && wb.getSheetIndex(from) != wb.getSheetIndex(to)) {
            return;
        }
        List<String[]> pairs = new ArrayList<String[]>();
        pairs.add(new String[] { from, to });
        renameSheet(wb, from, to);
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            rewriteSheet(wb.getSheetAt(i), pairs);
        }
        List<? extends Name> names = wb.getAllNames();
        if (names == null) {
            return;
        }
        for (Name name : names) {
            if (name == null) {
                continue;
            }
            String refers;
            try {
                refers = name.getRefersToFormula();
            } catch (Exception ex) {
                continue;
            }
            String next = replaceSheetRefs(refers, pairs);
            if (next != null && !next.equals(refers)) {
                try {
                    name.setRefersToFormula(next);
                } catch (Exception ex) {
                    // 名称公式写不回去时保留原文
                }
            }
        }
    }

    /**
     * 不用 {@link Workbook#setSheetName}。那一步会用 POI 重写全部公式，
     * 中文 LET 的 {@code _xlpm.销} 会被当成命名区域，填充产能时直接失败。
     */
    private static void renameSheet(Workbook wb, String oldName, String newName) {
        if (wb instanceof XSSFWorkbook) {
            XSSFWorkbook xssf = (XSSFWorkbook) wb;
            int idx = xssf.getSheetIndex(oldName);
            if (idx < 0) {
                return;
            }
            xssf.getCTWorkbook().getSheets().getSheetArray(idx).setName(newName);
            return;
        }
        wb.setSheetName(wb.getSheetIndex(oldName), newName);
    }

    private static String formulaText(Cell cell) {
        if (cell instanceof XSSFCell) {
            CTCellFormula stored = ((XSSFCell) cell).getCTCell().getF();
            if (stored != null && stored.getStringValue() != null) {
                return stored.getStringValue();
            }
        }
        return cell.getCellFormula();
    }

    private static void writeFormulaText(Cell cell, String formula) {
        if (!(cell instanceof XSSFCell) || formula == null) {
            return;
        }
        CTCellFormula stored = ((XSSFCell) cell).getCTCell().getF();
        if (stored != null) {
            stored.setStringValue(formula);
        }
    }

    static String replaceSheetRefs(String formula, List<String[]> pairsLongestOldFirst) {
        if (formula == null || formula.isEmpty() || pairsLongestOldFirst == null) {
            return formula;
        }
        String out = formula;
        for (String[] pair : pairsLongestOldFirst) {
            out = replaceOne(out, pair[0], pair[1]);
        }
        return out;
    }

    private static String replaceOne(String formula, String oldName, String newName) {
        String quotedOld = "'" + oldName.replace("'", "''") + "'!";
        String quotedNew = "'" + newName.replace("'", "''") + "'!";
        StringBuilder sb = new StringBuilder(formula.length() + 8);
        int i = 0;
        while (i < formula.length()) {
            if (formula.startsWith(quotedOld, i)) {
                sb.append(quotedNew);
                i += quotedOld.length();
                continue;
            }
            if (isPlainSheetToken(formula, i, oldName)) {
                sb.append(quotedNew);
                i += oldName.length() + 1;
                continue;
            }
            sb.append(formula.charAt(i));
            i++;
        }
        return sb.toString();
    }

    /** 旧名紧挨着 !，且左边不是名字的一部分。带引号的引用不走这里。 */
    private static boolean isPlainSheetToken(String formula, int i, String oldName) {
        if (oldName.indexOf('!') >= 0 || oldName.indexOf('\'') >= 0) {
            return false;
        }
        if (i > 0 && isNameChar(formula.charAt(i - 1))) {
            return false;
        }
        if (!formula.startsWith(oldName, i)) {
            return false;
        }
        int end = i + oldName.length();
        return end < formula.length() && formula.charAt(end) == '!';
    }

    private static boolean isNameChar(char ch) {
        return Character.isLetterOrDigit(ch) || ch == '_' || ch == '.' || ch == '·';
    }
}
