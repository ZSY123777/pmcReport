package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesPercentSupport;
import org.apache.poi.ss.usermodel.Sheet;

import java.time.YearMonth;

/**
 * 与 {@link ModelProdSalesBundleWeekFactIndex} 同一套近/远窗规则，但返回数值供跨厂比较。
 * <ul>
 *   <li>数量：远窗月÷4；近窗优先周；空/- → 0</li>
 *   <li>比例：周优先回退月；行/列缺失用 {@code whenMissing}；格空/- 在 {@link #ratio} 中视为 whenMissing</li>
 *   <li>{@link #ratioIfPresent}：空/-/缺行 → null，便于「两侧皆有值才比较」</li>
 * </ul>
 */
final class ModelProdSalesBundleWeekNumericFacts {

    private final ModelProdSalesBundleSheetIndex bundle;
    private final Sheet sheet;

    ModelProdSalesBundleWeekNumericFacts(ModelProdSalesBundleSheetIndex bundle, Sheet sheet) {
        this.bundle = bundle == null ? ModelProdSalesBundleSheetIndex.empty() : bundle;
        this.sheet = sheet;
    }

    static ModelProdSalesBundleWeekNumericFacts of(ModelProdSalesBundleSheetIndex bundle, Sheet sheet) {
        return new ModelProdSalesBundleWeekNumericFacts(bundle, sheet);
    }

    double quantity(ModelProdSalesRecord record, String biz, String weekLabel) {
        Double v = resolve(record, biz, weekLabel, true);
        return v == null ? 0.0 : v;
    }

    /**
     * @param whenMissing 无行/无列/格空时的缺省（良率 1、厂别比例 0）
     */
    double ratio(ModelProdSalesRecord record, String biz, String weekLabel, double whenMissing) {
        Double v = ratioIfPresent(record, biz, weekLabel);
        return v == null ? whenMissing : v.doubleValue();
    }

    /**
     * 比例有有效取值才返回；缺行、周/月皆空或「-」→ {@code null}（显式填 0%/0 仍算有值）。
     */
    Double ratioIfPresent(ModelProdSalesRecord record, String biz, String weekLabel) {
        if (record == null || biz == null || weekLabel == null || weekLabel.isEmpty() || bundle.isEmpty()) {
            return null;
        }
        Integer row = bundle.row0(record, biz);
        if (row == null) {
            return null;
        }
        return resolve(record, biz, weekLabel, false);
    }

    private Double resolve(ModelProdSalesRecord record, String biz, String weekLabel, boolean quantity) {
        if (record == null || biz == null || weekLabel == null || weekLabel.isEmpty() || bundle.isEmpty()
                || sheet == null) {
            return null;
        }
        Integer row = bundle.row0(record, biz);
        if (row == null) {
            return null;
        }
        Double weekVal = readLabel(row, weekLabel, !quantity);
        String monthLabel = ModelProdSalesBundleWeekFactIndex.monthLabelOfWeek(weekLabel);
        Double monthVal = monthLabel == null ? null : readLabel(row, monthLabel, !quantity);
        YearMonth ym = ModelProdSalesBundleWeekFactIndex.yearMonthOfWeek(weekLabel);
        YearMonth anchor = ModelProdSalesLayout.periodAnchor();
        boolean far = ym != null && anchor != null
                && ModelProdSalesPeriodWindow.isFarMonthWindow(ym, anchor);
        boolean near = ym != null && anchor != null
                && ModelProdSalesPeriodWindow.isNearWeekWindow(ym, anchor);

        if (far && monthVal != null) {
            if (quantity) {
                return monthVal / 4.0;
            }
            if (weekVal != null && !isBlankish(weekVal)) {
                return weekVal;
            }
            return monthVal;
        }

        if (near) {
            if (weekVal != null) {
                if (!quantity && isBlankish(weekVal) && monthVal != null) {
                    return monthVal;
                }
                return weekVal;
            }
            if (monthVal != null) {
                return quantity ? monthVal / 4.0 : monthVal;
            }
            return null;
        }

        if (weekVal != null) {
            if (!quantity && isBlankish(weekVal) && monthVal != null) {
                return monthVal;
            }
            if (monthVal == null || !quantity) {
                return weekVal;
            }
            if (!isBlankish(weekVal)) {
                return weekVal;
            }
            return monthVal / 4.0;
        }
        if (monthVal != null) {
            return quantity ? monthVal / 4.0 : monthVal;
        }
        return null;
    }

    private Double readLabel(int row0, String label, boolean asRatio) {
        Integer col = bundle.colOfLabel(label);
        if (col == null) {
            return null;
        }
        // 优先直接读数值，避免百分比格式/显示文本解析失败导致「光学有值却判成空」
        if (asRatio) {
            Double numeric = readNumericFraction(row0, col);
            if (numeric != null) {
                return numeric;
            }
        }
        String text = ModelProdSalesCellReader.read(sheet, row0, col);
        if (text == null || text.trim().isEmpty() || "-".equals(text.trim())
                || "—".equals(text.trim()) || "－".equals(text.trim())) {
            return null;
        }
        if (asRatio) {
            Double frac = ModelProdSalesPercentSupport.parseToFraction(text);
            return frac == null ? null : frac;
        }
        try {
            return Double.parseDouble(text.trim().replace(",", "").replace("%", ""));
        } catch (NumberFormatException ex) {
            Double frac = ModelProdSalesPercentSupport.parseToFraction(text);
            return frac == null ? null : frac;
        }
    }

    /** 数值格：百分比格式或 (0,1] 按小数；&gt;1 按百分数÷100。空/非数值 → null。 */
    private Double readNumericFraction(int row0, int col0) {
        if (sheet == null) {
            return null;
        }
        org.apache.poi.ss.usermodel.Row row = sheet.getRow(row0);
        if (row == null) {
            return null;
        }
        org.apache.poi.ss.usermodel.Cell cell = row.getCell(col0);
        if (cell == null) {
            return null;
        }
        org.apache.poi.ss.usermodel.CellType type = cell.getCellType();
        if (type == org.apache.poi.ss.usermodel.CellType.FORMULA) {
            type = cell.getCachedFormulaResultType();
        }
        if (type != org.apache.poi.ss.usermodel.CellType.NUMERIC) {
            return null;
        }
        double v = cell.getNumericCellValue();
        if (Double.isNaN(v) || Double.isInfinite(v)) {
            return null;
        }
        if (ModelProdSalesPercentSupport.isPercentFormat(cell) || v > 1.0 + 1e-9) {
            return v > 1.0 + 1e-9 ? v / 100.0 : v;
        }
        return v;
    }

    private static boolean isBlankish(double v) {
        return Math.abs(v) < 1e-12;
    }
}
