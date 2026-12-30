package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 导出期登记公式；落盘时由 {@link BnZipXlsxFinisher} 直写 worksheet.xml，不经 POI setCellFormula。 */
public final class BnFormulaRegistry {

    public static final class Entry {
        public final String sheetName;
        public final int row1;
        public final int col1;
        public final String formula;
        /** 单格数组公式 {@code <f t="array">}（对齐参考 xlsm 尾部列）。 */
        public final boolean arrayFormula;

        Entry(String sheetName, int row1, int col1, String formula, boolean arrayFormula) {
            this.sheetName = sheetName == null ? "" : sheetName;
            this.row1 = row1;
            this.col1 = col1;
            this.formula = formula;
            this.arrayFormula = arrayFormula;
        }

        String cellAddr() {
            return BnExcelRef.addr(col1, row1);
        }
    }

    private final Map<Integer, List<Entry>> bySheetIndex = new HashMap<>();
    private final Map<String, List<Entry>> bySheetName = new LinkedHashMap<>();
    private final Map<String, String> formulaByCellKey = new HashMap<>();
    /** 同一次导出内 Sheet 实例稳定，避免每格 getSheetName/getSheetIndex。 */
    private final Map<Sheet, String> sheetNameCache = new IdentityHashMap<>();
    private final Map<Sheet, Integer> sheetIndexCache = new IdentityHashMap<>();

    public void add(Sheet sheet, int row1, int col1, String formula) {
        add(sheet, row1, col1, formula, false);
    }

    public void add(Sheet sheet, int row1, int col1, String formula, boolean arrayFormula) {
        if (sheet == null || formula == null) {
            return;
        }
        String f = BnExcelFormula.normalize(formula);
        if (f.isEmpty()) {
            return;
        }
        String sheetName = sheetNameCache.computeIfAbsent(sheet, Sheet::getSheetName);
        Integer idxObj = sheetIndexCache.get(sheet);
        int idx;
        if (idxObj == null) {
            idx = sheet.getWorkbook().getSheetIndex(sheet);
            sheetIndexCache.put(sheet, idx);
        } else {
            idx = idxObj;
        }
        Entry entry = new Entry(sheetName, row1, col1, f, arrayFormula);
        bySheetName.computeIfAbsent(sheetName, k -> new ArrayList<>(256)).add(entry);
        formulaByCellKey.put(cellKey(sheetName, row1, col1), f);
        bySheetIndex.computeIfAbsent(idx, k -> new ArrayList<>(256)).add(entry);
    }

    /** 落盘前按当前工作簿 sheet 顺序重映射索引（避免 setSheetOrder 后 zip 注入错位）。 */
    public void alignToWorkbook(Workbook wb) {
        if (wb == null) {
            return;
        }
        bySheetIndex.clear();
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            String name = wb.getSheetName(i);
            List<Entry> list = bySheetName.get(name);
            if (list != null && !list.isEmpty()) {
                bySheetIndex.put(i, list);
            }
        }
    }

    private static String cellKey(String sheetName, int row1, int col1) {
        return sheetName + '\t' + row1 + '\t' + col1;
    }

    public List<Entry> entriesForSheetIndex(int sheetIndex) {
        List<Entry> list = bySheetIndex.get(sheetIndex);
        return list == null ? Collections.emptyList() : list;
    }

    public int totalCount() {
        int n = 0;
        for (List<Entry> list : bySheetIndex.values()) {
            n += list.size();
        }
        return n;
    }

    /** 含登记公式的 sheet 索引（0-based），供 zip 后处理跳过无公式 sheet。 */
    public int[] sheetIndexes() {
        return bySheetIndex.keySet().stream().mapToInt(Integer::intValue).sorted().toArray();
    }

    public String formulaAt(Sheet sheet, int row1, int col1) {
        if (sheet == null) {
            return null;
        }
        return formulaByCellKey.get(cellKey(sheet.getSheetName(), row1, col1));
    }

    /** 删除整张 Sheet 的登记公式；用于导出时用用户原件覆盖同名 Sheet。 */
    public void removeSheet(String sheetName) {
        if (sheetName == null || sheetName.isEmpty()) {
            return;
        }
        bySheetName.remove(sheetName);
        for (List<Entry> list : bySheetIndex.values()) {
            list.removeIf(e -> sheetName.equals(e.sheetName));
        }
        bySheetIndex.values().removeIf(List::isEmpty);
        String prefix = sheetName + '\t';
        formulaByCellKey.keySet().removeIf(k -> k.startsWith(prefix));
    }
}
