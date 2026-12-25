package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

import java.util.Locale;

/**
 * 「BOM清单&需求-DP」第 1 行分配类型：把《光学投产…》/《瓶颈物料…》等装饰边界之间的列
 * 规范为 {@link BnDemandSummaryValues#GROUP_OPTICAL_DP} / {@link BnDemandSummaryValues#GROUP_BN_ALLOC}。
 * <p>仅在内存中改写（如数据清洗后台导入），不写回用户下载的清洗档。</p>
 */
public final class DemandSummaryBomGroupRowNormalizer {

    private DemandSummaryBomGroupRowNormalizer() {
    }

    public static void normalize(Sheet sheet, int groupRow1Based, int firstPeriodCol) {
        if (sheet == null || groupRow1Based < 1 || firstPeriodCol < 1) {
            return;
        }
        Row row = sheet.getRow(groupRow1Based - 1);
        if (row == null) {
            return;
        }
        int lastCol = Math.max(lastUsedCol(row, firstPeriodCol), DemandSummaryLayout.MAX_PERIOD_COL);
        normalizeSpan(row, firstPeriodCol, lastCol, true);
        normalizeSpan(row, firstPeriodCol, lastCol, false);
    }

    /** 读分配类型时也走同一口径（合并格 / 脏标签）。 */
    public static String normalizeLabel(String raw) {
        String t = norm(raw);
        if (t.isEmpty()) {
            return "";
        }
        if (isCanonicalOptical(t) || matchesOpticalKeyword(t)) {
            return BnDemandSummaryValues.GROUP_OPTICAL_DP;
        }
        if (isCanonicalBn(t) || matchesBnKeyword(t)) {
            return BnDemandSummaryValues.GROUP_BN_ALLOC;
        }
        return "";
    }

    /** 分配类型 carry：忽略装饰右括号、非产品组脏格（清洗后第 1 行常见）。 */
    public static boolean shouldAdvanceCarryGroup(String raw, String normalizedGroup) {
        if (normalizedGroup == null || normalizedGroup.isEmpty()) {
            return false;
        }
        if (!BnDemandSummaryValues.GROUP_OPTICAL_DP.equals(normalizedGroup)
                && !BnDemandSummaryValues.GROUP_BN_ALLOC.equals(normalizedGroup)) {
            return false;
        }
        String t = norm(raw);
        if (t.isEmpty()) {
            return true;
        }
        if (t.contains("《")) {
            return true;
        }
        return !t.contains("》");
    }

    private static void normalizeSpan(Row row, int fromCol, int lastCol, boolean optical) {
        String canonical = optical
                ? BnDemandSummaryValues.GROUP_OPTICAL_DP
                : BnDemandSummaryValues.GROUP_BN_ALLOC;
        int c = fromCol;
        while (c <= lastCol) {
            String t = cellText(row, c);
            if (optical ? !matchesOpticalKeyword(t) : !matchesBnKeyword(t)) {
                c++;
                continue;
            }
            int start = c;
            int end = start;
            while (end < lastCol) {
                String next = cellText(row, end + 1);
                if (optical) {
                    if (matchesBnKeyword(next)) {
                        break;
                    }
                    if (isOpticalRightBoundary(cellText(row, end))) {
                        break;
                    }
                } else {
                    if (matchesOpticalKeyword(next)) {
                        break;
                    }
                    if (isBnRightBoundary(cellText(row, end))) {
                        break;
                    }
                }
                end++;
            }
            if (optical) {
                if (!isOpticalRightBoundary(cellText(row, end)) && !matchesOpticalKeyword(cellText(row, end))) {
                    while (end > start && cellText(row, end).isEmpty()) {
                        end--;
                    }
                }
            } else {
                if (!isBnRightBoundary(cellText(row, end)) && !matchesBnKeyword(cellText(row, end))) {
                    while (end > start && cellText(row, end).isEmpty()) {
                        end--;
                    }
                }
            }
            for (int col = start; col <= end; col++) {
                setCell(row, col, canonical);
            }
            c = end + 1;
        }
    }

    static boolean matchesOpticalKeyword(String raw) {
        String t = norm(raw);
        if (t.isEmpty()) {
            return false;
        }
        if (isCanonicalOptical(t)) {
            return true;
        }
        if (matchesBnKeyword(t)) {
            return false;
        }
        if (t.contains("光学投产")) {
            return true;
        }
        if (t.contains("《") && t.toUpperCase(Locale.ROOT).contains("DP")) {
            return true;
        }
        if (t.contains("》") && t.contains("光学")) {
            return true;
        }
        if (t.contains("周》") && t.contains("光学")) {
            return true;
        }
        return t.toUpperCase(Locale.ROOT).contains("DP") && t.contains("》");
    }

    static boolean matchesBnKeyword(String raw) {
        String t = norm(raw);
        if (t.isEmpty()) {
            return false;
        }
        if (isCanonicalBn(t)) {
            return true;
        }
        if (t.contains("瓶颈物料")) {
            return true;
        }
        if (t.contains("《") && t.contains("瓶颈")) {
            return true;
        }
        if (t.contains("瓶颈") && t.contains("》")) {
            return true;
        }
        return t.contains("瓶颈分配");
    }

    private static boolean isOpticalRightBoundary(String t) {
        String s = norm(t);
        if (s.isEmpty()) {
            return false;
        }
        if (s.contains("光学投产-DP》") || s.contains("光学投产》")) {
            return true;
        }
        return s.contains("》") && s.contains("光学投产");
    }

    private static boolean isBnRightBoundary(String t) {
        String s = norm(t);
        return s.contains("瓶颈物料》") || (s.contains("瓶颈") && s.contains("》"));
    }

    private static boolean isCanonicalOptical(String t) {
        return BnDemandSummaryValues.GROUP_OPTICAL_DP.equals(t);
    }

    private static boolean isCanonicalBn(String t) {
        return BnDemandSummaryValues.GROUP_BN_ALLOC.equals(t);
    }

    private static int lastUsedCol(Row row, int fromCol) {
        int last = fromCol;
        for (int c = fromCol; c <= DemandSummaryLayout.MAX_PERIOD_COL; c++) {
            if (!cellText(row, c).isEmpty()) {
                last = c;
            }
        }
        return last;
    }

    private static void setCell(Row row, int col1, String value) {
        Cell cell = row.getCell(col1 - 1);
        if (cell == null) {
            cell = row.createCell(col1 - 1);
        }
        cell.setCellValue(value);
    }

    private static String cellText(Row row, int col1) {
        if (row == null) {
            return "";
        }
        Cell cell = row.getCell(col1 - 1);
        if (cell == null) {
            return "";
        }
        return norm(DemandSummaryRawCell.groupRowText(row, col1, null));
    }

    private static String norm(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replace('\u00A0', ' ').replace('　', ' ').trim();
    }
}