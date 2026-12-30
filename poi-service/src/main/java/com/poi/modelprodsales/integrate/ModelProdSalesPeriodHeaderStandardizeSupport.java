package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesHeaderNames;
import com.poi.modelprodsales.ModelProdSalesPoiBootstrap;
import com.poi.modelprodsales.ModelProdSalesWorkbookFinish;
import com.poi.modelprodsales.rollup.ModelProdSalesRollupHeaderValidator;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellReference;

import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 把月列表头、周列表头收成标准写法，并按表头名对齐列。
 * 缺列、多列、写法不同都不拦文件。
 */
public final class ModelProdSalesPeriodHeaderStandardizeSupport {

    private static final Pattern CELL_REF = Pattern.compile(
            "(?:(?:'((?:[^']|'')*)'|([^'!+\\-*/(),:<>=\"\\s]+))!)?(\\$?)([A-Za-z]{1,3})(\\$?)(\\d+)");

    private ModelProdSalesPeriodHeaderStandardizeSupport() {
    }

    /** 月列写成 {@code 2026-12}，周列写成 {@code 26/12/1}。对得上的格子改字，对不上的不动。 */
    public static int normalizeWorkbook(Workbook workbook) {
        if (workbook == null) {
            return 0;
        }
        int changed = 0;
        for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
            changed += normalizeSheet(workbook.getSheetAt(i));
        }
        return changed;
    }

    public static byte[] normalizeBytes(byte[] source) throws Exception {
        if (source == null || source.length == 0) {
            return source;
        }
        try (Workbook workbook = ModelProdSalesPoiBootstrap.openWorkbook(source, "月周表头标准化")) {
            if (normalizeWorkbook(workbook) == 0) {
                return source;
            }
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            ModelProdSalesWorkbookFinish.writeValues(workbook, bos);
            return bos.toByteArray();
        }
    }

    /**
     * 汇总前：各来源同名业务表收成同一套列。
     * 列按第一份出现的顺序排，后面文件多出来的月列、周列接在同类后面。
     */
    public static void alignSources(List<Workbook> workbooks) {
        if (workbooks == null || workbooks.isEmpty()) {
            return;
        }
        for (Workbook workbook : workbooks) {
            normalizeWorkbook(workbook);
        }
        Map<String, List<String>> union = new LinkedHashMap<String, List<String>>();
        for (Workbook workbook : workbooks) {
            if (workbook == null) {
                continue;
            }
            for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
                Sheet sheet = workbook.getSheetAt(i);
                if (sheet == null || !participates(sheet.getSheetName())) {
                    continue;
                }
                String key = sheetKey(sheet.getSheetName());
                List<String> headers = readHeaderKeys(sheet);
                if (headers.isEmpty()) {
                    continue;
                }
                List<String> current = union.get(key);
                if (current == null) {
                    union.put(key, new ArrayList<String>(headers));
                    continue;
                }
                mergeUnion(current, headers);
            }
        }
        for (Workbook workbook : workbooks) {
            if (workbook == null) {
                continue;
            }
            Map<String, int[]> maps = new HashMap<String, int[]>();
            List<SheetPlan> plans = new ArrayList<SheetPlan>();
            for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
                Sheet sheet = workbook.getSheetAt(i);
                if (sheet == null || !participates(sheet.getSheetName())) {
                    continue;
                }
                List<String> target = union.get(sheetKey(sheet.getSheetName()));
                if (target == null || target.isEmpty()) {
                    continue;
                }
                SheetPlan plan = planAlign(sheet, target);
                if (plan == null) {
                    continue;
                }
                plans.add(plan);
                maps.put(sheet.getSheetName(), plan.oldToNew);
            }
            for (SheetPlan plan : plans) {
                rewrite(plan, maps);
            }
        }
    }

    public static String canonicalPeriodHeader(String raw) {
        if (raw == null) {
            return "";
        }
        String text = raw.trim();
        if (text.isEmpty()) {
            return "";
        }
        int[] week = ModelProdSalesBundleAlignedLayout.parseWeekLabel(text);
        if (week != null) {
            return ModelProdSalesLayout.weekHeaderText(week[0], week[1], week[2]);
        }
        YearMonth month = ModelProdSalesRollupHeaderValidator.parseMonthHeader(text);
        if (month != null) {
            return ModelProdSalesLayout.monthHeaderText(month.getYear(), month.getMonthValue());
        }
        String canon = ModelProdSalesHeaderNames.canonical(text);
        return canon == null ? text : canon;
    }

    static String headerText(Cell cell) {
        if (cell == null) {
            return "";
        }
        try {
            if (cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
                LocalDate date = cell.getLocalDateTimeCellValue().toLocalDate();
                int day = date.getDayOfMonth();
                if (looksLikeWeekDateCell(cell, day)) {
                    return ModelProdSalesLayout.weekHeaderText(
                            date.getYear(), date.getMonthValue(), weekIndex(day));
                }
                if (day == 1) {
                    return ModelProdSalesLayout.monthHeaderText(date.getYear(), date.getMonthValue());
                }
            }
        } catch (RuntimeException ignored) {
            // 不是日期格就按显示文字读
        }
        String shown = ModelProdSalesCellReader.read(cell, cell.getSheet() == null
                ? null : cell.getSheet().getWorkbook());
        return shown == null ? "" : shown.trim();
    }

    private static boolean looksLikeWeekDateCell(Cell cell, int day) {
        if (day != 1 && day != 8 && day != 15 && day != 22) {
            return false;
        }
        if (day != 1) {
            return true;
        }
        String fmt = "";
        try {
            if (cell.getCellStyle() != null && cell.getCellStyle().getDataFormatString() != null) {
                fmt = cell.getCellStyle().getDataFormatString().toLowerCase();
            }
        } catch (RuntimeException ignored) {
            fmt = "";
        }
        return fmt.indexOf('d') >= 0;
    }

    private static int weekIndex(int day) {
        if (day == 8) {
            return 1;
        }
        if (day == 15) {
            return 2;
        }
        if (day == 22) {
            return 3;
        }
        return 0;
    }

    private static int normalizeSheet(Sheet sheet) {
        if (sheet == null || !participates(sheet.getSheetName())) {
            return 0;
        }
        int changed = 0;
        for (Integer rowIndex : headerRows(sheet)) {
            int r = rowIndex.intValue();
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            short width = row.getLastCellNum();
            for (int c = 0; c < width; c++) {
                Cell cell = row.getCell(c);
                boolean dateCell = cell != null
                        && cell.getCellType() == CellType.NUMERIC
                        && DateUtil.isCellDateFormatted(cell);
                String now = headerText(cell);
                String want = canonicalPeriodHeader(now);
                if (want.isEmpty() || (!dateCell && want.equals(now))) {
                    continue;
                }
                if (cell == null) {
                    cell = row.createCell(c);
                }
                cell.setCellValue(want);
                changed++;
            }
        }
        return changed;
    }

    private static boolean participates(String name) {
        return ModelProdSalesConstants.isProjectSummarySheetName(name)
                || ModelProdSalesConstants.isSummarySheetName(name)
                || ModelProdSalesConstants.isGroupSummarySheetName(name)
                || ModelProdSalesConstants.isPlantOutputSheetName(name)
                || ModelProdSalesConstants.SHEET_PROD_SALES_DATA.equals(name == null ? "" : name.trim());
    }

    private static String sheetKey(String name) {
        if (ModelProdSalesConstants.isProjectSummarySheetName(name)) {
            return ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME;
        }
        if (ModelProdSalesConstants.isSummarySheetName(name)) {
            return ModelProdSalesConstants.SUMMARY_SHEET_NAME;
        }
        return name == null ? "" : name.trim();
    }

    private static int configuredHeaderRow0(String sheetName) {
        if (ModelProdSalesConstants.isProjectSummarySheetName(sheetName)
                || ModelProdSalesConstants.SHEET_PROD_SALES_DATA.equals(
                sheetName == null ? "" : sheetName.trim())) {
            return ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
        }
        if (ModelProdSalesConstants.isSummarySheetName(sheetName)
                || ModelProdSalesConstants.isPlantOutputSheetName(sheetName)
                || ModelProdSalesConstants.isGroupSummarySheetName(sheetName)) {
            return ModelProdSalesLayout.rowHeader() - 1;
        }
        return -1;
    }

    private static boolean looksLikeHeaderRow(Sheet sheet, int row0) {
        Row row = sheet.getRow(row0);
        if (row == null) {
            return false;
        }
        boolean key = false;
        boolean mark = false;
        short last = row.getLastCellNum();
        for (int c = 0; c < last; c++) {
            String text = headerText(row.getCell(c));
            if (ModelProdSalesHeaderNames.same(text, "部门")
                    || ModelProdSalesHeaderNames.same(text, "项目号")) {
                key = true;
            }
            if (ModelProdSalesHeaderNames.same(text, "类别")
                    || ModelProdSalesHeaderNames.same(text, "业务分类")
                    || ModelProdSalesBundleAlignedLayout.parseWeekLabel(text) != null
                    || ModelProdSalesRollupHeaderValidator.parseMonthHeader(text) != null) {
                mark = true;
            }
        }
        return key && mark;
    }

    private static int findHeaderRow0(Sheet sheet) {
        int configured = configuredHeaderRow0(sheet.getSheetName());
        if (configured >= 0 && looksLikeHeaderRow(sheet, configured)) {
            return configured;
        }
        int last = Math.min(sheet.getLastRowNum(), 120);
        int found = -1;
        for (int r = 0; r <= last; r++) {
            if (looksLikeHeaderRow(sheet, r)) {
                found = r;
            }
        }
        return found;
    }

    private static List<String> readHeaderKeys(Sheet sheet) {
        List<String> keys = new ArrayList<String>();
        int header = findHeaderRow0(sheet);
        if (header < 0) {
            return keys;
        }
        Row row = sheet.getRow(header);
        if (row == null) {
            return keys;
        }
        short last = row.getLastCellNum();
        Set<String> seen = new LinkedHashSet<String>();
        for (int c = 0; c < last; c++) {
            String key = canonicalPeriodHeader(headerText(row.getCell(c)));
            if (key.isEmpty() || !seen.add(key)) {
                keys.add("");
                continue;
            }
            keys.add(key);
        }
        while (!keys.isEmpty() && keys.get(keys.size() - 1).isEmpty()) {
            keys.remove(keys.size() - 1);
        }
        return keys;
    }

    private static void mergeUnion(List<String> current, List<String> extra) {
        Set<String> have = new LinkedHashSet<String>();
        for (String key : current) {
            if (key != null && !key.isEmpty()) {
                have.add(key);
            }
        }
        List<String> months = new ArrayList<String>();
        List<String> weeks = new ArrayList<String>();
        List<String> others = new ArrayList<String>();
        for (String key : extra) {
            if (key == null || key.isEmpty() || have.contains(key)) {
                continue;
            }
            have.add(key);
            if (ModelProdSalesRollupHeaderValidator.parseMonthHeader(key) != null) {
                months.add(key);
            } else if (ModelProdSalesBundleAlignedLayout.parseWeekLabel(key) != null) {
                weeks.add(key);
            } else {
                others.add(key);
            }
        }
        insertBefore(current, months, "Total");
        insertAfterWeeks(current, weeks);
        current.addAll(others);
    }

    private static void insertBefore(List<String> current, List<String> add, String marker) {
        if (add.isEmpty()) {
            return;
        }
        int at = indexOf(current, marker);
        if (at < 0) {
            at = firstWeekIndex(current);
        }
        if (at < 0) {
            current.addAll(add);
            return;
        }
        current.addAll(at, add);
    }

    private static void insertAfterWeeks(List<String> current, List<String> weeks) {
        if (weeks.isEmpty()) {
            return;
        }
        int lastWeek = -1;
        for (int i = 0; i < current.size(); i++) {
            if (ModelProdSalesBundleAlignedLayout.parseWeekLabel(current.get(i)) != null) {
                lastWeek = i;
            }
        }
        if (lastWeek < 0) {
            current.addAll(weeks);
            return;
        }
        current.addAll(lastWeek + 1, weeks);
    }

    private static int firstWeekIndex(List<String> current) {
        for (int i = 0; i < current.size(); i++) {
            if (ModelProdSalesBundleAlignedLayout.parseWeekLabel(current.get(i)) != null) {
                return i;
            }
        }
        return -1;
    }

    private static int indexOf(List<String> current, String marker) {
        for (int i = 0; i < current.size(); i++) {
            if (ModelProdSalesHeaderNames.same(current.get(i), marker)) {
                return i;
            }
        }
        return -1;
    }

    private static SheetPlan planAlign(Sheet sheet, List<String> target) {
        List<String> actual = readHeaderKeys(sheet);
        if (actual.isEmpty()) {
            return null;
        }
        if (actual.equals(target)) {
            return null;
        }
        Map<String, Integer> oldByKey = new HashMap<String, Integer>();
        for (int c = 0; c < actual.size(); c++) {
            String key = actual.get(c);
            if (key != null && !key.isEmpty() && !oldByKey.containsKey(key)) {
                oldByKey.put(key, Integer.valueOf(c));
            }
        }
        int[] oldToNew = new int[Math.max(actual.size(), columnCount(sheet))];
        for (int i = 0; i < oldToNew.length; i++) {
            oldToNew[i] = -1;
        }
        List<Integer> order = new ArrayList<Integer>();
        for (int n = 0; n < target.size(); n++) {
            Integer old = oldByKey.get(target.get(n));
            order.add(old == null ? Integer.valueOf(-1) : old);
            if (old != null && old.intValue() >= 0 && old.intValue() < oldToNew.length) {
                oldToNew[old.intValue()] = n;
            }
        }
        SheetPlan plan = new SheetPlan();
        plan.sheet = sheet;
        plan.headerRows = headerRows(sheet);
        plan.order = order;
        plan.titles = target;
        plan.oldToNew = oldToNew;
        return plan;
    }

    private static Set<Integer> headerRows(Sheet sheet) {
        Set<Integer> rows = new LinkedHashSet<Integer>();
        int configured = configuredHeaderRow0(sheet.getSheetName());
        if (configured >= 0 && sheet.getRow(configured) != null) {
            rows.add(Integer.valueOf(configured));
        }
        if (looksLikeHeaderRow(sheet, 0)) {
            rows.add(Integer.valueOf(0));
        }
        int found = findHeaderRow0(sheet);
        if (found >= 0) {
            rows.add(Integer.valueOf(found));
        }
        return rows;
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

    private static void rewrite(SheetPlan plan, Map<String, int[]> maps) {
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
                if (header) {
                    Cell cell = row.createCell(n, CellType.STRING);
                    Snap styleFrom = snapAt(snaps, old);
                    if (styleFrom != null && styleFrom.style != null) {
                        cell.setCellStyle(styleFrom.style);
                    }
                    cell.setCellValue(title == null ? "" : title);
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
            if (old >= 0 && old < widths.length) {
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

    private static String rewriteFormula(String formula, String currentSheet, Map<String, int[]> maps) {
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
            int[] map = maps.get(target);
            if (map == null && ModelProdSalesConstants.isProjectSummarySheetName(target)) {
                map = maps.get(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            }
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

    private static final class SheetPlan {
        private Sheet sheet;
        private Set<Integer> headerRows;
        private List<Integer> order;
        private List<String> titles;
        private int[] oldToNew;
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
