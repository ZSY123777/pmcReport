package com.poi.modelprodsales.integrate;

import java.time.YearMonth;
import java.util.HashMap;
import java.util.Map;

/**
 * 项目汇总 → 周事实归一化。
 * <p>
 * 近/远窗只在这一步处理；产销xxxx 写公式时只取周事实，月列一律 SUM(四周)。
 * </p>
 * <ul>
 *   <li>{@link Kind#QUANTITY}（销售预测、瓶颈）：近窗有周列 → 直引该周；
 *       远窗（或无周有月）→ 月/4</li>
 *   <li>{@link Kind#RATIO}（良率、投产厂别比例）：周优先，空回退月本值；无周列 → 月本值</li>
 * </ul>
 * <p>源表动态列已数值化，返回直引/简单运算，不再包空值防护。</p>
 * <p>同一次集成内按<strong>套实例</strong>+业务+周缓存公式串，同唯一键多套互不串用。</p>
 */
public final class ModelProdSalesBundleWeekFactIndex {

    public enum Kind {
        QUANTITY,
        RATIO
    }

    private static final ThreadLocal<Map<String, String>> EXPR_CACHE =
            ThreadLocal.withInitial(HashMap::new);
    private static final String NULL_SENTINEL = "\u0000";

    private final ModelProdSalesBundleSheetIndex bundle;

    public ModelProdSalesBundleWeekFactIndex(ModelProdSalesBundleSheetIndex bundle) {
        this.bundle = bundle == null ? ModelProdSalesBundleSheetIndex.empty() : bundle;
    }

    public static ModelProdSalesBundleWeekFactIndex of(ModelProdSalesBundleSheetIndex bundle) {
        return new ModelProdSalesBundleWeekFactIndex(bundle);
    }

    /** 集成结束时清理，避免 ThreadLocal 跨请求残留 */
    public static void clearCache() {
        EXPR_CACHE.remove();
    }

    public boolean isEmpty() {
        return bundle == null || bundle.isEmpty();
    }

    public ModelProdSalesBundleSheetIndex bundle() {
        return bundle;
    }

    /**
     * 归一化后的周取值公式；无周也无月时返回 null。
     */
    public String weekFact(ModelProdSalesRecord record, String biz, String weekLabel, Kind kind) {
        if (record == null || biz == null || weekLabel == null || weekLabel.isEmpty() || isEmpty()) {
            return null;
        }
        Kind use = kind == null ? Kind.QUANTITY : kind;
        String cacheKey = record.suiteInstanceId() + '\u0001' + biz + '\u0001' + weekLabel + '\u0001' + use.name();
        Map<String, String> cache = EXPR_CACHE.get();
        String cached = cache.get(cacheKey);
        if (cached != null) {
            return NULL_SENTINEL.equals(cached) ? null : cached;
        }
        String computed = computeWeekFact(record, biz, weekLabel, use);
        cache.put(cacheKey, computed == null ? NULL_SENTINEL : computed);
        return computed;
    }

    private String computeWeekFact(ModelProdSalesRecord record, String biz, String weekLabel, Kind use) {
        String weekRef = bundle.absoluteCellRef(record, biz, weekLabel);
        String monthLabel = monthLabelOfWeek(weekLabel);
        String monthRef = monthLabel == null ? null : bundle.absoluteCellRef(record, biz, monthLabel);
        YearMonth ym = yearMonthOfWeek(weekLabel);
        YearMonth anchor = ModelProdSalesLayout.periodAnchor();
        boolean far = ym != null && anchor != null
                && ModelProdSalesPeriodWindow.isFarMonthWindow(ym, anchor);
        boolean near = ym != null && anchor != null
                && ModelProdSalesPeriodWindow.isNearWeekWindow(ym, anchor);

        // 远窗数量：周格有有效数则直引周（避免只填周、月空时被月/4 吃掉）；否则月÷4
        if (far && monthRef != null) {
            if (use == Kind.QUANTITY) {
                if (weekRef != null) {
                    return ModelProdSalesExcelFormula.preferPrimaryOrFallback(
                            weekRef,
                            ModelProdSalesExcelFormula.divideMonthToWeek(monthRef));
                }
                return ModelProdSalesExcelFormula.divideMonthToWeek(monthRef);
            }
            if (weekRef != null) {
                return ModelProdSalesExcelFormula.preferPrimaryOrFallback(
                        weekRef,
                        ModelProdSalesExcelFormula.ifEmptyOrZero(monthRef));
            }
            return ModelProdSalesExcelFormula.ifEmptyOrZero(monthRef);
        }

        // 近窗：只取周（空不摊到月）
        if (near) {
            if (weekRef != null) {
                if (use == Kind.RATIO && monthRef != null) {
                    return ModelProdSalesExcelFormula.preferPrimaryOrFallback(
                            weekRef,
                            ModelProdSalesExcelFormula.ifEmptyOrZero(monthRef));
                }
                return ModelProdSalesExcelFormula.ifEmptyOrZero(weekRef);
            }
            // 近窗无周列（异常）时数量才回退月/4
            if (monthRef != null) {
                if (use == Kind.QUANTITY) {
                    return ModelProdSalesExcelFormula.divideMonthToWeek(monthRef);
                }
                return ModelProdSalesExcelFormula.ifEmptyOrZero(monthRef);
            }
            return null;
        }

        // 无锚点 / 历史月：按列存在性
        if (weekRef != null) {
            if (use == Kind.RATIO && monthRef != null) {
                return ModelProdSalesExcelFormula.preferPrimaryOrFallback(
                        weekRef,
                        ModelProdSalesExcelFormula.ifEmptyOrZero(monthRef));
            }
            // 有周无月：直取引周；有周也有月且非远窗 → 仍周优先（历史周）
            if (monthRef == null || use == Kind.RATIO) {
                return ModelProdSalesExcelFormula.ifEmptyOrZero(weekRef);
            }
            // 同时有周+月且无锚点：数量保守为「空周回退月/4」，避免远窗漏摊
            return ModelProdSalesExcelFormula.preferPrimaryOrFallback(
                    weekRef,
                    ModelProdSalesExcelFormula.divideMonthToWeek(monthRef));
        }

        if (monthRef != null) {
            if (use == Kind.QUANTITY) {
                return ModelProdSalesExcelFormula.divideMonthToWeek(monthRef);
            }
            return ModelProdSalesExcelFormula.ifEmptyOrZero(monthRef);
        }
        return null;
    }

    public String weekFactOr(ModelProdSalesRecord record, String biz, String weekLabel,
                             Kind kind, String whenMissing) {
        String expr = weekFact(record, biz, weekLabel, kind);
        return expr != null ? expr : whenMissing;
    }

    static String monthLabelOfWeek(String weekLabel) {
        YearMonth ym = yearMonthOfWeek(weekLabel);
        if (ym == null) {
            return null;
        }
        return ModelProdSalesLayout.monthHeaderText(ym.getYear(), ym.getMonthValue());
    }

    static YearMonth yearMonthOfWeek(String weekLabel) {
        if (weekLabel == null || weekLabel.trim().isEmpty()) {
            return null;
        }
        String[] p = weekLabel.trim().split("/");
        if (p.length < 2) {
            return null;
        }
        try {
            int yy = Integer.parseInt(p[0].trim());
            int month = Integer.parseInt(p[1].trim());
            int year = yy < 100 ? 2000 + yy : yy;
            if (month < 1 || month > 12) {
                return null;
            }
            return YearMonth.of(year, month);
        } catch (NumberFormatException | java.time.DateTimeException ex) {
            return null;
        }
    }
}
