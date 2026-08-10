package com.poi.modelprodsales;

import com.poi.modelprodsales.integrate.ModelProdSalesCellReader;
import com.poi.modelprodsales.integrate.ModelProdSalesLayout;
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
 * 个人数据区：抽取「产销数据」Sheet、按月版本校验表头、多人叠加成月集成。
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

        ExtractResult(byte[] singleSheetBytes, List<String> headerIssues,
                      List<String> actualHeaders, int dataRowCount) {
            this.singleSheetBytes = singleSheetBytes;
            this.headerIssues = headerIssues;
            this.actualHeaders = actualHeaders;
            this.dataRowCount = dataRowCount;
        }

        boolean headerOk() {
            return headerIssues == null || headerIssues.isEmpty();
        }
    }

    /**
     * 从上传工作簿抽出「产销数据」Sheet（名包含亦可），校验表头，落成单 Sheet 工作簿。
     */
    static ExtractResult extractAndValidate(byte[] workbookBytes, YearMonth period) throws Exception {
        if (workbookBytes == null || workbookBytes.length == 0) {
            throw new IllegalArgumentException("上传文件为空");
        }
        String slot = ModelProdSalesConstants.SHEET_PROD_SALES_DATA;
        ModelProdSalesPublicSheetSupport.SheetBlob blob =
                ModelProdSalesPublicSheetSupport.extractSheetForSlot(workbookBytes, slot);
        byte[] bytes = blob.getBytes();
        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(bytes, "个人产销数据校验")) {
            Sheet sheet = wb.getNumberOfSheets() > 0 ? wb.getSheetAt(0) : null;
            if (sheet == null) {
                throw new IllegalArgumentException("抽出的「" + slot + "」Sheet 为空");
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
                        "表头不对：在「" + slot + "」里找不到可用的表头。\n"
                                + "请用系统下载的该月「产销数据」模板填写后再上传，不要删改表头行。");
            }
            ModelProdSalesPersonalDateTemplateSupport.DateCols cols =
                    ModelProdSalesPersonalDateTemplateSupport.DateCols.of(period);
            // 只校验有效表头是否出现（固定+近窗周+远月），不绑定列位；过期历史周不要求
            List<String> issues = diffHeadersByPresence(cols.expectedActiveHeaderLabels(), actual);
            int dataRows = countDataRows(sheet, headerRow0);
            return new ExtractResult(bytes, issues, actual, dataRows);
        }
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
        int mergeEnd = ModelProdSalesConstants.DATE_TEMPLATE_MERGE_COL_END;
        String firstBiz = ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES[0];
        int bizCol = indexOfFixedHeader("业务分类");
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
                    if (firstBiz.equals(biz)) {
                        Arrays.fill(carry, "");
                    }
                    int last = Math.max(srcRow.getLastCellNum(), Math.max(lastColHint, mergeEnd + 1));
                    String[] vals = new String[last];
                    for (int c = 0; c < last; c++) {
                        String v = cellText(srcRow.getCell(c));
                        if (c <= mergeEnd) {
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
            if (firstBiz.equals(biz)) {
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
        String[] fixed = ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS;
        for (int c = 0; c < dstCols.fixedCount; c++) {
            String h = c < fixed.length ? fixed[c] : "";
            String v = h.isEmpty() ? "" : nullToEmpty(byHeader.get(h));
            if (v.isEmpty() && ModelProdSalesConstants.HEADER_REGION.equals(h)) {
                v = nullToEmpty(byHeader.get(ModelProdSalesConstants.HEADER_REGION_LEGACY));
            }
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
        String[] fixed = ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS;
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
     */
    static List<String> diffHeadersByPresence(List<String> expected, List<String> actual) {
        List<String> issues = new ArrayList<>();
        if (expected == null || expected.isEmpty()) {
            return issues;
        }
        java.util.Set<String> actualSet = new java.util.HashSet<>();
        if (actual != null) {
            for (String a : actual) {
                String t = nullToEmpty(a).trim();
                if (!t.isEmpty()) {
                    actualSet.add(t.toLowerCase(java.util.Locale.ROOT));
                }
            }
        }
        for (String exp : expected) {
            String e = nullToEmpty(exp).trim();
            if (e.isEmpty()) {
                continue;
            }
            if (!actualSet.contains(e.toLowerCase(java.util.Locale.ROOT))) {
                if (ModelProdSalesConstants.HEADER_REGION.equals(e)
                        && actualSet.contains(ModelProdSalesConstants.HEADER_REGION_LEGACY
                        .toLowerCase(java.util.Locale.ROOT))) {
                    continue;
                }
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
                if ("业务分类".equalsIgnoreCase(cellText(cell))) {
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
