package com.poi.splitmonth;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import com.poi.bottleneck.integrate.BottleneckPlanWeekHdr;
import com.poi.bottleneck.integrate.BottleneckSheetResolver;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.CellValue;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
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
 * 周表头 M/D`M/D，并套用周表头样式。
 * <ul>
 *   <li>投产/到料·表头行：写四周区间表头</li>
 *   <li>投产/到料·表头下：月列求值后周 = 月/4，写数值</li>
 *   <li>投产/到料·表头上：严格从「拆月列前一列」Excel 右填，公式整式复制（相对引用全量列漂移），四周写满</li>
 *   <li>瓶颈明细：数值周 = 月/4；公式周去 /4 后按周漂移</li>
 * </ul>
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
        long tPlan = SplitMonthDevTiming.start();
        splitFirstMonthOnce(plan, SheetProfile.PLAN, changed);
        SplitMonthDevTiming.elapsed("投产计划拆月 sheet=" + sheetLabel(plan), tPlan);
        long tArrive = SplitMonthDevTiming.start();
        splitArriveUntilSynced(arrive, planTargetYm, changed);
        SplitMonthDevTiming.elapsed("到料计划拆月(可多月) sheet=" + sheetLabel(arrive), tArrive);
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
        SplitMonthDevTiming.line("输出表待拆张数=" + outputs.size()
                + " syncMonths=" + (syncYms == null ? 0 : syncYms.size()));
        for (Sheet output : outputs) {
            long tOut = SplitMonthDevTiming.start();
            splitOutputSyncedMonths(output, syncYms, changed);
            SplitMonthDevTiming.elapsed("输出表拆月 sheet=" + sheetLabel(output)
                    + " rows~=" + (output == null ? 0 : output.getLastRowNum() + 1), tOut);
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
            // hint 用「→」同时服务预览/成功，不再做「将拆成/已拆成」替换
            meta.put("summary", hint.isEmpty()
                    ? "已拆月成周：" + String.join("、", changed)
                    : hint);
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
            long tOne = SplitMonthDevTiming.start();
            boolean ok = splitSheet(sheet, hdrRow, monthCol, monthHdr, SheetProfile.OUTPUT);
            SplitMonthDevTiming.elapsed("  单月→四周 sheet=" + sheet.getSheetName()
                    + " month=" + monthHdr + " col=" + monthCol
                    + " lastRow=" + sheet.getLastRowNum()
                    + " lastCol~=" + lastUsedCol(sheet), tOne);
            if (!ok) {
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
        if (splitSheet(sheet, hdrRow, monthCol, monthHdr, profile)) {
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
            if (ym == null || !splitSheet(sheet, hdrRow, monthCol, monthHdr, SheetProfile.ARRIVE)) {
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
        String rawLabel = String.valueOf(meta.getOrDefault(key + "_label", key));
        String label = hintLabelForKey(key, rawLabel);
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
                    ? label + "：未找到可拆月列"
                    : label + "：未找到该 Sheet";
        }
        String loc = formatChangedColsLoc(month, col);
        String weeks = formatWeekList(meta.get(key + "_week_headers"));
        if (weeks.isEmpty()) {
            return label + "：" + loc;
        }
        return label + "：" + loc + " → " + weeks;
    }

    /** 如：Dec-26｜变更列 AF~AI（原 AF） */
    private static String formatChangedColsLoc(String month, String startColLetter) {
        if (startColLetter == null || startColLetter.trim().isEmpty()) {
            return month;
        }
        String start = startColLetter.trim().toUpperCase(Locale.ROOT);
        String end = weekRangeEndColLetter(start);
        return month + "｜变更列 " + start + "~" + end + "（原 " + start + "）";
    }

    /** 月列字母 → 拆成四周后的末列字母（起点 + 3） */
    static String weekRangeEndColLetter(String startColLetter) {
        if (startColLetter == null || startColLetter.isEmpty()) {
            return "";
        }
        int n = BottleneckExcelUtils.colLetterToNum(startColLetter.trim());
        return BottleneckExcelUtils.colLetter(n + WEEKS_PER_MONTH - 1);
    }

    /** 提示用表名：投产计划/到料计划原样；明细表加书名号，避免与「第一个月」粘连 */
    private static String hintLabelForKey(String key, String rawLabel) {
        String label = rawLabel == null ? "" : rawLabel.trim();
        if (key != null && key.startsWith("output_")) {
            if (label.isEmpty()) {
                return "瓶颈汇总明细";
            }
            if (label.contains("瓶颈")) {
                return "「" + label + "」";
            }
            return "瓶颈明细「" + label + "」";
        }
        return label.isEmpty() ? key : label;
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
            String loc = formatChangedColsLoc(month, col);
            String weeks = formatWeekList(item.get("week_headers"));
            sb.append(label).append(" · ").append(ord).append("：").append(loc);
            if (!weeks.isEmpty()) {
                sb.append(" → ").append(weeks);
            }
            if (i == items.size() - 1 && !planSync.isEmpty() && items.size() > 1) {
                sb.append("（同步至投产计划 ").append(planSync).append("）");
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
        return splitSheet(sheet, hdrRow1, monthCol1, monthHdr, SheetProfile.OUTPUT);
    }

    static boolean splitSheet(Sheet sheet, int hdrRow1, int monthCol1, String monthHdr, SheetProfile profile) {
        if (sheet == null || monthCol1 < 1) {
            return false;
        }
        int[] ym = BottleneckPlanWeekHdr.parseYearMonth(monthHdr);
        int year = ym != null ? ym[0] : 2026;
        int month = ym != null ? ym[1] : 1;
        String[] weeks = BottleneckPlanWeekHdr.fourWeekRangeHeaders(year, month);
        int monthCol0 = monthCol1 - 1;
        // 1 个月列 → 4 周列，净增 3 列：右侧只右移一次，避免「插 4 列再删 1 列」的双倍整列拷贝
        replaceMonthColumnWithWeeks(sheet, hdrRow1, monthCol0, weeks, profile);
        return true;
    }

    /**
     * 把 {@code monthCol0} 的月列替换为四周列；其右侧列整体右移 {@code WEEKS_PER_MONTH - 1}。
     * 投产/到料：表头下写数值（月/4）；表头上从前一列公式右填；瓶颈明细保留公式漂移。
     */
    private static void replaceMonthColumnWithWeeks(Sheet sheet, int hdrRow1, int monthCol0, String[] weeks,
                                                    SheetProfile profile) {
        int last = lastUsedCol(sheet);
        int lastRow = sheet.getLastRowNum();
        int netExtra = WEEKS_PER_MONTH - 1;
        boolean planOrArrive = profile == SheetProfile.PLAN || profile == SheetProfile.ARRIVE;
        // 拆出的四周表头一律用醒目样式，便于识别变更列
        CellStyle hdrStyle = BottleneckExcelUtils.getOrCreateSplitWeekHdrStyle(sheet.getWorkbook());
        FormulaEvaluator evaluator = null;
        if (planOrArrive && sheet.getWorkbook() != null) {
            evaluator = sheet.getWorkbook().getCreationHelper().createFormulaEvaluator();
        }
        MonthCellSnapshot[] monthSnap = new MonthCellSnapshot[Math.max(0, lastRow + 1)];
        for (int r = 0; r <= lastRow; r++) {
            if (r + 1 == hdrRow1) {
                continue;
            }
            if (planOrArrive) {
                if (r + 1 < hdrRow1) {
                    // 表头上方：从前一列（或月列）公式拉取，供右填漂移
                    monthSnap[r] = snapshotAboveHeaderFill(sheet, r, monthCol0);
                } else {
                    // 表头下方：求值后 /4
                    monthSnap[r] = snapshotMonthCell(cellAt(sheet, r, monthCol0), true, evaluator);
                }
            } else {
                monthSnap[r] = snapshotMonthCell(cellAt(sheet, r, monthCol0), false, evaluator);
            }
        }

        long tShift = SplitMonthDevTiming.start();
        int monthWidth = sheet.getColumnWidth(monthCol0);
        if (last > monthCol0) {
            // POI 批量右移（远快于逐列 copyEntireColumn）；失败则回退旧路径
            try {
                sheet.shiftColumns(monthCol0 + 1, last, netExtra);
            } catch (RuntimeException ex) {
                SplitMonthDevTiming.line("    shiftColumns失败，回退逐列拷贝: " + ex.getMessage());
                for (int c = last; c >= monthCol0 + 1; c--) {
                    copyEntireColumn(sheet, c, c + netExtra);
                }
                for (int c = last; c >= monthCol0 + 1; c--) {
                    sheet.setColumnWidth(c + netExtra, sheet.getColumnWidth(c));
                }
            }
        }
        SplitMonthDevTiming.elapsed("    右移列×" + Math.max(0, last - monthCol0)
                + " (cols " + (monthCol0 + 1) + ".." + last + " -> +" + netExtra + ")"
                + " rows=" + (lastRow + 1) + " via=shiftColumns", tShift);
        for (int i = 0; i < WEEKS_PER_MONTH; i++) {
            sheet.setColumnWidth(monthCol0 + i, monthWidth);
        }

        // 瓶颈明细：shift 后重读月列公式（列引用已被 POI 校正），四周原样写入、不 /4
        if (!planOrArrive) {
            for (int r = 0; r <= lastRow; r++) {
                if (r + 1 == hdrRow1) {
                    continue;
                }
                MonthCellSnapshot snap = monthSnap[r];
                if (snap == null || snap.formula == null || snap.aboveHeaderFill) {
                    continue;
                }
                Cell after = cellAt(sheet, r, monthCol0);
                if (BottleneckExcelUtils.isFormulaCell(after)) {
                    String f = BottleneckExcelUtils.cellFormulaText(after);
                    if (f != null && !f.isEmpty()) {
                        snap.formula = f.startsWith("=") ? f.substring(1) : f;
                    }
                }
            }
        }

        long tWrite = SplitMonthDevTiming.start();
        for (int i = 0; i < WEEKS_PER_MONTH; i++) {
            BottleneckExcelUtils.setWeekHdrCell(sheet, hdrRow1, monthCol0 + i + 1, weeks[i], hdrStyle);
        }
        // 本表月列 + 投产/到料/RD 上该月首周列（源表若已拆，表头已是 weeks[0]）
        int[] driftCols = planOrArrive
                ? null
                : resolveWeekSplitDriftCols(sheet.getWorkbook(), monthCol0 + 1, weeks);
        for (int r = 0; r <= lastRow; r++) {
            if (r + 1 == hdrRow1) {
                continue;
            }
            // shiftColumns 后原月列常残留公式/共享公式缓存，必须先物理删格再写四周，否则第 1 周仍显示月合计
            for (int i = 0; i < WEEKS_PER_MONTH; i++) {
                removePhysicalCell(sheet, r, monthCol0 + i);
            }
            writeWeeksFromSnapshot(sheet, r, monthCol0, monthSnap[r], driftCols, planOrArrive);
        }
        SplitMonthDevTiming.elapsed("    写四周值 rows=" + (lastRow + 1), tWrite);
    }

    /**
     * 拆周时需要一并漂移的绝对列：本月列，以及投产计划/到料计划/RD总需求上已对齐的首周列。
     */
    static int[] resolveWeekSplitDriftCols(Workbook wb, int monthCol1, String[] weeks) {
        List<Integer> cols = new ArrayList<>();
        cols.add(monthCol1);
        if (wb != null && weeks != null && weeks.length > 0 && weeks[0] != null && !weeks[0].isEmpty()) {
            String week0 = weeks[0];
            addIfPositive(cols, findColByWeekHdr(wb, BottleneckConstants.SHEET_PLAN, week0));
            addIfPositive(cols, findColByWeekHdr(wb, BottleneckConstants.SHEET_ARRIVE, week0));
            addIfPositive(cols, findColByWeekHdr(wb, BottleneckConstants.SHEET_RD, week0));
        }
        int[] arr = new int[cols.size()];
        for (int i = 0; i < cols.size(); i++) {
            arr[i] = cols.get(i);
        }
        return arr;
    }

    private static void addIfPositive(List<Integer> cols, int col1) {
        if (col1 < 1) {
            return;
        }
        for (int c : cols) {
            if (c == col1) {
                return;
            }
        }
        cols.add(col1);
    }

    /** 在指定 Sheet 表头行查找与周表头文本匹配的列（1-based）；找不到返回 0 */
    private static int findColByWeekHdr(Workbook wb, String sheetName, String weekHdr) {
        Sheet sh = findSheet(wb, sheetName);
        if (sh == null || weekHdr == null || weekHdr.isEmpty()) {
            return 0;
        }
        String want = BottleneckExcelUtils.normHdr(
                BottleneckPlanWeekHdr.normalizeOutputWeekHdrText(weekHdr));
        if (want.isEmpty()) {
            return 0;
        }
        int startCol1 = 1;
        if (BottleneckConstants.SHEET_PLAN.equals(sheetName)) {
            startCol1 = BottleneckConstants.PLAN_COL_WEEK_START;
        } else if (BottleneckConstants.SHEET_ARRIVE.equals(sheetName)) {
            int pn = findArrivePnCol(sh);
            startCol1 = pn > 0 ? pn + 1 : 1;
        }
        int hdrRow = detectHeaderRow(sh, startCol1);
        int last = lastUsedCol(sh) + 1;
        for (int c = startCol1; c <= last; c++) {
            String h = BottleneckExcelUtils.normHdr(BottleneckPlanWeekHdr.normalizeOutputWeekHdrText(
                    BottleneckPlanWeekHdr.textAt(sh, hdrRow, c)));
            if (want.equals(h)) {
                return c;
            }
        }
        return 0;
    }

    /** 物理移除单元格（含公式/共享公式），避免 setCellValue 盖不掉旧缓存 */
    private static void removePhysicalCell(Sheet sheet, int row0, int col0) {
        Row row = sheet.getRow(row0);
        if (row == null) {
            return;
        }
        Cell cell = row.getCell(col0);
        if (cell != null) {
            row.removeCell(cell);
        }
    }

    private static String sheetLabel(Sheet sheet) {
        return sheet == null ? "(null)" : sheet.getSheetName();
    }

    private static MonthCellSnapshot snapshotMonthCell(Cell src) {
        return snapshotMonthCell(src, false, null);
    }

    /**
     * 投产/到料表头上方：严格从「拆月列的前一列」做 Excel 右填到四周（整式复制，相对引用全量漂移）。
     * <ul>
     *   <li>有公式（含共享从属格展开）：种子=前一列公式，四周分别为列漂移 +1/+2/+3/+4</li>
     *   <li>读不出公式但有值：合成 {@code ={前列}{本行}+1} 再右填满四周</li>
     *   <li>文本：四周原样复制</li>
     * </ul>
     * 不回退月列，避免只填一行、其它行留空。
     */
    private static MonthCellSnapshot snapshotAboveHeaderFill(Sheet sheet, int row0, int monthCol0) {
        if (monthCol0 < 1) {
            return null;
        }
        Cell prev = cellAt(sheet, row0, monthCol0 - 1);
        if (!cellHasFillableAboveValue(prev)) {
            return null;
        }
        MonthCellSnapshot snap = new MonthCellSnapshot();
        snap.style = prev.getCellStyle();
        snap.aboveHeaderFill = true;
        int excelRow = row0 + 1;

        String prevFormula = formulaTextForAboveFill(prev);
        if (!prevFormula.isEmpty()) {
            // 共享公式若误读成主格行号，相对行统一绑到本行，再整式右填
            snap.formula = rebindRelativeRowsTo(prevFormula, excelRow);
            snap.aboveFillBaseOffset = 1;
            return snap;
        }

        if (prev.getCellType() == CellType.STRING) {
            String s = prev.getStringCellValue();
            if (s != null && !s.trim().isEmpty()) {
                snap.stringValue = s;
                return snap;
            }
        }

        // 数值 / 公式缓存值：按拖拽惯例写成「左邻 +1」链条，四周全部写满
        String prevLet = BottleneckExcelUtils.colLetter(monthCol0);
        snap.formula = prevLet + excelRow + "+1";
        snap.aboveFillBaseOffset = 0;
        return snap;
    }

    /**
     * 将公式中相对行引用全部改到 {@code targetExcelRow}（绝对行 {@code $n} 不动）。
     * 用于共享公式从属格误带主格行号时，保证本行整式复制正确。
     */
    static String rebindRelativeRowsTo(String formula, int targetExcelRow) {
        if (formula == null || formula.isEmpty() || targetExcelRow < 1) {
            return formula == null ? "" : formula;
        }
        boolean hasEq = formula.startsWith("=");
        String body = hasEq ? formula.substring(1) : formula;
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("(\\$?)([A-Za-z]{1,3})(\\$?)(\\d+)")
                .matcher(body);
        StringBuilder sb = new StringBuilder();
        int last = 0;
        while (m.find()) {
            sb.append(body, last, m.start());
            String colAbs = m.group(1);
            String colLetters = m.group(2).toUpperCase(Locale.ROOT);
            String rowAbs = m.group(3);
            if (rowAbs.isEmpty()) {
                sb.append(colAbs).append(colLetters).append(targetExcelRow);
            } else {
                sb.append(colAbs).append(colLetters).append(rowAbs).append(m.group(4));
            }
            last = m.end();
        }
        sb.append(body.substring(last));
        String out = sb.toString();
        return hasEq ? "=" + out : out;
    }

    /** 读取可右填的公式文本（含共享公式展开） */
    private static String formulaTextForAboveFill(Cell cell) {
        if (cell == null) {
            return "";
        }
        String f = BottleneckExcelUtils.cellFormulaText(cell);
        if (f != null && !f.isEmpty()) {
            return f.startsWith("=") ? f.substring(1) : f;
        }
        try {
            if (cell.getCellType() == CellType.FORMULA) {
                f = cell.getCellFormula();
                if (f != null && !f.isEmpty()) {
                    return f.startsWith("=") ? f.substring(1) : f;
                }
            }
        } catch (Exception ignored) {
            // ignore
        }
        // XSSF 共享从属格：CT 有 f 但无文本时，尝试 POI 再读一次
        if (BottleneckExcelUtils.isFormulaCell(cell)) {
            try {
                f = cell.getCellFormula();
                if (f != null && !f.isEmpty()) {
                    return f.startsWith("=") ? f.substring(1) : f;
                }
            } catch (Exception ignored) {
                // ignore
            }
        }
        return "";
    }

    private static boolean cellHasFillableAboveValue(Cell cell) {
        if (cell == null || cell.getCellType() == CellType.BLANK) {
            return false;
        }
        if (BottleneckExcelUtils.isFormulaCell(cell) || cell.getCellType() == CellType.FORMULA) {
            return true;
        }
        if (cell.getCellType() == CellType.NUMERIC) {
            return true;
        }
        if (cell.getCellType() == CellType.STRING) {
            String s = cell.getStringCellValue();
            return s != null && !s.trim().isEmpty();
        }
        try {
            // 公式结果缓存为数值时，getCellType 可能已是 NUMERIC；再兜底看缓存
            if (cell.getCellType() == CellType.FORMULA
                    || (cell instanceof org.apache.poi.xssf.usermodel.XSSFCell
                    && ((org.apache.poi.xssf.usermodel.XSSFCell) cell).getCTCell() != null
                    && ((org.apache.poi.xssf.usermodel.XSSFCell) cell).getCTCell().isSetF())) {
                return true;
            }
        } catch (Exception ignored) {
            // ignore
        }
        return false;
    }

    /**
     * @param valueOnly true=投产/到料表头下：公式格求值为数值后按月/4 写死；false=瓶颈：保留公式供漂移
     */
    private static MonthCellSnapshot snapshotMonthCell(Cell src, boolean valueOnly, FormulaEvaluator evaluator) {
        if (src == null || src.getCellType() == CellType.BLANK) {
            return null;
        }
        MonthCellSnapshot snap = new MonthCellSnapshot();
        snap.style = src.getCellStyle();
        if (BottleneckExcelUtils.isFormulaCell(src)) {
            if (valueOnly) {
                Double n = resolveFormulaNumeric(src, evaluator);
                if (n == null) {
                    return null;
                }
                snap.numeric = n;
                return snap;
            }
            String f = BottleneckExcelUtils.cellFormulaText(src);
            if (f == null || f.isEmpty()) {
                return null;
            }
            snap.formula = f.startsWith("=") ? f.substring(1) : f;
            return snap;
        }
        if (src.getCellType() == CellType.NUMERIC) {
            snap.numeric = src.getNumericCellValue();
            return snap;
        }
        return null;
    }

    /** 取公式格数值：优先缓存结果，否则用 evaluator 求值 */
    private static Double resolveFormulaNumeric(Cell cell, FormulaEvaluator evaluator) {
        if (cell == null) {
            return null;
        }
        try {
            CellType cached = cell.getCachedFormulaResultType();
            if (cached == CellType.NUMERIC) {
                return cell.getNumericCellValue();
            }
            if (cached == CellType.STRING) {
                String s = cell.getStringCellValue();
                if (s != null && !s.trim().isEmpty()) {
                    return BottleneckExcelUtils.nzDbl(s);
                }
            }
        } catch (Exception ignored) {
            // fall through to evaluate
        }
        if (evaluator == null) {
            return null;
        }
        try {
            CellValue cv = evaluator.evaluate(cell);
            if (cv == null) {
                return null;
            }
            if (cv.getCellType() == CellType.NUMERIC) {
                return cv.getNumberValue();
            }
            if (cv.getCellType() == CellType.STRING) {
                return BottleneckExcelUtils.nzDbl(cv.getStringValue());
            }
        } catch (Exception ignored) {
            return null;
        }
        return null;
    }

    /** 去掉末尾「/4」（含已有月公式自带 /4，或历史拆月误加的 /4） */
    static String stripTrailingDivideByWeeks(String formula) {
        if (formula == null) {
            return "";
        }
        String f = formula.trim();
        if (f.startsWith("=")) {
            f = f.substring(1).trim();
        }
        return f.replaceFirst("(?is)/\\s*4(\\.0+)?\\s*$", "").trim();
    }

    private static void writeWeeksFromSnapshot(Sheet sheet, int row0, int weekCol0, MonthCellSnapshot snap,
                                               int[] driftCols1Based) {
        writeWeeksFromSnapshot(sheet, row0, weekCol0, snap, driftCols1Based, false);
    }

    private static void writeWeeksFromSnapshot(Sheet sheet, int row0, int weekCol0, MonthCellSnapshot snap,
                                               int[] driftCols1Based, boolean planOrArrive) {
        if (snap == null) {
            for (int i = 0; i < WEEKS_PER_MONTH; i++) {
                clearCell(sheet, row0, weekCol0 + i);
            }
            return;
        }
        // 投产/到料·表头上：从前一列整式右填，四周全部写满（公式 / 文本）
        if (snap.aboveHeaderFill) {
            if (snap.stringValue != null) {
                for (int i = 0; i < WEEKS_PER_MONTH; i++) {
                    BottleneckExcelUtils.setCellString(sheet, row0, weekCol0 + i, snap.stringValue);
                    applyStyle(sheet, row0, weekCol0 + i, snap.style);
                }
                return;
            }
            if (snap.formula != null && !snap.formula.isEmpty()) {
                for (int i = 0; i < WEEKS_PER_MONTH; i++) {
                    int colDelta = snap.aboveFillBaseOffset + i;
                    // 相对列全量漂移，等同 Excel 从前列拖拽复制公式
                    String f = BottleneckExcelUtils.shiftFormulaRefs(snap.formula, colDelta, 0);
                    if (f.startsWith("=")) {
                        f = f.substring(1);
                    }
                    BottleneckExcelUtils.setFormula(sheet, row0, weekCol0 + i, "=" + f);
                    applyStyle(sheet, row0, weekCol0 + i, snap.style);
                }
                return;
            }
            for (int i = 0; i < WEEKS_PER_MONTH; i++) {
                clearCell(sheet, row0, weekCol0 + i);
            }
            return;
        }
        // 投产/到料·表头下：只写数值月/4；公式已在快照阶段求值
        if (planOrArrive || snap.formula == null) {
            if (snap.numeric != null) {
                double v = snap.numeric / WEEKS_PER_MONTH;
                for (int i = 0; i < WEEKS_PER_MONTH; i++) {
                    BottleneckExcelUtils.setCellNumeric(sheet, row0, weekCol0 + i, v);
                    applyStyle(sheet, row0, weekCol0 + i, snap.style);
                }
                return;
            }
            for (int i = 0; i < WEEKS_PER_MONTH; i++) {
                clearCell(sheet, row0, weekCol0 + i);
            }
            return;
        }
        // 瓶颈明细公式周列：去 /4 后按周漂移——相对列 + 本月/源表首周绝对列
        String base = stripTrailingDivideByWeeks(snap.formula);
        int[] drift = driftCols1Based == null ? new int[]{weekCol0 + 1} : driftCols1Based;
        for (int i = 0; i < WEEKS_PER_MONTH; i++) {
            String f = BottleneckExcelUtils.shiftFormulaRefsForWeekSplit(base, i, drift);
            if (f.startsWith("=")) {
                f = f.substring(1);
            }
            BottleneckExcelUtils.setFormula(sheet, row0, weekCol0 + i, "=" + f);
            applyStyle(sheet, row0, weekCol0 + i, snap.style);
        }
    }

    private static void clearCell(Sheet sheet, int row0, int col0) {
        Row row = sheet.getRow(row0);
        if (row == null) {
            return;
        }
        Cell cell = row.getCell(col0);
        if (cell != null) {
            row.removeCell(cell);
        }
    }

    private static final class MonthCellSnapshot {
        String formula;
        Double numeric;
        String stringValue;
        CellStyle style;
        /** 投产/到料表头上方：按前一列公式右填 */
        boolean aboveHeaderFill;
        /** 右填时相对列起始偏移：前一列种子=1，合成种子=0 */
        int aboveFillBaseOffset;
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

    /** @deprecated 保留供测试；生产路径用 {@link #replaceMonthColumnWithWeeks} */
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
