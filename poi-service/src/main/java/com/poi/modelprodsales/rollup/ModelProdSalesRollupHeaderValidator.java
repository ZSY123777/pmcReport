package com.poi.modelprodsales.rollup;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;
import com.poi.modelprodsales.ModelProdSalesProdSalesDataSupport;
import com.poi.modelprodsales.integrate.ModelProdSalesBundleAlignedLayout;
import com.poi.modelprodsales.integrate.ModelProdSalesLayout;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 按所选月版本的<strong>完全标准表头</strong>校验产销表：
 * <ul>
 *   <li>必须有「项目汇总」；缺则报错</li>
 *   <li>「产销汇总」「产销xxxx」可选：有则验表头，没有就跳过（不报缺表）</li>
 *   <li>凡存在的相关 Sheet：标准表头须全部出现；非空且不在标准（及项目汇总允许的历史周）内的视为多余</li>
 * </ul>
 */
public final class ModelProdSalesRollupHeaderValidator {
    private static final int PROJECT_HISTORY_MIN_MONTHS = 3;

    private ModelProdSalesRollupHeaderValidator() {
    }

    public static List<ModelProdSalesRollupHeaderIssues> validate(
            Workbook workbook, String fileLabel, YearMonth period) {
        return validateDetailed(workbook, fileLabel, period).issues;
    }

    /** 校验结果：问题列表 + 按表头反推的建议月版本 */
    public static final class ValidateResult {
        public final List<ModelProdSalesRollupHeaderIssues> issues;
        public final YearMonth suggestedPeriod;

        ValidateResult(List<ModelProdSalesRollupHeaderIssues> issues, YearMonth suggestedPeriod) {
            this.issues = issues;
            this.suggestedPeriod = suggestedPeriod;
        }
    }

    public static ValidateResult validateDetailed(Workbook workbook, String fileLabel, YearMonth period) {
        List<ModelProdSalesRollupHeaderIssues> issues = new ArrayList<ModelProdSalesRollupHeaderIssues>();
        YearMonth suggested = null;
        if (workbook == null) {
            issues.add(ModelProdSalesRollupHeaderIssues.workbookNote(fileLabel, "工作簿为空，无法校验表头"));
            return new ValidateResult(issues, null);
        }
        boolean hasProjectSummary = false;
        for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
            if (ModelProdSalesConstants.isProjectSummarySheetName(workbook.getSheetName(i))) {
                hasProjectSummary = true;
                break;
            }
        }
        if (!hasProjectSummary) {
            issues.add(ModelProdSalesRollupHeaderIssues.workbookNote(fileLabel,
                    "缺少「项目」工作表，请上传完整的产销表"));
        }

