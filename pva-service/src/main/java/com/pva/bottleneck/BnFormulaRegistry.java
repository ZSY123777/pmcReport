package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Sheet;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 导出期登记公式；落盘时由 {@link BnZipXlsxFinisher} 直写 worksheet.xml，不经 POI setCellFormula。 */
public final class BnFormulaRegistry {

    public static final class Entry {
        public final int row1;
        public final int col1;
        public final String formula;

        Entry(int row1, int col1, String formula) {
            this.row1 = row1;
            this.col1 = col1;
            this.formula = formula;
        }

        String cellAddr() {
            return BnExcelRef.addr(col1, row1);
        }
    }

    private final Map<Integer, List<Entry>> bySheetIndex = new HashMap<>();

    public void add(Sheet sheet, int row1, int col1, String formula) {
        if (sheet == null || formula == null) {
            return;
        }
        String f = BnExcelFormula.normalize(formula);
        if (f.isEmpty()) {
            return;
        }
        int idx = sheet.getWorkbook().getSheetIndex(sheet);
        bySheetIndex.computeIfAbsent(idx, k -> new ArrayList<>()).add(new Entry(row1, col1, f));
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
        int idx = sheet.getWorkbook().getSheetIndex(sheet);
        for (Entry entry : entriesForSheetIndex(idx)) {
            if (entry.row1 == row1 && entry.col1 == col1) {
                return entry.formula;
            }
        }
        return null;
    }
}
