package com.poi.modelprodsales;

import com.poi.modelprodsales.integrate.ModelProdSalesBundleAlignedLayout;
import com.poi.modelprodsales.integrate.ModelProdSalesCapacityCaptureSupport;
import com.poi.modelprodsales.integrate.ModelProdSalesCellReader;
import com.poi.modelprodsales.integrate.ModelProdSalesFilledBundleValidateSupport;
import com.poi.modelprodsales.integrate.ModelProdSalesLayout;
import com.poi.modelprodsales.rollup.ModelProdSalesRollupHeaderValidator;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;

import java.io.ByteArrayOutputStream;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 个人数据区（第三步）：取上传簿<strong>第一个 Sheet</strong>（不校验 Sheet 名），
 * 强校验表头与数据行后，落成单 Sheet「产销数据」；再按月叠加成月集成。
 */
final class ModelProdSalesPersonalCollectSupport {

    private static final DateTimeFormatter PERIOD_FMT = DateTimeFormatter.ofPattern("yyyy-MM");

    private ModelProdSalesPersonalCollectSupport() {
    }

    static YearMonth parsePeriod(String period) {
        if (period == null || period.isBlank()) {
            return YearMonth.now();
        }
        String t = period.trim();
        try {
            return YearMonth.parse(t, PERIOD_FMT);
        } catch (DateTimeParseException e) {
            // 兼容 2026/7、2026-7
            String norm = t.replace('/', '-');
            String[] parts = norm.split("-");
            if (parts.length >= 2) {
                try {
                    int y = Integer.parseInt(parts[0].trim());
                    int m = Integer.parseInt(parts[1].trim());
                    return YearMonth.of(y, m);
                } catch (Exception ignored) {
                    // fall through
                }
            }
            throw new IllegalArgumentException("月版本格式应为 yyyy-MM，例如 2026-07");
        }
    }

    static String periodKey(YearMonth ym) {
        return ym.format(PERIOD_FMT);
    }

    /** 展示：2026年7月版本 */
    static String periodVersionLabel(YearMonth ym) {
        return ym.getYear() + "年" + ym.getMonthValue() + "月版本";
    }

    /** 展示：7月集成 */
    static String periodBundleFileName(YearMonth ym) {
        return ym.getMonthValue() + "月集成.xlsx";
    }

    static final class ExtractResult {
        final byte[] singleSheetBytes;
        final List<String> headerIssues;
        final List<String> actualHeaders;
        final int dataRowCount;
        /** 按文件表头反推的建议月版本；反推失败为 null */
        final YearMonth suggestedPeriod;

        ExtractResult(byte[] singleSheetBytes, List<String> headerIssues,
                      List<String> actualHeaders, int dataRowCount) {
            this(singleSheetBytes, headerIssues, actualHeaders, dataRowCount, null);
        }

        ExtractResult(byte[] singleSheetBytes, List<String> headerIssues,
                      List<String> actualHeaders, int dataRowCount, YearMonth suggestedPeriod) {
            this.singleSheetBytes = singleSheetBytes;
            this.headerIssues = headerIssues;
            this.actualHeaders = actualHeaders;
            this.dataRowCount = dataRowCount;
            this.suggestedPeriod = suggestedPeriod;
        }

        boolean headerOk() {
            return headerIssues == null || headerIssues.isEmpty();
        }
    }

    /**
     * 表头不符提示：能反推则「选错月 + 建议月」；反推失败则「该文件的表头不对」。
     * 不罗列缺列/多余列。
     */
    static String formatHeaderMismatchMessage(YearMonth selectedPeriod, YearMonth suggestedPeriod) {
        String selectedLabel = periodVersionLabel(
                selectedPeriod != null ? selectedPeriod : YearMonth.now());
        if (suggestedPeriod != null
                && (selectedPeriod == null || !suggestedPeriod.equals(selectedPeriod))) {
            return "目标月选错了。当前选择的是「" + selectedLabel
                    + "」，根据文件表头反推，建议改选「"
                    + periodVersionLabel(suggestedPeriod) + "」后再上传。";
        }
        return "该文件的表头不对。当前选择的是「" + selectedLabel
                + "」，请改用系统下载的该月模板填写后再传。";
    }

