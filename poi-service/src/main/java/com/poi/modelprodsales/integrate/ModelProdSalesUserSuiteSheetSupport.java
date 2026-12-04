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

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 个人项目信息的套键。隐藏表 {@code _套键} 把主键对到「项目」套首行。
 * 填回时只改套首行的项目信息，不改当月之前的周、月，也不把已有套挪位。
 */
public final class ModelProdSalesUserSuiteSheetSupport {

    public static final String KEY_SHEET = "_套键";

    private ModelProdSalesUserSuiteSheetSupport() {
    }

    public static final class Suite {
        public String uid;
        public int sortNo;
        public boolean deleted;
        public int sheetRow0 = -1;
        public LinkedHashMap<String, String> fields = new LinkedHashMap<String, String>();
        public LinkedHashMap<String, String> origin = new LinkedHashMap<String, String>();
    }

    public static final class ApplyCount {
        public int updated;
        public int appended;
        public int deleted;
    }

    public static Sheet findInfoSheet(Workbook wb) {
        if (wb == null) {
            return null;
        }
        Sheet project = ModelProdSalesConstants.findProjectSummarySheet(wb);
        if (project != null) {
            return project;
        }
        Sheet data = wb.getSheet(ModelProdSalesConstants.SHEET_PROD_SALES_DATA);
        if (data != null) {
            return data;
        }
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (sheet == null || KEY_SHEET.equals(sheet.getSheetName())) {
                continue;
            }
            int header = findHeader(sheet);
            if (header >= 0 && columnOf(sheet, header, "项目号") >= 0) {
                return sheet;
            }
        }
        return null;
    }

    public static List<Suite> extract(Workbook wb) {
        List<Suite> out = new ArrayList<Suite>();
        Sheet sheet = findInfoSheet(wb);
        if (sheet == null) {
            return out;
        }
        int header0 = findHeader(sheet);
        if (header0 < 0) {
            return out;
        }
        Map<Integer, String[]> keys = readKeySheet(wb);
        List<int[]> suites = suiteSpans(sheet, header0);
        int sort = 0;
        for (int[] span : suites) {
            Suite suite = new Suite();
            suite.sheetRow0 = span[0];
            suite.sortNo = sort++;
            String[] marked = keys.get(Integer.valueOf(span[0] + 1));
            if (marked != null && marked[0] != null && !marked[0].isEmpty()) {
                suite.uid = marked[0];
                suite.deleted = "1".equals(marked[1]);
            }
            suite.fields = readFields(sheet, header0, span[0]);
            suite.origin = new LinkedHashMap<String, String>(suite.fields);
            out.add(suite);
        }
        return out;
    }

    /** 按套键改项目信息。新套追加在表尾。已有套不挪行。删除只打标记。 */
    public static ApplyCount apply(Workbook wb, List<Suite> stored, YearMonth anchor) {
        ApplyCount count = new ApplyCount();
        if (wb == null) {
            return count;
        }
        Sheet sheet = findInfoSheet(wb);
        if (sheet == null) {
            throw new IllegalArgumentException("这份表里没有「项目」或项目信息");
        }
        int header0 = findHeader(sheet);
        if (header0 < 0) {
            throw new IllegalArgumentException("找不到项目信息表头");
        }
        List<Suite> onSheet = extract(wb);
        List<Suite> incomingRows = new ArrayList<Suite>();
        if (stored != null) {
            for (Suite incoming : stored) {
                if (incoming == null) {
                    continue;
                }
                if (incoming.uid == null || incoming.uid.trim().isEmpty()) {
                    incoming.uid = newUid();
                }
                incomingRows.add(incoming);
            }
        }
        int[] hit = matchSuites(onSheet, incomingRows);
        List<Suite> fresh = new ArrayList<Suite>();
        for (int i = 0; i < incomingRows.size(); i++) {
            Suite incoming = incomingRows.get(i);
            if (hit[i] < 0) {
                if (!incoming.deleted) {
                    fresh.add(incoming);
                }
                continue;
            }
            Suite row = onSheet.get(hit[i]);
            row.uid = incoming.uid;
            if (incoming.deleted) {
                row.deleted = true;
                count.deleted++;
                continue;
            }
            writeFields(sheet, header0, row.sheetRow0, incoming.fields);
            row.deleted = false;
            row.fields = incoming.fields == null
                    ? new LinkedHashMap<String, String>()
                    : new LinkedHashMap<String, String>(incoming.fields);
            count.updated++;
        }
        for (Suite incoming : fresh) {
            int row0 = appendSuite(sheet, header0, incoming.fields);
            Suite created = new Suite();
            created.uid = incoming.uid;
            created.sheetRow0 = row0;
            created.deleted = false;
            created.fields = incoming.fields;
            onSheet.add(created);
            count.appended++;
        }
        writeKeySheet(wb, onSheet);
        ModelProdSalesProjectInfoLinkSupport.applyFillTemplate(sheet, anchor);
        ModelProdSalesHistoryLockSupport.clearSheetProtection(wb);
        ModelProdSalesGroupCheckColumnSupport.apply(wb, anchor);
        return count;
    }

    /**
     * 项目修改写回：只做修改，不做增删。
     * 按行号或项目号对上已存在的套，只改套首行里有变化的值；
     * 提交里没有的、或多出来的套，直接拦下提示，不动分厂/集团汇总。
     */
    public static ApplyCount editFile(Workbook wb, List<Suite> incoming, YearMonth anchor) {
        ApplyCount count = new ApplyCount();
        if (wb == null) {
            return count;
        }
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            unprotect(wb.getSheetAt(i));
        }
        Sheet sheet = findInfoSheet(wb);
        if (sheet == null) {
            throw new IllegalArgumentException("这份表里没有「项目」或项目信息");
        }
        int header0 = findHeader(sheet);
        if (header0 < 0) {
            throw new IllegalArgumentException("找不到项目信息表头");
        }
        List<Suite> rows = new ArrayList<Suite>();
        if (incoming != null) {
            for (Suite row : incoming) {
                if (row == null) {
                    continue;
                }
                if (row.uid == null || row.uid.trim().isEmpty()) {
                    row.uid = newUid();
                }
                rows.add(row);
            }
        }
        List<Suite> before = extract(wb);
        List<Suite> matched = matchOnlyForEdit(sheet, header0, before, rows);
        int updated = 0;
        for (int s = 0; s < before.size(); s++) {
            Suite row = matched.get(s);
            if (row == null) {
                continue;
            }
            patchChangedValues(sheet, header0, before.get(s).sheetRow0, row.fields);
            row.sheetRow0 = before.get(s).sheetRow0;
            row.deleted = false;
            updated++;
        }
        count.updated = updated;
        count.deleted = 0;
        count.appended = 0;
        // 套键只改 uid/标记，不挪行
        int key = wb.getSheetIndex(KEY_SHEET);
        if (key >= 0) {
            wb.removeSheetAt(key);
        }
        List<Suite> now = extract(wb);
        for (Suite suite : now) {
            if (suite.uid == null || suite.uid.isEmpty()) {
                suite.uid = newUid();
            }
            suite.deleted = false;
        }
        writeKeySheet(wb, now);
        return count;
    }

    /**
     * 只修改：把提交的套对上表内已有的套。任何一边对不上就报错（不做增删）。
     */
    private static List<Suite> matchOnlyForEdit(Sheet sheet, int header0, List<Suite> before, List<Suite> rows) {
        int n = before == null ? 0 : before.size();
        List<Suite> matched = new ArrayList<Suite>(n);
        for (int i = 0; i < n; i++) {
            matched.add(null);
        }
        if (rows == null) {
            rows = new ArrayList<Suite>();
        }
        boolean byRow = false;
        for (Suite row : rows) {
            if (row != null && row.sheetRow0 >= 0) {
                byRow = true;
                break;
            }
        }
        List<Suite> unmatchedIncoming = new ArrayList<Suite>();
        if (byRow) {
            for (Suite row : rows) {
                if (row == null) {
                    continue;
                }
                int hit = -1;
                for (int i = 0; i < n; i++) {
                    if (before.get(i) != null && before.get(i).sheetRow0 == row.sheetRow0
                            && matched.get(i) == null) {
                        hit = i;
                        break;
                    }
                }
                if (hit >= 0) {
                    matched.set(hit, row);
                } else {
                    unmatchedIncoming.add(row);
                }
            }
        } else {
            Map<String, java.util.ArrayDeque<Integer>> slots =
                    new LinkedHashMap<String, java.util.ArrayDeque<Integer>>();
            for (int i = 0; i < n; i++) {
                Suite old = before.get(i);
                if (old == null) {
                    continue;
                }
                Suite probe = new Suite();
                probe.fields = old.fields;
                String key = projectKey(probe);
                java.util.ArrayDeque<Integer> queue = slots.get(key);
                if (queue == null) {
                    queue = new java.util.ArrayDeque<Integer>();
                    slots.put(key, queue);
                }
                queue.add(Integer.valueOf(i));
            }
            for (Suite row : rows) {
                if (row == null) {
                    continue;
                }
                java.util.ArrayDeque<Integer> queue = slots.get(projectKey(row));
                if (queue == null || queue.isEmpty()) {
                    unmatchedIncoming.add(row);
                    continue;
                }
                matched.set(queue.removeFirst().intValue(), row);
            }
        }
        List<String> problems = new ArrayList<String>();
        if (rows.size() != n) {
            problems.add("表内 " + n + " 套，提交 " + rows.size() + " 套");
        }
        if (!unmatchedIncoming.isEmpty()) {
            problems.add("有 " + unmatchedIncoming.size() + " 套在表里找不到");
        }
        if (!problems.isEmpty()) {
            throw new IllegalArgumentException("项目修改只做修改，不做增删。"
                    + String.join("；", problems)
                    + "。要增删项目请走生成或项目信息区，不要在这里提交。");
        }
        return matched;
    }

    /**
     * 生成时只对套键、出差异，不改项目信息和历史数量。
     * 没有套键时，先用读入时的原值对上，对不上再按原顺序配对。
     */
    public static List<String> stamp(Workbook wb, List<Suite> stored) {
        List<String> notes = new ArrayList<String>();
        if (wb == null || stored == null || stored.isEmpty()) {
            return notes;
        }
        Sheet sheet = findInfoSheet(wb);
        if (sheet == null) {
            notes.add("生成表里没有「项目」，个人项目信息无法比对");
            return notes;
        }
        List<Suite> onSheet = extract(wb);
        if (onSheet.isEmpty()) {
            notes.add("生成表的「项目」里没有套，个人项目信息里有 " + stored.size() + " 套");
            return notes;
        }
        int[] hit = matchSuites(onSheet, stored);
        boolean[] used = new boolean[onSheet.size()];
        for (int index : hit) {
            if (index >= 0) {
                used[index] = true;
            }
        }
        for (int i = 0; i < stored.size(); i++) {
            Suite db = stored.get(i);
            if (hit[i] < 0) {
                if (!db.deleted) {
                    notes.add(label(db) + "：个人项目信息里有，这张生成表里没有");
                }
                continue;
            }
            Suite sheetSuite = onSheet.get(hit[i]);
            sheetSuite.uid = db.uid;
            sheetSuite.deleted = db.deleted;
            if (db.deleted) {
                notes.add(label(db) + "：已标记删除，历史数量未改");
                continue;
            }
            String diff = fieldDiff(db.fields, sheetSuite.fields);
            if (!diff.isEmpty()) {
                notes.add(label(db) + "：项目信息和表内不一致（" + diff + "）");
            }
        }
        for (int i = 0; i < onSheet.size(); i++) {
            if (!used[i]) {
                Suite extra = onSheet.get(i);
                if (extra.uid == null || extra.uid.isEmpty()) {
                    extra.uid = newUid();
                }
                notes.add(label(extra) + "：生成表里有，个人项目信息里没有");
            }
        }
        writeKeySheet(wb, onSheet);
        if (notes.isEmpty()) {
            notes.add("个人项目信息与生成表套键已对齐，没有新增、删除或项目信息差异");
        }
        if (notes.size() > 40) {
            int more = notes.size() - 40;
            notes = new ArrayList<String>(notes.subList(0, 40));
            notes.add("其余 " + more + " 条未列出");
        }
        return notes;
    }

    public static String newUid() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    /** 套键优先，其次读入时的原值，最后才按剩下的顺序一对一。 */
    private static int[] matchSuites(List<Suite> onSheet, List<Suite> stored) {
        int[] hit = new int[stored == null ? 0 : stored.size()];
        for (int i = 0; i < hit.length; i++) {
            hit[i] = -1;
        }
        if (onSheet == null || stored == null) {
            return hit;
        }
        boolean[] used = new boolean[onSheet.size()];
        for (int i = 0; i < stored.size(); i++) {
            Suite db = stored.get(i);
            int found = findUid(onSheet, used, db.uid);
            if (found < 0) {
                found = findOrigin(onSheet, used, db.origin);
            }
            if (found >= 0) {
                hit[i] = found;
                used[found] = true;
            }
        }
        List<Integer> leftSheet = new ArrayList<Integer>();
        List<Integer> leftDb = new ArrayList<Integer>();
        for (int i = 0; i < onSheet.size(); i++) {
            if (!used[i]) {
                leftSheet.add(Integer.valueOf(i));
            }
        }
        for (int i = 0; i < stored.size(); i++) {
            if (hit[i] < 0) {
                leftDb.add(Integer.valueOf(i));
            }
        }
        if (leftSheet.size() == leftDb.size()) {
            for (int i = 0; i < leftDb.size(); i++) {
                int dbIndex = leftDb.get(i).intValue();
                int sheetIndex = leftSheet.get(i).intValue();
                hit[dbIndex] = sheetIndex;
                used[sheetIndex] = true;
            }
        }
        return hit;
    }

    private static int findUid(List<Suite> onSheet, boolean[] used, String uid) {
        if (uid == null || uid.isEmpty()) {
            return -1;
        }
        for (int i = 0; i < onSheet.size(); i++) {
            if (!used[i] && uid.equals(onSheet.get(i).uid)) {
                return i;
            }
        }
        return -1;
    }

    private static int findOrigin(List<Suite> onSheet, boolean[] used, Map<String, String> origin) {
        if (origin == null || origin.isEmpty()) {
            return -1;
        }
        for (int i = 0; i < onSheet.size(); i++) {
            if (used[i]) {
                continue;
            }
            if (sameSnapshot(origin, onSheet.get(i).fields)) {
                return i;
            }
        }
        return -1;
    }

    private static boolean sameSnapshot(Map<String, String> origin, Map<String, String> fields) {
        boolean any = false;
        for (Map.Entry<String, String> entry : origin.entrySet()) {
            if (entry.getKey() == null || ModelProdSalesProjectInfoLinkSupport.HEADER_TOTAL_YIELD.equals(entry.getKey())) {
                continue;
            }
            String left = entry.getValue() == null ? "" : entry.getValue().trim();
            if (left.isEmpty()) {
                continue;
            }
            any = true;
            String right = fields == null || fields.get(entry.getKey()) == null
                    ? "" : fields.get(entry.getKey()).trim();
            if (!left.equals(right)) {
                return false;
            }
        }
        return any;
    }

    private static String fieldDiff(Map<String, String> edited, Map<String, String> onSheet) {
        StringBuilder sb = new StringBuilder();
        if (edited == null) {
            return "";
        }
        for (Map.Entry<String, String> entry : edited.entrySet()) {
            String key = entry.getKey();
            if (key == null || ModelProdSalesProjectInfoLinkSupport.HEADER_TOTAL_YIELD.equals(key)) {
                continue;
            }
            String left = entry.getValue() == null ? "" : entry.getValue().trim();
            String right = onSheet == null || onSheet.get(key) == null ? "" : onSheet.get(key).trim();
            if (left.equals(right)) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append("，");
            }
            sb.append(key);
            if (sb.length() > 80) {
                break;
            }
        }
        return sb.toString();
    }

    private static String label(Suite suite) {
        String no = suite.fields == null ? "" : suite.fields.get("项目号");
        String model = suite.fields == null ? "" : suite.fields.get("机种-DP/MRP");
        String text = ((no == null ? "" : no.trim()) + " " + (model == null ? "" : model.trim())).trim();
        if (text.isEmpty()) {
            text = suite.uid == null ? "未命名套" : suite.uid;
        }
        return text;
    }

    private static void unprotect(Sheet sheet) {
        if (!(sheet instanceof org.apache.poi.xssf.usermodel.XSSFSheet)) {
            return;
        }
        org.apache.poi.xssf.usermodel.XSSFSheet xssf = (org.apache.poi.xssf.usermodel.XSSFSheet) sheet;
        if (xssf.getCTWorksheet().isSetSheetProtection()) {
            xssf.getCTWorksheet().unsetSheetProtection();
        }
    }

    private static int indexOfRow(List<Suite> onSheet, int sheetRow0) {
        if (onSheet == null || sheetRow0 < 0) {
            return -1;
        }
        for (int i = 0; i < onSheet.size(); i++) {
            if (onSheet.get(i) != null && onSheet.get(i).sheetRow0 == sheetRow0) {
                return i;
            }
        }
        return -1;
    }

    private static int[] suiteSpanOf(Sheet sheet, int header0, int sheetRow0) {
        for (int[] span : suiteSpans(sheet, header0)) {
            if (sheetRow0 >= span[0] && sheetRow0 <= span[1]) {
                return span;
            }
        }
        return new int[]{sheetRow0, sheetRow0};
    }

    private static final Pattern SAME_SHEET_ROW = Pattern.compile("(?<!!)(\\$?[A-Z]{1,3})(\\$?)(\\d+)");

    /**
     * 项目表里已经没有的套，在分厂表和集团汇总上的下标。
     * 表格还带着原行号时按行号认；整份换成没有行号的版本时按项目号认。
     */
    private static List<Integer> removedProjectIndexes(List<Suite> before, List<Suite> incoming) {
        List<Integer> removed = new ArrayList<Integer>();
        if (before == null || before.isEmpty()) {
            return removed;
        }
        boolean byRow = false;
        if (incoming != null) {
            for (Suite row : incoming) {
                if (row != null && row.sheetRow0 >= 0) {
                    byRow = true;
                    break;
                }
            }
        }
        if (byRow) {
            for (int i = 0; i < before.size(); i++) {
                Suite old = before.get(i);
                if (old == null || !incomingHasRow(incoming, old.sheetRow0)) {
                    removed.add(Integer.valueOf(i));
                }
            }
            return removed;
        }
        Map<String, Integer> left = new LinkedHashMap<String, Integer>();
        if (incoming != null) {
            for (Suite row : incoming) {
                if (row == null || row.deleted) {
                    continue;
                }
                String key = projectKey(row);
                Integer n = left.get(key);
                left.put(key, Integer.valueOf(n == null ? 1 : n.intValue() + 1));
            }
        }
        for (int i = 0; i < before.size(); i++) {
            String key = projectKey(before.get(i));
            Integer n = left.get(key);
            if (n == null || n.intValue() <= 0) {
                removed.add(Integer.valueOf(i));
                continue;
            }
            if (n.intValue() == 1) {
                left.remove(key);
            } else {
                left.put(key, Integer.valueOf(n.intValue() - 1));
            }
        }
        return removed;
    }

    private static boolean incomingHasRow(List<Suite> incoming, int sheetRow0) {
        if (incoming == null || sheetRow0 < 0) {
            return false;
        }
        for (Suite row : incoming) {
            if (row != null && row.sheetRow0 == sheetRow0) {
                return true;
            }
        }
        return false;
    }

    private static String projectKey(Suite suite) {
        String no = suiteField(suite, "项目号");
        if (!no.isEmpty()) {
            return "no:" + no;
        }
        return "blank:" + suiteField(suite, "部门")
                + "|" + suiteField(suite, "大机种")
                + "|" + suiteField(suite, "机种-DP/MRP");
    }

    private static String suiteField(Suite suite, String header) {
        if (suite == null || suite.fields == null || header == null) {
            return "";
        }
        String value = ModelProdSalesConstants.fixedFieldValue(suite.fields, header);
        return value == null ? "" : value.trim();
    }

    /**
     * 重写项目表。已经是一套多行时按原行写入，只删掉减少的套、只在末尾追加新套。
     * 不把整段删掉再插回去，否则分厂和集团汇总里指向这些行的公式会变成 #REF!。
     * 只有一行「销售预测」的，仍展开成套数据。
     */
    /** @return 已经按套范围改完值。调用方不要再重刷整本公式。 */
    private static boolean rewriteProjectSuites(Sheet sheet, int header0, List<Suite> rows) {
        List<int[]> spans = suiteSpans(sheet, header0);
        int insertAt = spans.isEmpty() ? header0 + 1 : spans.get(0)[0];
        int oldEnd = spans.isEmpty() ? insertAt - 1 : spans.get(spans.size() - 1)[1];
        List<RowSnap> template = spans.isEmpty() ? new ArrayList<RowSnap>() : snapshotBlock(sheet, spans.get(0)[0], spans.get(0)[1]);
        boolean fullSuite = isFullSuiteBlock(sheet, header0, spans, template);
        int srcStartExcel = spans.isEmpty() ? 0 : spans.get(0)[0] + 1;
        int srcEndExcel = spans.isEmpty() ? 0 : spans.get(0)[1] + 1;
        if (fullSuite) {
            rewriteFullSuitesInPlace(sheet, header0, spans, template, srcStartExcel, srcEndExcel, rows);
            return true;
        }
        if (!spans.isEmpty()) {
            removeRows(sheet, insertAt, oldEnd);
        }
        if (rows.isEmpty()) {
            return false;
        }
        if (!fullSuite) {
            writeSuiteBlocks(sheet, header0, insertAt, rows, template.isEmpty() ? null : template.get(0));
            return false;
        }
        int blockLen = template.size();
        int newLen = rows.size() * blockLen;
        openRows(sheet, insertAt, newLen);
        for (int i = 0; i < rows.size(); i++) {
            int start = insertAt + i * blockLen;
            int delta = (start + 1) - srcStartExcel;
            writeBlock(sheet, start, template, srcStartExcel, srcEndExcel, delta);
            writeFields(sheet, header0, start, rows.get(i).fields);
            rows.get(i).sheetRow0 = start;
            rows.get(i).deleted = false;
        }
        return false;
    }

    /**
     * 保留还在的套的行号，只改套首行里有变化的值。公式格子不动。
     * 减少的套从下往上删。新套追加在最后一套后面。
     */
    private static void rewriteFullSuitesInPlace(Sheet sheet, int header0, List<int[]> spans,
                                                  List<RowSnap> template, int srcStartExcel, int srcEndExcel,
                                                  List<Suite> rows) {
        boolean[] keep = new boolean[spans.size()];
        Suite[] placed = new Suite[spans.size()];
        List<Suite> fresh = new ArrayList<Suite>();
        boolean byRow = false;
        for (int i = 0; i < rows.size(); i++) {
            Suite row = rows.get(i);
            if (row != null && row.sheetRow0 >= 0) {
                byRow = true;
                break;
            }
        }
        if (byRow) {
            for (int i = 0; i < rows.size(); i++) {
                Suite row = rows.get(i);
                int hit = -1;
                if (row != null && row.sheetRow0 >= 0) {
                    for (int s = 0; s < spans.size(); s++) {
                        if (spans.get(s)[0] == row.sheetRow0) {
                            hit = s;
                            break;
                        }
                    }
                }
                if (hit >= 0 && !keep[hit]) {
                    keep[hit] = true;
                    placed[hit] = row;
                } else if (row != null) {
                    fresh.add(row);
                }
            }
        } else {
            Map<String, java.util.ArrayDeque<Integer>> slots =
                    new LinkedHashMap<String, java.util.ArrayDeque<Integer>>();
            for (int s = 0; s < spans.size(); s++) {
                Suite probe = new Suite();
                probe.fields = readFields(sheet, header0, spans.get(s)[0]);
                String key = projectKey(probe);
                java.util.ArrayDeque<Integer> queue = slots.get(key);
                if (queue == null) {
                    queue = new java.util.ArrayDeque<Integer>();
                    slots.put(key, queue);
                }
                queue.add(Integer.valueOf(s));
            }
            for (int i = 0; i < rows.size(); i++) {
                Suite row = rows.get(i);
                if (row == null) {
                    continue;
                }
                java.util.ArrayDeque<Integer> queue = slots.get(projectKey(row));
                if (queue == null || queue.isEmpty()) {
                    fresh.add(row);
                    continue;
                }
                int s = queue.removeFirst().intValue();
                keep[s] = true;
                placed[s] = row;
            }
        }
        for (int s = 0; s < spans.size(); s++) {
            if (!keep[s] || placed[s] == null) {
                continue;
            }
            patchChangedValues(sheet, header0, spans.get(s)[0], placed[s].fields);
            placed[s].sheetRow0 = spans.get(s)[0];
            placed[s].deleted = false;
        }
        for (int s = spans.size() - 1; s >= 0; s--) {
            if (keep[s]) {
                continue;
            }
            removeRows(sheet, spans.get(s)[0], spans.get(s)[1]);
        }
        if (!fresh.isEmpty()) {
            appendFullBlocks(sheet, header0, template, srcStartExcel, srcEndExcel, fresh);
        }
    }

    private static void appendFullBlocks(Sheet sheet, int header0, List<RowSnap> template,
                                          int srcStartExcel, int srcEndExcel, List<Suite> fresh) {
        if (template == null || template.isEmpty() || fresh == null || fresh.isEmpty()) {
            return;
        }
        List<int[]> now = suiteSpans(sheet, header0);
        int start = now.isEmpty() ? header0 + 1 : now.get(now.size() - 1)[1] + 1;
        int blockLen = template.size();
        openRows(sheet, start, fresh.size() * blockLen);
        for (int i = 0; i < fresh.size(); i++) {
            int at = start + i * blockLen;
            int delta = (at + 1) - srcStartExcel;
            writeBlock(sheet, at, template, srcStartExcel, srcEndExcel, delta);
            writeFields(sheet, header0, at, fresh.get(i).fields);
            fresh.get(i).sheetRow0 = at;
            fresh.get(i).deleted = false;
        }
    }

    /** 下一行仍是销售预测，说明现在是一行一条，不是一套多行。 */
    private static boolean isFullSuiteBlock(Sheet sheet, int header0, List<int[]> spans, List<RowSnap> template) {
        if (sheet == null || spans == null || spans.isEmpty() || template == null || template.size() < 2) {
            return false;
        }
        int bizCol = columnOf(sheet, header0, "业务分类");
        if (bizCol < 0) {
            return false;
        }
        String second = ModelProdSalesCellReader.read(sheet, spans.get(0)[0] + 1, bizCol);
        return second != null && !second.trim().isEmpty()
                && !ModelProdSalesConstants.isSalesForecastBizCategory(second);
    }

    /** 每个项目展开成一套：销售预测、瓶颈、良率、周期、各厂比例。项目信息只写套首行。 */
    private static void writeSuiteBlocks(Sheet sheet, int header0, int insertAt, List<Suite> rows, RowSnap styleRow) {
        String[] cats = ModelProdSalesConstants.activeDateTemplateBizCategories();
        if (cats == null || cats.length == 0) {
            cats = ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES;
        }
        int bizCol = columnOf(sheet, header0, "业务分类");
        int newLen = rows.size() * cats.length;
        openRows(sheet, insertAt, newLen);
        widenProjectColumns(sheet);
        for (int i = 0; i < rows.size(); i++) {
            int start = insertAt + i * cats.length;
            for (int j = 0; j < cats.length; j++) {
                Row row = sheet.getRow(start + j);
                if (row == null) {
                    row = sheet.createRow(start + j);
                }
                if (styleRow != null) {
                    row.setHeight(styleRow.height);
                    for (CellSnap one : styleRow.cells) {
                        Cell cell = row.getCell(one.col);
                        if (cell == null) {
                            cell = row.createCell(one.col);
                        }
                        if (j == 0 && one.col != bizCol && !isProjectInfoColumn(sheet, header0, one.col)) {
                            if (one.formula != null) {
                                cell.setCellFormula(one.formula);
                            } else if (one.numeric) {
                                cell.setCellValue(one.number);
                            } else if (one.booleanValue) {
                                cell.setCellValue(one.bool);
                            } else if (one.textValue) {
                                cell.setCellValue(one.text == null ? "" : one.text);
                            } else {
                                cell.setBlank();
                            }
                        } else {
                            cell.setBlank();
                        }
                        if (one.style != null) {
                            cell.setCellStyle(one.style);
                        }
                    }
                }
                if (bizCol >= 0) {
                    Cell biz = row.getCell(bizCol);
                    if (biz == null) {
                        biz = row.createCell(bizCol);
                    }
                    biz.setCellValue(cats[j]);
                }
            }
            writeFields(sheet, header0, start, rows.get(i).fields);
            if (bizCol >= 0) {
                Cell biz = cellAt(sheet, start, bizCol);
                biz.setCellValue(cats[0]);
            }
            rows.get(i).sheetRow0 = start;
            rows.get(i).deleted = false;
        }
    }

    /** 腾出空行。不用 {@link Sheet#shiftRows}，那个方法会把整本公式拿去解析，LET 会变成 #REF!。 */
    private static void openRows(Sheet sheet, int insertAt, int newLen) {
        if (newLen <= 0) {
            return;
        }
        int last = sheet.getLastRowNum();
        if (last >= insertAt) {
            insertRowsNoParser(sheet, insertAt, newLen);
        }
        for (int r = insertAt; r < insertAt + newLen; r++) {
            Row old = sheet.getRow(r);
            if (old != null) {
                sheet.removeRow(old);
            }
        }
    }

    private static void insertRowsNoParser(Sheet sheet, int insertAt, int count) {
        ModelProdSalesFormulaRowShift.rewriteInsertedRows(
                sheet.getWorkbook(), sheet.getSheetName(), insertAt, count);
        int last = sheet.getLastRowNum();
        for (int r = last; r >= insertAt; r--) {
            Row src = sheet.getRow(r);
            Row existing = sheet.getRow(r + count);
            if (existing != null) {
                sheet.removeRow(existing);
            }
            if (src == null) {
                continue;
            }
            Row dest = sheet.createRow(r + count);
            dest.setHeight(src.getHeight());
            short lastCell = src.getLastCellNum();
            for (int c = 0; c < lastCell; c++) {
                Cell old = src.getCell(c);
                if (old == null) {
                    continue;
                }
                copyCell(old, dest.createCell(c));
            }
            sheet.removeRow(src);
        }
        shiftMergesDown(sheet, insertAt, count);
    }

    private static void copyCell(Cell from, Cell to) {
        to.setCellStyle(from.getCellStyle());
        CellType type = from.getCellType();
        if (type == CellType.FORMULA) {
            try {
                to.setCellFormula(ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(from));
            } catch (RuntimeException ex) {
                to.setBlank();
            }
        } else if (type == CellType.NUMERIC) {
            to.setCellValue(from.getNumericCellValue());
        } else if (type == CellType.BOOLEAN) {
            to.setCellValue(from.getBooleanCellValue());
        } else if (type == CellType.STRING) {
            to.setCellValue(from.getStringCellValue());
        } else if (type == CellType.BLANK) {
            to.setBlank();
        }
    }

    private static void shiftMergesDown(Sheet sheet, int insertAt, int count) {
        List<org.apache.poi.ss.util.CellRangeAddress> next =
                new ArrayList<org.apache.poi.ss.util.CellRangeAddress>();
        for (int i = sheet.getNumMergedRegions() - 1; i >= 0; i--) {
            org.apache.poi.ss.util.CellRangeAddress region = sheet.getMergedRegion(i);
            sheet.removeMergedRegion(i);
            if (region == null) {
                continue;
            }
            int first = region.getFirstRow();
            int end = region.getLastRow();
            if (end < insertAt) {
                next.add(region);
            } else if (first >= insertAt) {
                next.add(new org.apache.poi.ss.util.CellRangeAddress(
                        first + count, end + count, region.getFirstColumn(), region.getLastColumn()));
            } else {
                next.add(new org.apache.poi.ss.util.CellRangeAddress(
                        first, end + count, region.getFirstColumn(), region.getLastColumn()));
            }
        }
        for (int i = 0; i < next.size(); i++) {
            org.apache.poi.ss.util.CellRangeAddress region = next.get(i);
            ModelProdSalesSheetBuilder.addMergeUnchecked(sheet, region.getFirstRow(), region.getLastRow(),
                    region.getFirstColumn(), region.getLastColumn());
        }
    }

    private static boolean isProjectInfoColumn(Sheet sheet, int header0, int col) {
        String name = ModelProdSalesCellReader.read(sheet, header0, col);
        if (name == null) {
            return false;
        }
        String header = name.trim();
        if (ModelProdSalesProjectInfoLinkSupport.isProjectInfoHeader(header)) {
            return true;
        }
        return ModelProdSalesHeaderNames.same(header, "业务分类");
    }

    private static void widenProjectColumns(Sheet sheet) {
        int n = ModelProdSalesColumnWidths.FIXED_COL_CHARS.length;
        for (int c = 0; c < n; c++) {
            int width = ModelProdSalesColumnWidths.fixedColWidth(c);
            if (width > 0) {
                sheet.setColumnWidth(c, width);
            }
        }
    }

    private static Cell cellAt(Sheet sheet, int row0, int col) {
        Row row = sheet.getRow(row0);
        if (row == null) {
            row = sheet.createRow(row0);
        }
        Cell cell = row.getCell(col);
        if (cell == null) {
            cell = row.createCell(col);
        }
        return cell;
    }

    private static List<RowSnap> snapshotBlock(Sheet sheet, int start0, int end0) {
        List<RowSnap> rows = new ArrayList<RowSnap>();
        for (int r = start0; r <= end0; r++) {
            Row row = sheet.getRow(r);
            RowSnap snap = new RowSnap();
            snap.height = row == null ? sheet.getDefaultRowHeight() : row.getHeight();
            if (row != null) {
                short last = row.getLastCellNum();
                for (int c = 0; c < last; c++) {
                    Cell cell = row.getCell(c);
                    if (cell == null) {
                        continue;
                    }
                    CellSnap one = new CellSnap();
                    one.col = c;
                    one.style = cell.getCellStyle();
                    CellType type = cell.getCellType();
                    if (type == CellType.FORMULA) {
                        try {
                            one.formula = cell.getCellFormula();
                        } catch (RuntimeException ex) {
                            one.formula = "0";
                        }
                    } else if (type == CellType.NUMERIC) {
                        one.number = cell.getNumericCellValue();
                        one.numeric = true;
                    } else if (type == CellType.BOOLEAN) {
                        one.bool = cell.getBooleanCellValue();
                        one.booleanValue = true;
                    } else if (type == CellType.BLANK) {
                        one.blank = true;
                    } else {
                        one.text = cell.getStringCellValue();
                        one.textValue = true;
                    }
                    snap.cells.add(one);
                }
            }
            rows.add(snap);
        }
        return rows;
    }

    private static void writeBlock(Sheet sheet, int start0, List<RowSnap> template,
                                   int srcStartExcel, int srcEndExcel, int delta) {
        for (int i = 0; i < template.size(); i++) {
            RowSnap snap = template.get(i);
            Row row = sheet.getRow(start0 + i);
            if (row == null) {
                row = sheet.createRow(start0 + i);
            }
            row.setHeight(snap.height);
            for (CellSnap one : snap.cells) {
                Cell cell = row.getCell(one.col);
                if (cell == null) {
                    cell = row.createCell(one.col);
                }
                if (one.formula != null) {
                    cell.setCellFormula(shiftSameSheetRows(one.formula, srcStartExcel, srcEndExcel, delta));
                } else if (one.numeric) {
                    cell.setCellValue(one.number);
                } else if (one.booleanValue) {
                    cell.setCellValue(one.bool);
                } else if (one.blank) {
                    cell.setBlank();
                } else if (one.textValue) {
                    cell.setCellValue(one.text == null ? "" : one.text);
                }
                if (one.style != null) {
                    cell.setCellStyle(one.style);
                }
            }
        }
    }

    private static String shiftSameSheetRows(String formula, int srcStartExcel, int srcEndExcel, int delta) {
        if (formula == null || delta == 0) {
            return formula == null ? "0" : formula;
        }
        Matcher matcher = SAME_SHEET_ROW.matcher(formula);
        StringBuffer out = new StringBuffer();
        while (matcher.find()) {
            String col = matcher.group(1);
            String abs = matcher.group(2);
            int row = Integer.parseInt(matcher.group(3));
            if (abs.isEmpty() && row >= srcStartExcel && row <= srcEndExcel) {
                row += delta;
            }
            matcher.appendReplacement(out, Matcher.quoteReplacement(col + abs + row));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    private static final class RowSnap {
        short height;
        final List<CellSnap> cells = new ArrayList<CellSnap>();
    }

    private static final class CellSnap {
        int col;
        CellStyle style;
        String formula;
        String text;
        double number;
        boolean bool;
        boolean numeric;
        boolean booleanValue;
        boolean blank;
        boolean textValue;
    }

    private static void removeOutputBlocks(Workbook wb, List<Integer> removed) {
        if (wb == null || removed == null || removed.isEmpty()) {
            return;
        }
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (sheet == null) {
                continue;
            }
            String name = sheet.getSheetName();
            boolean group = ModelProdSalesConstants.isGroupSummarySheetName(name);
            if (!group && !ModelProdSalesConstants.isPlantOutputSheetName(name)) {
                continue;
            }
            List<int[]> blocks = salesBlocks(sheet, group);
            for (int k = removed.size() - 1; k >= 0; k--) {
                int index = removed.get(k).intValue();
                if (index < 0 || index >= blocks.size()) {
                    continue;
                }
                int[] block = blocks.get(index);
                removeRows(sheet, block[0], block[1]);
            }
        }
    }

    static List<int[]> salesBlocks(Sheet sheet, boolean group) {
        List<int[]> out = new ArrayList<int[]>();
        int header0 = ModelProdSalesSheetBalanceSupport.findHeader(sheet);
        if (header0 < 0) {
            return out;
        }
        int catCol = columnOf(sheet, header0, ModelProdSalesLayout.HEADER_CATEGORY);
        if (catCol < 0) {
            return out;
        }
        int stride = group
                ? ModelProdSalesLayout.GROUP_ROWS_PER_BLOCK
                : ModelProdSalesLayout.ROWS_PER_BLOCK;
        int last = sheet.getLastRowNum();
        int r = header0 + 1;
        while (r <= last) {
            String cat = ModelProdSalesCellReader.read(sheet, r, catCol);
            if (cat == null || !"销售预测".equals(cat.trim())) {
                r++;
                continue;
            }
            int end = Math.min(last, r + stride - 1);
            out.add(new int[]{r, end});
            r = end + 1;
        }
        return out;
    }

    static void removeRows(Sheet sheet, int start0, int end0) {
        if (sheet == null || end0 < start0) {
            return;
        }
        int last = sheet.getLastRowNum();
        if (start0 > last) {
            return;
        }
        if (end0 > last) {
            end0 = last;
        }
        List<int[]> one = new ArrayList<int[]>();
        one.add(new int[]{start0, end0});
        ModelProdSalesSheetRowDelete.deleteRanges(sheet.getWorkbook(), sheet, one);
    }

    static List<int[]> suiteSpans(Sheet sheet, int header0) {
        List<int[]> out = new ArrayList<int[]>();
        int bizCol = columnOf(sheet, header0, "业务分类");
        int last = sheet.getLastRowNum();
        if (bizCol >= 0) {
            int r = header0 + 1;
            while (r <= last) {
                String biz = ModelProdSalesCellReader.read(sheet, r, bizCol);
                if (!ModelProdSalesConstants.isSalesForecastBizCategory(biz)) {
                    r++;
                    continue;
                }
                int len = ModelProdSalesBizSuiteWalkSupport.suiteLengthAt(sheet, r, bizCol, last);
                if (len <= 0) {
                    break;
                }
                int end = Math.min(last, r + len - 1);
                out.add(new int[]{r, end});
                r = end + 1;
            }
            if (!out.isEmpty()) {
                return out;
            }
        }
        int catCol = columnOf(sheet, header0, "类别");
        int idCol = columnOf(sheet, header0, "项目号");
        int modelCol = columnOf(sheet, header0, "机种-DP/MRP");
        if (catCol >= 0) {
            int r = header0 + 1;
            while (r <= last) {
                String cat = ModelProdSalesCellReader.read(sheet, r, catCol);
                if (!"销售预测".equals(cat == null ? "" : cat.trim())) {
                    r++;
                    continue;
                }
                int end = Math.min(last, r + ModelProdSalesLayout.ROWS_PER_BLOCK - 1);
                out.add(new int[]{r, end});
                r = end + 1;
            }
            if (!out.isEmpty()) {
                return out;
            }
        }
        for (int r = header0 + 1; r <= last; r++) {
            String id = idCol < 0 ? "" : ModelProdSalesCellReader.read(sheet, r, idCol);
            String model = modelCol < 0 ? "" : ModelProdSalesCellReader.read(sheet, r, modelCol);
            if ((id == null || id.trim().isEmpty()) && (model == null || model.trim().isEmpty())) {
                continue;
            }
            out.add(new int[]{r, r});
        }
        return out;
    }

    private static int appendSuite(Sheet sheet, int header0, Map<String, String> fields) {
        List<int[]> existing = suiteSpans(sheet, header0);
        int bizCol = columnOf(sheet, header0, "业务分类");
        int start = sheet.getLastRowNum() + 1;
        if (start <= header0) {
            start = header0 + 1;
        }
        int len = 1;
        if (!existing.isEmpty() && bizCol >= 0) {
            int[] last = existing.get(existing.size() - 1);
            len = Math.max(1, last[1] - last[0] + 1);
            for (int i = 0; i < len; i++) {
                Row row = sheet.getRow(start + i);
                if (row == null) {
                    row = sheet.createRow(start + i);
                }
                String biz = ModelProdSalesCellReader.read(sheet, last[0] + i, bizCol);
                Cell cell = row.getCell(bizCol);
                if (cell == null) {
                    cell = row.createCell(bizCol);
                }
                cell.setCellValue(biz == null ? "" : biz);
            }
        } else if (bizCol >= 0) {
            Row row = sheet.createRow(start);
            Cell cell = row.createCell(bizCol);
            cell.setCellValue("销售预测（需填写厂别）");
        } else {
            sheet.createRow(start);
        }
        writeFields(sheet, header0, start, fields);
        return start;
    }

    private static LinkedHashMap<String, String> readFields(Sheet sheet, int header0, int row0) {
        LinkedHashMap<String, String> fields = new LinkedHashMap<String, String>();
        for (String header : ModelProdSalesHeaderCatalog.masterFixedHeaders()) {
            int col = columnOf(sheet, header0, header);
            String value = col < 0 ? "" : ModelProdSalesCellReader.read(sheet, row0, col);
            fields.put(header, value == null ? "" : value.trim());
        }
        return fields;
    }

    /**
     * 只改套首行里和现有值不同的格子。公式格子不改，样式不改，没变的值不写。
     */
    private static void patchChangedValues(Sheet sheet, int header0, int row0, Map<String, String> fields) {
        if (fields == null) {
            return;
        }
        Row row = sheet.getRow(row0);
        if (row == null) {
            return;
        }
        for (String header : ModelProdSalesHeaderCatalog.masterFixedHeaders()) {
            if (ModelProdSalesProjectInfoLinkSupport.HEADER_TOTAL_YIELD.equals(header)) {
                continue;
            }
            if (!fieldPresent(fields, header)) {
                continue;
            }
            int col = columnOf(sheet, header0, header);
            if (col < 0) {
                continue;
            }
            Cell cell = row.getCell(col);
            if (cell != null && cell.getCellType() == CellType.FORMULA) {
                continue;
            }
            String next = ModelProdSalesConstants.fixedFieldValue(fields, header);
            if (next == null) {
                next = "";
            }
            String current = cell == null ? "" : ModelProdSalesCellReader.read(sheet, row0, col);
            if (current == null) {
                current = "";
            }
            if (next.equals(current.trim())) {
                continue;
            }
            if (cell == null) {
                cell = row.createCell(col);
            }
            cell.setCellValue(next);
        }
    }

    private static boolean fieldPresent(Map<String, String> fields, String header) {
        for (String key : fields.keySet()) {
            if (key != null && ModelProdSalesHeaderNames.same(key, header)) {
                return true;
            }
        }
        return false;
    }

    static void writeFields(Sheet sheet, int header0, int row0, Map<String, String> fields) {
        if (fields == null) {
            return;
        }
        Row row = sheet.getRow(row0);
        if (row == null) {
            row = sheet.createRow(row0);
        }
        for (String header : ModelProdSalesHeaderCatalog.masterFixedHeaders()) {
            if (ModelProdSalesProjectInfoLinkSupport.HEADER_TOTAL_YIELD.equals(header)) {
                continue;
            }
            boolean present = false;
            for (String key : fields.keySet()) {
                if (key != null && ModelProdSalesHeaderNames.same(key, header)) {
                    present = true;
                    break;
                }
            }
            if (!present) {
                continue;
            }
            int col = columnOf(sheet, header0, header);
            if (col < 0) {
                continue;
            }
            Cell cell = row.getCell(col);
            if (cell == null) {
                cell = row.createCell(col);
            }
            String value = ModelProdSalesConstants.fixedFieldValue(fields, header);
            cell.setCellValue(value == null ? "" : value);
        }
    }

    private static Map<Integer, String[]> readKeySheet(Workbook wb) {
        Map<Integer, String[]> out = new LinkedHashMap<Integer, String[]>();
        Sheet keys = wb.getSheet(KEY_SHEET);
        if (keys == null) {
            return out;
        }
        int last = keys.getLastRowNum();
        for (int r = 1; r <= last; r++) {
            String uid = ModelProdSalesCellReader.read(keys, r, 0);
            String rowText = ModelProdSalesCellReader.read(keys, r, 1);
            String deleted = ModelProdSalesCellReader.read(keys, r, 2);
            if (uid == null || uid.trim().isEmpty() || rowText == null || rowText.trim().isEmpty()) {
                continue;
            }
            try {
                int excelRow = Integer.parseInt(rowText.trim());
                out.put(Integer.valueOf(excelRow), new String[]{uid.trim(), "1".equals(deleted == null ? "" : deleted.trim()) ? "1" : "0"});
            } catch (NumberFormatException ex) {
                // 跳过坏行
            }
        }
        return out;
    }

    private static void writeKeySheet(Workbook wb, List<Suite> suites) {
        int index = wb.getSheetIndex(KEY_SHEET);
        if (index >= 0) {
            wb.removeSheetAt(index);
        }
        Sheet keys = wb.createSheet(KEY_SHEET);
        Row head = keys.createRow(0);
        head.createCell(0).setCellValue("suite_uid");
        head.createCell(1).setCellValue("excel_row");
        head.createCell(2).setCellValue("delete_mark");
        int r = 1;
        for (Suite suite : suites) {
            if (suite == null || suite.sheetRow0 < 0) {
                continue;
            }
            if (suite.uid == null || suite.uid.isEmpty()) {
                suite.uid = newUid();
            }
            Row row = keys.createRow(r++);
            row.createCell(0).setCellValue(suite.uid);
            row.createCell(1).setCellValue(suite.sheetRow0 + 1);
            row.createCell(2).setCellValue(suite.deleted ? "1" : "0");
        }
        int keyIndex = wb.getSheetIndex(keys);
        if (wb instanceof org.apache.poi.xssf.usermodel.XSSFWorkbook) {
            ((org.apache.poi.xssf.usermodel.XSSFWorkbook) wb).setSheetVisibility(
                    keyIndex, org.apache.poi.ss.usermodel.SheetVisibility.VERY_HIDDEN);
        } else {
            wb.setSheetHidden(keyIndex, true);
        }
        wb.setActiveSheet(0);
    }

    static int findHeader(Sheet sheet) {
        int found = -1;
        int last = Math.min(sheet.getLastRowNum(), 40);
        for (int r = 0; r <= last; r++) {
            if (columnOf(sheet, r, "项目号") >= 0) {
                found = r;
            }
        }
        return found;
    }

    static int columnOf(Sheet sheet, int header0, String name) {
        if (sheet == null || header0 < 0 || name == null) {
            return -1;
        }
        Row row = sheet.getRow(header0);
        if (row == null) {
            return -1;
        }
        short n = row.getLastCellNum();
        for (int c = 0; c < n; c++) {
            Cell cell = row.getCell(c);
            if (cell != null && cell.getCellType() == CellType.FORMULA) {
                continue;
            }
            String text = ModelProdSalesCellReader.read(sheet, header0, c);
            if (text != null && ModelProdSalesHeaderNames.same(name, text)) {
                return c;
            }
        }
        return -1;
    }
}