        for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
            Sheet sheet = workbook.getSheetAt(i);
            String name = sheet.getSheetName();
            List<String> expected;
            Set<String> allowedExtras;
            int headerRow;
            boolean preferForSuggest = false;
            if (ModelProdSalesConstants.isProjectSummarySheetName(name)) {
                expected = expectedProjectActiveHeaders(period);
                // 历史周 + 旧口径远月列（yyyy-MM）均允许，避免已确认旧表被「全周」新口径误杀
                allowedExtras = new LinkedHashSet<String>(expectedProjectHistoryWeekLabels(period));
                allowedExtras.addAll(expectedProjectLegacyFarMonthLabels(period));
                headerRow = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
                preferForSuggest = true;
            } else if (ModelProdSalesConstants.isSummarySheetName(name)
                    || ModelProdSalesConstants.isPlantOutputSheetName(name)) {
                // 有才验；没有不报错、叠表时跳过
                expected = expectedPlantHeaders(period);
                allowedExtras = new LinkedHashSet<String>();
                headerRow = ModelProdSalesLayout.rowHeader() - 1;
            } else {
                continue;
            }
            Row row = sheet.getRow(headerRow);
            if (row == null || readNonEmptyHeaders(row).isEmpty()) {
                issues.add(ModelProdSalesRollupHeaderIssues.sheetNote(fileLabel, name,
                        "找不到可用的表头，请确认文件是否为产销表"));
                continue;
            }
            List<String> actual = readNonEmptyHeaders(row);
            List<String> missing = preferForSuggest
                    ? missingProjectExpectedAllowingLegacyMonths(expected, actual)
                    : missingExpected(expected, actual);
            List<String> unexpected = unexpectedHeaders(actual, expected, allowedExtras);
            if (!missing.isEmpty() || !unexpected.isEmpty()) {
                issues.add(new ModelProdSalesRollupHeaderIssues(
                        fileLabel, name, missing, unexpected, null));
                // 只按「项目汇总」反推版本月；厂别表含全年周列，最早周月会误判成 1 月
                if (preferForSuggest) {
                    YearMonth inferred = inferPeriodFromHeaders(actual);
                    if (inferred != null) {
                        suggested = inferred;
                    }
                }
            }
        }
        return new ValidateResult(issues, suggested);
    }

    /**
     * 按「项目汇总」表头反推月版本锚点（勿用于厂别表）。
     * <ol>
     *   <li>从左到右第一个 {@code yyyy-MM} 远月列 − 3 个月（远月从锚点+3 起）</li>
     *   <li>否则最后一周所在月减去滚动窗 23 个月（锚点起连续 24 个月全是周）</li>
     * </ol>
     */
    public static YearMonth inferPeriodFromHeaders(List<String> actualHeaders) {
        if (actualHeaders == null || actualHeaders.isEmpty()) {
            return null;
        }
        List<YearMonth> weekMonthsInOrder = new ArrayList<YearMonth>();
        Set<YearMonth> weekSeen = new LinkedHashSet<YearMonth>();
        YearMonth firstFarMonthLtr = null;
        for (String raw : actualHeaders) {
            if (raw == null || raw.trim().isEmpty()) {
                continue;
            }
            String label = raw.trim();
            int[] week = ModelProdSalesBundleAlignedLayout.parseWeekLabel(label);
            if (week != null) {
                YearMonth ym = YearMonth.of(week[0], week[1]);
                if (weekSeen.add(ym)) {
                    weekMonthsInOrder.add(ym);
                }
                continue;
            }
            if (firstFarMonthLtr == null) {
                YearMonth monthYm = parseMonthHeader(label);
                if (monthYm != null) {
                    firstFarMonthLtr = monthYm;
                }
            }
        }
        if (firstFarMonthLtr != null) {
            return firstFarMonthLtr.minusMonths(3);
        }
        if (!weekMonthsInOrder.isEmpty()) {
            return weekMonthsInOrder.get(weekMonthsInOrder.size() - 1).minusMonths(23);
        }
        return null;
    }

    /** 取列表末尾一段「逐月连续」的 YearMonth（如 …8,9,10,11,12 → 8..12）。 */
    static List<YearMonth> consecutiveYearMonthSuffix(List<YearMonth> monthsInOrder) {
        if (monthsInOrder == null || monthsInOrder.isEmpty()) {
            return Collections.emptyList();
        }
        int end = monthsInOrder.size() - 1;
        int start = end;
        while (start > 0) {
            YearMonth prev = monthsInOrder.get(start - 1);
            YearMonth cur = monthsInOrder.get(start);
            if (prev.plusMonths(1).equals(cur)) {
                start--;
            } else {
                break;
            }
        }
        return new ArrayList<YearMonth>(monthsInOrder.subList(start, end + 1));
    }

    /** {@code 2027-02} / {@code 2027/02} */
    static YearMonth parseMonthHeader(String label) {
        if (label == null || label.trim().isEmpty()) {
            return null;
        }
        String t = label.trim().replace('/', '-');
        String[] p = t.split("-");
        if (p.length < 2) {
            return null;
        }
        try {
            int y = Integer.parseInt(p[0].trim());
            int m = Integer.parseInt(p[1].trim());
            if (y < 100) {
                y += 2000;
            }
            if (m < 1 || m > 12) {
                return null;
            }
            return YearMonth.of(y, m);
        } catch (Exception ex) {
            return null;
        }
    }

    /** 项目：固定列 + 锚点起 24 个月的周列（不再有远月列）。 */
    static List<String> expectedProjectActiveHeaders(YearMonth period) {
        List<String> headers = new ArrayList<String>(Arrays.asList(
                ModelProdSalesHeaderCatalog.fillFixedHeaders()));
        YearMonth anchor = period == null ? YearMonth.now() : period;
        for (int i = 0; i < 24; i++) {
            YearMonth ym = anchor.plusMonths(i);
            for (int week = 0; week < ModelProdSalesLayout.WEEKS_PER_MONTH; week++) {
                headers.add(ModelProdSalesLayout.weekHeaderText(ym.getYear(), ym.getMonthValue(), week));
            }
        }
        return headers;
    }

    /** 项目汇总允许保留的历史周列（不算多余） */
    static List<String> expectedProjectHistoryWeekLabels(YearMonth period) {
        List<String> out = new ArrayList<String>();
        for (YearMonth ym : resolveHistoryMonths(period)) {
            for (int week = 0; week < ModelProdSalesLayout.WEEKS_PER_MONTH; week++) {
                out.add(ModelProdSalesLayout.weekHeaderText(ym.getYear(), ym.getMonthValue(), week));
            }
        }
        return out;
    }

    /**
     * 旧「项目」口径：近窗周 + 远月（yyyy-MM）。新口径改为 24 个月全周后，
     * 已确认旧表仍带远月列；汇总时把这些月列视为允许的 extras。
     */
    static List<String> expectedProjectLegacyFarMonthLabels(YearMonth period) {
        List<String> out = new ArrayList<String>();
        YearMonth anchor = period == null ? YearMonth.now() : period;
        for (int i = 0; i < 24; i++) {
            YearMonth ym = anchor.plusMonths(i);
            out.add(ModelProdSalesLayout.monthHeaderText(ym.getYear(), ym.getMonthValue()));
        }
        return out;
    }

    /**
     * 项目表缺周时：若同月已有旧口径远月列，视为已覆盖，不报缺周。
     */
    static List<String> missingProjectExpectedAllowingLegacyMonths(
            List<String> expected, List<String> actual) {
        Set<String> actualSet = new LinkedHashSet<String>();
        Set<String> actualMonths = new LinkedHashSet<String>();
        if (actual != null) {
            for (String label : actual) {
                String canon = canonicalHeader(label);
                actualSet.add(canon);
                YearMonth monthYm = parseMonthHeader(label);
                if (monthYm != null) {
                    actualMonths.add(ModelProdSalesLayout.monthHeaderText(
                            monthYm.getYear(), monthYm.getMonthValue()));
                }
            }
        }
        List<String> missing = new ArrayList<String>();
        if (expected == null) {
            return missing;
        }
        for (String label : expected) {
            if (actualSet.contains(canonicalHeader(label))) {
                continue;
            }
            int[] week = ModelProdSalesBundleAlignedLayout.parseWeekLabel(label);
            if (week != null) {
                String monthLabel = ModelProdSalesLayout.monthHeaderText(week[0], week[1]);
                if (actualMonths.contains(monthLabel)) {
                    continue;
                }
            }
            missing.add(label);
        }
        return missing;
    }

    public static List<String> expectedPlantHeaders(YearMonth period) {
        List<String> headers = new ArrayList<String>();
        for (String h : ModelProdSalesHeaderCatalog.plantFixedHeaders()) {
            if (h != null && !h.isEmpty()) {
                headers.add(h);
            }
        }
        List<Integer> years = ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(period);
        for (Integer year : years) {
            for (int month = 1; month <= ModelProdSalesLayout.MONTHS_PER_YEAR; month++) {
                headers.add(ModelProdSalesLayout.monthHeaderText(year, month));
            }
        }
        headers.addAll(Arrays.asList(ModelProdSalesHeaderCatalog.plantBridgeHeaders()));
        for (Integer year : years) {
            for (int month = 1; month <= ModelProdSalesLayout.MONTHS_PER_YEAR; month++) {
                for (int week = 0; week < ModelProdSalesLayout.WEEKS_PER_MONTH; week++) {
                    headers.add(ModelProdSalesLayout.weekHeaderText(year, month, week));
                }
            }
        }
        return headers;
    }

    /** 与个人日期模板历史周算法对齐 */
    static List<YearMonth> resolveHistoryMonths(YearMonth period) {
        YearMonth start = period == null ? YearMonth.now() : period;
        List<YearMonth> out = new ArrayList<YearMonth>();
        for (int m = 1; m < start.getMonthValue(); m++) {
            out.add(YearMonth.of(start.getYear(), m));
        }
        if (out.size() >= PROJECT_HISTORY_MIN_MONTHS) {
            return out;
        }
        int need = PROJECT_HISTORY_MIN_MONTHS - out.size();
        List<YearMonth> prefix = new ArrayList<YearMonth>(need);
        YearMonth prevDec = YearMonth.of(start.getYear() - 1, 12);
        for (int i = need; i >= 1; i--) {
            prefix.add(prevDec.minusMonths(i - 1L));
        }
        prefix.addAll(out);
        return prefix;
    }

    private static List<String> readNonEmptyHeaders(Row header) {
        List<String> actual = new ArrayList<String>();
        if (header == null) {
            return actual;
        }
        DataFormatter formatter = new DataFormatter();
        short last = header.getLastCellNum();
        for (int c = 0; c < last; c++) {
            String text = formatter.formatCellValue(header.getCell(c));
            if (text != null && !text.trim().isEmpty()) {
                actual.add(text.trim());
            }
        }
        return actual;
    }

    private static List<String> missingExpected(List<String> expected, List<String> actual) {
        Set<String> actualSet = new LinkedHashSet<String>();
        for (String label : actual) {
            actualSet.add(canonicalHeader(label));
        }
        List<String> missing = new ArrayList<String>();
        for (String label : expected) {
            if (!actualSet.contains(canonicalHeader(label))) {
                missing.add(label);
            }
        }
        return missing;
    }

    private static List<String> unexpectedHeaders(List<String> actual, List<String> expected,
                                                   Set<String> allowedExtras) {
        Set<String> allowed = new LinkedHashSet<String>();
        for (String label : expected) {
            allowed.add(canonicalHeader(label));
        }
        if (allowedExtras != null) {
            for (String label : allowedExtras) {
                allowed.add(canonicalHeader(label));
            }
        }
        List<String> unexpected = new ArrayList<String>();
        for (String label : actual) {
            if (!allowed.contains(canonicalHeader(label))) {
                unexpected.add(label);
            }
        }
        return unexpected;
    }

    /**
     * 旧表「未清销售PC」与现行「未清销售PO」等价，确认/汇总校验不因更名误杀。
     */
    static String canonicalHeader(String header) {
        if (header == null) {
            return "";
        }
        String t = header.trim();
        if ("未清销售PC".equals(t)) {
            return "未清销售PO";
        }
        return t;
    }
}
