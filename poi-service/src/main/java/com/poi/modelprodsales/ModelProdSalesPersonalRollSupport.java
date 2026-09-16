package com.poi.modelprodsales;

import com.poi.modelprodsales.integrate.ModelProdSalesLayout;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 个人产销数据：按月版本锚点 +1，把源表数据映射到下月表头。
 * <p>
 * 近窗滚动时，原先月列进入近 3 月周区（如 7→8 时 10 月）：数量类 ÷4 写入四周；
 * 良率 / 制程周期 / 投产厂别比例行四周原样等于月值。
 * 滚出近窗的月份进入表头左侧「往前一年」历史周区（默认折叠），数据保留。
 * <p>
 * 落库文件名约定（同一源文件再生成下月则按名覆盖）：
 * {@code 产销数据_2026年8月_自2026年7月滚动_源123.xlsx}
 */
final class ModelProdSalesPersonalRollSupport {

    private ModelProdSalesPersonalRollSupport() {
    }

    /** 滚动生成文件名：含目标月、来源月、源文件 ID，便于覆盖识别 */
    static String rolledFileName(YearMonth sourcePeriod, YearMonth targetPeriod, int sourceFileId) {
        YearMonth src = sourcePeriod != null ? sourcePeriod : YearMonth.now();
        YearMonth dst = targetPeriod != null ? targetPeriod : src.plusMonths(1);
        return "产销数据_"
                + dst.getYear() + "年" + dst.getMonthValue() + "月"
                + "_自" + src.getYear() + "年" + src.getMonthValue() + "月滚动"
                + "_源" + sourceFileId
                + ".xlsx";
    }

    /** 是否为由指定源文件滚动生成的下月文件（按文件名末尾源 ID 识别） */
    static boolean isRolledFromSource(String fileName, int sourceFileId) {
        if (fileName == null || fileName.isBlank() || sourceFileId <= 0) {
            return false;
        }
        String marker = "_源" + sourceFileId + ".xlsx";
        return fileName.trim().endsWith(marker);
    }

    static final class RollResult {
        final byte[] bytes;
        final YearMonth sourcePeriod;
        final YearMonth targetPeriod;
        final int dataRowCount;

        RollResult(byte[] bytes, YearMonth sourcePeriod, YearMonth targetPeriod, int dataRowCount) {
            this.bytes = bytes;
            this.sourcePeriod = sourcePeriod;
            this.targetPeriod = targetPeriod;
            this.dataRowCount = dataRowCount;
        }
    }

    /**
     * 将源月版本产销数据滚动生成下一月版本工作簿（Sheet「产销数据」）。
     */
    static RollResult rollForwardOneMonth(byte[] sourceBytes, YearMonth sourcePeriod) throws Exception {
        if (sourceBytes == null || sourceBytes.length == 0) {
            throw new IllegalArgumentException("源产销数据为空");
        }
        YearMonth srcYm = sourcePeriod != null ? sourcePeriod : YearMonth.now();
        YearMonth dstYm = srcYm.plusMonths(1);
        ModelProdSalesPersonalDateTemplateSupport.DateCols dstCols =
                ModelProdSalesPersonalDateTemplateSupport.DateCols.of(dstYm);

        int bizCol = ModelProdSalesHeaderCatalog.fillBizCategoryColIndex();
        int headerRow0Expected = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
        boolean[] mergeFlags = ModelProdSalesHeaderCatalog.fillMergeFlags();
        int mergeEnd = Math.max(0, mergeFlags.length - 1);

        List<String[]> outRows = new ArrayList<>();
        try (Workbook src = ModelProdSalesPoiBootstrap.openWorkbook(sourceBytes, "滚动生成下月")) {
            Sheet sheet = src.getNumberOfSheets() > 0 ? src.getSheetAt(0) : null;
            if (sheet == null) {
                throw new IllegalArgumentException("源工作簿无 Sheet");
            }
            int hr = headerRow0Expected;
            if (sheet.getRow(hr) == null) {
                hr = findHeaderRow(sheet);
            }
            if (hr < 0) {
                throw new IllegalArgumentException("源文件未找到表头行");
            }
            Row headerRow = sheet.getRow(hr);
            List<String> headerLabels = readRowTexts(headerRow);
            String[] carry = new String[Math.max(mergeEnd + 1, 64)];
            java.util.Arrays.fill(carry, "");
            String firstBiz = ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES[0];

            for (int r = hr + 1; r <= sheet.getLastRowNum(); r++) {
                Row srcRow = sheet.getRow(r);
                if (srcRow == null || isBlankRow(srcRow)) {
                    continue;
                }
                String biz = bizCol >= 0 ? cellText(srcRow.getCell(bizCol)) : "";
                if (firstBiz.equals(biz)) {
                    java.util.Arrays.fill(carry, "");
                }
                int last = Math.max(srcRow.getLastCellNum(), headerLabels.size());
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
                outRows.add(mapRowToNextPeriod(vals, biz, byHeader, dstCols));
            }
        }
        if (outRows.isEmpty()) {
            throw new IllegalArgumentException("源文件没有可滚动的数据行");
        }
        byte[] styled = ModelProdSalesPersonalDateTemplateSupport.buildStyledFromDataRows(dstYm, outRows);
        return new RollResult(styled, srcYm, dstYm, outRows.size());
    }

