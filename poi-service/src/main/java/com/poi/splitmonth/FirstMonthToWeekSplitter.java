package com.poi.splitmonth;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import com.poi.bottleneck.integrate.BottleneckPlanWeekHdr;
import com.poi.bottleneck.integrate.BottleneckSheetResolver;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 投产计划 / 到料计划 / 瓶颈汇总明细：投产拆第一个月；
 * 到料从第一个月拆到与投产目标月对齐；瓶颈表拆投产+到料涉及的全部月份（表头存在则拆）。
 * 周表头 M/D`M/D，并套用周表头样式；周数值 = 月 / 4。
 */
public final class FirstMonthToWeekSplitter {

    public static final int WEEKS_PER_MONTH = 4;

    private enum SheetProfile {
        PLAN, ARRIVE, OUTPUT
    }

    private FirstMonthToWeekSplitter() {
    }

    public static Map<String, Object> inspect(Workbook wb) {
        Map<String, Object> meta = new LinkedHashMap<>();
        if (wb == null) {
            meta.put("plan_first_month", "");
            meta.put("arrive_first_month", "");
            meta.put("hint", "工作簿为空");
            return meta;
        }
        prepareInspectMeta(wb, meta, resolveSyncSplitYearMonths(
                findSheet(wb, BottleneckConstants.SHEET_PLAN),
                findSheet(wb, BottleneckConstants.SHEET_ARRIVE)));
        meta.put("hint", buildHint(meta));
        return meta;
    }

    public static Map<String, Object> split(Workbook wb) {
        return split(wb, null);
    }

    public static Map<String, Object> split(Workbook wb, java.util.List<String> selectedOutputSheetNames) {
        Map<String, Object> meta = new LinkedHashMap<>();
        List<String> changed = new ArrayList<>();
        if (wb == null) {
            meta.put("changed_sheets", changed);
            meta.put("summary", "工作簿为空");
            return meta;
        }
        Sheet plan = findSheet(wb, BottleneckConstants.SHEET_PLAN);
        Sheet arrive = findSheet(wb, BottleneckConstants.SHEET_ARRIVE);
        int[] planTargetYm = resolvePlanTargetYearMonth(plan);
        List<int[]> syncYms = resolveSyncSplitYearMonths(plan, arrive);
        prepareInspectMeta(wb, meta, syncYms);
        splitFirstMonthOnce(plan, SheetProfile.PLAN, changed);
        splitArriveUntilSynced(arrive, planTargetYm, changed);
        List<Sheet> outputs = findOutputSheets(wb);
        if (selectedOutputSheetNames != null && !selectedOutputSheetNames.isEmpty()) {
            List<Sheet> filtered = new ArrayList<>();
            for (Sheet sh : outputs) {
                if (selectedOutputSheetNames.contains(sh.getSheetName())) {
                    filtered.add(sh);
                }
            }
            outputs = filtered;
        }
        for (Sheet output : outputs) {
            splitOutputSyncedMonths(output, syncYms, changed);
        }
        meta.put("changed_sheets", changed);
        String hint = String.valueOf(meta.getOrDefault("hint", "")).trim();
        if (hint.isEmpty()) {
            meta.put("hint", buildHint(meta));
            hint = String.valueOf(meta.get("hint")).trim();
        }
        if (changed.isEmpty()) {
            meta.put("summary", hint.isEmpty()
                    ? "未找到可拆的月份列（投产计划 / 到料计划 / 瓶颈汇总明细）"
                    : hint);
        } else {
            meta.put("summary", hint.isEmpty()
                    ? "已拆月成周：" + String.join("、", changed)
                    : hint.replace("将拆成", "已拆成").replace("将拆 ", "已拆 "));
        }
        return meta;
    }

    private static void prepareInspectMeta(Workbook wb, Map<String, Object> meta, List<int[]> syncYms) {
        Sheet plan = findSheet(wb, BottleneckConstants.SHEET_PLAN);
        Sheet arrive = findSheet(wb, BottleneckConstants.SHEET_ARRIVE);
        int[] planTargetYm = resolvePlanTargetYearMonth(plan);
        meta.put("plan_sync_month", resolvePlanTargetMonthHdr(plan));
        meta.put("sync_split_count", syncYms == null ? 0 : syncYms.size());
        fillInspect(meta, "plan", plan, SheetProfile.PLAN, null, "投产计划", null);
        fillInspect(meta, "arrive", arrive, SheetProfile.ARRIVE, planTargetYm, "到料计划", null);
        List<Sheet> outputs = findOutputSheets(wb);
        meta.put("output_sheet_count", outputs.size());
        String outPrefix = BottleneckConstants.OUT_PREFIX.trim().toLowerCase(Locale.ROOT);
        boolean anyDefault = false;
        List<Map<String, Object>> candidates = new ArrayList<>();
        List<String> outputNames = new ArrayList<>();
        for (int i = 0; i < outputs.size(); i++) {
            Sheet sh = outputs.get(i);
            String key = "output_" + i;
            outputNames.add(sh.getSheetName());
            String n = sh.getSheetName() == null ? "" : sh.getSheetName().toLowerCase(Locale.ROOT);
            boolean defaultChecked = !outPrefix.isEmpty()
                    && (n.contains(outPrefix)
                    || n.contains("瓶颈明细")
                    || n.contains("瓶颈汇总"));
            anyDefault = anyDefault || defaultChecked;
            Map<String, Object> c = new LinkedHashMap<>();
            c.put("name", sh.getSheetName());
            c.put("defaultChecked", defaultChecked);
            candidates.add(c);
            fillInspect(meta, key, sh, SheetProfile.OUTPUT, planTargetYm, sh.getSheetName(), syncYms);
        }
        if (!anyDefault && !candidates.isEmpty()) {
            for (Map<String, Object> c : candidates) {
                c.put("defaultChecked", true);
            }
        }
        meta.put("output_sheet_candidates", candidates);
        meta.put("output_sheet_names", outputNames);
    }

    /** 瓶颈表：从左到右拆所有与投产/到料同步月份匹配的月列 */
    private static void splitOutputSyncedMonths(Sheet sheet, List<int[]> syncYms, List<String> changed) {
        if (sheet == null || syncYms == null || syncYms.isEmpty()) {
            return;
        }
        int startCol1 = resolveStartCol(sheet, SheetProfile.OUTPUT);
        int hdrRow = resolveHeaderRow(sheet, SheetProfile.OUTPUT, startCol1);
        while (true) {
            int monthCol = findLeftmostMonthColInSyncSet(sheet, hdrRow, startCol1, syncYms);
            if (monthCol < 1) {
                break;
            }
            String monthHdr = BottleneckPlanWeekHdr.textAt(sheet, hdrRow, monthCol);
            if (!splitSheet(sheet, hdrRow, monthCol, monthHdr)) {
                break;
            }
            markChanged(sheet, changed);
        }
    }

    /** 投产+到料本次将拆的全部月份（去重、按时间升序） */
    private static List<int[]> resolveSyncSplitYearMonths(Sheet plan, Sheet arrive) {
        List<int[]> result = new ArrayList<>();
        LinkedHashMap<String, int[]> seen = new LinkedHashMap<>();
        int[] planTargetYm = resolvePlanTargetYearMonth(plan);
        if (arrive != null) {
            int startCol1 = resolveStartCol(arrive, SheetProfile.ARRIVE);
            int hdrRow = resolveHeaderRow(arrive, SheetProfile.ARRIVE, startCol1);
            for (Map<String, Object> item : listArriveMonthsToSplit(arrive, hdrRow, startCol1, planTargetYm)) {
                Object monthObj = item.get("month");
                if (monthObj == null) {
                    continue;
                }
                int[] ym = BottleneckPlanWeekHdr.parseYearMonth(String.valueOf(monthObj));
                putYmUnique(seen, ym);
            }
        }
        putYmUnique(seen, planTargetYm);
        result.addAll(seen.values());
        result.sort((a, b) -> compareYearMonth(a, b));
        return result;
    }

    private static void putYmUnique(Map<String, int[]> seen, int[] ym) {
        if (ym == null || ym.length < 2) {
            return;
        }
        seen.put(ym[0] + "-" + ym[1], new int[]{ym[0], ym[1]});
    }

    private static boolean isYearMonthInSyncSet(int[] ym, List<int[]> syncYms) {
        if (ym == null || syncYms == null) {
            return false;
        }
        for (int[] s : syncYms) {
            if (yearMonthEquals(ym, s)) {
                return true;
            }
        }
        return false;
    }

    /** 从左到右找第一个表头在同步月份集合内的月列 */
    private static int findLeftmostMonthColInSyncSet(Sheet sheet, int hdrRow1, int startCol1,
                                                   List<int[]> syncYms) {
        int last = lastUsedCol(sheet) + 1;
        for (int c = startCol1; c <= last; c++) {
            String h = BottleneckPlanWeekHdr.textAt(sheet, hdrRow1, c);
            if (!BottleneckPlanWeekHdr.isStrictMonthHeaderText(h)) {
                continue;
            }
            int[] ym = BottleneckPlanWeekHdr.parseYearMonth(h);
            if (isYearMonthInSyncSet(ym, syncYms)) {
                return c;
            }
        }
        return 0;
    }

    /** 瓶颈表预览：列出表头上存在且属于同步月份的月列 */
    private static List<Map<String, Object>> listSyncedMonthColsOnSheet(Sheet sheet, int hdrRow1, int startCol1,
                                                                        List<int[]> syncYms) {
        List<Map<String, Object>> items = new ArrayList<>();
        if (sheet == null || syncYms == null || syncYms.isEmpty()) {
            return items;
        }
        int last = lastUsedCol(sheet) + 1;
        for (int c = startCol1; c <= last; c++) {
            String monthHdr = BottleneckPlanWeekHdr.textAt(sheet, hdrRow1, c);
            if (!BottleneckPlanWeekHdr.isStrictMonthHeaderText(monthHdr)) {
                continue;
            }
            int[] ym = BottleneckPlanWeekHdr.parseYearMonth(monthHdr);
            if (!isYearMonthInSyncSet(ym, syncYms)) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("month", monthHdr);
            item.put("col", org.apache.poi.ss.util.CellReference.convertNumToColString(c - 1));
            item.put("week_headers", Arrays.asList(BottleneckPlanWeekHdr.fourWeekRangeHeaders(ym[0], ym[1])));
            items.add(item);
        }
        return items;
    }

    private static void splitFirstMonthOnce(Sheet sheet, SheetProfile profile, List<String> changed) {
        if (sheet == null) {
            return;
        }
        int startCol1 = resolveStartCol(sheet, profile);
        int hdrRow = resolveHeaderRow(sheet, profile, startCol1);
        int monthCol = findFirstMonthCol(sheet, hdrRow, startCol1);
        if (monthCol < 1) {
            return;
        }
        String monthHdr = BottleneckPlanWeekHdr.textAt(sheet, hdrRow, monthCol);
        if (splitSheet(sheet, hdrRow, monthCol, monthHdr)) {
            markChanged(sheet, changed);
        }
    }

    /** 到料从第一个月起逐月拆，直到与投产目标月对齐（含目标月） */
    private static void splitArriveUntilSynced(Sheet sheet, int[] planTargetYm, List<String> changed) {
        if (sheet == null) {
            return;
        }
        int startCol1 = resolveStartCol(sheet, SheetProfile.ARRIVE);
        int hdrRow = resolveHeaderRow(sheet, SheetProfile.ARRIVE, startCol1);
        while (true) {
            int monthCol = findFirstMonthCol(sheet, hdrRow, startCol1);
            if (monthCol < 1) {
                break;
            }
            String monthHdr = BottleneckPlanWeekHdr.textAt(sheet, hdrRow, monthCol);
            int[] ym = BottleneckPlanWeekHdr.parseYearMonth(monthHdr);
            if (ym == null || !splitSheet(sheet, hdrRow, monthCol, monthHdr)) {
                break;
            }
            markChanged(sheet, changed);
            if (planTargetYm == null || yearMonthEquals(ym, planTargetYm)) {
                break;
            }
            if (compareYearMonth(ym, planTargetYm) > 0) {
                break;
            }
        }
    }

    private static void markChanged(Sheet sheet, List<String> changed) {
        String name = sheet.getSheetName();
        if (name != null && !changed.contains(name)) {
            changed.add(name);
        }
    }

    /** @return 投产计划将要拆的目标年月；无投产或无月列则 null */
    private static int[] resolvePlanTargetYearMonth(Sheet plan) {
        if (plan == null) {
            return null;
        }
        int startCol1 = resolveStartCol(plan, SheetProfile.PLAN);
        int hdrRow = resolveHeaderRow(plan, SheetProfile.PLAN, startCol1);
        int monthCol = findFirstMonthCol(plan, hdrRow, startCol1);
        if (monthCol < 1) {
            return null;
        }
        return BottleneckPlanWeekHdr.parseYearMonth(BottleneckPlanWeekHdr.textAt(plan, hdrRow, monthCol));
    }

    private static String resolvePlanTargetMonthHdr(Sheet plan) {
        if (plan == null) {
            return "";
        }
        int startCol1 = resolveStartCol(plan, SheetProfile.PLAN);
        int hdrRow = resolveHeaderRow(plan, SheetProfile.PLAN, startCol1);
        int monthCol = findFirstMonthCol(plan, hdrRow, startCol1);
        if (monthCol < 1) {
            return "";
        }
        return BottleneckPlanWeekHdr.textAt(plan, hdrRow, monthCol);
    }

    private static void fillInspect(Map<String, Object> meta, String key, Sheet sheet, SheetProfile profile,
                                    int[] planTargetYm, String label, List<int[]> syncYms) {
        meta.put(key + "_sheet_found", sheet != null);
        meta.put(key + "_sheet_name", sheet == null ? "" : sheet.getSheetName());
        meta.put(key + "_label", label);
        if (sheet == null) {
            meta.put(key + "_first_month", "");
            meta.put(key + "_col", "");
            meta.put(key + "_header_row", 0);
            meta.put(key + "_week_headers", Collections.emptyList());
            return;
        }
        int startCol1 = resolveStartCol(sheet, profile);
        int hdrRow = resolveHeaderRow(sheet, profile, startCol1);
        if (profile == SheetProfile.OUTPUT && syncYms != null && !syncYms.isEmpty()) {
            List<Map<String, Object>> splitItems = listSyncedMonthColsOnSheet(sheet, hdrRow, startCol1, syncYms);
            meta.put(key + "_split_items", splitItems);
            meta.put(key + "_split_count", splitItems.size());
            if (splitItems.isEmpty()) {
                meta.put(key + "_first_month", "");
                meta.put(key + "_col", "");
                meta.put(key + "_week_headers", Collections.emptyList());
                meta.put(key + "_header_row", hdrRow);
                return;
            }
            Map<String, Object> first = splitItems.get(0);
            meta.put(key + "_first_month", first.get("month"));
            meta.put(key + "_col", first.get("col"));
            meta.put(key + "_week_headers", first.get("week_headers"));
            meta.put(key + "_header_row", hdrRow);
            return;
        }
        if (profile == SheetProfile.ARRIVE && planTargetYm != null) {
            List<Map<String, Object>> splitItems = listArriveMonthsToSplit(sheet, hdrRow, startCol1, planTargetYm);
            meta.put(key + "_split_items", splitItems);
            meta.put(key + "_split_count", splitItems.size());
            if (splitItems.isEmpty()) {
                meta.put(key + "_first_month", "");
                meta.put(key + "_col", "");
                meta.put(key + "_week_headers", Collections.emptyList());
                return;
            }
            Map<String, Object> first = splitItems.get(0);
            meta.put(key + "_first_month", first.get("month"));
            meta.put(key + "_col", first.get("col"));
            meta.put(key + "_week_headers", first.get("week_headers"));
            meta.put(key + "_header_row", hdrRow);
            return;
        }
        int monthCol = findFirstMonthCol(sheet, hdrRow, startCol1);
        meta.put(key + "_header_row", hdrRow);
        if (monthCol < 1) {
            meta.put(key + "_first_month", "");
            meta.put(key + "_col", "");
            meta.put(key + "_week_headers", Collections.emptyList());
            return;
        }
        String monthHdr = BottleneckPlanWeekHdr.textAt(sheet, hdrRow, monthCol);
        int[] ym = BottleneckPlanWeekHdr.parseYearMonth(monthHdr);
        int year = ym != null ? ym[0] : 2026;
        int month = ym != null ? ym[1] : 1;
        meta.put(key + "_first_month", monthHdr);
        meta.put(key + "_col", org.apache.poi.ss.util.CellReference.convertNumToColString(monthCol - 1));
        meta.put(key + "_week_headers", Arrays.asList(BottleneckPlanWeekHdr.fourWeekRangeHeaders(year, month)));
    }

    /** 到料预览：从第一个月列起，连续列出需拆月份直至与投产目标月对齐 */
    private static List<Map<String, Object>> listArriveMonthsToSplit(Sheet sheet, int hdrRow1, int startCol1,
                                                                     int[] planTargetYm) {
        List<Map<String, Object>> items = new ArrayList<>();
        int last = lastUsedCol(sheet) + 1;
        int c = findFirstMonthCol(sheet, hdrRow1, startCol1);
        while (c > 0) {
            String monthHdr = BottleneckPlanWeekHdr.textAt(sheet, hdrRow1, c);
            int[] ym = BottleneckPlanWeekHdr.parseYearMonth(monthHdr);
            if (ym == null) {
                break;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("month", monthHdr);
            item.put("col", org.apache.poi.ss.util.CellReference.convertNumToColString(c - 1));
            item.put("week_headers", Arrays.asList(BottleneckPlanWeekHdr.fourWeekRangeHeaders(ym[0], ym[1])));
            items.add(item);
            if (planTargetYm == null || yearMonthEquals(ym, planTargetYm)) {
                break;
            }
            if (compareYearMonth(ym, planTargetYm) > 0) {
                break;
            }
            int nextCol = findNextPeriodCol(sheet, hdrRow1, c + 1, last);
            if (nextCol < 1) {
                break;
            }
            String nextHdr = BottleneckPlanWeekHdr.textAt(sheet, hdrRow1, nextCol);
            if (!BottleneckPlanWeekHdr.isStrictMonthHeaderText(nextHdr)) {
                break;
            }
            int[] ym2 = BottleneckPlanWeekHdr.parseYearMonth(nextHdr);
            if (!BottleneckPlanWeekHdr.isConsecutiveCalendarMonth(ym, ym2)) {
                break;
            }
            c = nextCol;
        }
        return items;
    }

    static String buildHint(Map<String, Object> meta) {
        StringBuilder sb = new StringBuilder();
        appendHintLine(sb, formatSheetHint(meta, "plan"));
        appendHintLine(sb, formatSheetHint(meta, "arrive"));
        Object namesObj = meta.get("output_sheet_names");
        if (namesObj instanceof List) {
            List<?> names = (List<?>) namesObj;
            for (int i = 0; i < names.size(); i++) {
                appendHintLine(sb, formatSheetHint(meta, "output_" + i));
            }
        }
        return sb.toString().trim();
    }

    private static void appendHintLine(StringBuilder sb, String line) {
        if (line == null || line.isEmpty()) {
            return;
        }
        if (sb.length() > 0) {
            sb.append("\n");
        }
        sb.append(line);
    }

    private static String formatSheetHint(Map<String, Object> meta, String key) {
        String label = String.valueOf(meta.getOrDefault(key + "_label", key));
        if ("arrive".equals(key) || key.startsWith("output_")) {
            Object itemsObj = meta.get(key + "_split_items");
            if (itemsObj instanceof List) {
                List<?> items = (List<?>) itemsObj;
                if (items.size() > 1) {
                    return formatMultiMonthHint(label, items, meta);
                }
            }
        }
        String month = String.valueOf(meta.getOrDefault(key + "_first_month", "")).trim();
        String col = String.valueOf(meta.getOrDefault(key + "_col", "")).trim();
        if (month.isEmpty()) {
            boolean found = Boolean.TRUE.equals(meta.get(key + "_sheet_found"));
            return found
                    ? label + "第一个月：未找到"
                    : label + "：未找到该 Sheet";
        }
        String loc = col.isEmpty() ? month : month + "（" + col + "列）";
        Object weeksObj = meta.get(key + "_week_headers");
        String weeks = "";
        if (weeksObj instanceof List) {
            List<?> list = (List<?>) weeksObj;
            if (!list.isEmpty()) {
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < list.size(); i++) {
                    if (i > 0) {
                        sb.append("、");
                    }
                    sb.append(String.valueOf(list.get(i)));
                }
                weeks = "，将拆成 " + sb;
            }
        }
        return label + "第一个月：" + loc + weeks;
    }

    private static String formatMultiMonthHint(String label, List<?> items, Map<String, Object> meta) {
        String planSync = String.valueOf(meta.getOrDefault("plan_sync_month", "")).trim();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < items.size(); i++) {
            if (!(items.get(i) instanceof Map)) {
                continue;
            }
            if (i > 0) {
                sb.append("\n");
            }
            Map<?, ?> item = (Map<?, ?>) items.get(i);
            String ord = ordinalMonthLabel(i + 1);
            Object monthObj = item.get("month");
            Object colObj = item.get("col");
            String month = monthObj == null ? "" : String.valueOf(monthObj).trim();
            String col = colObj == null ? "" : String.valueOf(colObj).trim();
            String loc = col.isEmpty() ? month : month + "（" + col + "列）";
            String weeks = formatWeekList(item.get("week_headers"));
            sb.append(label).append(ord).append("：").append(loc);
            if (!weeks.isEmpty()) {
                sb.append("，将拆成 ").append(weeks);
            }
            if (i == items.size() - 1 && !planSync.isEmpty() && items.size() > 1) {
                sb.append("（同步至投产 ").append(planSync).append("）");
            }
        }
        return sb.toString();
    }

    private static String ordinalMonthLabel(int n) {
        if (n == 1) {
            return "第一个月";
        }
        if (n == 2) {
            return "第二个月";
        }
        if (n == 3) {
            return "第三个月";
        }
        return "第" + n + "个月";
    }

    private static String formatWeekList(Object weeksObj) {
        if (!(weeksObj instanceof List)) {
            return "";
        }
        List<?> list = (List<?>) weeksObj;
        if (list.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) {
                sb.append("、");
            }
            sb.append(String.valueOf(list.get(i)));
        }
        return sb.toString();
    }

    private static boolean yearMonthEquals(int[] a, int[] b) {
        return a != null && b != null && a[0] == b[0] && a[1] == b[1];
    }

    private static int compareYearMonth(int[] a, int[] b) {
        if (a == null || b == null) {
            return 0;
        }
        return (a[0] * 12 + a[1]) - (b[0] * 12 + b[1]);
    }

    static int resolveStartCol(Sheet sheet, SheetProfile profile) {
        switch (profile) {
            case PLAN:
                return BottleneckConstants.PLAN_COL_WEEK_START;
            case OUTPUT:
                return BottleneckConstants.COL_WEEK_START;
            case ARRIVE:
            default:
                int pnCol = findArrivePnCol(sheet);
                return pnCol > 0 ? pnCol + 1 : 1;
        }
    }

    private static int resolveHeaderRow(Sheet sheet, SheetProfile profile, int startCol1) {
        if (profile == SheetProfile.OUTPUT) {
            return BottleneckConstants.ROW_HDR;
        }
        return detectHeaderRow(sheet, startCol1);
    }

    /** 到料计划：前 8 行精确匹配「料号/物料号」等，避开「辅助列」 */
    private static int findArrivePnCol(Sheet sheet) {
        if (sheet == null) {
            return 0;
        }
        String[] names = {"料号", "物料号", "BOM料号", "PN"};
        int last = lastUsedCol(sheet) + 1;
        for (int r = 1; r <= 8; r++) {
            for (int c = 1; c <= last; c++) {
                String h = BottleneckExcelUtils.normHdr(BottleneckExcelUtils.cellString(sheet, r - 1, c - 1));
                if (h.isEmpty() || h.contains("辅助")) {
                    continue;
                }
                for (String name : names) {
                    if (name.equalsIgnoreCase(h)) {
                        return c;
                    }
                }
            }
        }
        return 0;
    }

    static boolean splitSheet(Sheet sheet, int hdrRow1, int monthCol1, String monthHdr) {
        if (sheet == null || monthCol1 < 1) {
            return false;
        }
        int[] ym = BottleneckPlanWeekHdr.parseYearMonth(monthHdr);
        int year = ym != null ? ym[0] : 2026;
        int month = ym != null ? ym[1] : 1;
        String[] weeks = BottleneckPlanWeekHdr.fourWeekRangeHeaders(year, month);
        int monthCol0 = monthCol1 - 1;
        insertColumnsBefore(sheet, monthCol0, WEEKS_PER_MONTH);
        int origMonthCol0 = monthCol0 + WEEKS_PER_MONTH;
        writeWeeksFromMonthColumn(sheet, hdrRow1, monthCol0, origMonthCol0, weeks);
        deleteColumn(sheet, origMonthCol0);
        return true;
    }

    private static void writeWeeksFromMonthColumn(Sheet sheet, int hdrRow1, int weekCol0,
                                                  int origMonthCol0, String[] weeks) {
        int lastRow = sheet.getLastRowNum();
        writeWeekHeaders(sheet, hdrRow1 - 1, weekCol0, weeks, origMonthCol0);
        for (int r = 0; r <= lastRow; r++) {
            if (r + 1 == hdrRow1) {
                continue;
            }
            divideMonthCellIntoWeeks(sheet, r, weekCol0, origMonthCol0);
        }
    }

    /** 写入 M/D`M/D 周表头，优先沿用原月列或左侧周列样式 */
    private static void writeWeekHeaders(Sheet sheet, int row0, int weekCol0, String[] weeks, int origMonthCol0) {
        CellStyle refStyle = resolveWeekHdrStyle(sheet, row0, weekCol0, origMonthCol0);
        for (int i = 0; i < WEEKS_PER_MONTH; i++) {
            BottleneckExcelUtils.setWeekHdrCell(sheet, row0 + 1, weekCol0 + i + 1, weeks[i], refStyle);
        }
    }

    private static CellStyle resolveWeekHdrStyle(Sheet sheet, int row0, int weekCol0, int origMonthCol0) {
        Cell monthHdrCell = cellAt(sheet, row0, origMonthCol0);
        if (monthHdrCell != null && monthHdrCell.getCellStyle() != null) {
            return monthHdrCell.getCellStyle();
        }
        for (int c = weekCol0 - 1; c >= 0; c--) {
            String h = BottleneckPlanWeekHdr.textAt(sheet, row0 + 1, c + 1);
            if (h.isEmpty()) {
                continue;
            }
            Cell left = cellAt(sheet, row0, c);
            if (left != null && left.getCellStyle() != null) {
                return left.getCellStyle();
            }
            break;
        }
        return null;
    }

    private static void divideMonthCellIntoWeeks(Sheet sheet, int row0, int weekCol0, int origMonthCol0) {
        Cell src = cellAt(sheet, row0, origMonthCol0);
        if (src == null || src.getCellType() == CellType.BLANK) {
            return;
        }
        CellStyle style = src.getCellStyle();
        if (BottleneckExcelUtils.isFormulaCell(src)) {
            String f = BottleneckExcelUtils.cellFormulaText(src);
            if (f == null || f.isEmpty()) {
                return;
            }
            String div = "=(" + f + ")/" + WEEKS_PER_MONTH;
            for (int i = 0; i < WEEKS_PER_MONTH; i++) {
                BottleneckExcelUtils.setFormula(sheet, row0, weekCol0 + i, div);
                applyStyle(sheet, row0, weekCol0 + i, style);
            }
            return;
        }
        if (src.getCellType() == CellType.NUMERIC) {
            double v = src.getNumericCellValue() / WEEKS_PER_MONTH;
            for (int i = 0; i < WEEKS_PER_MONTH; i++) {
                BottleneckExcelUtils.setCellNumeric(sheet, row0, weekCol0 + i, v);
                applyStyle(sheet, row0, weekCol0 + i, style);
            }
        }
    }

    static void insertColumnsBefore(Sheet sheet, int col0, int count) {
        if (sheet == null || col0 < 0 || count < 1) {
            return;
        }
        int last = lastUsedCol(sheet);
        if (last < col0) {
            return;
        }
        for (int c = last; c >= col0; c--) {
            copyEntireColumn(sheet, c, c + count);
            clearEntireColumn(sheet, c);
        }
        int width = sheet.getColumnWidth(col0 + count);
        for (int i = 0; i < count; i++) {
            sheet.setColumnWidth(col0 + i, width);
        }
    }

    static void deleteColumn(Sheet sheet, int col0) {
        if (sheet == null || col0 < 0) {
            return;
        }
        int last = lastUsedCol(sheet);
        if (last < col0) {
            return;
        }
        for (int c = col0 + 1; c <= last; c++) {
            copyEntireColumn(sheet, c, c - 1);
        }
        clearEntireColumn(sheet, last);
    }

    private static void copyEntireColumn(Sheet sheet, int srcCol0, int destCol0) {
        if (srcCol0 == destCol0) {
            return;
        }
        sheet.setColumnWidth(destCol0, sheet.getColumnWidth(srcCol0));
        int lastRow = sheet.getLastRowNum();
        Workbook wb = sheet.getWorkbook();
        for (int r = 0; r <= lastRow; r++) {
            Row row = sheet.getRow(r);
            Cell src = row == null ? null : row.getCell(srcCol0);
            if (src == null) {
                if (row != null) {
                    Cell dest = row.getCell(destCol0);
                    if (dest != null) {
                        row.removeCell(dest);
                    }
                }
                continue;
            }
            if (row == null) {
                row = sheet.createRow(r);
            }
            Cell dest = row.getCell(destCol0);
            if (dest == null) {
                dest = row.createCell(destCol0);
            }
            copyCellPreserveFormula(src, dest, wb);
        }
    }

    private static void copyCellPreserveFormula(Cell src, Cell dest, Workbook wb) {
        if (BottleneckExcelUtils.isFormulaCell(src)) {
            String f = BottleneckExcelUtils.cellFormulaText(src);
            dest.setBlank();
            if (f != null && !f.isEmpty()) {
                BottleneckExcelUtils.setFormula(dest.getSheet(), dest.getRowIndex(), dest.getColumnIndex(),
                        f.startsWith("=") ? f : "=" + f);
            }
            if (src.getCellStyle() != null) {
                dest.setCellStyle(src.getCellStyle());
            }
            return;
        }
        BottleneckExcelUtils.copyCell(src, dest, wb);
    }

    private static void clearEntireColumn(Sheet sheet, int col0) {
        int lastRow = sheet.getLastRowNum();
        for (int r = 0; r <= lastRow; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            Cell cell = row.getCell(col0);
            if (cell != null) {
                row.removeCell(cell);
            }
        }
    }

    private static void applyStyle(Sheet sheet, int row0, int col0, CellStyle style) {
        if (style == null) {
            return;
        }
        Row row = sheet.getRow(row0);
        Cell cell = row == null ? null : row.getCell(col0);
        if (cell != null) {
            cell.setCellStyle(style);
        }
    }

    /** 优先选同时含周区间与月头的表头行（投产计划常见第 4 行） */
    private static int detectHeaderRow(Sheet sheet, int startCol1) {
        int bestRow = 1;
        int bestScore = Integer.MIN_VALUE;
        for (int r = 1; r <= 8; r++) {
            int score = scoreHeaderRow(sheet, r, startCol1);
            if (score > bestScore) {
                bestScore = score;
                bestRow = r;
            }
        }
        return bestRow;
    }

    private static int scoreHeaderRow(Sheet sheet, int hdrRow1, int startCol1) {
        int last = lastUsedCol(sheet) + 1;
        int period = 0;
        int weekRanges = 0;
        int months = 0;
        for (int c = startCol1; c <= last; c++) {
            String h = BottleneckPlanWeekHdr.textAt(sheet, hdrRow1, c);
            if (!BottleneckPlanWeekHdr.isPeriodHdrText(h)) {
                continue;
            }
            period++;
            String norm = BottleneckPlanWeekHdr.normalizeOutputWeekHdrText(h);
            if (BottleneckPlanWeekHdr.isStrictMonthHeaderText(h)) {
                months++;
            } else if (norm.contains("~") || norm.contains("～") || norm.contains("`")) {
                weekRanges++;
            }
        }
        return period * 2 + weekRanges * 3 + months * 5;
    }

    /**
     * 第一个月 = 周列之后的第一列「月头」，且右侧还有连续下一月（Dec-26 → Jan-27）。
     * 左侧前一列不能已是月头，避免把周列误读成 Sep-26 等连续月段。
     */
    static int findFirstMonthCol(Sheet sheet, int hdrRow1, int startCol1) {
        int last = lastUsedCol(sheet) + 1;
        for (int c = startCol1; c <= last; c++) {
            String h = BottleneckPlanWeekHdr.textAt(sheet, hdrRow1, c);
            if (!BottleneckPlanWeekHdr.isStrictMonthHeaderText(h)) {
                continue;
            }
            int[] ym = BottleneckPlanWeekHdr.parseYearMonth(h);
            if (ym == null) {
                continue;
            }
            int nextCol = findNextPeriodCol(sheet, hdrRow1, c + 1, last);
            if (nextCol < 1) {
                continue;
            }
            String nextHdr = BottleneckPlanWeekHdr.textAt(sheet, hdrRow1, nextCol);
            if (!BottleneckPlanWeekHdr.isStrictMonthHeaderText(nextHdr)) {
                continue;
            }
            int[] ym2 = BottleneckPlanWeekHdr.parseYearMonth(nextHdr);
            if (!BottleneckPlanWeekHdr.isConsecutiveCalendarMonth(ym, ym2)) {
                continue;
            }
            String prevHdr = findPrevPeriodHdr(sheet, hdrRow1, c, startCol1);
            if (prevHdr != null && BottleneckPlanWeekHdr.isStrictMonthHeaderText(prevHdr)) {
                continue;
            }
            return c;
        }
        return 0;
    }

    private static int findNextPeriodCol(Sheet sheet, int hdrRow1, int fromCol1, int lastCol1) {
        for (int c = fromCol1; c <= lastCol1; c++) {
            String h = BottleneckPlanWeekHdr.textAt(sheet, hdrRow1, c);
            if (!h.isEmpty() && BottleneckPlanWeekHdr.isPeriodHdrText(h)) {
                return c;
            }
        }
        return 0;
    }

    private static String findPrevPeriodHdr(Sheet sheet, int hdrRow1, int beforeCol1, int startCol1) {
        for (int c = beforeCol1 - 1; c >= startCol1; c--) {
            String h = BottleneckPlanWeekHdr.textAt(sheet, hdrRow1, c);
            if (!h.isEmpty() && BottleneckPlanWeekHdr.isPeriodHdrText(h)) {
                return h;
            }
        }
        return null;
    }

    private static List<Sheet> findOutputSheets(Workbook wb) {
        List<Sheet> sheets = new ArrayList<>();
        if (wb == null) {
            return sheets;
        }
        String prefix = BottleneckConstants.OUT_PREFIX.trim().toLowerCase(Locale.ROOT);
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sh = wb.getSheetAt(i);
            String n = sh.getSheetName() == null ? "" : sh.getSheetName().trim().toLowerCase(Locale.ROOT);
            if (BottleneckSheetResolver.isOutputSheet(sh)
                    || n.startsWith(prefix) || n.contains(prefix)) {
                sheets.add(sh);
            }
        }
        return sheets;
    }

    private static int lastUsedCol(Sheet sheet) {
        int last = 0;
        for (int r = 0; r <= sheet.getLastRowNum(); r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            int n = row.getLastCellNum();
            if (n > last) {
                last = n;
            }
        }
        return Math.max(0, last - 1);
    }

    private static Cell cellAt(Sheet sheet, int row0, int col0) {
        Row row = sheet.getRow(row0);
        return row == null ? null : row.getCell(col0);
    }

    private static Sheet findSheet(Workbook wb, String name) {
        if (wb == null || name == null) {
            return null;
        }
        Sheet exact = wb.getSheet(name);
        if (exact != null) {
            return exact;
        }
        String want = name.trim().toLowerCase(Locale.ROOT);
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sh = wb.getSheetAt(i);
            String n = sh.getSheetName() == null ? "" : sh.getSheetName().trim().toLowerCase(Locale.ROOT);
            if (n.equals(want) || n.contains(want)) {
                return sh;
            }
        }
        return null;
    }
}