    /**
     * 取上传工作簿<strong>第一个 Sheet</strong>（不校验名称），强校验表头与数据行，
     * 落成单 Sheet「产销数据」工作簿。
     */
    static ExtractResult extractAndValidate(byte[] workbookBytes, YearMonth period) throws Exception {
        if (workbookBytes == null || workbookBytes.length == 0) {
            throw new IllegalArgumentException("上传文件为空");
        }
        String slot = ModelProdSalesConstants.SHEET_PROD_SALES_DATA;
        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(workbookBytes, "个人产销数据校验")) {
            if (wb.getNumberOfSheets() <= 0) {
                throw new IllegalArgumentException("上传文件没有任何工作表");
            }
            // 不校验 Sheet 名：一律用第一个
            Sheet sheet = wb.getSheetAt(0);
            if (sheet == null) {
                throw new IllegalArgumentException("第一个工作表为空，无法校验");
            }
            int headerRow0 = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            Row headerRow = sheet.getRow(headerRow0);
            List<String> actual = headerRow == null ? java.util.Collections.<String>emptyList()
                    : readRowTexts(headerRow);
            if (headerRow == null || isBlankHeader(actual)) {
                int found = findHeaderRow(sheet);
                if (found >= 0) {
                    headerRow0 = found;
                    headerRow = sheet.getRow(headerRow0);
                    actual = readRowTexts(headerRow);
                }
            }
            if (headerRow == null || isBlankHeader(actual)) {
                throw new IllegalArgumentException(
                        "表头不对：在第一个工作表里找不到可用的表头。\n"
                                + "请用系统下载的该月「产销数据」模板填写后再上传，不要删改表头行。");
            }
            ModelProdSalesPersonalDateTemplateSupport.DateCols cols =
                    ModelProdSalesPersonalDateTemplateSupport.DateCols.of(period);
            // 表头：有效标签须出现（固定+近窗周+远月），不绑定列位；过期历史周不要求
            List<String> issues = diffHeadersByPresence(cols.expectedActiveHeaderLabels(), actual);
            YearMonth suggested = null;
            if (!issues.isEmpty()) {
                // 与项目汇总同一套反推（远月首列 −3 / 近窗周末尾连续段）
                suggested = ModelProdSalesRollupHeaderValidator.inferPeriodFromHeaders(actual);
                if (suggested != null && suggested.equals(period)) {
                    suggested = null;
                }
            }
            // 占位厂别由程序改成当前第一个厂。当月良率空着保持空，不补 100%，也不拦上传。
            com.poi.modelprodsales.integrate.ModelProdSalesProjectInfoLinkSupport
                    .applyGeneratedDefaults(sheet, headerRow0, period);
            com.poi.mtrpart.MtrProjectMirrorService.rewriteSheet(sheet);
            ModelProdSalesFilledBundleValidateSupport.validate(sheet);
            validateDataSuiteRows(sheet, headerRow0, actual);
            int dataRows = countDataRows(sheet, headerRow0);
            byte[] bytes = ModelProdSalesPublicSheetSupport.keepOnlySheet(wb, sheet, slot);
            return new ExtractResult(bytes, issues, actual, dataRows, suggested);
        }
    }

    /**
     * 数据行强校验：非空数据须按每套业务分类行数对齐。
     * 行数对得上当前配置或旧四厂模板时，套内「业务分类」须与该模板顺序一致（销售预测、投产厂别允许括号里换厂别名）。
     * 对不上时，只要各套都以「销售预测」等距分行，就按文件自己的套长放行，旧月份不用改行。
     */
    static void validateDataSuiteRows(Sheet sheet, int headerRow0, List<String> headerLabels) {
        if (sheet == null || headerRow0 < 0) {
            return;
        }
        int bizCol = -1;
        if (headerLabels != null) {
            for (int c = 0; c < headerLabels.size(); c++) {
                String h = headerLabels.get(c);
                if (h != null && ModelProdSalesConstants.COL_BIZ_CATEGORY.equals(h.trim())) {
                    bizCol = c;
                    break;
                }
            }
        }
        if (bizCol < 0) {
            bizCol = ModelProdSalesHeaderCatalog.fillBizCategoryColIndex();
        }
        if (bizCol < 0) {
            return;
        }
        int last = sheet.getLastRowNum();
        int firstData = headerRow0 + 1;
        int dataEnd = firstData - 1;
        for (int r = last; r >= firstData; r--) {
            Row row = sheet.getRow(r);
            if (row != null && !isBlankRow(row)) {
                dataEnd = r;
                break;
            }
        }
        if (dataEnd < firstData) {
            return;
        }
        int dataCount = dataEnd - firstData + 1;
        String[] expectedBiz = ModelProdSalesConstants.resolveDateTemplateBizCategoriesForDataCount(dataCount);
        if (expectedBiz == null) {
            if (acceptHistoricalSuiteLayout(sheet, bizCol, firstData, dataEnd, dataCount)) {
                return;
            }
            int cur = ModelProdSalesConstants.activeDateTemplateBizCategories().length;
            int legacy = ModelProdSalesConstants.LEGACY_DATE_TEMPLATE_BIZ_CATEGORIES.length;
            throw new IllegalArgumentException(
                    "数据行强校验未通过：从第 " + (firstData + 1) + " 行到第 " + (dataEnd + 1)
                            + " 行共 " + dataCount + " 行，须为每套 " + cur
                            + " 行（当前产销配置厂别 "
                            + ModelProdSalesConstants.salesForecastPlantIdsJoined()
                            + "）或 " + legacy
                            + " 行（扩厂前四厂模板）的整数倍，或各套行数一致（按「销售预测」分行）。请按模板套结构填写，不要删漏行。");
        }
        ModelProdSalesPlantConfigSupport plantCfg = ModelProdSalesPlantConfigSupport.tryGet();
        if (plantCfg != null) {
            plantCfg.assertSheetPlantsMatchConfig(sheet, bizCol);
        }
        int setSize = expectedBiz.length;
        List<String> errors = new ArrayList<>();
        for (int setStart = firstData; setStart <= dataEnd; setStart += setSize) {
            for (int i = 0; i < setSize; i++) {
                int r = setStart + i;
                String biz = ModelProdSalesCellReader.read(sheet, r, bizCol);
                String want = expectedBiz[i];
                if (!bizCategoryMatchesTemplate(biz, want)) {
                    errors.add("第 " + (r + 1) + " 行业务分类应为「" + want
                            + "」（销售预测可写「销售预测（厂别）」），实际为「"
                            + (biz == null || biz.trim().isEmpty() ? "空" : biz.trim()) + "」");
                    if (errors.size() >= 20) {
                        break;
                    }
                }
            }
            if (errors.size() >= 20) {
                break;
            }
        }
        if (!errors.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            sb.append("数据行强校验未通过（共 ").append(errors.size()).append(" 条）：\n");
            for (int i = 0; i < errors.size(); i++) {
                sb.append(i + 1).append(". ").append(errors.get(i)).append('\n');
            }
            if (errors.size() >= 20) {
                sb.append("…仅列出前 20 条");
            }
            throw new IllegalArgumentException(sb.toString().trim());
        }
    }

    /**
     * 套长既不是当前配置、也不是旧四厂 14 行时，按相邻「销售预测」的间隔认套。
     * @return true 已放行（结构不合格则直接抛错）
     */
    private static boolean acceptHistoricalSuiteLayout(Sheet sheet, int bizCol,
                                                       int firstData, int dataEnd, int dataCount) {
        int suite = repeatingSuiteLength(sheet, bizCol, firstData, dataEnd);
        if (suite < 6 || dataCount % suite != 0) {
            return false;
        }
        List<String> errors = new ArrayList<>();
        for (int setStart = firstData; setStart <= dataEnd; setStart += suite) {
            for (int i = 0; i < suite; i++) {
                int r = setStart + i;
                String biz = ModelProdSalesCellReader.read(sheet, r, bizCol);
                if (i == 0) {
                    if (!ModelProdSalesConstants.isSalesForecastBizCategory(biz)) {
                        errors.add("第 " + (r + 1) + " 行应为「销售预测（厂别）」");
                    }
                } else if (biz == null || biz.trim().isEmpty()) {
                    errors.add("第 " + (r + 1) + " 行业务分类为空");
                }
                if (errors.size() >= 20) {
                    break;
                }
            }
            if (errors.size() >= 20) {
                break;
            }
        }
        if (!errors.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            sb.append("数据行强校验未通过（共 ").append(errors.size()).append(" 条）：\n");
            for (int i = 0; i < errors.size(); i++) {
                sb.append(i + 1).append(". ").append(errors.get(i)).append('\n');
            }
            throw new IllegalArgumentException(sb.toString().trim());
        }
        return true;
    }

    /** 各套「销售预测」间隔一致时返回套长；只有一套时返回整段行数。认不出返回 -1。 */
    private static int repeatingSuiteLength(Sheet sheet, int bizCol, int firstData, int dataEnd) {
        int gap = -1;
        int prev = -1;
        for (int r = firstData; r <= dataEnd; r++) {
            String biz = ModelProdSalesCellReader.read(sheet, r, bizCol);
            if (!ModelProdSalesConstants.isSalesForecastBizCategory(biz)) {
                continue;
            }
            if (prev >= 0) {
                int step = r - prev;
                if (gap < 0) {
                    gap = step;
                } else if (step != gap) {
                    return -1;
                }
            }
            prev = r;
        }
        if (prev < 0) {
            return -1;
        }
        int tail = dataEnd - prev + 1;
        if (gap < 0) {
            return tail;
        }
        if (tail != gap) {
            return -1;
        }
        return gap;
    }

    /** 模板业务分类匹配：销售预测行允许括号内带厂别；其余须规范化后相等。 */
    private static boolean bizCategoryMatchesTemplate(String actual, String template) {
        if (template == null) {
            return false;
        }
        String want = template.replace(" ", "").replace("\u3000", "").trim();
        String got = actual == null ? "" : actual.replace(" ", "").replace("\u3000", "").trim();
        if (got.isEmpty()) {
            return false;
        }
        if (ModelProdSalesConstants.isSalesForecastBizCategory(template)
                || want.startsWith("销售预测")) {
            return ModelProdSalesConstants.isSalesForecastBizCategory(actual);
        }
        // 模板「需填写厂别」等提示文案：比对时去掉括号及其中内容再比前缀
        String wantCore = stripBizParen(want);
        String gotCore = stripBizParen(got);
        String wantCapacity = ModelProdSalesCapacityCaptureSupport.canonicalCategory(wantCore);
        String gotCapacity = ModelProdSalesCapacityCaptureSupport.canonicalCategory(gotCore);
        if (!wantCapacity.isEmpty() && wantCapacity.equals(gotCapacity)) {
            return true;
        }
        return wantCore.equalsIgnoreCase(gotCore) || got.equalsIgnoreCase(want)
                || gotCore.equalsIgnoreCase(want);
    }

    private static String stripBizParen(String s) {
        if (s == null) {
            return "";
        }
        int l = s.indexOf('（');
        if (l < 0) {
            l = s.indexOf('(');
        }
        if (l < 0) {
            return s;
        }
        return s.substring(0, l).trim();
    }

    static final class StackResult {
        final byte[] bytes;
        final int sourceFileCount;
        final int dataRowCount;
        final int setCount;

        StackResult(byte[] bytes, int sourceFileCount, int dataRowCount, int setCount) {
            this.bytes = bytes;
            this.sourceFileCount = sourceFileCount;
            this.dataRowCount = dataRowCount;
            this.setCount = setCount;
        }
    }

    /**
     * 叠加多份产销数据：按<strong>表头标签</strong>映射到当月标准列（不绑列位），
     * 再按「产销数据模板」同款样式重写工作簿。历史区长短变化时近窗/远月不会串列。
     */
    static StackResult stackPeriodFiles(List<byte[]> singleSheetWorkbooks, YearMonth period) throws Exception {
        if (singleSheetWorkbooks == null || singleSheetWorkbooks.isEmpty()) {
            throw new IllegalArgumentException("该月版本尚无已上传的产销数据");
        }
        boolean[] mergeFlags = ModelProdSalesHeaderCatalog.fillMergeFlags();
        int mergeEnd = Math.max(0, mergeFlags.length - 1);
        int bizCol = ModelProdSalesHeaderCatalog.fillBizCategoryColIndex();
        int headerRow0Expected = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
        YearMonth ym = period != null ? period : YearMonth.now();
        ModelProdSalesPersonalDateTemplateSupport.DateCols dstCols =
                ModelProdSalesPersonalDateTemplateSupport.DateCols.of(ym);

        List<String[]> allDataRows = new ArrayList<>();
        int sourceUsed = 0;
        boolean anyHeader = false;

        for (int sourceIdx = 0; sourceIdx < singleSheetWorkbooks.size(); sourceIdx++) {
            byte[] bytes = singleSheetWorkbooks.get(sourceIdx);
            if (bytes == null || bytes.length == 0) {
                continue;
            }
            try (Workbook src = ModelProdSalesPoiBootstrap.openWorkbook(bytes, "月集成#" + (sourceIdx + 1))) {
                Sheet sheet = src.getNumberOfSheets() > 0 ? src.getSheetAt(0) : null;
                if (sheet == null) {
                    continue;
                }
                int hr = headerRow0Expected;
                if (sheet.getRow(hr) == null) {
                    hr = findHeaderRow(sheet);
                }
                if (hr < 0) {
                    continue;
                }
                anyHeader = true;
                Row headerRow = sheet.getRow(hr);
                List<String> headerLabels = readRowTexts(headerRow);
                String[] carry = new String[Math.max(mergeEnd + 1, 64)];
                Arrays.fill(carry, "");
                boolean anyFromThisFile = false;
                int lastColHint = Math.max(0, headerLabels.size());
                for (int r = hr + 1; r <= sheet.getLastRowNum(); r++) {
                    Row srcRow = sheet.getRow(r);
                    if (srcRow == null || isBlankRow(srcRow)) {
                        continue;
                    }
                    String biz = bizCol >= 0 ? cellText(srcRow.getCell(bizCol)) : "";
                    if (ModelProdSalesConstants.isSalesForecastBizCategory(biz)) {
                        Arrays.fill(carry, "");
                    }
                    int last = Math.max(srcRow.getLastCellNum(), Math.max(lastColHint, mergeEnd + 1));
                    String[] vals = new String[last];
                    for (int c = 0; c < last; c++) {
                        String v = cellText(srcRow.getCell(c));
                        boolean identity = c < mergeFlags.length ? mergeFlags[c] : c <= mergeEnd;
                        if (identity) {
                            if (!v.isEmpty()) {
                                if (c < carry.length) {
                                    carry[c] = v;
                                }
                            } else if (c < carry.length && !carry[c].isEmpty()) {
                                v = carry[c];
                            }
                        }
                        vals[c] = v;
                    }
                    Map<String, String> byHeader = valuesByHeader(headerLabels, vals);
                    allDataRows.add(mapRowToStandardPeriodCols(vals, byHeader, dstCols));
                    anyFromThisFile = true;
                }
                if (anyFromThisFile) {
                    sourceUsed++;
                }
            }
        }
        if (!anyHeader) {
            throw new IllegalArgumentException("未能从上传文件中读到有效表头，无法叠加");
        }
        if (allDataRows.isEmpty()) {
            throw new IllegalArgumentException("上传文件中没有可叠加的数据行");
        }

        byte[] styled = ModelProdSalesPersonalDateTemplateSupport.buildStyledFromDataRows(ym, allDataRows);
        int setCount = 0;
        for (String[] row : allDataRows) {
            String biz = bizCol >= 0 && row != null && bizCol < row.length ? nullToEmpty(row[bizCol]) : "";
            if (ModelProdSalesConstants.isSalesForecastBizCategory(biz)) {
                setCount++;
            }
        }
        if (setCount == 0) {
            setCount = allDataRows.size();
        }
        return new StackResult(styled, sourceUsed, allDataRows.size(), setCount);
    }

    /**
     * 按表头标签把源行映射到标准日期模板列（固定 + 历史周 + 近窗周 + 远月）。
     */
    static String[] mapRowToStandardPeriodCols(String[] srcVals, Map<String, String> byHeader,
                                               ModelProdSalesPersonalDateTemplateSupport.DateCols dstCols) {
        String[] dst = new String[dstCols.totalCols];
        Arrays.fill(dst, "");
        if (byHeader == null) {
            byHeader = Map.of();
        }
        String[] fixed = ModelProdSalesHeaderCatalog.fillFixedHeaders();
        for (int c = 0; c < dstCols.fixedCount; c++) {
            String h = c < fixed.length ? fixed[c] : "";
            String v = h.isEmpty() ? "" : nullToEmpty(byHeader.get(h));
            if (v.isEmpty()) {
                v = cellAt(srcVals, c);
            }
            dst[c] = v;
        }
        for (int mi = 0; mi < dstCols.historyWeeks.size(); mi++) {
            YearMonth ym = dstCols.historyWeeks.get(mi);
            for (int w = 0; w < ModelProdSalesLayout.WEEKS_PER_MONTH; w++) {
                String weekLabel = ModelProdSalesLayout.weekHeaderText(ym.getYear(), ym.getMonthValue(), w);
                dst[dstCols.historyWeekCol(mi, w)] = nullToEmpty(byHeader.get(weekLabel));
            }
        }
        for (int mi = 0; mi < dstCols.weekOnly.size(); mi++) {
            YearMonth ym = dstCols.weekOnly.get(mi);
            for (int w = 0; w < ModelProdSalesLayout.WEEKS_PER_MONTH; w++) {
                String weekLabel = ModelProdSalesLayout.weekHeaderText(ym.getYear(), ym.getMonthValue(), w);
                dst[dstCols.weekCol(mi, w)] = nullToEmpty(byHeader.get(weekLabel));
            }
        }
        for (int mi = 0; mi < dstCols.monthOnly.size(); mi++) {
            YearMonth ym = dstCols.monthOnly.get(mi);
            String monthLabel = ModelProdSalesLayout.monthHeaderText(ym.getYear(), ym.getMonthValue());
            dst[dstCols.monthStart + mi] = nullToEmpty(byHeader.get(monthLabel));
        }
        return dst;
    }

    static Map<String, String> valuesByHeader(List<String> headers, String[] vals) {
        Map<String, String> out = new HashMap<>();
        if (headers == null) {
            return out;
        }
        for (int i = 0; i < headers.size(); i++) {
            String h = nullToEmpty(headers.get(i));
            if (h.isEmpty()) {
                continue;
            }
            String v = cellAt(vals, i);
            out.put(h, v);
            String canon = ModelProdSalesConstants.canonicalFixedHeader(h);
            if (!canon.equals(h)) {
                out.putIfAbsent(canon, v);
            }
        }
        return out;
    }

    private static String cellAt(String[] vals, int c) {
        if (vals == null || c < 0 || c >= vals.length || vals[c] == null) {
            return "";
        }
        return vals[c].trim();
    }

    private static int indexOfFixedHeader(String name) {
        String[] fixed = ModelProdSalesHeaderCatalog.fillFixedHeaders();
        for (int i = 0; i < fixed.length; i++) {
            if (name.equals(fixed[i])) {
                return i;
            }
        }
        return -1;
    }

    /**
     * 表头校验：只看期望标签是否在实际表头中出现，不绑定列序/列位。
     * 实际多出的列（含过期历史周）不报错。
     * 改过名的列按各套 former_names 对照。周列表头认同一周，不要求文字完全一致（26/12/1 与 2026/12/1）。
     */
    static List<String> diffHeadersByPresence(List<String> expected, List<String> actual) {
        List<String> issues = new ArrayList<>();
        if (expected == null || expected.isEmpty()) {
            return issues;
        }
        List<String> actualLabels = new ArrayList<String>();
        if (actual != null) {
            for (String a : actual) {
                String t = nullToEmpty(a).trim();
                if (!t.isEmpty()) {
                    actualLabels.add(t);
                }
            }
        }
        for (String exp : expected) {
            String e = nullToEmpty(exp).trim();
            if (e.isEmpty()) {
                continue;
            }
            if (!headerPresent(e, actualLabels)) {
                issues.add("缺列「" + e + "」");
            }
        }
        if (issues.size() > 12) {
            int more = issues.size() - 12;
            issues = new ArrayList<>(issues.subList(0, 12));
            issues.add("……另外还有 " + more + " 处表头也不对");
        }
        return issues;
    }

    /** 当前名、旧名，或同一周的不同写法，都算这一列在。 */
    private static boolean headerPresent(String expected, List<String> actualLabels) {
        int[] wantWeek = ModelProdSalesBundleAlignedLayout.parseWeekLabel(expected);
        for (int i = 0; i < actualLabels.size(); i++) {
            String actual = actualLabels.get(i);
            if (ModelProdSalesHeaderNames.same(expected, actual)) {
                return true;
            }
            if (wantWeek == null) {
                continue;
            }
            int[] got = ModelProdSalesBundleAlignedLayout.parseWeekLabel(actual);
            if (got != null && got[0] == wantWeek[0] && got[1] == wantWeek[1] && got[2] == wantWeek[2]) {
                return true;
            }
        }
        return false;
    }

    private static boolean isBlankHeader(List<String> actual) {
        if (actual == null || actual.isEmpty()) {
            return true;
        }
        for (String a : actual) {
            if (a != null && !a.trim().isEmpty()) {
                return false;
            }
        }
        return true;
    }

    /**
     * 去掉锚点之前的周表头（过期历史区），保留固定列 + 近窗周 + 远月。
     */
    static List<String> stripHistoryWeekHeaders(List<String> actual, YearMonth anchor, int fixedCount) {
        if (actual == null || actual.isEmpty()) {
            return List.of();
        }
        YearMonth cut = anchor == null ? YearMonth.now() : anchor;
        int fixed = Math.max(fixedCount, 0);
        List<String> out = new ArrayList<>(actual.size());
        for (int i = 0; i < actual.size(); i++) {
            String label = actual.get(i);
            if (i < fixed) {
                out.add(label == null ? "" : label);
                continue;
            }
            YearMonth weekYm = parseWeekHeaderYearMonth(label);
            if (weekYm != null && weekYm.isBefore(cut)) {
                continue;
            }
            out.add(label == null ? "" : label);
        }
        return out;
    }

    /** 解析 {@code 26/7/1} / {@code 2026/7/1}；非周表头返回 null。 */
    static YearMonth parseWeekHeaderYearMonth(String label) {
        if (label == null || label.isBlank()) {
            return null;
        }
        String[] p = label.trim().split("/");
        if (p.length < 3) {
            return null;
        }
        try {
            int yy = Integer.parseInt(p[0].trim());
            int month = Integer.parseInt(p[1].trim());
            int day = Integer.parseInt(p[2].trim());
            if (month < 1 || month > 12) {
                return null;
            }
            if (day != 1 && day != 8 && day != 15 && day != 22) {
                return null;
            }
            int year = yy < 100 ? 2000 + yy : yy;
            return YearMonth.of(year, month);
        } catch (NumberFormatException | java.time.DateTimeException ex) {
            return null;
        }
    }

    private static int findHeaderRow(Sheet sheet) {
        int max = Math.min(sheet.getLastRowNum(), 40);
        for (int r = 0; r <= max; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            for (Cell cell : row) {
                if (ModelProdSalesHeaderNames.isProjectBizHeader(cellText(cell))) {
                    return r;
                }
            }
        }
        return -1;
    }

    private static int countDataRows(Sheet sheet, int headerRow0) {
        int n = 0;
        for (int r = headerRow0 + 1; r <= sheet.getLastRowNum(); r++) {
            Row row = sheet.getRow(r);
            if (row != null && !isBlankRow(row)) {
                n++;
            }
        }
        return n;
    }

    private static List<String> readRowTexts(Row row) {
        List<String> out = new ArrayList<>();
        int last = Math.max(row.getLastCellNum(), 0);
        // 读到末尾非空
        int end = last;
        for (int c = last - 1; c >= 0; c--) {
            if (!cellText(row.getCell(c)).isEmpty()) {
                end = c + 1;
                break;
            }
        }
        for (int c = 0; c < end; c++) {
            out.add(cellText(row.getCell(c)));
        }
        return out;
    }

    private static boolean isBlankRow(Row row) {
        short last = row.getLastCellNum();
        for (int c = 0; c < last; c++) {
            if (!cellText(row.getCell(c)).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private static String cellText(Cell cell) {
        if (cell == null) {
            return "";
        }
        try {
            if (cell.getCellType() == org.apache.poi.ss.usermodel.CellType.NUMERIC
                    && org.apache.poi.ss.usermodel.DateUtil.isCellDateFormatted(cell)) {
                java.time.LocalDate date = cell.getLocalDateTimeCellValue().toLocalDate();
                int day = date.getDayOfMonth();
                if (day == 1 || day == 8 || day == 15 || day == 22) {
                    return (date.getYear() % 100) + "/" + date.getMonthValue() + "/" + day;
                }
            }
        } catch (RuntimeException ignored) {
            // 不是周日期就按原文字读
        }
        return ModelProdSalesCellReader.read(
                cell, cell.getSheet() == null ? null : cell.getSheet().getWorkbook());
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s.trim();
    }

    private static byte[] renameSingleSheet(byte[] bytes, String newName) throws Exception {
        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(bytes, "重命名产销数据");
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            if (wb.getNumberOfSheets() > 0) {
                wb.setSheetName(0, safeSheetName(newName));
            }
            wb.write(bos);
            return bos.toByteArray();
        }
    }

    private static String safeSheetName(String name) {
        String t = name == null ? "Sheet1" : name.trim();
        if (t.length() > 31) {
            t = t.substring(0, 31);
        }
        return t.isEmpty() ? "Sheet1" : t;
    }
}
