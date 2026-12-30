package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesExcelUtils;
import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;
import com.poi.modelprodsales.ModelProdSalesHeaderNames;
import com.poi.modelprodsales.ModelProdSalesPoiBootstrap;
import com.poi.modelprodsales.ModelProdSalesRefreshMacroInject;
import com.poi.modelprodsales.ModelProdSalesWorkbookFinish;
import com.poi.modelprodsales.ModelProdSalesYearWindowSupport;
import com.poi.modelprodsales.rollup.ModelProdSalesRollupHeaderValidator;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCell;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCellFormula;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.STCellFormulaType;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * 页面改年度：按产销配置年窗重排列。
 * 格子原来是数的仍写数，原来是公式的按新列改引用。对不上的列不猜。
 * 改列前先把已经报错的格子写成数值。改列时公式一旦变成 #REF! 也先写成原来的计算结果，再继续后面的格子。
 * 不用 IFERROR 把报错收成 0 或 0%。
 * 写出后注入当前刷新宏，最后把公式计算设成自动。
 * 不改表头对齐、生成产销这些旧入口。
 */
public final class ModelProdSalesYearChangeSupport {

    static final int SCAN_COL_CAP = 256;
    static final int SCAN_ROW_CAP = 5000;

    private static final Pattern CELL_REF = Pattern.compile(
            "(?:(?:'((?:[^']|'')*)'|([^'!+\\-*/(),:<>=\"\\s]+))!)?(\\$?)([A-Za-z]{1,3})(\\$?)(\\d+)");
    private static final Pattern SHEET_REF = Pattern.compile(
            "(?:'((?:[^']|'')*)'|([^'!+\\-*/(),:<>=\"\\s]+))!");
    private static final Pattern COPY_SUFFIX = Pattern.compile("^(.*) \\(\\d+\\)$");

    private ModelProdSalesYearChangeSupport() {
    }

    public static Named apply(byte[] source, String originalName) throws Exception {
        if (source == null || source.length == 0) {
            throw new IllegalArgumentException("请选择 Excel");
        }
        String downloadName = downloadName(originalName);
        byte[] written;
        try (Workbook workbook = ModelProdSalesPoiBootstrap.openWorkbook(source, "改年度")) {
            apply(workbook);
            workbook.setForceFormulaRecalculation(true);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            ModelProdSalesWorkbookFinish.writeValues(workbook, bos);
            written = bos.toByteArray();
        }
        ModelProdSalesRefreshMacroInject.Named injected =
                ModelProdSalesRefreshMacroInject.named(written, downloadName);
        return new Named(markCalcAutomatic(injected.bytes), injected.fileName);
    }

