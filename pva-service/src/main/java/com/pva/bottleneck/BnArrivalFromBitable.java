package com.pva.bottleneck;

import com.pva.arrivalplanbitable.ArrivalPlanBitablePeriods;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 瓶颈「到料计划」列轴跟上传人的投产计划表头走（周、月都按原列），
 * 数量从飞书多维表格按同一表头对上；对不上的格子留空，不另铺一套周+月汇总列。
 */
final class BnArrivalFromBitable {

    private static final Logger log = LoggerFactory.getLogger(BnArrivalFromBitable.class);
    private static final Pattern WEEK_START = Pattern.compile("^(\\d{1,2})/(\\d{1,2})`");

    private BnArrivalFromBitable() {
    }

    static final class Filled {
        final List<BnPeriodCol> periods;
        final Map<String, BigDecimal> qty;
        final List<Map<String, Object>> rows;

        Filled(List<BnPeriodCol> periods, Map<String, BigDecimal> qty, List<Map<String, Object>> rows) {
            this.periods = periods;
            this.qty = qty;
            this.rows = rows;
        }
    }

    /** 飞书表没有数据、或对不上投产计划任一列时返回 null，导出仍用已上传的到料计划。 */
    static Filled tryFill(JdbcTemplate jdbc, List<BnPeriodCol> prodPeriods) {
        if (jdbc == null || prodPeriods == null || prodPeriods.isEmpty()) {
            return null;
        }
        List<SourceRow> source;
        try {
            source = load(jdbc);
        } catch (DataAccessException ex) {
            log.debug("飞书到料未接入瓶颈导出: {}", ex.getMessage());
            return null;
        }
        Filled filled = align(prodPeriods, source);
        if (filled == null) {
            return null;
        }
        log.info("瓶颈到料按投产计划表头写入飞书数量 columns={} materials={}",
                filled.periods.size(), filled.rows.size());
        return filled;
    }

    static Filled align(List<BnPeriodCol> prodPeriods, List<SourceRow> source) {
        if (prodPeriods == null || prodPeriods.isEmpty() || source == null || source.isEmpty()) {
            return null;
        }
        List<BnPeriodCol> ordered = new ArrayList<>(prodPeriods);
        ordered.sort((a, b) -> Integer.compare(a.col, b.col));
        List<String> labels = new ArrayList<>(ordered.size());
        int[] years = new int[ordered.size()];
        assignYears(ordered, labels, years);

        Map<String, BigDecimal> weekQty = new LinkedHashMap<>();
        Map<String, BigDecimal> monthQty = new LinkedHashMap<>();
        for (SourceRow row : source) {
            if (row.partNo.isEmpty() || row.quantity.signum() == 0) {
                continue;
            }
            int[] start = weekStart(row.periodLabel, row.planYear);
            if (start == null) {
                continue;
            }
            add(weekQty, weekKey(row.partNo, row.planYear, start[0], start[1]), row.quantity);
            add(monthQty, monthKey(row.partNo, row.planYear, start[0]), row.quantity);
        }

        TreeMap<String, Integer> rowNoByPart = new TreeMap<>();
        Map<String, BigDecimal> qty = new LinkedHashMap<>();
        int exportCol = BnSheetLayout.ArrivalPlan.FIRST_PERIOD_COL;
        List<BnPeriodCol> periods = new ArrayList<>(labels.size());
        for (int i = 0; i < labels.size(); i++) {
            periods.add(new BnPeriodCol(exportCol++, labels.get(i)));
        }
        for (int i = 0; i < labels.size(); i++) {
            String label = labels.get(i);
            int year = years[i];
            LocalDate month = BnPeriodUtil.parseStoredMonthLabel(label);
            int[] start = month == null ? weekStart(label, year) : null;
            for (SourceRow row : source) {
                if (row.partNo.isEmpty()) {
                    continue;
                }
                BigDecimal value;
                if (month != null) {
                    value = monthQty.get(monthKey(row.partNo, year, month.getMonthValue()));
                } else if (start != null) {
                    value = weekQty.get(weekKey(row.partNo, year, start[0], start[1]));
                } else {
                    value = null;
                }
                if (value == null || value.signum() == 0) {
                    continue;
                }
                int rowNo = rowNoByPart.computeIfAbsent(row.partNo, k -> rowNoByPart.size() + 1);
                qty.put(rowNo + "\t" + label, value);
            }
        }
        if (rowNoByPart.isEmpty()) {
            return new Filled(periods, qty, List.of());
        }
        List<Map<String, Object>> rows = new ArrayList<>(rowNoByPart.size());
        for (Map.Entry<String, Integer> e : rowNoByPart.entrySet()) {
            Map<String, Object> line = new LinkedHashMap<>();
            line.put("RowNo", e.getValue());
            line.put("MaterialNo", e.getKey());
            rows.add(line);
        }
        rows.sort((a, b) -> Integer.compare(((Number) a.get("RowNo")).intValue(),
                ((Number) b.get("RowNo")).intValue()));
        return new Filled(periods, qty, rows);
    }

