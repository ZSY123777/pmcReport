package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 导出 xlsx 里月列 SUM 区间是否把自身算进去（Excel 循环引用）。 */
final class PpExportCircularRefScan {

    private static final Pattern SUM_RANGE = Pattern.compile(
            "SUM\\(([A-Z]+)(\\d+):([A-Z]+)\\2\\)", Pattern.CASE_INSENSITIVE);

    private PpExportCircularRefScan() {
    }

    static List<String> findSuspiciousFormulas(Workbook wb) {
        List<String> hits = new ArrayList<>();
        for (int s = 0; s < wb.getNumberOfSheets(); s++) {
            Sheet sheet = wb.getSheetAt(s);
            String name = sheet.getSheetName();
            int last = sheet.getLastRowNum();
            for (int r = 0; r <= last; r++) {
                Row row = sheet.getRow(r);
                if (row == null) {
                    continue;
                }
                short cols = row.getLastCellNum();
                for (int c = 0; c < cols; c++) {
                    Cell cell = row.getCell(c);
                    if (cell == null || cell.getCellType() != CellType.FORMULA) {
                        continue;
                    }
                    String f = cell.getCellFormula();
                    if (f == null || f.isEmpty()) {
                        continue;
                    }
                    int row1 = r + 1;
                    int col1 = c + 1;
                    String addr = PpExportTemplateTrim.columnName(col1) + row1;
                    if (f.toUpperCase(Locale.ROOT).contains(addr.toUpperCase(Locale.ROOT))) {
                        hits.add(name + "!" + addr + " -> " + f);
                    }
                    Matcher m = SUM_RANGE.matcher(f.replace(" ", ""));
                    if (m.find()) {
                        int c0 = colIndex(m.group(1));
                        int c1 = colIndex(m.group(3));
                        if (c0 >= 0 && c1 >= 0 && col1 >= Math.min(c0, c1) + 1 && col1 <= Math.max(c0, c1) + 1) {
                            hits.add(name + "!" + addr + " SUM range includes self: " + f);
                        }
                    }
                }
            }
        }
        return hits;
    }

    private static int colIndex(String letters) {
        if (letters == null || letters.isEmpty()) {
            return -1;
        }
        int n = 0;
        for (int i = 0; i < letters.length(); i++) {
            char ch = Character.toUpperCase(letters.charAt(i));
            if (ch < 'A' || ch > 'Z') {
                return -1;
            }
            n = n * 26 + (ch - 'A' + 1);
        }
        return n - 1;
    }
}
