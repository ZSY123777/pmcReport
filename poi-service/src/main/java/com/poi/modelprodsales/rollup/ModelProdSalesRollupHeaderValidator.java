package com.poi.modelprodsales.rollup;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;
import com.poi.modelprodsales.ModelProdSalesProdSalesDataSupport;
import com.poi.modelprodsales.integrate.ModelProdSalesLayout;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Arrays;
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
        List<ModelProdSalesRollupHeaderIssues> issues = new ArrayList<ModelProdSalesRollupHeaderIssues>();
        if (workbook == null) {
            issues.add(ModelProdSalesRollupHeaderIssues.workbookNote(fileLabel, "工作簿为空，无法校验表头"));
            return issues;
        }
        boolean hasProjectSummary = false;
        for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
            if (ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME.equals(workbook.getSheetName(i))) {
                hasProjectSummary = true;
                break;
            }
        }
        if (!hasProjectSummary) {
            issues.add(ModelProdSalesRollupHeaderIssues.workbookNote(fileLabel,
                    "表头不对：缺少「项目汇总」工作表"));
        }

        for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
            Sheet sheet = workbook.getSheetAt(i);
            String name = sheet.getSheetName();
            List<String> expected;
            Set<String> allowedExtras;
            int headerRow;
            if (ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME.equals(name)) {
                expected = expectedProjectActiveHeaders(period);
                allowedExtras = new LinkedHashSet<String>(expectedProjectHistoryWeekLabels(period));
                headerRow = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            } else if (ModelProdSalesConstants.isSummarySheetName(name)
                    || ModelProdSalesConstants.isPlantOutputSheetName(name)) {
                // 有才验；没有不报错、叠表时跳过
                expected = expectedPlantHeaders(period);
                allowedExtras = new LinkedHashSet<String>();
                headerRow = ModelProdSalesLayout.ROW_HEADER - 1;
            } else {
                continue;
            }
            Row row = sheet.getRow(headerRow);
            if (row == null || readNonEmptyHeaders(row).isEmpty()) {
                issues.add(ModelProdSalesRollupHeaderIssues.sheetNote(fileLabel, name,
                        "表头不对：找不到可用的表头，请用该月标准模板核对后再传"));
                continue;
            }
            List<String> actual = readNonEmptyHeaders(row);
            List<String> missing = missingExpected(expected, actual);
            List<String> unexpected = unexpectedHeaders(actual, expected, allowedExtras);
            if (!missing.isEmpty() || !unexpected.isEmpty()) {
                issues.add(new ModelProdSalesRollupHeaderIssues(
                        fileLabel, name, missing, unexpected, null));
            }
        }
        return issues;
    }

    /** 项目汇总：固定列 + 近窗周 + 远月（与个人日期模板活跃表头一致） */
    static List<String> expectedProjectActiveHeaders(YearMonth period) {
        List<String> headers = new ArrayList<String>(Arrays.asList(
                ModelProdSalesHeaderCatalog.fillFixedHeaders()));
        YearMonth anchor = period == null ? YearMonth.now() : period;
        for (int i = 0; i < 3; i++) {
            YearMonth ym = anchor.plusMonths(i);
            for (int week = 0; week < ModelProdSalesLayout.WEEKS_PER_MONTH; week++) {
                headers.add(ModelProdSalesLayout.weekHeaderText(ym.getYear(), ym.getMonthValue(), week));
            }
        }
        for (int i = 3; i < 24; i++) {
            YearMonth ym = anchor.plusMonths(i);
            headers.add(ModelProdSalesLayout.monthHeaderText(ym.getYear(), ym.getMonthValue()));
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
