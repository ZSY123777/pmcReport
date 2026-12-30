package com.poi.modelprodsales.rollup;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;
import com.poi.modelprodsales.ModelProdSalesPersonalDateTemplateSupport;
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
 *   <li>「项目」表头不拦上传。项目周列是厂别两年再加下一年的全部周（2026、2027 厂别 → 2026、2027、2028）</li>
 *   <li>分厂、汇总按厂别两个自然年验表头。2026 年 12 月与 2027 年各月都是 2026、2027</li>
 * </ul>
 */
public final class ModelProdSalesRollupHeaderValidator {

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
            if (ModelProdSalesConstants.isProjectSummarySheetName(name)) {
                // 项目周列是三年全部周，上传不对这一张的表头拦文件。
                continue;
            }
            if (!(ModelProdSalesConstants.isSummarySheetName(name)
                    || ModelProdSalesConstants.isPlantOutputSheetName(name))) {
                continue;
            }
            // 分厂、汇总有才验；没有不报错。
            List<String> expected = expectedPlantHeaders(period);
            int expectedExcelRow = ModelProdSalesLayout.rowHeader();
            int headerRow = expectedExcelRow - 1;
            Row row = sheet.getRow(headerRow);
            List<String> actual = readNonEmptyHeaders(row);
            if (actual.isEmpty()) {
                // 配置行空时回退扫描（拆分若误清正式表头，或表头行有偏移）
                int found = findPlantHeaderRow0(sheet);
                if (found >= 0) {
                    headerRow = found;
                    row = sheet.getRow(headerRow);
                    actual = readNonEmptyHeaders(row);
                }
            }
            if (actual.isEmpty()) {
                issues.add(ModelProdSalesRollupHeaderIssues.sheetNote(fileLabel, name,
                        "第 " + expectedExcelRow + " 行没有可用的表头（拆分后常见于上部被清过头）。"
                                + "请确认该分厂表正式表头仍在，或从拆分前的源表重新拆一份再上传"));
                continue;
            }
            List<String> missing = missingExpected(expected, actual);
            List<String> unexpected = unexpectedHeaders(actual, expected, legacyYearHeaders(actual, period));
            if (!missing.isEmpty() || !unexpected.isEmpty()) {
                issues.add(new ModelProdSalesRollupHeaderIssues(
                        fileLabel, name, missing, unexpected, null));
            }
        }
        return new ValidateResult(issues, suggested);
    }

    /**
     * 最终汇总：不按月标准验表头；只要求各来源同名业务表的表头列序一致。
     * 单份文件直接通过。
     */
    public static List<ModelProdSalesRollupHeaderIssues> validateSourcesAligned(
            List<String> fileLabels, List<Workbook> workbooks) {
        List<ModelProdSalesRollupHeaderIssues> issues = new ArrayList<ModelProdSalesRollupHeaderIssues>();
        if (workbooks == null || workbooks.size() <= 1) {
            return issues;
        }
        // sheetName → 首份来源的标签与表头
        java.util.Map<String, String> firstFile = new java.util.LinkedHashMap<String, String>();
        java.util.Map<String, List<String>> firstHeaders = new java.util.LinkedHashMap<String, List<String>>();
        int n = Math.min(fileLabels == null ? 0 : fileLabels.size(), workbooks.size());
        for (int s = 0; s < workbooks.size(); s++) {
            Workbook wb = workbooks.get(s);
            if (wb == null) {
                continue;
            }
            String fileLabel = (fileLabels != null && s < n && fileLabels.get(s) != null)
                    ? fileLabels.get(s) : ("#" + (s + 1));
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                Sheet sheet = wb.getSheetAt(i);
                if (sheet == null) {
                    continue;
                }
                String name = sheet.getSheetName();
                int headerRow = headerRow0ForRollupSheet(name);
                if (headerRow < 0) {
                    continue;
                }
                List<String> actual = readNonEmptyHeaders(sheet.getRow(headerRow));
                if (actual.isEmpty()) {
                    continue;
                }
                String key = alignmentSheetKey(name);
                if (!firstHeaders.containsKey(key)) {
                    firstFile.put(key, fileLabel);
                    firstHeaders.put(key, actual);
                    continue;
                }
                List<String> baseline = firstHeaders.get(key);
                if (!headersAligned(baseline, actual)) {
                    issues.add(ModelProdSalesRollupHeaderIssues.sheetNote(fileLabel, name,
                            "与「" + firstFile.get(key) + "」的「" + name
                                    + "」表头不一致，请先对齐各文件表头后再汇总"));
                }
            }
        }
        return issues;
    }

    /** 项目 / 汇总 / 厂别才参与对齐；其它页签跳过。 */
    static int headerRow0ForRollupSheet(String sheetName) {
        if (ModelProdSalesConstants.isProjectSummarySheetName(sheetName)) {
            return ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
        }
        if (ModelProdSalesConstants.isSummarySheetName(sheetName)
                || ModelProdSalesConstants.isPlantOutputSheetName(sheetName)) {
            return ModelProdSalesLayout.rowHeader() - 1;
        }
        return -1;
    }

    /** 项目旧名「项目汇总」与「项目」视为同一张表对齐。 */
    static String alignmentSheetKey(String sheetName) {
        if (ModelProdSalesConstants.isProjectSummarySheetName(sheetName)) {
            return ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME;
        }
        if (ModelProdSalesConstants.isSummarySheetName(sheetName)) {
            return ModelProdSalesConstants.SUMMARY_SHEET_NAME;
        }
        return sheetName == null ? "" : sheetName.trim();
    }

    static boolean headersAligned(List<String> left, List<String> right) {
        if (left == null || right == null) {
            return left == right;
        }
        if (left.size() != right.size()) {
            return false;
        }
        for (int i = 0; i < left.size(); i++) {
            if (!canonicalHeader(left.get(i)).equals(canonicalHeader(right.get(i)))) {
                return false;
            }
        }
        return true;
    }

    /**
     * 按「项目」表头反推月版本（勿用于厂别表）。
     * <p>现行全周表：周列全都铺开，没有远月「起点」可减，<strong>不再从周列反推</strong>。
     * 仅当表头里仍有旧口径严格 {@code yyyy-MM} 远月列时，取从左到右第一个远月 − 3
     * （旧规则：远月从锚点+3 起）。
     */
    public static YearMonth inferPeriodFromHeaders(List<String> actualHeaders) {
        return inferPeriodFromLegacyFarMonthsOnly(actualHeaders);
    }

    /** 只认旧远月列；全周表返回 null。 */
    static YearMonth inferPeriodFromLegacyFarMonthsOnly(List<String> actualHeaders) {
        if (actualHeaders == null || actualHeaders.isEmpty()) {
            return null;
        }
        for (String raw : actualHeaders) {
            if (raw == null || raw.trim().isEmpty()) {
                continue;
            }
            String label = raw.trim();
            if (ModelProdSalesBundleAlignedLayout.parseWeekLabel(label) != null) {
                continue;
            }
            YearMonth monthYm = parseMonthHeader(label);
            if (monthYm != null) {
                return monthYm.minusMonths(3);
            }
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

    /**
     * 只认严格的 {@code 2027-02} / {@code 2027/02}。
     * {@code 2027-01-01}、带时分的日期串一律不算远月列，避免 Excel 日期格误推目标月。
     */
    public static YearMonth parseMonthHeader(String label) {
        if (label == null || label.trim().isEmpty()) {
            return null;
        }
        String t = label.trim().replace('/', '-');
        String[] p = t.split("-");
        if (p.length != 2) {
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

    /**
     * 项目周列锚点：版本年的 1 月（例：2027-02 → 2027-01）。只用于历史周、旧远月列的允许范围。
     */
    static YearMonth fixedProjectHeaderAnchor(YearMonth period) {
        YearMonth ym = period == null ? YearMonth.now() : period;
        return YearMonth.of(ym.getYear(), 1);
    }

    /** 项目：固定列 + 2026、2027、2028 这种三年的全部周。上传不拿这份清单拦文件。 */
    static List<String> expectedProjectActiveHeaders(YearMonth period) {
        List<String> headers = new ArrayList<String>(Arrays.asList(
                ModelProdSalesHeaderCatalog.fillFixedHeaders()));
        for (Integer year : ModelProdSalesProdSalesDataSupport.projectYearsForPeriod(period)) {
            for (int month = 1; month <= ModelProdSalesLayout.MONTHS_PER_YEAR; month++) {
                for (int week = 0; week < ModelProdSalesLayout.WEEKS_PER_MONTH; week++) {
                    headers.add(ModelProdSalesLayout.weekHeaderText(year, month, week));
                }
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
        YearMonth anchor = fixedProjectHeaderAnchor(period);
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
        List<Integer> years = ModelProdSalesProdSalesDataSupport.plantYearsForPeriod(period);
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

    /** 与个人日期模板历史周算法对齐（按版本年 1 月固定口径） */
    static List<YearMonth> resolveHistoryMonths(YearMonth period) {
        return ModelProdSalesPersonalDateTemplateSupport.resolveHistoryMonths(
                fixedProjectHeaderAnchor(period));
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

    /**
     * 分厂/汇总：在前 120 行里找同时有「类别/业务分类」和「部门|项目号|RD/智禾 PC」的行。
     * 有多行时取最后一行（第 1 行常是表头副本）。
     */
    static int findPlantHeaderRow0(Sheet sheet) {
        if (sheet == null) {
            return -1;
        }
        int last = Math.min(sheet.getLastRowNum(), 119);
        int found = -1;
        for (int r = 0; r <= last; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            List<String> cells = readNonEmptyHeaders(row);
            if (cells.isEmpty()) {
                continue;
            }
            boolean hasCat = false;
            boolean hasKey = false;
            for (String raw : cells) {
                String t = raw == null ? "" : raw.trim();
                if ("类别".equals(t) || "业务分类".equals(t)) {
                    hasCat = true;
                }
                if ("部门".equals(t) || "项目号".equals(t) || "RD/智禾 PC".equals(t)) {
                    hasKey = true;
                }
            }
            if (hasCat && hasKey) {
                found = r;
            }
        }
        return found;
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

    /** 旧文件上比当前年窗多出来的月列、周列，上传仍认。 */
    static Set<String> legacyYearHeaders(List<String> actual, YearMonth period) {
        Set<String> allowed = new LinkedHashSet<String>();
        if (actual == null) {
            return allowed;
        }
        List<Integer> plantYears = ModelProdSalesProdSalesDataSupport.plantYearsForPeriod(period);
        for (String label : actual) {
            if (label == null) {
                continue;
            }
            String text = label.trim();
            YearMonth monthYm = parseMonthHeader(text);
            if (monthYm != null && !plantYears.contains(Integer.valueOf(monthYm.getYear()))) {
                allowed.add(canonicalHeader(text));
                continue;
            }
            int[] week = ModelProdSalesBundleAlignedLayout.parseWeekLabel(text);
            if (week != null && week.length > 0 && !plantYears.contains(Integer.valueOf(week[0]))) {
                allowed.add(canonicalHeader(text));
            }
        }
        return allowed;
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
        String canon = ModelProdSalesConstants.canonicalFixedHeader(header);
        return canon == null ? "" : canon;
    }
}