    /** 月→周时不拆分、原样复制：良率、周期、投产厂别比例 */
    static boolean isYieldOrCycleBiz(String biz) {
        if (biz == null || biz.isBlank()) {
            return false;
        }
        String t = biz.trim();
        return t.contains("良率") || t.contains("周期")
                || ModelProdSalesConstants.isPlantRatioBizCategory(t);
    }

    private static String[] mapRowToNextPeriod(String[] srcVals, String biz,
                                               Map<String, String> byHeader,
                                               ModelProdSalesPersonalDateTemplateSupport.DateCols dstCols) {
        boolean keepEqual = isYieldOrCycleBiz(biz);
        String[] dst = new String[dstCols.totalCols];
        for (int c = 0; c < dstCols.fixedCount; c++) {
            dst[c] = cellAt(srcVals, c);
        }

        // 近窗周列
        for (int mi = 0; mi < dstCols.weekOnly.size(); mi++) {
            YearMonth ym = dstCols.weekOnly.get(mi);
            fillWeekMonth(dst, dstCols.weekCol(mi, 0), ym, byHeader, keepEqual);
        }
        // 远月列
        for (int mi = 0; mi < dstCols.monthOnly.size(); mi++) {
            YearMonth ym = dstCols.monthOnly.get(mi);
            int c = dstCols.monthStart + mi;
            String monthLabel = ModelProdSalesLayout.monthHeaderText(ym.getYear(), ym.getMonthValue());
            dst[c] = nullToEmpty(byHeader.get(monthLabel));
        }
        // 表尾历史周列（过期近窗数据保留）
        for (int mi = 0; mi < dstCols.historyWeeks.size(); mi++) {
            YearMonth ym = dstCols.historyWeeks.get(mi);
            fillWeekMonth(dst, dstCols.historyWeekCol(mi, 0), ym, byHeader, keepEqual);
        }
        return dst;
    }

    private static void fillWeekMonth(String[] dst, int weekCol0, YearMonth ym,
                                      Map<String, String> byHeader, boolean keepEqual) {
        String monthLabel = ModelProdSalesLayout.monthHeaderText(ym.getYear(), ym.getMonthValue());
        String monthVal = nullToEmpty(byHeader.get(monthLabel));
        for (int w = 0; w < ModelProdSalesLayout.WEEKS_PER_MONTH; w++) {
            String weekLabel = ModelProdSalesLayout.weekHeaderText(ym.getYear(), ym.getMonthValue(), w);
            String weekVal = nullToEmpty(byHeader.get(weekLabel));
            int c = weekCol0 + w;
            if (!weekVal.isEmpty()) {
                dst[c] = weekVal;
            } else if (!monthVal.isEmpty()) {
                dst[c] = keepEqual ? monthVal : divideByFour(monthVal);
            } else {
                dst[c] = "";
            }
        }
    }

    private static Map<String, String> valuesByHeader(List<String> headers, String[] vals) {
        Map<String, String> out = new HashMap<>();
        if (headers == null) {
            return out;
        }
        for (int i = 0; i < headers.size(); i++) {
            String h = nullToEmpty(headers.get(i));
            if (h.isEmpty()) {
                continue;
            }
            out.put(h, cellAt(vals, i));
        }
        return out;
    }

    private static List<String> readRowTexts(Row row) {
        List<String> out = new ArrayList<>();
        if (row == null) {
            return out;
        }
        short last = row.getLastCellNum();
        for (int c = 0; c < last; c++) {
            out.add(cellText(row.getCell(c)));
        }
        return out;
    }

    /** 数量类月→周：月值 / 4；非数字原样或空 */
    static String divideByFour(String raw) {
        Double n = tryParseNumber(raw);
        if (n == null) {
            return "";
        }
        return formatNumber(n / 4.0);
    }

    static Double tryParseNumber(String raw) {
        if (raw == null) {
            return null;
        }
        String t = raw.trim();
        if (t.isEmpty() || "-".equals(t) || "—".equals(t) || "－".equals(t)) {
            return null;
        }
        t = t.replace(",", "").replace("%", "");
        try {
            return Double.parseDouble(t);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    static String formatNumber(double d) {
        if (Double.isNaN(d) || Double.isInfinite(d)) {
            return "";
        }
        if (Math.abs(d - Math.rint(d)) < 1e-9) {
            return String.valueOf((long) Math.rint(d));
        }
        String s = String.format(Locale.ROOT, "%.6f", d);
        int end = s.length();
        while (end > 0 && s.charAt(end - 1) == '0') {
            end--;
        }
        if (end > 0 && s.charAt(end - 1) == '.') {
            end--;
        }
        return s.substring(0, end);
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

    private static boolean isBlankRow(Row row) {
        short last = row.getLastCellNum();
        for (int c = 0; c < last; c++) {
            if (!cellText(row.getCell(c)).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private static String cellAt(String[] vals, int c) {
        if (vals == null || c < 0 || c >= vals.length || vals[c] == null) {
            return "";
        }
        return vals[c].trim();
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s.trim();
    }

    private static String cellText(Cell cell) {
        if (cell == null) {
            return "";
        }
        return com.poi.modelprodsales.integrate.ModelProdSalesCellReader.read(
                cell, cell.getSheet() == null ? null : cell.getSheet().getWorkbook());
    }
}