    private static List<SourceRow> load(JdbcTemplate jdbc) {
        List<Map<String, Object>> list = jdbc.queryForList(
                "SELECT PartNo, PlanYear, PeriodLabel, Quantity FROM dbo.PVA_ArrivalPlanBitable "
                        + "WHERE PlanYear IS NOT NULL AND PeriodLabel IS NOT NULL");
        List<SourceRow> rows = new ArrayList<>(list.size());
        for (Map<String, Object> row : list) {
            Object year = row.get("PlanYear");
            Object qty = row.get("Quantity");
            if (!(year instanceof Number) || qty == null) {
                continue;
            }
            BigDecimal quantity = qty instanceof BigDecimal
                    ? (BigDecimal) qty : new BigDecimal(String.valueOf(qty));
            rows.add(new SourceRow(
                    String.valueOf(row.get("PartNo")),
                    ((Number) year).intValue(),
                    String.valueOf(row.get("PeriodLabel")),
                    quantity));
        }
        return rows;
    }

    /** 沿投产计划列往右走：月份表头自带年份；周列跨年（12 月接到 1 月）时年份 +1。 */
    private static void assignYears(List<BnPeriodCol> ordered, List<String> labels, int[] years) {
        LocalDate firstMonth = null;
        int firstWeekMonth = 0;
        for (BnPeriodCol pc : ordered) {
            String label = BnPeriodUtil.canonicalPeriodLabel(pc.label);
            labels.add(label);
            if (firstMonth == null) {
                firstMonth = BnPeriodUtil.parseStoredMonthLabel(label);
            }
            if (firstWeekMonth == 0) {
                int[] start = weekStart(label, 0);
                if (start != null) {
                    firstWeekMonth = start[0];
                }
            }
        }
        int year = LocalDate.now().getYear();
        if (firstMonth != null) {
            year = firstMonth.getYear();
            if (firstWeekMonth > firstMonth.getMonthValue()) {
                year--;
            }
        }
        int prevMonth = 0;
        for (int i = 0; i < labels.size(); i++) {
            LocalDate month = BnPeriodUtil.parseStoredMonthLabel(labels.get(i));
            if (month != null) {
                year = month.getYear();
                prevMonth = month.getMonthValue();
            } else {
                int[] start = weekStart(labels.get(i), year);
                if (start != null) {
                    if (prevMonth > 0 && start[0] < prevMonth) {
                        year++;
                    }
                    prevMonth = start[0];
                }
            }
            years[i] = year;
        }
    }

    private static int[] weekStart(String label, int planYear) {
        String text = ArrivalPlanBitablePeriods.normalizePeriodLabel(
                BnPeriodUtil.canonicalPeriodLabel(label), planYear > 0 ? planYear : null);
        Matcher m = WEEK_START.matcher(text);
        if (!m.find()) {
            return null;
        }
        return new int[]{Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2))};
    }

    private static void add(Map<String, BigDecimal> map, String key, BigDecimal qty) {
        map.merge(key, qty, BigDecimal::add);
    }

    private static String weekKey(String part, int year, int month, int day) {
        return part + "\t" + year + "\t" + month + "\t" + day;
    }

    private static String monthKey(String part, int year, int month) {
        return part + "\t" + year + "\t" + month;
    }

    static final class SourceRow {
        final String partNo;
        final int planYear;
        final String periodLabel;
        final BigDecimal quantity;

        SourceRow(String partNo, int planYear, String periodLabel, BigDecimal quantity) {
            this.partNo = partNo == null ? "" : partNo.trim();
            this.planYear = planYear;
            this.periodLabel = periodLabel == null ? "" : periodLabel.trim();
            this.quantity = quantity == null ? BigDecimal.ZERO : quantity;
        }
    }
}