    public static int apply(Workbook workbook) {
        if (workbook == null) {
            return 0;
        }
        com.poi.bottleneck.BottleneckExcelUtils.removeXssfCalculationChainSafely(workbook);
        prepareSheets(workbook);
        flattenSpecialFormulas(workbook);
        convertExistingErrors(workbook);
        ModelProdSalesYearWindowSupport.Snapshot snap = yearWindow();
        List<Plan> plans = new ArrayList<Plan>();
        Map<String, int[]> maps = new HashMap<String, int[]>();
        for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
            Sheet sheet = workbook.getSheetAt(i);
            if (sheet == null || !shouldChange(sheet.getSheetName())) {
                continue;
            }
            Plan plan = plan(sheet, snap);
            if (plan == null) {
                throw new IllegalArgumentException("「" + sheet.getSheetName() + "」找不到表头，没有按年窗改列");
            }
            plans.add(plan);
            maps.put(sheet.getSheetName(), plan.oldToNew);
        }
        if (plans.isEmpty()) {
            throw new IllegalArgumentException("这份表里没有可改年度的项目表、分厂表或集团汇总");
        }
        for (Plan plan : plans) {
            rewrite(plan, maps);
            fillBlankTotals(plan);
            convertBrokenToValues(plan);
            assertYearWindow(plan, snap);
        }
        return plans.size();
    }

    static String downloadName(String originalName) {
        String raw = originalName == null ? "" : originalName.trim();
        int slash = Math.max(raw.lastIndexOf('/'), raw.lastIndexOf('\\'));
        if (slash >= 0 && slash + 1 < raw.length()) {
            raw = raw.substring(slash + 1);
        }
        String base = raw.replaceAll("(?i)\\.(xlsx|xlsm)$", "");
        if (base.isEmpty()) {
            base = "产销";
        }
        return base + "_改年度.xlsm";
    }

    /** 注入宏之后最后一步：公式计算设成自动，打开时全量重算。 */
    static byte[] markCalcAutomatic(byte[] workbook) throws Exception {
        if (workbook == null || workbook.length < 4) {
            return workbook;
        }
        Map<String, byte[]> entries = new LinkedHashMap<String, byte[]>();
        ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(workbook));
        try {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (entry.isDirectory()) {
                    continue;
                }
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = zis.read(buf)) >= 0) {
                    if (n > 0) {
                        bos.write(buf, 0, n);
                    }
                }
                entries.put(entry.getName(), bos.toByteArray());
            }
        } finally {
            zis.close();
        }
        byte[] xmlBytes = entries.get("xl/workbook.xml");
        if (xmlBytes == null) {
            return workbook;
        }
        String xml = markCalcAutomaticXml(new String(xmlBytes, StandardCharsets.UTF_8));
        entries.put("xl/workbook.xml", xml.getBytes(StandardCharsets.UTF_8));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ZipOutputStream zos = new ZipOutputStream(out);
        try {
            for (Map.Entry<String, byte[]> item : entries.entrySet()) {
                zos.putNextEntry(new ZipEntry(item.getKey()));
                if (item.getValue() != null) {
                    zos.write(item.getValue());
                }
                zos.closeEntry();
            }
        } finally {
            zos.close();
        }
        return out.toByteArray();
    }

    static String markCalcAutomaticXml(String xml) {
        if (xml == null || xml.isEmpty()) {
            return xml;
        }
        Pattern calc = Pattern.compile("(?s)<calcPr\\b[^>]*/>|<calcPr\\b[^>]*>.*?</calcPr>");
        Matcher matcher = calc.matcher(xml);
        String tag = "<calcPr calcMode=\"auto\" fullCalcOnLoad=\"1\"/>";
        if (matcher.find()) {
            return matcher.replaceFirst(Matcher.quoteReplacement(tag));
        }
        int close = xml.lastIndexOf("</workbook>");
        if (close < 0) {
            return xml;
        }
        return xml.substring(0, close) + tag + xml.substring(close);
    }

    private static ModelProdSalesYearWindowSupport.Snapshot yearWindow() {
        ModelProdSalesYearWindowSupport support = ModelProdSalesYearWindowSupport.tryGet();
        return support == null ? ModelProdSalesYearWindowSupport.defaults() : support.current();
    }

    private static void prepareSheets(Workbook workbook) {
        restoreOldNames(workbook);
        dropLeftovers(workbook);
        rewriteWorkbookSheetRefs(workbook);
    }

    private static void restoreOldNames(Workbook workbook) {
        List<String> names = sheetNames(workbook);
        for (String name : names) {
            if (name == null || !name.startsWith("旧_")) {
                continue;
            }
            String original = name.substring(2);
            if (original.isEmpty() || workbook.getSheet(original) != null) {
                continue;
            }
            int index = workbook.getSheetIndex(name);
            if (index >= 0) {
                workbook.setSheetName(index, original);
            }
        }
    }

    private static void dropLeftovers(Workbook workbook) {
        List<String> names = sheetNames(workbook);
        for (String name : names) {
            if (name == null) {
                continue;
            }
            boolean leftover = name.startsWith("旧_") || name.endsWith("_新年度");
            Matcher copy = COPY_SUFFIX.matcher(name);
            if (copy.matches() && workbook.getSheet(copy.group(1)) != null) {
                leftover = true;
            }
            if (!leftover) {
                continue;
            }
            int index = workbook.getSheetIndex(name);
            if (index >= 0 && workbook.getNumberOfSheets() > 1) {
                workbook.removeSheetAt(index);
            }
        }
    }

    private static List<String> sheetNames(Workbook workbook) {
        List<String> names = new ArrayList<String>();
        for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
            names.add(workbook.getSheetName(i));
        }
        return names;
    }

    private static void rewriteWorkbookSheetRefs(Workbook workbook) {
        for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
            Sheet sheet = workbook.getSheetAt(i);
            if (sheet == null) {
                continue;
            }
            for (Row row : sheet) {
                if (row == null) {
                    continue;
                }
                short last = row.getLastCellNum();
                for (int c = 0; c < last; c++) {
                    Cell cell = row.getCell(c);
                    if (cell == null || cell.getCellType() != CellType.FORMULA) {
                        continue;
                    }
                    String formula = ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(cell);
                    String next = rewriteSheetNames(formula);
                    if (next != null && !next.equals(formula)) {
                        ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(cell, next);
                    }
                }
            }
        }
    }

    static boolean shouldChange(String name) {
        if (name == null || name.trim().isEmpty()) {
            return false;
        }
        String trimmed = name.trim();
        if (trimmed.startsWith("旧_")
                || trimmed.endsWith("_新年度")
                || ModelProdSalesConstants.isPublicTailSheet(trimmed)
                || ModelProdSalesConstants.isPublicSheetSlot(trimmed)
                || ModelProdSalesConstants.SHEET_PROD_SALES_DATA.equals(trimmed)) {
            return false;
        }
        return ModelProdSalesConstants.isProjectSummarySheetName(trimmed)
                || ModelProdSalesConstants.isGroupSummarySheetName(trimmed)
                || ModelProdSalesConstants.isSummarySheetName(trimmed)
                || ModelProdSalesConstants.isActivePlantSheetName(trimmed)
                || ModelProdSalesConstants.isPlantOutputSheetName(trimmed);
    }

    private static Plan plan(Sheet sheet, ModelProdSalesYearWindowSupport.Snapshot snap) {
        int headerRow = findHeaderRow(sheet);
        if (headerRow < 0) {
            return null;
        }
        int width = columnCount(sheet, headerRow);
        if (width <= 0) {
            return null;
        }
        String[] oldNames = new String[width];
        String[] oldKeys = new String[width];
        for (int c = 0; c < width; c++) {
            oldNames[c] = headerName(sheet, headerRow, c);
            oldKeys[c] = headerKey(oldNames[c]);
        }
        boolean project = ModelProdSalesConstants.isProjectSummarySheetName(sheet.getSheetName());
        boolean groupSheet = ModelProdSalesConstants.isGroupSummarySheetName(sheet.getSheetName());
        String[] fixed = groupSheet
                ? ModelProdSalesHeaderCatalog.groupFixedHeaders()
                : project
                ? ModelProdSalesHeaderCatalog.fillTemplateHeaders()
                : ModelProdSalesHeaderCatalog.plantFixedHeaders();
        List<Integer> years = project
                ? new ArrayList<Integer>(snap.projectYears)
                : new ArrayList<Integer>(snap.plantYears);
        boolean hasWeeks = project || sheetHasWeeks(oldKeys);
        boolean plantLike = !project;
        List<String> titles = new ArrayList<String>();
        List<Integer> order = new ArrayList<Integer>();
        boolean[] used = new boolean[width];
        for (int i = 0; i < fixed.length; i++) {
            int old = findUnusedName(oldNames, used, fixed[i]);
            order.add(Integer.valueOf(old));
            titles.add(fixed[i]);
            if (old >= 0) {
                used[old] = true;
            }
        }
        if (plantLike) {
            for (Integer year : years) {
                for (int month = 1; month <= ModelProdSalesLayout.MONTHS_PER_YEAR; month++) {
                    String title = ModelProdSalesLayout.monthHeaderText(year.intValue(), month);
                    int old = findUnusedKey(oldKeys, used, title);
                    order.add(Integer.valueOf(old));
                    titles.add(title);
                    if (old >= 0) {
                        used[old] = true;
                    }
                }
            }
            int totalOld = findUnusedName(oldNames, used, "Total");
            order.add(Integer.valueOf(totalOld));
            titles.add("Total");
            if (totalOld >= 0) {
                used[totalOld] = true;
            }
            int remarkOld = findUnusedName(oldNames, used, "备注");
            order.add(Integer.valueOf(remarkOld));
            titles.add("备注");
            if (remarkOld >= 0) {
                used[remarkOld] = true;
            }
        }
        if (hasWeeks) {
            for (Integer year : years) {
                for (int month = 1; month <= ModelProdSalesLayout.MONTHS_PER_YEAR; month++) {
                    for (int week = 0; week < ModelProdSalesLayout.WEEKS_PER_MONTH; week++) {
                        String title = ModelProdSalesLayout.weekHeaderText(year.intValue(), month, week);
                        int old = findUnusedKey(oldKeys, used, title);
                        order.add(Integer.valueOf(old));
                        titles.add(title);
                        if (old >= 0) {
                            used[old] = true;
                        }
                    }
                }
            }
        }
        for (int c = 0; c < width; c++) {
            if (used[c] || isPeriodKey(oldKeys[c])) {
                continue;
            }
            if (!project && ModelProdSalesHeaderNames.same(oldNames[c], "倍数")) {
                used[c] = true;
                continue;
            }
            if (project && (ModelProdSalesHeaderNames.same(oldNames[c], "Total")
                    || ModelProdSalesHeaderNames.same(oldNames[c], "备注"))) {
                used[c] = true;
                continue;
            }
            if (oldNames[c] == null || oldNames[c].isEmpty()) {
                continue;
            }
            order.add(Integer.valueOf(c));
            titles.add(oldNames[c]);
            used[c] = true;
        }
        Plan plan = new Plan();
        plan.sheet = sheet;
        plan.headerRow = headerRow;
        plan.lastRow = lastDataRow(sheet, headerRow, oldNames);
        plan.headerRows = headerRows(sheet, headerRow);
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
        plan.monthCols = new ArrayList<Integer>();
        plan.weekColsByMonth = new LinkedHashMap<String, int[]>();
        plan.totalCol = -1;
        plan.fillWeekMonthSum = plantLike
                && !groupSheet
                && !ModelProdSalesConstants.isSummarySheetName(sheet.getSheetName());
        for (int n = 0; n < titles.size(); n++) {
            String title = titles.get(n);
            YearMonth month = ModelProdSalesRollupHeaderValidator.parseMonthHeader(title);
            if (month != null) {
                plan.monthCols.add(Integer.valueOf(n));
                continue;
            }
            int[] week = ModelProdSalesBundleAlignedLayout.parseWeekLabel(title);
            if (week != null) {
                String monthKey = ModelProdSalesLayout.monthHeaderText(week[0], week[1]);
                int[] cols = plan.weekColsByMonth.get(monthKey);
                if (cols == null) {
                    cols = new int[] {-1, -1, -1, -1};
                    plan.weekColsByMonth.put(monthKey, cols);
                }
                if (week[2] >= 0 && week[2] < cols.length) {
                    cols[week[2]] = n;
                }
                continue;
            }
            if (ModelProdSalesHeaderNames.same(title, "Total")) {
                plan.totalCol = n;
            }
        }
        return plan;
    }

    private static boolean sheetHasWeeks(String[] keys) {
        for (String key : keys) {
            if (ModelProdSalesBundleAlignedLayout.parseWeekLabel(key) != null) {
                return true;
            }
        }
        return false;
    }

    private static boolean isPeriodKey(String key) {
        return ModelProdSalesRollupHeaderValidator.parseMonthHeader(key) != null
                || ModelProdSalesBundleAlignedLayout.parseWeekLabel(key) != null;
    }

    private static int findUnusedName(String[] names, boolean[] used, String target) {
        for (int c = 0; c < names.length; c++) {
            if (!used[c] && ModelProdSalesHeaderNames.same(target, names[c])) {
                return c;
            }
        }
        return -1;
    }

    private static int findUnusedKey(String[] keys, boolean[] used, String target) {
        String want = headerKey(target);
        for (int c = 0; c < keys.length; c++) {
            if (!used[c] && want.equals(keys[c])) {
                return c;
            }
        }
        return -1;
    }

    private static String headerName(Sheet sheet, int row, int col) {
        return ModelProdSalesPeriodHeaderStandardizeSupport.headerText(sheet.getRow(row) == null
                ? null
                : sheet.getRow(row).getCell(col));
    }

    private static String headerKey(String raw) {
        String canon = ModelProdSalesPeriodHeaderStandardizeSupport.canonicalPeriodHeader(raw);
        return canon == null ? "" : canon;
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
        int last = Math.min(line.getLastCellNum(), SCAN_COL_CAP);
        for (int c = 0; c < last; c++) {
            String name = headerName(sheet, row, c);
            String key = headerKey(name);
            if (ModelProdSalesHeaderNames.same(name, "部门")
                    || ModelProdSalesHeaderNames.same(name, "项目号")
                    || ModelProdSalesHeaderNames.same(name, "类别")
                    || ModelProdSalesHeaderNames.same(name, "倍数")
                    || isPeriodKey(key)) {
                score++;
            }
        }
        return score;
    }

    private static Set<Integer> headerRows(Sheet sheet, int headerRow) {
        Set<Integer> rows = new HashSet<Integer>();
        int last = Math.min(sheet.getLastRowNum(), Math.max(headerRow, 120));
        for (int r = 0; r <= last; r++) {
            if (looksLikeHeader(sheet, r) || looksLikePeriodHeader(sheet, r)) {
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
        int last = Math.min(line.getLastCellNum(), SCAN_COL_CAP);
        for (int c = 0; c < last; c++) {
            String name = headerName(sheet, row, c);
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

    private static boolean looksLikePeriodHeader(Sheet sheet, int row) {
        Row line = sheet.getRow(row);
        if (line == null) {
            return false;
        }
        int last = Math.min(line.getLastCellNum(), SCAN_COL_CAP);
        int period = 0;
        int other = 0;
        for (int c = 0; c < last; c++) {
            String key = headerKey(headerName(sheet, row, c));
            if (key.isEmpty()) {
                continue;
            }
            if (isPeriodKey(key) || ModelProdSalesHeaderNames.same(key, "Total")
                    || ModelProdSalesHeaderNames.same(key, "备注")) {
                period++;
            } else {
                other++;
            }
        }
        return period >= 3 && period >= other;
    }

    private static int columnCount(Sheet sheet, int headerRow) {
        int max = 0;
        int lastRow = Math.min(sheet.getLastRowNum(), headerRow + SCAN_ROW_CAP);
        for (int r = 0; r <= lastRow; r++) {
            Row row = sheet.getRow(r);
            if (row != null && row.getLastCellNum() > max) {
                max = row.getLastCellNum();
            }
        }
        Row header = sheet.getRow(headerRow);
        if (header != null) {
            int last = Math.min(header.getLastCellNum(), SCAN_COL_CAP);
            for (int c = last - 1; c >= 0; c--) {
                if (!headerName(sheet, headerRow, c).isEmpty()) {
                    max = Math.max(max, c + 1);
                    break;
                }
            }
        }
        return Math.min(max, SCAN_COL_CAP);
    }

    private static int lastDataRow(Sheet sheet, int headerRow, String[] oldNames) {
        int cat = -1;
        for (int c = 0; c < oldNames.length; c++) {
            if (ModelProdSalesHeaderNames.same(oldNames[c], "类别")) {
                cat = c;
                break;
            }
        }
        int cap = Math.min(sheet.getLastRowNum(), headerRow + SCAN_ROW_CAP);
        int last = headerRow;
        for (int r = headerRow + 1; r <= cap; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            if (cat >= 0) {
                String text = ModelProdSalesCellReader.read(sheet, r, cat);
                if (text != null && !text.trim().isEmpty()) {
                    last = r;
                    continue;
                }
            }
            if (row.getLastCellNum() > 0) {
                last = r;
            }
        }
        return last;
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
        int sampleMonth = firstMappedOld(plan, plan.monthCols);
        int sampleWeek = firstWeekOld(plan);
        int newWidth = plan.order.size();
        int lastRow = Math.max(plan.lastRow, Math.min(sheet.getLastRowNum(), plan.headerRow + SCAN_ROW_CAP));
        for (int r = 0; r <= lastRow; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                if (plan.headerRows.contains(Integer.valueOf(r))) {
                    row = sheet.createRow(r);
                } else {
                    continue;
                }
            }
            List<Snap> snaps = new ArrayList<Snap>();
            short last = row.getLastCellNum();
            int scan = Math.min(last < 0 ? 0 : last, Math.max(oldWidth, last < 0 ? 0 : last));
            scan = Math.min(scan, SCAN_COL_CAP);
            for (int c = 0; c < scan; c++) {
                Cell cell = row.getCell(c);
                if (cell != null) {
                    snaps.add(Snap.of(cell));
                }
            }
            for (int c = scan - 1; c >= 0; c--) {
                wipeCell(row.getCell(c));
            }
            boolean header = plan.headerRows.contains(Integer.valueOf(r));
            for (int n = 0; n < newWidth; n++) {
                int old = plan.order.get(n).intValue();
                String title = plan.titles.get(n);
                if (header && title != null) {
                    Cell cell = row.getCell(n);
                    if (cell == null) {
                        cell = row.createCell(n, CellType.STRING);
                    }
                    Snap styleFrom = snapAt(snaps, old);
                    if (styleFrom == null) {
                        styleFrom = snapAt(snaps, isWeekTitle(title) ? sampleWeek : sampleMonth);
                    }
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
                writeSnap(row, n, snap, sheet.getSheetName(), maps, plan);
            }
        }
        for (int n = 0; n < newWidth; n++) {
            int old = plan.order.get(n).intValue();
            if (old >= 0) {
                sheet.setColumnWidth(n, widths[old]);
                sheet.setColumnHidden(n, hidden[old]);
            } else if (sampleMonth >= 0 && plan.monthCols.contains(Integer.valueOf(n))) {
                sheet.setColumnWidth(n, widths[sampleMonth]);
            } else if (sampleWeek >= 0 && isWeekTitle(plan.titles.get(n))) {
                sheet.setColumnWidth(n, widths[sampleWeek]);
            }
        }
        for (CellRangeAddress region : merges) {
            CellRangeAddress moved = moveMerge(region, plan.oldToNew);
            if (moved != null) {
                sheet.addMergedRegion(moved);
            }
        }
        if (sheet.getPaneInformation() != null && sheet.getPaneInformation().isFreezePane()) {
            int freezeCol = firstDynamicCol(plan);
            sheet.createFreezePane(freezeCol, plan.headerRow + 1);
        }
    }

    private static boolean isWeekTitle(String title) {
        return ModelProdSalesBundleAlignedLayout.parseWeekLabel(title) != null;
    }

    private static int firstDynamicCol(Plan plan) {
        if (!plan.monthCols.isEmpty()) {
            return plan.monthCols.get(0).intValue();
        }
        for (int n = 0; n < plan.titles.size(); n++) {
            if (isWeekTitle(plan.titles.get(n))) {
                return n;
            }
        }
        return 0;
    }

    private static int firstMappedOld(Plan plan, List<Integer> newCols) {
        if (newCols == null) {
            return -1;
        }
        for (Integer col : newCols) {
            int old = plan.order.get(col.intValue()).intValue();
            if (old >= 0) {
                return old;
            }
        }
        return -1;
    }

    private static int firstWeekOld(Plan plan) {
        for (int n = 0; n < plan.titles.size(); n++) {
            if (!isWeekTitle(plan.titles.get(n))) {
                continue;
            }
            int old = plan.order.get(n).intValue();
            if (old >= 0) {
                return old;
            }
        }
        return -1;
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

    private static void flattenSpecialFormulas(Workbook workbook) {
        ModelProdSalesExcelFormula.expandSharedFormulas(workbook);
        for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
            Sheet sheet = workbook.getSheetAt(i);
            if (sheet == null) {
                continue;
            }
            int lastRow = Math.min(sheet.getLastRowNum(), SCAN_ROW_CAP + 120);
            for (int r = 0; r <= lastRow; r++) {
                Row row = sheet.getRow(r);
                if (row == null) {
                    continue;
                }
                short last = row.getLastCellNum();
                int scan = Math.min(last < 0 ? 0 : last, SCAN_COL_CAP);
                for (int c = 0; c < scan; c++) {
                    flattenCellFormula(row.getCell(c));
                }
            }
        }
    }

    private static void flattenCellFormula(Cell cell) {
        if (!(cell instanceof XSSFCell) || cell.getCellType() != CellType.FORMULA) {
            return;
        }
        XSSFCell xssf = (XSSFCell) cell;
        CTCell ct = xssf.getCTCell();
        if (ct == null || !ct.isSetF()) {
            return;
        }
        CTCellFormula f = ct.getF();
        boolean special = f != null && f.isSetT()
                && (f.getT() == STCellFormulaType.ARRAY || f.getT() == STCellFormulaType.SHARED);
        boolean brokenRef = f != null && f.isSetT() && f.getT() == STCellFormulaType.ARRAY && !f.isSetRef();
        if (!special && !brokenRef && (f == null || !f.isSetRef())) {
            return;
        }
        String text = null;
        try {
            text = ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(cell);
        } catch (RuntimeException ignored) {
            text = f == null ? null : f.getStringValue();
        }
        if (text == null || text.trim().isEmpty()) {
            if (f != null) {
                f.setT(STCellFormulaType.NORMAL);
                if (f.isSetRef()) {
                    f.unsetRef();
                }
            }
            return;
        }
        ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(cell, text);
    }

    private static void wipeCell(Cell cell) {
        if (cell == null) {
            return;
        }
        if (cell instanceof XSSFCell) {
            CTCell ct = ((XSSFCell) cell).getCTCell();
            if (ct.isSetF()) {
                ct.unsetF();
            }
            if (ct.isSetV()) {
                ct.unsetV();
            }
            if (ct.isSetIs()) {
                ct.unsetIs();
            }
            if (ct.isSetT()) {
                ct.unsetT();
            }
            return;
        }
        cell.setBlank();
    }

    private static void assertYearWindow(Plan plan, ModelProdSalesYearWindowSupport.Snapshot snap) {
        boolean project = ModelProdSalesConstants.isProjectSummarySheetName(plan.sheet.getSheetName());
        List<Integer> years = project ? snap.projectYears : snap.plantYears;
        Row header = plan.sheet.getRow(plan.headerRow);
        if (header == null) {
            throw new IllegalArgumentException("「" + plan.sheet.getSheetName() + "」改完后没有表头");
        }
        int last = Math.min(header.getLastCellNum() < 0 ? 0 : header.getLastCellNum(), SCAN_COL_CAP);
        for (int c = 0; c < last; c++) {
            String key = headerKey(headerName(plan.sheet, plan.headerRow, c));
            YearMonth month = ModelProdSalesRollupHeaderValidator.parseMonthHeader(key);
            int year = -1;
            if (month != null) {
                year = month.getYear();
            } else {
                int[] week = ModelProdSalesBundleAlignedLayout.parseWeekLabel(key);
                if (week != null) {
                    year = week[0];
                }
            }
            if (year > 0 && !years.contains(Integer.valueOf(year))) {
                throw new IllegalArgumentException("「" + plan.sheet.getSheetName()
                        + "」仍有配置年以外的列 " + key);
            }
            if (project && month != null) {
                throw new IllegalArgumentException("「" + plan.sheet.getSheetName()
                        + "」不应有月列 " + key);
            }
        }
    }

    private static void writeSnap(Row row, int col, Snap snap, String sheetName,
                                  Map<String, int[]> maps, Plan plan) {
        Cell cell;
        if (snap.formula != null) {
            cell = row.getCell(col);
            if (cell == null) {
                cell = row.createCell(col, CellType.FORMULA);
            }
            String shifted = rewriteFormula(snap.formula, sheetName, maps);
            rememberCache(plan, row.getRowNum(), col, snap);
            if ((formulaBroken(shifted) || iferrorMasksError(shifted)) && !keepTotalSum(plan, col, shifted)) {
                writeCachedNumber(cell, snap);
            } else {
                ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(cell, shifted);
            }
        } else if (snap.type == CellType.NUMERIC) {
            cell = row.getCell(col);
            if (cell == null) {
                cell = row.createCell(col, CellType.NUMERIC);
            }
            cell.setCellValue(snap.number);
        } else if (snap.type == CellType.BOOLEAN) {
            cell = row.getCell(col);
            if (cell == null) {
                cell = row.createCell(col, CellType.BOOLEAN);
            }
            cell.setCellValue(snap.bool);
        } else if (snap.type == CellType.STRING) {
            cell = row.getCell(col);
            if (cell == null) {
                cell = row.createCell(col, CellType.STRING);
            }
            cell.setCellValue(snap.text);
        } else if (snap.type == CellType.ERROR) {
            cell = row.getCell(col);
            if (cell == null) {
                cell = row.createCell(col, CellType.NUMERIC);
            }
            writeCachedNumber(cell, snap);
        } else {
            cell = row.getCell(col);
            if (cell == null) {
                cell = row.createCell(col, CellType.BLANK);
            }
        }
        if (snap.style != null) {
            cell.setCellStyle(snap.style);
        }
    }

    private static void rememberCache(Plan plan, int row, int col, Snap snap) {
        if (plan == null || snap == null) {
            return;
        }
        if (plan.caches == null) {
            plan.caches = new HashMap<Long, Snap>();
        }
        plan.caches.put(cacheKey(row, col), snap);
    }

    private static long cacheKey(int row, int col) {
        return (((long) row) << 16) | (col & 0xffff);
    }

    /** 改列前：已经报错的格子先写成数值，后面改公式时不再引用错误。 */
    private static void convertExistingErrors(Workbook workbook) {
        if (workbook == null) {
            return;
        }
        for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
            Sheet sheet = workbook.getSheetAt(i);
            if (sheet == null || !shouldChange(sheet.getSheetName())) {
                continue;
            }
            int lastRow = Math.min(sheet.getLastRowNum(), SCAN_ROW_CAP + 120);
            for (int r = 0; r <= lastRow; r++) {
                Row row = sheet.getRow(r);
                if (row == null) {
                    continue;
                }
                short last = row.getLastCellNum();
                int scan = Math.min(last < 0 ? 0 : last, SCAN_COL_CAP);
                for (int c = 0; c < scan; c++) {
                    Cell cell = row.getCell(c);
                    if (cell == null) {
                        continue;
                    }
                    if (cellCurrentlyBroken(cell)) {
                        writeCachedNumber(cell, Snap.of(cell));
                    }
                }
            }
        }
    }

    private static boolean cellCurrentlyBroken(Cell cell) {
        if (cell == null) {
            return false;
        }
        if (cell.getCellType() == CellType.ERROR) {
            return true;
        }
        if (cell.getCellType() != CellType.FORMULA) {
            return false;
        }
        String formula = null;
        try {
            formula = ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(cell);
        } catch (RuntimeException ignored) {
            formula = null;
        }
        if (formulaBroken(formula) || iferrorMasksError(formula)) {
            return true;
        }
        try {
            return cell.getCachedFormulaResultType() == CellType.ERROR;
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    /** IFERROR 把 #REF! 这类错误收成 0 或 0% 时，仍按报错格处理。 */
    private static boolean iferrorMasksError(String formula) {
        if (formula == null || formula.isEmpty()) {
            return false;
        }
        String upper = formula.toUpperCase(java.util.Locale.ROOT);
        return upper.contains("IFERROR(") && formulaBroken(formula);
    }

    private static boolean keepTotalSum(Plan plan, int col, String formula) {
        if (plan == null || col != plan.totalCol || formula == null) {
            return false;
        }
        return formula.toUpperCase(java.util.Locale.ROOT).contains("SUM(");
    }

    /** 补 Total 之后若仍有报错格，再写成原来的计算结果，没有缓存就写 0。 */
    private static void convertBrokenToValues(Plan plan) {
        Sheet sheet = plan.sheet;
        int lastRow = Math.max(plan.lastRow, Math.min(sheet.getLastRowNum(), plan.headerRow + SCAN_ROW_CAP));
        int lastCol = Math.min(Math.max(plan.titles.size(), 1), SCAN_COL_CAP);
        for (int r = 0; r <= lastRow; r++) {
            if (plan.headerRows.contains(Integer.valueOf(r))) {
                continue;
            }
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            short last = row.getLastCellNum();
            int scan = Math.min(last < 0 ? 0 : last, lastCol);
            for (int c = 0; c < scan; c++) {
                Cell cell = row.getCell(c);
                if (cell == null) {
                    continue;
                }
                Snap cache = plan.caches == null ? null : plan.caches.get(cacheKey(r, c));
                if (cell.getCellType() == CellType.ERROR) {
                    writeCachedNumber(cell, cache);
                    continue;
                }
                if (cell.getCellType() != CellType.FORMULA) {
                    continue;
                }
                String formula = null;
                try {
                    formula = ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(cell);
                } catch (RuntimeException ignored) {
                    formula = null;
                }
                if (!formulaBroken(formula) && !iferrorMasksError(formula)) {
                    continue;
                }
                writeCachedNumber(cell, cache);
            }
        }
    }

    private static boolean formulaBroken(String formula) {
        if (formula == null || formula.isEmpty()) {
            return false;
        }
        String upper = formula.toUpperCase(java.util.Locale.ROOT);
        return upper.contains("#REF!")
                || upper.contains("#VALUE!")
                || upper.contains("#N/A")
                || upper.contains("#DIV/0!")
                || upper.contains("#NAME?")
                || upper.contains("#NULL!")
                || upper.contains("#NUM!");
    }

    private static void writeCachedNumber(Cell cell, Snap cache) {
        CellStyle style = cell.getCellStyle();
        wipeCell(cell);
        Double parsed = cache == null ? null : parseCachedNumber(cache);
        if (parsed != null) {
            cell.setCellValue(parsed.doubleValue());
        } else if (cache != null && cache.hasCachedBool) {
            cell.setCellValue(cache.bool);
        } else if (cache != null && cache.hasCachedString && cache.text != null && !cache.text.isEmpty()
                && !looksLikeErrorText(cache.text)) {
            cell.setCellValue(cache.text);
        } else {
            cell.setCellValue(0d);
        }
        if (style != null) {
            cell.setCellStyle(style);
        }
    }

    private static Double parseCachedNumber(Snap cache) {
        if (cache == null) {
            return null;
        }
        if (cache.hasCachedNumber) {
            return Double.valueOf(cache.number);
        }
        if (!cache.hasCachedString || cache.text == null) {
            return null;
        }
        String text = cache.text.trim();
        if (text.isEmpty() || looksLikeErrorText(text)) {
            return null;
        }
        boolean percent = text.endsWith("%");
        if (percent) {
            text = text.substring(0, text.length() - 1).trim();
        }
        try {
            double value = Double.parseDouble(text);
            return Double.valueOf(percent ? value / 100d : value);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static boolean looksLikeErrorText(String text) {
        if (text == null) {
            return false;
        }
        String upper = text.trim().toUpperCase(java.util.Locale.ROOT);
        return upper.startsWith("#");
    }

    static String rewriteFormula(String formula, String currentSheet, Map<String, int[]> maps) {
        if (formula == null || formula.isEmpty()) {
            return formula;
        }
        String named = rewriteSheetNames(formula);
        if (maps == null || maps.isEmpty()) {
            return named;
        }
        Matcher matcher = CELL_REF.matcher(named);
        StringBuffer out = new StringBuffer();
        while (matcher.find()) {
            String quoted = matcher.group(1);
            String plain = matcher.group(2);
            String sheetName = quoted != null ? quoted.replace("''", "'") : plain;
            String target = sheetName == null ? currentSheet : sheetName;
            int[] map = mapOf(maps, target);
            int oldCol = CellReference.convertColStringToIndex(matcher.group(4));
            String colText;
            if (map != null && oldCol >= 0 && oldCol < map.length) {
                int mapped = map[oldCol];
                colText = mapped < 0 ? "#REF!" : CellReference.convertNumToColString(mapped);
            } else if (map != null && oldCol >= map.length) {
                colText = "#REF!";
            } else {
                colText = matcher.group(4);
            }
            String prefix = "";
            if (quoted != null) {
                prefix = "'" + quoted + "'!";
            } else if (plain != null) {
                prefix = plain + "!";
            }
            String replacement;
            if ("#REF!".equals(colText)) {
                replacement = "#REF!";
            } else {
                replacement = prefix + matcher.group(3) + colText + matcher.group(5) + matcher.group(6);
            }
            matcher.appendReplacement(out, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    static String rewriteSheetNames(String formula) {
        if (formula == null || formula.isEmpty()) {
            return formula;
        }
        Matcher matcher = SHEET_REF.matcher(formula);
        StringBuffer out = new StringBuffer();
        while (matcher.find()) {
            String quoted = matcher.group(1);
            String plain = matcher.group(2);
            String raw = quoted != null ? quoted.replace("''", "'") : plain;
            String next = liveSheetName(raw);
            String replacement;
            if (quoted != null) {
                replacement = "'" + next.replace("'", "''") + "'!";
            } else if (needsQuote(next)) {
                replacement = "'" + next.replace("'", "''") + "'!";
            } else {
                replacement = next + "!";
            }
            matcher.appendReplacement(out, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    static String liveSheetName(String name) {
        if (name == null) {
            return "";
        }
        String next = name.trim();
        if (next.startsWith("旧_") && next.length() > 2) {
            next = next.substring(2);
        }
        if (next.endsWith("_新年度") && next.length() > 4) {
            next = next.substring(0, next.length() - 4);
        }
        Matcher copy = COPY_SUFFIX.matcher(next);
        if (copy.matches()) {
            next = copy.group(1);
        }
        return next;
    }

    private static boolean needsQuote(String name) {
        if (name == null || name.isEmpty()) {
            return false;
        }
        for (int i = 0; i < name.length(); i++) {
            char ch = name.charAt(i);
            if (!(ch >= 'A' && ch <= 'Z') && !(ch >= 'a' && ch <= 'z')
                    && !(ch >= '0' && ch <= '9') && ch != '_') {
                return true;
            }
        }
        return Character.isDigit(name.charAt(0));
    }

    private static int[] mapOf(Map<String, int[]> maps, String sheetName) {
        if (sheetName == null) {
            return null;
        }
        int[] map = maps.get(sheetName);
        if (map != null) {
            return map;
        }
        String live = liveSheetName(sheetName);
        map = maps.get(live);
        if (map != null) {
            return map;
        }
        if (ModelProdSalesConstants.isProjectSummarySheetName(live)) {
            return maps.get(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
        }
        return null;
    }

    private static void fillBlankTotals(Plan plan) {
        Sheet sheet = plan.sheet;
        if (plan.monthCols.isEmpty()) {
            return;
        }
        String monthFirst = ModelProdSalesExcelUtils.colLetterFromIndex(plan.monthCols.get(0).intValue());
        String monthLast = ModelProdSalesExcelUtils.colLetterFromIndex(
                plan.monthCols.get(plan.monthCols.size() - 1).intValue());
        int catCol = categoryCol(plan);
        int lastRow = Math.max(plan.lastRow, Math.min(sheet.getLastRowNum(), plan.headerRow + SCAN_ROW_CAP));
        for (int r = 0; r <= lastRow; r++) {
            if (plan.headerRows.contains(Integer.valueOf(r))) {
                continue;
            }
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            if (catCol >= 0) {
                String cat = ModelProdSalesCellReader.read(sheet, r, catCol);
                if (cat == null || cat.trim().isEmpty()) {
                    continue;
                }
            }
            int excelRow = r + 1;
            CellStyle sample = sampleStyle(row, plan);
            for (Integer monthCol : plan.monthCols) {
                if (!plan.fillWeekMonthSum) {
                    break;
                }
                String monthTitle = plan.titles.get(monthCol.intValue());
                int[] weeks = plan.weekColsByMonth.get(monthTitle);
                Cell monthCell = row.getCell(monthCol.intValue());
                if (!isBlank(monthCell)) {
                    continue;
                }
                if (weeks == null || weeks[0] < 0 || weeks[3] < 0) {
                    continue;
                }
                if (monthCell == null) {
                    monthCell = row.createCell(monthCol.intValue());
                }
                ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                        monthCell,
                        ModelProdSalesExcelFormula.sumRowRange(
                                ModelProdSalesExcelUtils.colLetterFromIndex(weeks[0]),
                                ModelProdSalesExcelUtils.colLetterFromIndex(weeks[3]),
                                excelRow));
                if (sample != null) {
                    monthCell.setCellStyle(sample);
                }
            }
            if (plan.totalCol < 0) {
                continue;
            }
            Cell total = row.getCell(plan.totalCol);
            if (isBlank(total)) {
                if (total == null) {
                    total = row.createCell(plan.totalCol);
                }
                ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                        total, ModelProdSalesExcelFormula.sumRowRange(monthFirst, monthLast, excelRow));
                if (sample != null) {
                    total.setCellStyle(sample);
                }
            } else if (total.getCellType() == CellType.FORMULA) {
                String formula = ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(total);
                String upper = formula == null ? "" : formula.toUpperCase(java.util.Locale.ROOT);
                if (upper.contains("SUM(") || upper.contains("#REF!")) {
                    ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                            total, ModelProdSalesExcelFormula.sumRowRange(monthFirst, monthLast, excelRow));
                }
            }
        }
    }

    private static int categoryCol(Plan plan) {
        for (int n = 0; n < plan.titles.size(); n++) {
            if (ModelProdSalesHeaderNames.same(plan.titles.get(n), "类别")) {
                return n;
            }
        }
        return -1;
    }

    private static CellStyle sampleStyle(Row row, Plan plan) {
        for (Integer monthCol : plan.monthCols) {
            Cell cell = row.getCell(monthCol.intValue());
            if (cell != null && cell.getCellStyle() != null) {
                return cell.getCellStyle();
            }
        }
        return null;
    }

    private static boolean isBlank(Cell cell) {
        if (cell == null || cell.getCellType() == CellType.BLANK) {
            return true;
        }
        if (cell.getCellType() == CellType.STRING) {
            String text = cell.getStringCellValue();
            return text == null || text.trim().isEmpty();
        }
        return false;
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

    public static final class Named {
        public final byte[] bytes;
        public final String fileName;

        Named(byte[] bytes, String fileName) {
            this.bytes = bytes;
            this.fileName = fileName;
        }
    }

    private static final class Plan {
        private Sheet sheet;
        private int headerRow;
        private int lastRow;
        private Set<Integer> headerRows;
        private List<Integer> order;
        private List<String> titles;
        private int[] oldToNew;
        private List<Integer> monthCols;
        private Map<String, int[]> weekColsByMonth;
        private int totalCol;
        private boolean fillWeekMonthSum;
        private Map<Long, Snap> caches;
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
        private final boolean hasCachedNumber;
        private final boolean hasCachedBool;
        private final boolean hasCachedString;

        private Snap(int col, CellType type, CellStyle style, double number, String text,
                     String formula, boolean bool, byte error,
                     boolean hasCachedNumber, boolean hasCachedBool, boolean hasCachedString) {
            this.col = col;
            this.type = type;
            this.style = style;
            this.number = number;
            this.text = text;
            this.formula = formula;
            this.bool = bool;
            this.error = error;
            this.hasCachedNumber = hasCachedNumber;
            this.hasCachedBool = hasCachedBool;
            this.hasCachedString = hasCachedString;
        }

        private static Snap of(Cell cell) {
            CellType type = cell.getCellType();
            String formula = null;
            double number = 0d;
            String text = "";
            boolean bool = false;
            byte error = 0;
            boolean hasCachedNumber = false;
            boolean hasCachedBool = false;
            boolean hasCachedString = false;
            if (type == CellType.FORMULA) {
                try {
                    formula = ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(cell);
                } catch (RuntimeException ignored) {
                    formula = null;
                }
                if (formula == null || formula.trim().isEmpty()) {
                    try {
                        formula = cell.getCellFormula();
                    } catch (RuntimeException ignored) {
                        formula = null;
                    }
                }
                try {
                    CellType cached = cell.getCachedFormulaResultType();
                    boolean remembered = ModelProdSalesExcelFormula.hasRememberedNumeric(cell)
                            || hasStoredCache(cell);
                    if (cached == CellType.NUMERIC && remembered) {
                        number = cell.getNumericCellValue();
                        hasCachedNumber = true;
                    } else if (cached == CellType.BOOLEAN) {
                        bool = cell.getBooleanCellValue();
                        hasCachedBool = true;
                    } else if (cached == CellType.STRING) {
                        text = cell.getStringCellValue();
                        hasCachedString = text != null && !text.isEmpty();
                    }
                } catch (RuntimeException ignored) {
                    // 没有缓存就在转数值时写 0
                }
            } else if (type == CellType.NUMERIC) {
                number = cell.getNumericCellValue();
                hasCachedNumber = true;
            } else if (type == CellType.STRING) {
                text = cell.getStringCellValue();
            } else if (type == CellType.BOOLEAN) {
                bool = cell.getBooleanCellValue();
            } else if (type == CellType.ERROR) {
                error = cell.getErrorCellValue();
            }
            return new Snap(cell.getColumnIndex(), type, cell.getCellStyle(), number, text, formula, bool, error,
                    hasCachedNumber, hasCachedBool, hasCachedString);
        }

        private static boolean hasStoredCache(Cell cell) {
            if (!(cell instanceof XSSFCell)) {
                return false;
            }
            CTCell ct = ((XSSFCell) cell).getCTCell();
            return ct != null && ct.isSetV() && ct.getV() != null && !ct.getV().trim().isEmpty();
        }
    }
}
