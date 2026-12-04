package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;
import com.poi.modelprodsales.ModelProdSalesHeaderNames;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellReference;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 旧产销表按当前表头配置重排：名字改成现在的，固定列换成现在的顺序。
 * 公式里的列引用跟着改。数字、文本原样搬到新列，不改值，也不改成公式。
 */
public final class ModelProdSalesHeaderLayoutMigrator {

    private static final Pattern CELL_REF = Pattern.compile(
            "(?:(?:'((?:[^']|'')*)'|([^'!+\\-*/(),:<>=\"\\s]+))!)?(\\$?)([A-Za-z]{1,3})(\\$?)(\\d+)");
    private static final Pattern MONTH = Pattern.compile("\\d{4}-\\d{2}");
    private static final Pattern WEEK = Pattern.compile("\\d{1,2}/\\d{1,2}/\\d{1,2}");

    private ModelProdSalesHeaderLayoutMigrator() {
    }

    /** @return 改过的工作表张数 */
    public static int apply(Workbook workbook) {
        return apply(workbook, false);
    }

    /** splitScope 为真时只重排项目、集团汇总、当前配置厂别。 */
    public static int apply(Workbook workbook, boolean splitScope) {
        if (workbook == null) {
            return 0;
        }
        com.poi.bottleneck.BottleneckExcelUtils.removeXssfCalculationChainSafely(workbook);
        List<Plan> plans = new ArrayList<Plan>();
        Map<String, int[]> maps = new HashMap<String, int[]>();
        for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
            Sheet sheet = workbook.getSheetAt(i);
            if (sheet == null || !shouldMigrate(sheet.getSheetName(), splitScope)) {
                continue;
            }
            Plan plan = plan(sheet);
            if (plan == null || !plan.changed) {
                continue;
            }
            plans.add(plan);
            maps.put(sheet.getSheetName(), plan.oldToNew);
        }
        for (Plan plan : plans) {
            rewrite(plan, maps);
        }
        return plans.size();
    }

    /** 按当前表头重排后的工作簿字节。没有需要改的表时，返回原来的字节。 */
    public static byte[] applyBytes(byte[] source) throws Exception {
        return applyBytes(source, false);
    }

    public static byte[] applyBytes(byte[] source, boolean splitScope) throws Exception {
        if (source == null || source.length == 0) {
            return source;
        }
        try (Workbook workbook = com.poi.modelprodsales.ModelProdSalesPoiBootstrap.openWorkbook(source, "表头对齐")) {
            if (apply(workbook, splitScope) == 0) {
                return source;
            }
            // 源文件多半是 xlsm。POI write 会丢掉宏，拆分/汇总再用时 Excel 会报损坏或扩展名不符。
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            com.poi.modelprodsales.ModelProdSalesWorkbookFinish.writeValues(workbook, bos);
            return bos.toByteArray();
        }
    }

    private static boolean shouldMigrate(String name, boolean splitScope) {
        if (splitScope) {
            return ModelProdSalesConstants.isSplitScopeSheet(name);
        }
        return ModelProdSalesConstants.isProjectSummarySheetName(name)
                || ModelProdSalesConstants.isGeneratedOutputSheet(name)
                || ModelProdSalesConstants.isGroupSummarySheetName(name);
    }

    private static Plan plan(Sheet sheet) {
        int headerRow = findHeaderRow(sheet);
        if (headerRow < 0) {
            return null;
        }
        int width = columnCount(sheet);
        String[] oldNames = new String[width];
        Row header = sheet.getRow(headerRow);
        for (int c = 0; c < width; c++) {
            oldNames[c] = text(sheet, headerRow, c);
        }
        boolean groupSheet = ModelProdSalesConstants.isGroupSummarySheetName(sheet.getSheetName());
        boolean plant = plantLayout(sheet.getSheetName(), oldNames);
        // 项目表：fillTemplateHeaders（同 link 跟 master 现名，如大机种），勿用 fill 库原名（仍可能是小机种）
        String[] target = groupSheet
                ? ModelProdSalesHeaderCatalog.groupFixedHeaders()
                : plant
                ? ModelProdSalesHeaderCatalog.plantFixedHeaders()
                : ModelProdSalesHeaderCatalog.fillTemplateHeaders();
        List<Integer> order = new ArrayList<Integer>();
        List<String> titles = new ArrayList<String>();
        boolean[] used = new boolean[width];
        boolean changed = false;
        for (int i = 0; i < target.length; i++) {
            int old = findUnused(oldNames, used, target[i]);
            order.add(Integer.valueOf(old));
            titles.add(target[i]);
            if (old < 0 || old != i || !target[i].equals(oldNames[old])) {
                changed = true;
            }
            if (old >= 0) {
                used[old] = true;
            }
        }
        List<Integer> months = new ArrayList<Integer>();
        List<Integer> weeks = new ArrayList<Integer>();
        int total = -1;
        int remark = -1;
        for (int c = 0; c < width; c++) {
            if (used[c]) {
                continue;
            }
            String name = oldNames[c];
            if (MONTH.matcher(name).matches()) {
                months.add(Integer.valueOf(c));
                used[c] = true;
            } else if (WEEK.matcher(name).matches()) {
                weeks.add(Integer.valueOf(c));
                used[c] = true;
            } else if (ModelProdSalesHeaderNames.same(name, "Total")) {
                total = c;
                used[c] = true;
            } else if (ModelProdSalesHeaderNames.same(name, "备注")) {
                remark = c;
                used[c] = true;
            } else if (plant && ModelProdSalesHeaderNames.same(name, "倍数")) {
                used[c] = true;
                changed = true;
            }
        }
        int cursor = order.size();
        for (Integer col : months) {
            if (col.intValue() != cursor) {
                changed = true;
            }
            order.add(col);
            titles.add(null);
            cursor++;
        }
        if (total >= 0) {
            if (total != cursor) {
                changed = true;
            }
            order.add(Integer.valueOf(total));
            titles.add(null);
            cursor++;
        }
        if (remark >= 0) {
            if (remark != cursor) {
                changed = true;
            }
            order.add(Integer.valueOf(remark));
            titles.add(null);
            cursor++;
        }
        for (Integer col : weeks) {
            if (col.intValue() != cursor) {
                changed = true;
            }
            order.add(col);
            titles.add(null);
            cursor++;
        }
        if (!changed) {
            return null;
        }
        Plan plan = new Plan();
        plan.changed = true;
        plan.sheet = sheet;
        plan.headerRows = headerRows(sheet);
        plan.order = order;
        plan.titles = titles;
        plan.oldToNew = new int[width];
        for (int c = 0; c < width; c++) {
            plan.oldToNew[c] = -1;
        }
        for (int n = 0; n < order.size(); n++) {
            int old = order.get(n).intValue();
            if (old >= 0 && old < width) {
                plan.oldToNew[old] = n;
            }
        }
        return plan;
    }

    private static boolean plantLayout(String sheetName, String[] headers) {
        if (ModelProdSalesConstants.isProjectSummarySheetName(sheetName)) {
            return false;
        }
        if (ModelProdSalesConstants.isPlantOutputSheetName(sheetName)
                || ModelProdSalesConstants.isSummarySheetName(sheetName)
                || ModelProdSalesConstants.isGroupSummarySheetName(sheetName)) {
            return true;
        }
        for (String header : headers) {
            if (ModelProdSalesHeaderNames.same(header, "类别")) {
                return true;
            }
        }
        return false;
    }

    private static int findUnused(String[] oldNames, boolean[] used, String target) {
        for (int c = 0; c < oldNames.length; c++) {
            if (!used[c] && ModelProdSalesHeaderNames.same(target, oldNames[c])) {
                return c;
            }
        }
        return -1;
    }

    private static int findHeaderRow(Sheet sheet) {
        int last = Math.min(sheet.getLastRowNum(), 120);
        int found = -1;
        int best = 0;
        for (int r = 0; r <= last; r++) {
            if (!looksLikeHeader(sheet, r)) {
                continue;
            }
            int score = headerScore(sheet, r);
            if (score >= best) {
                best = score;
                found = r;
            }
        }
        return found;
    }

    private static int headerScore(Sheet sheet, int row) {
        Row line = sheet.getRow(row);
        if (line == null) {
            return 0;
        }
        int score = 0;
        short last = line.getLastCellNum();
        for (int c = 0; c < last; c++) {
            String name = text(sheet, row, c);
            if (ModelProdSalesHeaderNames.same(name, "部门")
                    || ModelProdSalesHeaderNames.same(name, "项目号")
                    || ModelProdSalesHeaderNames.same(name, "类别")
                    || ModelProdSalesHeaderNames.same(name, "倍数")
                    || MONTH.matcher(name).matches()
                    || WEEK.matcher(name).matches()) {
                score++;
            }
        }
        return score;
    }

    private static Set<Integer> headerRows(Sheet sheet) {
        Set<Integer> rows = new HashSet<Integer>();
        int last = Math.min(sheet.getLastRowNum(), 120);
        for (int r = 0; r <= last; r++) {
            if (looksLikeHeader(sheet, r)) {
                rows.add(Integer.valueOf(r));
            }
        }
        return rows;
    }

    private static boolean looksLikeHeader(Sheet sheet, int row) {
        boolean dept = false;
        boolean mark = false;
        Row line = sheet.getRow(row);
        if (line == null) {
            return false;
        }
        short last = line.getLastCellNum();
        for (int c = 0; c < last; c++) {
            String name = text(sheet, row, c);
            if (ModelProdSalesHeaderNames.same(name, "部门")) {
                dept = true;
            }
            if (ModelProdSalesHeaderNames.same(name, "项目号")
                    || ModelProdSalesHeaderNames.same(name, "类别")
                    || ModelProdSalesHeaderNames.same(name, "倍数")) {
                mark = true;
            }
        }
        return dept && mark;
    }

    private static int columnCount(Sheet sheet) {
        int max = 0;
        for (Row row : sheet) {
            if (row != null && row.getLastCellNum() > max) {
                max = row.getLastCellNum();
            }
        }
        return max;
    }

    private static void rewrite(Plan plan, Map<String, int[]> maps) {
        Sheet sheet = plan.sheet;
        List<CellRangeAddress> merges = new ArrayList<CellRangeAddress>();
        for (int i = 0; i < sheet.getNumMergedRegions(); i++) {
            merges.add(sheet.getMergedRegion(i));
        }
        for (int i = sheet.getNumMergedRegions() - 1; i >= 0; i--) {
            sheet.removeMergedRegion(i);
        }
        int oldWidth = plan.oldToNew.length;
        int[] widths = new int[oldWidth];
        boolean[] hidden = new boolean[oldWidth];
        for (int c = 0; c < oldWidth; c++) {
            widths[c] = sheet.getColumnWidth(c);
            hidden[c] = sheet.isColumnHidden(c);
        }
        int newWidth = plan.order.size();
        for (int r = sheet.getFirstRowNum(); r <= sheet.getLastRowNum(); r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            List<Snap> snaps = new ArrayList<Snap>();
            short last = row.getLastCellNum();
            for (int c = 0; c < last; c++) {
                Cell cell = row.getCell(c);
                if (cell == null) {
                    continue;
                }
                snaps.add(Snap.of(cell));
            }
            for (int c = last - 1; c >= 0; c--) {
                Cell cell = row.getCell(c);
                if (cell != null) {
                    row.removeCell(cell);
                }
            }
            boolean header = plan.headerRows.contains(Integer.valueOf(r));
            for (int n = 0; n < newWidth; n++) {
                int old = plan.order.get(n).intValue();
                String title = plan.titles.get(n);
                if (header && title != null) {
                    Cell cell = row.createCell(n, CellType.STRING);
                    Snap styleFrom = snapAt(snaps, old);
                    if (styleFrom != null && styleFrom.style != null) {
                        cell.setCellStyle(styleFrom.style);
                    }
                    cell.setCellValue(title);
                    continue;
                }
                if (old < 0) {
                    continue;
                }
                Snap snap = snapAt(snaps, old);
                if (snap == null) {
                    continue;
                }
                writeSnap(row, n, snap, sheet.getSheetName(), maps);
            }
        }
        for (int n = 0; n < newWidth; n++) {
            int old = plan.order.get(n).intValue();
            if (old >= 0) {
                sheet.setColumnWidth(n, widths[old]);
                sheet.setColumnHidden(n, hidden[old]);
            }
        }
        for (CellRangeAddress region : merges) {
            CellRangeAddress moved = moveMerge(region, plan.oldToNew);
            if (moved != null) {
                sheet.addMergedRegion(moved);
            }
        }
    }

    private static Snap snapAt(List<Snap> snaps, int oldCol) {
        if (oldCol < 0) {
            return null;
        }
        for (Snap snap : snaps) {
            if (snap.col == oldCol) {
                return snap;
            }
        }
        return null;
    }

    private static void writeSnap(Row row, int col, Snap snap, String sheetName, Map<String, int[]> maps) {
        Cell cell;
        if (snap.formula != null) {
            cell = row.createCell(col, CellType.FORMULA);
            String shifted = rewriteFormula(snap.formula, sheetName, maps);
            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(cell, shifted);
        } else if (snap.type == CellType.NUMERIC) {
            cell = row.createCell(col, CellType.NUMERIC);
            cell.setCellValue(snap.number);
        } else if (snap.type == CellType.BOOLEAN) {
            cell = row.createCell(col, CellType.BOOLEAN);
            cell.setCellValue(snap.bool);
        } else if (snap.type == CellType.STRING) {
            cell = row.createCell(col, CellType.STRING);
            cell.setCellValue(snap.text);
        } else if (snap.type == CellType.ERROR) {
            cell = row.createCell(col, CellType.ERROR);
            cell.setCellErrorValue(snap.error);
        } else {
            cell = row.createCell(col, CellType.BLANK);
        }
        if (snap.style != null) {
            cell.setCellStyle(snap.style);
        }
    }

    static String rewriteFormula(String formula, String currentSheet, Map<String, int[]> maps) {
        if (formula == null || formula.isEmpty() || maps == null || maps.isEmpty()) {
            return formula;
        }
        Matcher matcher = CELL_REF.matcher(formula);
        StringBuffer out = new StringBuffer();
        while (matcher.find()) {
            String quoted = matcher.group(1);
            String plain = matcher.group(2);
            String sheetName = quoted != null ? quoted.replace("''", "'") : plain;
            String target = sheetName == null ? currentSheet : sheetName;
            int[] map = mapOf(maps, target);
            int oldCol = CellReference.convertColStringToIndex(matcher.group(4));
            int newCol = oldCol;
            if (map != null && oldCol >= 0 && oldCol < map.length && map[oldCol] >= 0) {
                newCol = map[oldCol];
            }
            String prefix = "";
            if (quoted != null) {
                prefix = "'" + quoted + "'!";
            } else if (plain != null) {
                prefix = plain + "!";
            }
            String replacement = prefix + matcher.group(3) + CellReference.convertNumToColString(newCol)
                    + matcher.group(5) + matcher.group(6);
            matcher.appendReplacement(out, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    private static int[] mapOf(Map<String, int[]> maps, String sheetName) {
        if (sheetName == null) {
            return null;
        }
        int[] map = maps.get(sheetName);
        if (map != null) {
            return map;
        }
        if (ModelProdSalesConstants.isProjectSummarySheetName(sheetName)) {
            return maps.get(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
        }
        return null;
    }

    private static CellRangeAddress moveMerge(CellRangeAddress region, int[] oldToNew) {
        int prev = -1;
        int first = -1;
        int last = -1;
        for (int c = region.getFirstColumn(); c <= region.getLastColumn(); c++) {
            int mapped = c >= 0 && c < oldToNew.length ? oldToNew[c] : -1;
            if (mapped < 0) {
                return null;
            }
            if (prev >= 0 && mapped != prev + 1) {
                return null;
            }
            if (first < 0) {
                first = mapped;
            }
            last = mapped;
            prev = mapped;
        }
        if (first < 0) {
            return null;
        }
        return new CellRangeAddress(region.getFirstRow(), region.getLastRow(), first, last);
    }

    private static String text(Sheet sheet, int row, int col) {
        String value = ModelProdSalesCellReader.read(sheet, row, col);
        return value == null ? "" : value.trim();
    }

    private static final class Plan {
        private Sheet sheet;
        private Set<Integer> headerRows;
        private List<Integer> order;
        private List<String> titles;
        private int[] oldToNew;
        private boolean changed;
    }

    private static final class Snap {
        private final int col;
        private final CellType type;
        private final CellStyle style;
        private final double number;
        private final String text;
        private final String formula;
        private final boolean bool;
        private final byte error;

        private Snap(int col, CellType type, CellStyle style, double number, String text,
                     String formula, boolean bool, byte error) {
            this.col = col;
            this.type = type;
            this.style = style;
            this.number = number;
            this.text = text;
            this.formula = formula;
            this.bool = bool;
            this.error = error;
        }

        private static Snap of(Cell cell) {
            CellType type = cell.getCellType();
            String formula = null;
            double number = 0d;
            String text = "";
            boolean bool = false;
            byte error = 0;
            if (type == CellType.FORMULA) {
                formula = ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(cell);
            } else if (type == CellType.NUMERIC) {
                number = cell.getNumericCellValue();
            } else if (type == CellType.STRING) {
                text = cell.getStringCellValue();
            } else if (type == CellType.BOOLEAN) {
                bool = cell.getBooleanCellValue();
            } else if (type == CellType.ERROR) {
                error = cell.getErrorCellValue();
            }
            return new Snap(cell.getColumnIndex(), type, cell.getCellStyle(), number, text, formula, bool, error);
        }
    }
}
