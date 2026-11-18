package com.pva.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 将 PVA_QuarterlyReportSummary 行转为前端六页 JSON。 */
final class QuarterlyReportPackBuilder {

    private static final Map<String, String> GROUP_COLORS = Map.of(
            "1.6T&0.8T", "#216BA5",
            "800G&AOC", "#EEA512",
            "800G", "#EEA512",
            "400G&200G", "#77A241",
            "预研&其他", "#35A6D9");

    /** 项目分布四组柱顺序（与锁板 FeeProductGroup 一致） */
    private static final List<String> FEE_PG_BAR_ORDER =
            List.of("1.6T&0.8T", "800G&AOC", "800G", "400G&200G", "预研&其他");

    private QuarterlyReportPackBuilder() {}

    static Map<String, Object> build(List<Map<String, Object>> rows, Map<String, Object> feeMeta) {
        Map<String, List<Map<String, Object>>> byPage = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            String page = str(row.get("pageTitle"));
            byPage.computeIfAbsent(page, k -> new ArrayList<>()).add(row);
        }
        Map<String, Object> pack = new LinkedHashMap<>();
        pack.put("versionNo", feeMeta.get("versionNo"));
        pack.put("fee", buildFee(byPage.get("研发费用-财务"), feeMeta));
        pack.put("value", buildValue(byPage.get("研发价值分布")));
        pack.put("opo", buildOpo(byPage.get("研发价值-OPO"), str(feeMeta.get("quarter"))));
        pack.put("raw", buildRaw(byPage.get("研发价值-原材料")));
        pack.put("fg", buildFg(byPage.get("研发价值-成品&半成品")));
        pack.put("wip", buildWip(byPage.get("研发价值-WIP")));
        return pack;
    }

    private static Map<String, Object> buildFee(List<Map<String, Object>> rows, Map<String, Object> feeMeta) {
        Map<String, Object> fee = new LinkedHashMap<>();
        fee.put("title", "研发费用-财务");
        fee.put("unit", "单位：万元");
        fee.put("yearLabel", feeMeta.getOrDefault("yearLabel", "2026 年度预算"));
        fee.put("totalBudget", num(feeMeta.get("totalBudget")));
        fee.put("actual", 0L);
        fee.put("usageRate", 0);
        fee.put("standardRate", 0);
        String metaRange = str(feeMeta.get("monthRange"));
        if (metaRange.isEmpty()) {
            metaRange = "1~12月";
        }
        fee.put("monthRange", metaRange);
        fee.put("groups", new ArrayList<Map<String, Object>>());
        fee.put("projectBars", new ArrayList<Map<String, Object>>());
        if (rows == null) {
            return fee;
        }
        Map<String, Map<String, Object>> groupAcc = new LinkedHashMap<>();
        Map<String, List<Map<String, Object>>> distByPg = new LinkedHashMap<>();
        Map<String, Integer> groupTop4 = new LinkedHashMap<>();
        Map<String, Long> groupTotal = new LinkedHashMap<>();
        for (Map<String, Object> r : rows) {
            String title = str(r.get("title"));
            String val = str(r.get("value"));
            String pg = normalizeFeePg(str(r.get("productGroup")));
            String proj = str(r.get("projectName"));
            if ("2026年度预算".equals(title)) {
                continue;
            }
            if (title.contains("月实际物耗") || "物耗".equals(title)) {
                fee.put("actual", amount(r, val));
            } else if ("使用率".equals(title)) {
                fee.put("usageRate", parseIntPercent(val));
            } else if ("标准值".equals(title)) {
                /* 忽略库内静态行，统一在 buildFee 末尾按 snapshotMonth 计算 */
            } else if ("预算使用率".equals(title)) {
                String groupKey = feeProductGroupKey(proj, pg);
                if (groupKey.isEmpty()) {
                    continue;
                }
                Map<String, Object> g = groupAcc.computeIfAbsent(groupKey, k -> new LinkedHashMap<>());
                if (!val.isEmpty()) {
                    g.put("rate", parseIntPercent(val));
                }
                long amt = amount(r, val);
                if (amt > 0) {
                    g.put("amount", amt);
                }
            } else if ("实际物耗".equals(title) && !pg.isEmpty()) {
                groupAcc.computeIfAbsent(pg, k -> new LinkedHashMap<>()).put("amount", amount(r, val));
            } else if (("TOP4占比".equals(title) || "TOP5占比".equals(title)) && !pg.isEmpty()) {
                groupTop4.put(pg, parseIntPercent(val));
            } else if ("项目分布".equals(title) && !pg.isEmpty()) {
                if ("合计".equals(proj)) {
                    groupTotal.put(pg, amount(r, val));
                    groupTop4.putIfAbsent(pg, parseIntPercent(val));
                } else if (!proj.isEmpty()) {
                    distByPg.computeIfAbsent(pg, k -> new ArrayList<>())
                            .add(Map.of("name", proj, "value", amount(r, val)));
                }
            }
        }
        List<Map<String, Object>> groups = new ArrayList<>();
        for (Map.Entry<String, Map<String, Object>> e : groupAcc.entrySet()) {
            Map<String, Object> g = new LinkedHashMap<>();
            g.put("name", e.getKey());
            g.put("rate", e.getValue().getOrDefault("rate", 0));
            g.put("amount", e.getValue().getOrDefault("amount", 0L));
            g.put("color", GROUP_COLORS.getOrDefault(e.getKey(), "#216BA5"));
            groups.add(g);
        }
        fee.put("groups", groups);
        List<Map<String, Object>> bars = new ArrayList<>();
        for (Map.Entry<String, List<Map<String, Object>>> e : distByPg.entrySet()) {
            long total = 0;
            if (groupTotal.containsKey(e.getKey())) {
                total = groupTotal.get(e.getKey());
            } else if (groupAcc.get(e.getKey()) != null && groupAcc.get(e.getKey()).get("amount") instanceof Number) {
                total = ((Number) groupAcc.get(e.getKey()).get("amount")).longValue();
            } else {
                for (Map<String, Object> it : e.getValue()) {
                    total += ((Number) it.get("value")).longValue();
                }
            }
            Map<String, Object> block = new LinkedHashMap<>();
            block.put("group", e.getKey());
            block.put("short", shortGroup(e.getKey()));
            int topPct = groupTop4.getOrDefault(e.getKey(), 90);
            block.put("top4", topPct);
            block.put("top5", topPct);
            block.put("total", total);
            block.put("items", orderDistItems(e.getValue()));
            bars.add(block);
        }
        bars.sort(Comparator.comparingInt(b -> feePgBarOrderIndex(str(b.get("group")))));
        fee.put("projectBars", bars);
        fee.put("standardRate", standardRateFromMeta(feeMeta));
        return fee;
    }

    /**
     * 锁板写入：预算使用率行的 ProductGroup = 四组名（1.6T&0.8T 等），Reason 为空。
     * 旧手工数据曾把组名写在 ProjectName，故优先 ProductGroup。
     */
    private static int feePgBarOrderIndex(String pg) {
        int i = FEE_PG_BAR_ORDER.indexOf(pg);
        return i < 0 ? 99 : i;
    }

    /** 锁板 SortNo 顺序为主；「其他」固定排在第 5 柱（若存在）。 */
    private static List<Map<String, Object>> orderDistItems(List<Map<String, Object>> items) {
        if (items == null || items.isEmpty()) {
            return List.of();
        }
        List<Map<String, Object>> ordered = new ArrayList<>();
        Map<String, Object> other = null;
        for (Map<String, Object> it : items) {
            String name = str(it.get("name"));
            if ("其他".equals(name)) {
                other = it;
            } else {
                ordered.add(it);
            }
        }
        if (other != null) {
            ordered.add(other);
        }
        return ordered;
    }

    private static String feeProductGroupKey(String projectName, String productGroup) {
        String pg = productGroup.isEmpty() ? projectName : productGroup;
        return normalizeFeePg(pg);
    }

    /** 与锁板 FeeProductGroup / 规则桶映射一致：800G、AOC 展示并入 800G&AOC */
    private static String normalizeFeePg(String pg) {
        if (pg == null || pg.isEmpty()) {
            return "";
        }
        String t = pg.trim();
        if ("800G".equals(t) || "AOC".equals(t)) {
            return "800G&AOC";
        }
        if ("1.6T/0.8T".equals(t)) {
            return "1.6T&0.8T";
        }
        return t;
    }

    private static int standardRateFromMeta(Map<String, Object> feeMeta) {
        int month = 12;
        if (feeMeta != null) {
            Object snap = feeMeta.get("snapshotMonth");
            if (snap instanceof Number) {
                month = ((Number) snap).intValue();
            } else if (snap != null) {
                try {
                    month = Integer.parseInt(String.valueOf(snap).trim());
                } catch (NumberFormatException ignored) {
                    month = 12;
                }
            }
            if (month <= 0) {
                Object end = feeMeta.get("quarterEndMonth");
                if (end instanceof Number) {
                    month = ((Number) end).intValue();
                }
            }
        }
        return QuarterlyReportVersionLogic.standardRatePercent(month);
    }

    private static Map<String, Object> buildValue(List<Map<String, Object>> rows) {
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("title", "研发价值分布");
        value.put("unit", "单位：万元");
        value.put("note", "");
        value.put("line", Map.of("cats", List.of(), "series", List.of()));
        value.put("rows", new ArrayList<Map<String, Object>>());
        Map<String, Object> total = new LinkedHashMap<>();
        total.put("inv", 0L);
        total.put("opo", 0L);
        total.put("wip", 0L);
        value.put("total", total);
        if (rows == null) {
            return value;
        }
        StringBuilder note = new StringBuilder();
        Map<String, Map<String, Object>> projects = new LinkedHashMap<>();
        for (Map<String, Object> r : rows) {
            String title = str(r.get("title"));
            String val = str(r.get("value"));
            String reason = str(r.get("reason"));
            String proj = str(r.get("projectName"));
            if ("页面说明".equals(title) && !reason.isEmpty()) {
                note.append(reason);
            } else if ("WIP说明".equals(title) && !reason.isEmpty()) {
                if (note.length() > 0) {
                    note.append("；");
                }
                note.append(reason);
            } else if (title.startsWith("折线图-")) {
                // handled below in batch
            } else if ("OPO总计".equals(title)) {
                total.put("opo", parseLong(val));
            } else if ("库存总计".equals(title)) {
                total.put("inv", parseLong(val));
            } else if ("合计-库存".equals(title)) {
                total.put("inv", parseLong(val));
            } else if ("合计-OPO".equals(title)) {
                total.put("opo", parseLong(val));
            } else if ("合计-WIP".equals(title)) {
                total.put("wip", parseLong(val));
            } else if ("TOP项目".equals(title) && !proj.isEmpty()) {
                projects.computeIfAbsent(proj, k -> rowShell(proj)).put("opo", parseLong(val));
            } else if (!proj.isEmpty()) {
                Map<String, Object> row = projects.computeIfAbsent(proj, k -> rowShell(proj));
                mapValueColumn(row, title, val);
                if ("交付说明".equals(title) && !reason.isEmpty()) {
                    row.put("remark", reason);
                }
            }
        }
        value.put("note", note.toString());
        value.put("line", parseLineSeries(rows));
        List<Map<String, Object>> rowList = new ArrayList<>(projects.values());
        value.put("rows", rowList);
        return value;
    }

    private static void mapValueColumn(Map<String, Object> row, String title, String val) {
        switch (title) {
            case "金额-库存":
                row.put("inv", parseLong(val));
                break;
            case "金额-OPO":
                row.put("opo", parseLong(val));
                break;
            case "金额-WIP":
                row.put("wip", parseLong(val));
                break;
            case "Q1-Q3 DP":
            case "H1 DP":
                row.put("q13Dp", emptyDash(val));
                break;
            case "Q1-Q3 交付":
            case "H1 交付":
                row.put("q13Del", emptyDash(val));
                break;
            case "Q4 DP":
            case "H2 DP":
                row.put("q4Dp", emptyDash(val));
                break;
            default:
                break;
        }
    }

    private static Map<String, Object> buildOpo(List<Map<String, Object>> rows, String quarterKey) {
        Map<String, Object> opo = new LinkedHashMap<>();
        opo.put("title", "研发价值-OPO");
        opo.put("unit", "单位：万元");
        opo.put("total", 0L);
        opo.put("vsQ2", 0);
        opo.put("vsRef", priorQuarterRef(quarterKey));
        opo.put("vsUp", false);
        opo.put("strategy", 0L);
        opo.put("nonStrategy", 0L);
        opo.put("note", "");
        opo.put("pie", new ArrayList<Map<String, Object>>());
        opo.put("table", new ArrayList<Map<String, Object>>());
        opo.put("topBar", Map.of("cats", List.of(), "vals", List.of()));
        if (rows == null) {
            return opo;
        }
        List<String> topCats = new ArrayList<>();
        List<Long> topVals = new ArrayList<>();
        List<Map<String, Object>> pie = new ArrayList<>();
        List<Map<String, Object>> table = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            String title = str(r.get("title"));
            String val = str(r.get("value"));
            String reason = str(r.get("reason"));
            String proj = str(r.get("projectName"));
            String pg = str(r.get("productGroup"));
            if ("占比".equals(title)) {
                /* 占比多为百分比文案；饼图金额以「主要分布」表为准 */
            } else if ("总金额".equals(title)) {
                if ("上涨".equals(pg) || "下跌".equals(pg)) {
                    opo.put("vsUp", "上涨".equals(pg));
                    opo.put("vsQ2", parseIntPercent(val));
                    if (!reason.isEmpty()) {
                        opo.put("vsRef", reason);
                    }
                    long amt = amount(r, val);
                    if (amt > 0) {
                        opo.put("total", amt);
                    }
                } else if ("策略金额".equals(proj)) {
                    opo.put("strategy", amount(r, val));
                } else if ("非策略金额".equals(proj)) {
                    opo.put("nonStrategy", amount(r, val));
                } else if (proj.isEmpty() && pg.isEmpty()) {
                    opo.put("total", amount(r, val));
                }
            } else if ("OPO总金额".equals(title)) {
                opo.put("total", amount(r, val));
            } else if (title.startsWith("环比")) {
                parseVs(title, val, opo);
            } else if ("策略金额".equals(title)) {
                opo.put("strategy", amount(r, val));
            } else if ("非策略金额".equals(title)) {
                opo.put("nonStrategy", amount(r, val));
            } else if ("备注".equals(title)) {
                opo.put("note", reason);
            } else if ("主要分布".equals(title)) {
                Map<String, Object> tr = new LinkedHashMap<>();
                String category = pg.isEmpty() ? proj : pg;
                String stratGroup = inferOpoStratGroup(proj, category);
                String strategyCell = stratGroup;
                if (!val.isEmpty() && val.contains("%")
                        && ("策略".equals(proj) || "非策略".equals(proj))) {
                    strategyCell = stratGroup + " " + val;
                }
                tr.put("stratGroup", stratGroup);
                tr.put("strategy", strategyCell);
                tr.put("category", category);
                tr.put("amount", amount(r, val));
                table.add(tr);
            } else if ("OPOTOP10".equals(title) && !proj.isEmpty()) {
                topCats.add(proj);
                topVals.add(amount(r, val));
            } else if ("TOP项目".equals(title) && !proj.isEmpty()) {
                topCats.add(proj);
                topVals.add(amount(r, val));
            } else if (title.startsWith("策略 ") || title.startsWith("非策略 ")) {
                int pctIdx = title.indexOf('%');
                String strategy = pctIdx > 0 ? title.substring(0, pctIdx + 1).trim() : title;
                String category = !proj.isEmpty() ? proj : (pctIdx > 0 ? title.substring(pctIdx + 1).trim() : title);
                Map<String, Object> tr = new LinkedHashMap<>();
                tr.put("strategy", strategy);
                tr.put("category", category);
                tr.put("amount", amount(r, val));
                table.add(tr);
            }
        }
        table.sort((a, b) -> {
            int ga = "策略".equals(str(a.get("stratGroup"))) ? 0 : 1;
            int gb = "策略".equals(str(b.get("stratGroup"))) ? 0 : 1;
            if (ga != gb) {
                return ga - gb;
            }
            return Long.compare(parseLong(b.get("amount")), parseLong(a.get("amount")));
        });
        long stratSum = 0;
        long nonSum = 0;
        for (Map<String, Object> tr : table) {
            long amt = parseLong(tr.get("amount"));
            if ("策略".equals(str(tr.get("stratGroup")))) {
                stratSum += amt;
            } else {
                nonSum += amt;
            }
        }
        long distTotal = stratSum + nonSum;
        boolean stratHeader = false;
        boolean nonHeader = false;
        for (Map<String, Object> tr : table) {
            String sg = str(tr.get("stratGroup"));
            if ("策略".equals(sg) && !stratHeader) {
                stratHeader = true;
                tr.put("strategy", stratLabel(sg, stratSum, distTotal));
            } else if ("非策略".equals(sg) && !nonHeader) {
                nonHeader = true;
                tr.put("strategy", stratLabel(sg, nonSum, distTotal));
            } else if ("策略".equals(sg) || "非策略".equals(sg)) {
                tr.put("strategy", sg);
            }
        }
        opo.put("table", table);
        opo.put("pie", !table.isEmpty() ? pieFromTable(table) : pie);
        opo.put("topBar", Map.of("cats", topCats, "vals", topVals));
        return opo;
    }

    private static String inferOpoStratGroup(String projectName, String category) {
        if ("策略".equals(projectName) || "非策略".equals(projectName)) {
            return projectName;
        }
        String c = category == null ? "" : category.trim();
        if ("CHIP set".equalsIgnoreCase(c)
                || c.contains("DSP")
                || "电子".equals(c)) {
            return "策略";
        }
        return "非策略";
    }

    private static String stratLabel(String strat, long partWan, long totalWan) {
        if (totalWan <= 0) {
            return strat + " 0%";
        }
        int pct = (int) Math.round(partWan * 100.0 / totalWan);
        return strat + " " + pct + "%";
    }

    private static String priorQuarterRef(String quarterKey) {
        if (quarterKey == null) {
            return "Q2";
        }
        switch (quarterKey.toLowerCase(Locale.ROOT)) {
            case "q2":
                return "Q1";
            case "q3":
                return "Q2";
            case "q4":
                return "Q3";
            case "q1":
            default:
                return "Q4";
        }
    }

    private static long amount(Map<String, Object> row, String valueTextFallback) {
        Object raw = row.get("valueAmt");
        if (raw instanceof Number) {
            return ((Number) raw).longValue();
        }
        if (raw != null && !String.valueOf(raw).trim().isEmpty()) {
            return parseLong(String.valueOf(raw));
        }
        return parseLong(valueTextFallback);
    }

    private static Map<String, Object> buildRaw(List<Map<String, Object>> rows) {
        Map<String, Object> raw = new LinkedHashMap<>();
        raw.put("title", "研发价值-原材料");
        raw.put("unit", "单位：万元");
        raw.put("cannotTitle", "无法消耗明细");
        raw.put("slowTitle", "缓慢消耗明细");
        raw.put("cannotTotal", 0L);
        raw.put("slowTotal", 0L);
        raw.put("kpis", new ArrayList<Map<String, Object>>());
        raw.put("cannot", new ArrayList<Map<String, Object>>());
        raw.put("slow", new ArrayList<Map<String, Object>>());
        if (rows == null) {
            return raw;
        }
        List<Map<String, Object>> kpis = new ArrayList<>();
        List<Map<String, Object>> cannot = new ArrayList<>();
        List<Map<String, Object>> slow = new ArrayList<>();
        int cn = 0;
        int sn = 0;
        for (Map<String, Object> r : rows) {
            String title = str(r.get("title"));
            String val = str(r.get("value"));
            String reason = str(r.get("reason"));
            String proj = str(r.get("projectName"));
            if ("汇总".equals(title) && !proj.isEmpty()) {
                absorbRawSummary(kpis, raw, proj, val, amount(r, val));
                continue;
            }
            if ("Total 总金额".equals(title)) {
                kpis.add(kpi("Total 总金额", val, ""));
            } else if ("<1年账龄占比".equals(title)) {
                kpis.add(kpi("<1年账龄占比", val, ""));
            } else if ("无法消耗".equals(title) && proj.isEmpty()) {
                kpis.add(kpi("无法消耗", val, reason));
                raw.put("cannotTotal", amount(r, val));
            } else if ("缓慢消耗".equals(title) && proj.isEmpty()) {
                kpis.add(kpi("缓慢消耗", val, reason));
                raw.put("slowTotal", amount(r, val));
            } else if ("正常消耗".equals(title) && proj.isEmpty()) {
                kpis.add(kpi("正常消耗", val, reason));
            } else if ("无法消耗".equals(title) && !proj.isEmpty()) {
                cannot.add(detailRow(++cn, proj, String.valueOf(amount(r, val)), reason));
            } else if ("缓慢消耗".equals(title) && !proj.isEmpty()) {
                slow.add(detailRow(++sn, proj, String.valueOf(amount(r, val)), reason));
            }
        }
        raw.put("kpis", kpis);
        raw.put("cannot", cannot);
        raw.put("slow", slow);
        if (!cannot.isEmpty()) {
            raw.put("cannotTitle", "无法消耗明细（合计：" + fmtComma(raw.get("cannotTotal")) + " 万元）");
        }
        if (!slow.isEmpty()) {
            raw.put("slowTitle", "缓慢消耗明细（合计：" + fmtComma(raw.get("slowTotal")) + " 万元）");
        }
        return raw;
    }

    private static void absorbRawSummary(
            List<Map<String, Object>> kpis,
            Map<String, Object> raw,
            String projectName,
            String valueText,
            long valueAmt) {
        String label = rawSummaryLabel(projectName);
        if ("TOTAL".equalsIgnoreCase(projectName) || projectName.contains("总金额")) {
            kpis.add(kpi(label, fmtComma(valueAmt), ""));
            return;
        }
        if (projectName.contains("占比")) {
            kpis.add(kpi(label, valueText, ""));
            return;
        }
        if ("无法消耗".equals(projectName)) {
            kpis.add(kpi(label, fmtComma(valueAmt), valueText));
            raw.put("cannotTotal", valueAmt);
        } else if ("缓慢消耗".equals(projectName)) {
            kpis.add(kpi(label, fmtComma(valueAmt), valueText));
            raw.put("slowTotal", valueAmt);
        } else if ("正常消耗".equals(projectName)) {
            kpis.add(kpi(label, fmtComma(valueAmt), valueText));
        } else {
            kpis.add(kpi(label, valueText.isEmpty() ? fmtComma(valueAmt) : valueText, ""));
        }
    }

    private static String rawSummaryLabel(String projectName) {
        if ("TOTAL".equalsIgnoreCase(projectName)) {
            return "Total 总金额";
        }
        if ("<1年占比".equals(projectName)) {
            return "<1年账龄占比";
        }
        return projectName;
    }

    private static Map<String, Object> buildFg(List<Map<String, Object>> rows) {
        Map<String, Object> fg = new LinkedHashMap<>();
        fg.put("title", "研发价值-成品&半成品");
        fg.put("unit", "单位：万元");
        fg.put("kpis", new ArrayList<Map<String, Object>>());
        fg.put("cannotTitle", "无法消耗明细");
        fg.put("slowTitle", "缓慢消耗明细");
        fg.put("cannot", new ArrayList<Map<String, Object>>());
        fg.put("slow", new ArrayList<Map<String, Object>>());
        fg.put("cannotSum", Map.of("semi", "-", "fin", "-", "total", 0L));
        fg.put("slowSum", Map.of("semi", "-", "fin", "-", "total", 0L));
        if (rows == null) {
            return fg;
        }
        List<Map<String, Object>> kpis = new ArrayList<>();
        List<Map<String, Object>> cannot = new ArrayList<>();
        List<Map<String, Object>> slow = new ArrayList<>();
        int cn = 0;
        int sn = 0;
        long cSemi = 0;
        long cFin = 0;
        long cTot = 0;
        long sSemi = 0;
        long sFin = 0;
        long sTot = 0;
        for (Map<String, Object> r : rows) {
            String block = str(r.get("title"));
            String proj = str(r.get("projectName"));
            String val = str(r.get("value"));
            String reason = str(r.get("reason"));
            if ("汇总".equals(block) && !proj.isEmpty()) {
                absorbFgSummary(kpis, proj, val, amount(r, val));
                continue;
            }
            if ("总金额".equals(block) || "总库存金额".equals(block)) {
                kpis.add(kpi("总库存金额", fmtComma(amount(r, val)), ""));
            } else if ("库龄<1年占比".equals(block)) {
                kpis.add(kpi("库龄<1年占比", val, ""));
            } else if ("正常消耗".equals(block) && proj.isEmpty()) {
                kpis.add(kpi("正常消耗", val, reason));
            } else if ("缓慢消耗".equals(block) && proj.isEmpty()) {
                kpis.add(kpi("缓慢消耗", val, reason));
            } else if ("无法消耗".equals(block) && proj.isEmpty()) {
                kpis.add(kpi("无法消耗", val, reason));
            } else if ("无法消耗".equals(block) && !proj.isEmpty()) {
                Map<String, Object> row = fgRow(++cn, proj, val, reason, amount(r, val));
                cannot.add(row);
                cSemi += fgPartLong(row.get("semi"));
                cFin += fgPartLong(row.get("fin"));
                cTot += parseLong(row.get("total"));
            } else if ("缓慢消耗".equals(block) && !proj.isEmpty()) {
                Map<String, Object> row = fgRow(++sn, proj, val, reason, amount(r, val));
                slow.add(row);
                sSemi += fgPartLong(row.get("semi"));
                sFin += fgPartLong(row.get("fin"));
                sTot += parseLong(row.get("total"));
            }
        }
        fg.put("kpis", kpis);
        fg.put("cannot", cannot);
        fg.put("slow", slow);
        if (!cannot.isEmpty()) {
            fg.put("cannotSum", Map.of("semi", cSemi, "fin", cFin, "total", cTot));
            fg.put("cannotTitle", fgSplitTitle("无法消耗明细", cTot, cSemi, cFin));
        }
        if (!slow.isEmpty()) {
            fg.put("slowSum", Map.of("semi", sSemi, "fin", sFin, "total", sTot));
            fg.put("slowTitle", fgSplitTitle("缓慢消耗明细", sTot, sSemi, sFin));
        }
        return fg;
    }

    private static String fgSplitTitle(String name, long total, long semi, long fin) {
        return name + "（合计：" + fmtComma(total) + " 万元｜半成品 " + fmtComma(semi) + " · 成品 " + fmtComma(fin) + "）";
    }

    private static void absorbFgSummary(
            List<Map<String, Object>> kpis, String projectName, String valueText, long valueAmt) {
        String label = fgSummaryLabel(projectName);
        if (projectName.contains("占比")) {
            kpis.add(kpi(label, valueText, ""));
            return;
        }
        if ("TOTAL".equalsIgnoreCase(projectName)
                || "总库存金额".equals(projectName)
                || "总金额".equals(projectName)) {
            kpis.add(kpi("总库存金额", fmtComma(valueAmt), ""));
            return;
        }
        if ("无法消耗".equals(projectName) || "缓慢消耗".equals(projectName) || "正常消耗".equals(projectName)) {
            kpis.add(kpi(label, fmtComma(valueAmt), valueText));
            return;
        }
        kpis.add(kpi(label, valueText.isEmpty() ? fmtComma(valueAmt) : valueText, ""));
    }

    private static String fgSummaryLabel(String projectName) {
        if ("TOTAL".equalsIgnoreCase(projectName) || "总金额".equals(projectName)) {
            return "总库存金额";
        }
        return projectName;
    }

    private static long fgPartLong(Object semiOrFin) {
        String s = str(semiOrFin);
        if (s.isEmpty() || "-".equals(s)) {
            return 0L;
        }
        return parseLong(s);
    }

    private static Map<String, Object> buildWip(List<Map<String, Object>> rows) {
        Map<String, Object> wip = new LinkedHashMap<>();
        wip.put("title", "研发价值-WIP");
        wip.put("unit", "单位：万元");
        wip.put("icordTotal", "");
        wip.put("doTotal", "");
        wip.put("icord", Map.of("cats", List.of(), "vals", List.of()));
        wip.put("dowip", Map.of("cats", List.of(), "vals", List.of()));
        if (rows == null) {
            return wip;
        }
        List<String> icordCats = new ArrayList<>();
        List<Long> icordVals = new ArrayList<>();
        List<String> doCats = new ArrayList<>();
        List<Long> doVals = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            String title = str(r.get("title"));
            String val = str(r.get("value"));
            String proj = str(r.get("projectName"));
            long amt = amount(r, val);
            if ("汇总".equals(title) && !proj.isEmpty()) {
                if (proj.contains("iCord")) {
                    wip.put("icordTotal", fmtWipTotalDisplay(amt, val));
                } else if (proj.contains("DO")) {
                    wip.put("doTotal", fmtWipTotalDisplay(amt, val));
                }
                continue;
            }
            if ("iCord WIP总金额".equals(title)) {
                wip.put("icordTotal", fmtWipTotalDisplay(amt, val));
            } else if ("DO WIP总金额".equals(title)) {
                wip.put("doTotal", fmtWipTotalDisplay(amt, val));
            } else if (title.startsWith("iCord") && !proj.isEmpty()) {
                icordCats.add(proj);
                icordVals.add(amt);
            } else if (title.startsWith("DO WIP") && !proj.isEmpty()) {
                doCats.add(proj);
                doVals.add(amt);
            }
        }
        wip.put("icord", Map.of("cats", icordCats, "vals", icordVals));
        wip.put("dowip", Map.of("cats", doCats, "vals", doVals));
        return wip;
    }

    private static String fmtWipTotalDisplay(long wan, String legacyText) {
        if (legacyText.contains("亿")) {
            return legacyText;
        }
        if (wan >= 10000) {
            double yi = wan / 10000.0;
            if (Math.abs(yi - Math.rint(yi)) < 0.005) {
                return String.format(Locale.ROOT, "%.0f亿", yi);
            }
            return String.format(Locale.ROOT, "%.2f亿", yi);
        }
        if (wan > 0) {
            return fmtComma(wan);
        }
        return legacyText;
    }

    /** 季度标签 Y25/Q4 → 时间升序（页面/PPT 最左最旧） */
    private static int quarterLabelSortKey(String label) {
        if (label == null) {
            return 0;
        }
        String s = label.trim();
        Matcher m = Pattern.compile("^Y(\\d{2,4})/Q([1-4])$", Pattern.CASE_INSENSITIVE).matcher(s);
        if (!m.find()) {
            return 0;
        }
        int y = Integer.parseInt(m.group(1));
        if (y < 100) {
            y += 2000;
        }
        int q = Integer.parseInt(m.group(2));
        return y * 10 + q;
    }

    private static List<String> sortQuarterCats(List<String> labels) {
        List<String> out = new ArrayList<>(labels);
        out.sort(Comparator.comparingInt(QuarterlyReportPackBuilder::quarterLabelSortKey));
        return out;
    }

    private static Map<String, Object> parseLineSeries(List<Map<String, Object>> rows) {
        Map<String, String> colors = Map.of("库存", "#216BA5", "WIP", "#EEA512", "OPO", "#77A241");
        List<String> cats = null;
        List<Map<String, Object>> series = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            String title = str(r.get("title"));
            if (!title.startsWith("折线图-")) {
                continue;
            }
            String name = title.substring("折线图-".length());
            LinkedHashMap<String, Long> points = new LinkedHashMap<>();
            for (String part : str(r.get("value")).split(";")) {
                String[] kv = part.split(":", 2);
                if (kv.length == 2) {
                    points.put(kv[0].trim(), parseLong(kv[1]));
                }
            }
            if (cats == null) {
                cats = sortQuarterCats(new ArrayList<>(points.keySet()));
            }
            List<Long> data = new ArrayList<>();
            for (String c : cats) {
                data.add(points.getOrDefault(c, 0L));
            }
            Map<String, Object> s = new LinkedHashMap<>();
            s.put("name", name);
            s.put("data", data);
            s.put("color", colors.getOrDefault(name, "#216BA5"));
            series.add(s);
        }
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("cats", cats == null ? List.of() : cats);
        line.put("series", series);
        return line;
    }

    private static List<Map<String, Object>> pieFromTable(List<Map<String, Object>> table) {
        Map<String, Long> sum = new LinkedHashMap<>();
        for (Map<String, Object> row : table) {
            String cat = str(row.get("category"));
            if (cat.contains("MT FA") || cat.contains("OB") || cat.contains("光无源")) {
                cat = "光无源";
            } else if (cat.contains("Housing") || cat.contains("机构")) {
                cat = "机构";
            } else if (cat.contains("DSP")) {
                cat = "DSP套片";
            } else if (cat.toLowerCase(Locale.ROOT).contains("chip")) {
                cat = "CHIP set";
            } else if (cat.contains("电子")) {
                cat = "电子";
            }
            sum.merge(cat, parseLong(row.get("amount")), Long::sum);
        }
        List<Map<String, Object>> pie = new ArrayList<>();
        for (Map.Entry<String, Long> e : sum.entrySet()) {
            pie.add(Map.of("name", e.getKey(), "value", e.getValue()));
        }
        return pie;
    }

    private static void parseVs(String title, String val, Map<String, Object> opo) {
        String ref = title.replace("环比", "").trim();
        if (!ref.isEmpty()) {
            opo.put("vsRef", ref);
        }
        String text = val.isEmpty() ? title : val;
        if (text.contains("↑")) {
            opo.put("vsUp", true);
        } else if (text.contains("↓")) {
            opo.put("vsUp", false);
        }
        opo.put("vsQ2", parseIntPercent(text));
    }

    private static Map<String, Object> rowShell(String project) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("project", project);
        m.put("inv", "");
        m.put("opo", "");
        m.put("wip", "");
        m.put("q13Dp", "");
        m.put("q13Del", "");
        m.put("q4Dp", "");
        m.put("remark", "");
        return m;
    }

    private static Map<String, Object> detailRow(int no, String project, String value, String reason) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("no", no);
        m.put("project", project);
        m.put("value", parseLong(value));
        m.put("reason", reason);
        return m;
    }

    private static Map<String, Object> fgRow(int no, String project, String valueText, String reason, long totalAmt) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("no", no);
        m.put("project", project);
        m.put("reason", reason);
        m.put("semi", "-");
        m.put("fin", "-");
        m.put("total", totalAmt);
        if (valueText.isEmpty()) {
            return m;
        }
        for (String part : valueText.split(";")) {
            String[] kv = part.split(":", 2);
            if (kv.length != 2) {
                continue;
            }
            String k = kv[0].trim();
            String v = kv[1].trim();
            if ("半成品".equals(k)) {
                m.put("semi", v);
            } else if ("成品".equals(k)) {
                m.put("fin", v);
            } else if ("合计".equals(k)) {
                m.put("total", parseLong(v));
            }
        }
        if (totalAmt > 0 && parseLong(m.get("total")) == 0) {
            m.put("total", totalAmt);
        }
        return m;
    }

    private static Map<String, Object> kpi(String label, String value, String sub) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("label", label);
        m.put("value", value.contains("%") ? value : fmtComma(parseLong(value)));
        m.put("sub", sub);
        return m;
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private static long parseLong(String s) {
        if (s == null || s.isEmpty() || "-".equals(s)) {
            return 0L;
        }
        String t = s.replace(",", "").replace("万", "").trim();
        try {
            return Math.round(Double.parseDouble(t));
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    private static long parseLong(Object o) {
        if (o instanceof Number) {
            return ((Number) o).longValue();
        }
        return parseLong(str(o));
    }

    private static int parseIntPercent(String s) {
        if (s == null) {
            return 0;
        }
        Matcher m = Pattern.compile("(\\d+)").matcher(s.replace(",", ""));
        if (m.find()) {
            return Integer.parseInt(m.group(1));
        }
        return 0;
    }

    private static Object emptyDash(String val) {
        return val == null || val.isEmpty() ? "" : ("-".equals(val) ? "-" : parseLong(val));
    }

    private static String shortGroup(String pg) {
        if (pg.contains("800G")) {
            return "800G";
        }
        if (pg.contains("400G")) {
            return "200G&400G";
        }
        return pg;
    }

    private static long num(Object o) {
        if (o instanceof Number) {
            return ((Number) o).longValue();
        }
        return parseLong(str(o));
    }

    private static String fmtComma(Object n) {
        return String.format(Locale.US, "%,d", parseLong(String.valueOf(n)));
    }

    private static String extractStrategyLabel(String title) {
        if (title.startsWith("非策略")) {
            return title.length() > 6 ? title.substring(0, title.indexOf('%') + 1) : "非策略";
        }
        if (title.startsWith("策略")) {
            int pct = title.indexOf('%');
            return pct > 0 ? title.substring(0, pct + 1) : "策略";
        }
        return "";
    }

    private static String categoryFromTitle(String title) {
        if (title.contains(" ")) {
            return title.substring(title.indexOf(' ') + 1);
        }
        return title;
    }
}
