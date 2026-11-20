package com.pva.service;

import com.pva.PvaMcScope;
import com.pva.excel.PvaStockKind;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Set;
import java.util.TreeMap;

/**
 * 复刻最终版 Excel：分类汇总 / 分析汇总计算，以及库存、OPO、WIP 透视与筛选字段。
 */
final class PvaWorkbookLogic {

    private static final BigDecimal PRODUCTION_ESTIMATE_RATE = new BigDecimal("0.25");

    private static final List<String> CLASS_FILTERS =
            Arrays.asList("产品组", "转产状态", "MC", "PM", "PDM");
    private static final List<String> ANALYSIS_FILTERS =
            Arrays.asList("产品组", "转产状态", "MC", "PM", "PDM");

    private static final String[] MONTHS = {
            "物耗-1月 (已扣除工单预估待产出)",
            "物耗-2月 (已扣除工单预估待产出)",
            "物耗-3月 (已扣除工单预估待产出)",
            "物耗-4月 (已扣除工单预估待产出)",
            "物耗-5月 (已扣除工单预估待产出)",
            "物耗-6月 (已扣除工单预估待产出)",
            "物耗-7月 (已扣除工单预估待产出)",
            "物耗-8月 (已扣除工单预估待产出)",
            "物耗-9月 (已扣除工单预估待产出)",
            "物耗-10月 (已扣除工单预估待产出)",
            "物耗-11月 (已扣除工单预估待产出)",
            "物耗-12月 (已扣除工单预估待产出)"
    };

    private static final String[] FEE_TOTAL_COLS = {
            "实验类（实验工单/快速验证/超快验证/一次性辅助料）",
            "DPA/PVT领料", "ECX 报废", "MFG charge", "WaferQual",
            "分/盘/开/搭/取/样品/外/外", "辅耗材", "胶水", "二供领料（器件中心二供）"
    };
    private static final String[] FEE_COLS = {
            "生产交付类（EO/CR/CO/RO）",
            "实验类（实验工单/快速验证/超快验证/一次性辅助料）",
            "DPA/PVT领料",
            "ECX 报废",
            "MFG charge",
            "WaferQual",
            "分/盘/开/搭/取/样品/外/外",
            "辅耗材",
            "胶水",
            "二供领料（器件中心二供）",
            "暂估待产出",
            "24年12月末研发产出暂估差异",
            "25年12月末研发产出暂估差异",
            "生产类-待入库",
            "生产类-发料",
            "SAP工单-发料",
            "实验类-发料"
    };
    private static final BigDecimal USD_RATE = new BigDecimal("7.12");
    private static final String CD_OTHER_LABEL = "CD-其他";

    private static final List<String> CLASS_COLUMNS = buildClassColumns();
    private static final List<String> ANALYSIS_COLUMNS = buildAnalysisColumns();
    private static final Set<String> SKIP_SUM_KEYS = new HashSet<String>(Arrays.asList(
            "项目2-合并", "项目清单", "产品组", "转产状态", "项目号", "MC", "PM", "PDM",
            "_level", "_id", "_parent", "预算使用率"
    ));
    /** 汇总行不计入「未匹配」项目的库存金额（明细仍保留该行供核对）。 */
    private static final Set<String> STOCK_EXCLUDE_UNMATCHED_KEYS = new HashSet<String>(Arrays.asList(
            "原材料库存价值", "半成品库存价值", "成品库存价值",
            "库存 无法消耗", "库存 缓慢消耗", "库存 正常消耗",
            "库存总价值"
    ));

    private PvaWorkbookLogic() {
    }

    static final class Facts {
        final List<Map<String, Object>> inventory;
        final List<Map<String, Object>> opo;
        final List<Map<String, Object>> wip;
        final List<Map<String, Object>> projects;
        final List<Map<String, Object>> consume;
        final List<Map<String, Object>> workOrders;
        final List<Map<String, Object>> budgets;
        final String versionNo;

        Facts(List<Map<String, Object>> inventory, List<Map<String, Object>> opo,
              List<Map<String, Object>> wip, List<Map<String, Object>> projects) {
            this(inventory, opo, wip, projects, Collections.<Map<String, Object>>emptyList());
        }

        Facts(List<Map<String, Object>> inventory, List<Map<String, Object>> opo,
              List<Map<String, Object>> wip, List<Map<String, Object>> projects,
              List<Map<String, Object>> consume) {
            this(inventory, opo, wip, projects, consume, Collections.<Map<String, Object>>emptyList());
        }

        Facts(List<Map<String, Object>> inventory, List<Map<String, Object>> opo,
              List<Map<String, Object>> wip, List<Map<String, Object>> projects,
              List<Map<String, Object>> consume, List<Map<String, Object>> budgets) {
            this(inventory, opo, wip, projects, consume,
                    Collections.<Map<String, Object>>emptyList(), budgets);
        }

        Facts(List<Map<String, Object>> inventory, List<Map<String, Object>> opo,
              List<Map<String, Object>> wip, List<Map<String, Object>> projects,
              List<Map<String, Object>> consume, List<Map<String, Object>> workOrders,
              List<Map<String, Object>> budgets) {
            this(inventory, opo, wip, projects, consume, workOrders, budgets, null);
        }

        Facts(List<Map<String, Object>> inventory, List<Map<String, Object>> opo,
              List<Map<String, Object>> wip, List<Map<String, Object>> projects,
              List<Map<String, Object>> consume, List<Map<String, Object>> workOrders,
              List<Map<String, Object>> budgets, String versionNo) {
            this.inventory = inventory;
            this.opo = opo;
            this.wip = wip;
            this.projects = projects;
            this.consume = consume == null ? Collections.<Map<String, Object>>emptyList() : consume;
            this.workOrders = workOrders == null ? Collections.<Map<String, Object>>emptyList() : workOrders;
            this.budgets = budgets == null ? Collections.<Map<String, Object>>emptyList() : budgets;
            this.versionNo = versionNo;
        }
    }

    static PvaReportService.ReportData classification(String label, Facts facts, boolean forExport) {
        return classification(label, facts, forExport, null);
    }

    static PvaReportService.ReportData classification(String label, Facts facts, boolean forExport, String restrictMc) {
        return new PvaReportService.ReportData("classificationSummary", label, ANALYSIS_COLUMNS,
                buildAnalysisRows(classificationRows(facts), false, restrictMc, true), ANALYSIS_FILTERS);
    }

    static PvaReportService.ReportData analysis(String label, Facts facts, boolean forExport) {
        return analysis(label, facts, forExport, null);
    }

    static PvaReportService.ReportData analysis(String label, Facts facts, boolean forExport, String restrictMc) {
        return new PvaReportService.ReportData("analysisSummary", label, ANALYSIS_COLUMNS,
                buildAnalysisRows(classificationRows(facts), true, restrictMc, false), ANALYSIS_FILTERS);
    }

    private static List<Map<String, Object>> buildAnalysisRows(List<Map<String, Object>> classRows,
                                                               boolean mergeThaiPairs,
                                                               String restrictMc,
                                                               boolean expandCdOtherChildren) {
        List<Map<String, Object>> details = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> row : classRows) {
            if (!isClassSectionRow(row)) {
                details.add(row);
            }
        }
        if (restrictMc != null) {
            List<Map<String, Object>> kept = new ArrayList<Map<String, Object>>();
            for (Map<String, Object> row : details) {
                if (PvaMcScope.matches(row.get("MC"), restrictMc)) {
                    kept.add(row);
                }
            }
            details = kept;
        }
        // CD 部分行先抽出，避免与同名非 CD 行被 /TH 合并
        List<Map<String, Object>> cdRollup = extractCdRollupFromDetails(details);
        if (mergeThaiPairs) {
            details = mergeThaiProjectGroups(details);
        }
        return analysisRows(details, cdRollup, expandCdOtherChildren);
    }

    /**
     * A 与 A-TH 合成项目组 A/TH，数量加总后再做产品组 / 非相干 / 合计，避免明细和汇总加两遍。
     */
    private static List<Map<String, Object>> mergeThaiProjectGroups(List<Map<String, Object>> details) {
        Map<String, List<Map<String, Object>>> byBase = new LinkedHashMap<String, List<Map<String, Object>>>();
        for (Map<String, Object> row : details) {
            String name = text(row.get("项目清单"));
            String base = stripThaiNameSuffix(name);
            if (base.isEmpty()) {
                base = name;
            }
            List<Map<String, Object>> lines = byBase.get(base);
            if (lines == null) {
                lines = new ArrayList<Map<String, Object>>();
                byBase.put(base, lines);
            }
            lines.add(row);
        }
        List<Map<String, Object>> merged = new ArrayList<Map<String, Object>>();
        for (Map.Entry<String, List<Map<String, Object>>> entry : byBase.entrySet()) {
            List<Map<String, Object>> lines = entry.getValue();
            if (lines.size() == 1) {
                merged.add(lines.get(0));
                continue;
            }
            boolean hasThai = false;
            for (Map<String, Object> line : lines) {
                if (isThaiProjectName(text(line.get("项目清单")))) {
                    hasThai = true;
                    break;
                }
            }
            Map<String, Object> combined = new LinkedHashMap<String, Object>(lines.get(0));
            sumNumeric(combined, lines);
            String label = hasThai ? entry.getKey() + "/TH" : text(lines.get(0).get("项目清单"));
            combined.put("项目2-合并", label);
            combined.put("项目清单", label);
            combined.put("项目号", joinUniqueField(lines, "项目号"));
            combined.put("PM", joinUniqueField(lines, "PM"));
            combined.put("PDM", joinUniqueField(lines, "PDM"));
            combined.put("MC", joinUniqueField(lines, "MC"));
            combined.put("转产状态", joinUniqueField(lines, "转产状态"));
            combined.remove("_cdRollup");
            applyClassFormulas(combined);
            compactZeros(combined);
            merged.add(combined);
        }
        return merged;
    }

    private static String stripThaiNameSuffix(String name) {
        String raw = text(name);
        if (raw.isEmpty()) {
            return raw;
        }
        String upper = raw.toUpperCase();
        if (upper.endsWith("-TH")) {
            return raw.substring(0, raw.length() - 3).trim();
        }
        if (raw.endsWith("泰国")) {
            return raw.substring(0, raw.length() - 2).trim();
        }
        return raw;
    }

    private static boolean isThaiProjectName(String name) {
        String raw = text(name);
        if (raw.isEmpty()) {
            return false;
        }
        return raw.toUpperCase().endsWith("-TH") || raw.endsWith("泰国");
    }

    private static String joinUniqueField(List<Map<String, Object>> lines, String key) {
        LinkedHashSet<String> values = new LinkedHashSet<String>();
        for (Map<String, Object> line : lines) {
            String value = text(line.get(key));
            if (!value.isEmpty() && !"NA".equalsIgnoreCase(value)) {
                values.add(value);
            }
        }
        if (values.isEmpty()) {
            return text(lines.get(0).get(key));
        }
        StringBuilder joined = new StringBuilder();
        for (String value : values) {
            if (joined.length() > 0) {
                joined.append('/');
            }
            joined.append(value);
        }
        return joined.toString();
    }

    static List<PvaReportService.ReportBlock> pivots(String reportKey, Facts facts, boolean forExport) {
        return pivots(reportKey, facts, forExport, null);
    }

    static List<PvaReportService.ReportBlock> pivots(String reportKey, Facts facts, boolean forExport, String restrictMc) {
        List<PvaReportService.ReportBlock> blocks;
        if ("inventoryAnalysis".equals(reportKey)) {
            blocks = inventoryPivots(facts);
        } else if ("opoAnalysis".equals(reportKey)) {
            blocks = opoPivots(facts);
        } else if ("consumeAnalysis".equals(reportKey)) {
            blocks = consumePivots(facts);
        } else {
            blocks = wipPivots(facts);
        }
        if (restrictMc != null) {
            List<PvaReportService.ReportBlock> filtered = new ArrayList<PvaReportService.ReportBlock>();
            for (PvaReportService.ReportBlock block : blocks) {
                List<Map<String, Object>> kept = new ArrayList<Map<String, Object>>();
                for (Map<String, Object> row : block.rows) {
                    if (PvaMcScope.matches(row.get("MC"), restrictMc)) {
                        kept.add(row);
                    }
                }
                filtered.add(new PvaReportService.ReportBlock(
                        block.name, block.filterFields, block.columns,
                        block.valueName, block.quantityName, kept));
            }
            blocks = filtered;
        }
        if (forExport) {
            return blocks;
        }
        List<PvaReportService.ReportBlock> preview = new ArrayList<PvaReportService.ReportBlock>();
        for (PvaReportService.ReportBlock block : blocks) {
            List<Map<String, Object>> rows = block.rows;
            if (rows.size() > 200) {
                rows = new ArrayList<Map<String, Object>>(rows.subList(0, 200));
            }
            preview.add(new PvaReportService.ReportBlock(
                    block.name, block.filterFields, block.columns,
                    block.valueName, block.quantityName, rows));
        }
        return preview;
    }

    private static List<Map<String, Object>> classificationRows(Facts facts) {
        Map<String, Map<String, String>> projectByKey = indexProjects(facts.projects);
        Map<String, Map<String, BigDecimal>> stockByProject = new LinkedHashMap<String, Map<String, BigDecimal>>();
        Map<String, Map<String, BigDecimal>> consumeByProject = new LinkedHashMap<String, Map<String, BigDecimal>>();
        allocateInventoryShares(facts.inventory, facts.versionNo, projectByKey,
                stockByProject, consumeByProject);
        Map<String, BigDecimal> wipByProject = sumWipByProjectNo(facts.wip, facts.versionNo, projectByKey);
        // 与 OPO 明细一致：按行加总「价值-本月」，不再 uniqueOpoRows 丢同行年月旧快照
        Map<String, BigDecimal> opoByProject = sumOpoByProject(facts.opo, facts.versionNo, projectByKey);
        // 非 CD 留在原项目；SpecialAdj=CD 的物耗（含月份/费用列）单独归「CD-其他」
        Map<String, Map<Integer, BigDecimal>> rdMonths = rdConsumeMonths(facts.consume, false);
        Map<String, Map<Integer, BigDecimal>> rdMonthsCd = rdConsumeMonths(facts.consume, true);
        Map<String, Map<String, BigDecimal>> rdFees = rdConsumeFees(facts.consume, false);
        Map<String, Map<String, BigDecimal>> rdFeesCd = rdConsumeFees(facts.consume, true);
        Map<String, BigDecimal> sapByProject = sumSapWorkOrder(facts.workOrders, facts.versionNo);
        stockByProject = remapNestedOfficial(stockByProject, projectByKey);
        consumeByProject = remapNestedOfficial(consumeByProject, projectByKey);
        rdMonths = remapIntNested(rdMonths, projectByKey);
        rdMonthsCd = remapIntNested(rdMonthsCd, projectByKey);
        rdFees = remapNested(rdFees, projectByKey);
        rdFeesCd = remapNested(rdFeesCd, projectByKey);
        Map<String, BigDecimal> budgetByProject = indexBudgets(facts.budgets, projectByKey);

        Set<String> names = new LinkedHashSet<String>();
        addCanonicalNames(names, facts.projects, projectByKey);
        names.addAll(budgetByProject.keySet());
        names.addAll(stockByProject.keySet());
        for (String projectNo : wipByProject.keySet()) {
            String canon = officialName(projectNo, projectByKey);
            if (!canon.isEmpty() && !"NA".equalsIgnoreCase(canon)) {
                names.add(canon);
            }
        }
        names.addAll(opoByProject.keySet());
        names.addAll(rdMonths.keySet());
        names.addAll(rdMonthsCd.keySet());
        names.addAll(rdFeesCd.keySet());
        if (!stockByProject.containsKey("NA") && !opoByProject.containsKey("NA")
                && !wipByProject.containsKey("NA")) {
            names.remove("NA");
        }
        names.remove("");
        removePlaceholderProjectNames(names);

        List<String> ordered = uniqueProjectNames(names, projectByKey);
        Collections.sort(ordered, new Comparator<String>() {
            public int compare(String a, String b) {
                Map<String, String> pa = findProject(projectByKey, a);
                Map<String, String> pb = findProject(projectByKey, b);
                int g = groupOf(pa).compareTo(groupOf(pb));
                if (g != 0) {
                    return g;
                }
                return a.compareTo(b);
            }
        });

        List<Map<String, Object>> nonCoherent = new ArrayList<Map<String, Object>>();
        List<Map<String, Object>> coherent = new ArrayList<Map<String, Object>>();
        for (String name : ordered) {
            Map<String, Object> row = classDetailRow(name, projectByKey, stockByProject,
                    consumeByProject, wipByProject, opoByProject, rdMonths, rdFees,
                    sapByProject, budgetByProject);
            if (isCoherentGroup(text(row.get("产品组")))) {
                coherent.add(row);
            } else {
                nonCoherent.add(row);
            }
        }
        nonCoherent = PvaReportObMerge.mergeWorkbookDetailRows(nonCoherent);
        coherent = PvaReportObMerge.mergeWorkbookDetailRows(coherent);

        List<Map<String, Object>> cdPortions = new ArrayList<Map<String, Object>>();
        Set<String> cdNames = new LinkedHashSet<String>();
        cdNames.addAll(rdMonthsCd.keySet());
        cdNames.addAll(rdFeesCd.keySet());
        for (String name : uniqueProjectNames(cdNames, projectByKey)) {
            if (!hasCdConsumeAmounts(name, rdMonthsCd, rdFeesCd)) {
                continue;
            }
            Map<String, Object> cdRow = classCdPortionRow(name, projectByKey, rdMonthsCd, rdFeesCd);
            cdRow.put("_cdRollup", Boolean.TRUE);
            cdPortions.add(cdRow);
        }
        cdPortions = PvaReportObMerge.mergeWorkbookDetailRows(cdPortions);
        for (Map<String, Object> cdRow : cdPortions) {
            cdRow.put("_cdRollup", Boolean.TRUE);
            if (isCoherentGroup(text(cdRow.get("产品组")))) {
                coherent.add(cdRow);
            } else {
                nonCoherent.add(cdRow);
            }
        }
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        List<Map<String, Object>> sectionRows = new ArrayList<Map<String, Object>>();
        appendClassSection(rows, sectionRows, "非相干", "non-coherent", nonCoherent);
        appendClassSection(rows, sectionRows, "相干", "coherent", coherent);
        if (!sectionRows.isEmpty()) {
            Map<String, Object> total = classSectionRow("合计", sectionRows);
            markOutline(total, 1, "total", "");
            rows.add(total);
        }
        return rows;
    }

    private static List<String> uniqueProjectNames(Set<String> names,
                                                   Map<String, Map<String, String>> projectByKey) {
        LinkedHashMap<String, String> unique = new LinkedHashMap<String, String>();
        for (String name : names) {
            Map<String, String> project = findProject(projectByKey, name);
            String display = firstNonEmpty(text(project.get("name")), name);
            String key = projectRollupKey(project, display);
            if (!unique.containsKey(key)) {
                unique.put(key, display);
            }
        }
        return new ArrayList<String>(unique.values());
    }

    /**
     * 分类/分析明细去重键：正常项目号只按号；占位号（如 TBD）同一号对应多个清单名，必须「项目号+清单名」各一行。
     */
    private static String projectRollupKey(Map<String, String> project, String displayName) {
        String no = PvaProjectText.stripObProjectNoSuffix(text(project.get("projectNo")));
        String display = text(displayName);
        if (no.isEmpty()) {
            return ":" + display;
        }
        if ("TBD".equalsIgnoreCase(no.trim())) {
            return "TBD:" + display;
        }
        return no.toUpperCase();
    }

    private static void appendClassSection(List<Map<String, Object>> rows,
                                           List<Map<String, Object>> sectionRows,
                                           String title, String id,
                                           List<Map<String, Object>> details) {
        if (details.isEmpty()) {
            return;
        }
        Map<String, Object> section = classSectionRow(title, details);
        markOutline(section, 1, id, "");
        rows.add(section);
        if (sectionRows != null) {
            sectionRows.add(section);
        }
        for (Map<String, Object> detail : details) {
            markOutline(detail, 2, id + ":" + text(detail.get("项目清单")), id);
            rows.add(detail);
        }
    }

    private static Map<String, Object> classSectionRow(String title, List<Map<String, Object>> details) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("项目2-合并", title);
        row.put("项目清单", title);
        row.put("产品组", title);
        sumNumeric(row, details);
        applyClassFormulas(row);
        refreshBudgetRate(row, false);
        compactZeros(row);
        return row;
    }

    private static Map<String, Object> classDetailRow(String name,
                                                      Map<String, Map<String, String>> projectByKey,
                                                      Map<String, Map<String, BigDecimal>> stockByProject,
                                                      Map<String, Map<String, BigDecimal>> consumeByProject,
                                                      Map<String, BigDecimal> wipByProject,
                                                      Map<String, BigDecimal> opoByProject,
                                                      Map<String, Map<Integer, BigDecimal>> rdMonths,
                                                      Map<String, Map<String, BigDecimal>> rdFees,
                                                      Map<String, BigDecimal> sapByProject,
                                                      Map<String, BigDecimal> budgetByProject) {
            Map<String, String> project = findProject(projectByKey, name);
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            boolean unmatched = "NA".equalsIgnoreCase(name);
            row.put("项目2-合并", unmatched ? "未匹配"
                    : firstNonEmpty(project.get("merged"), firstNonEmpty(project.get("name"), name)));
            row.put("项目清单", unmatched ? "未匹配" : firstNonEmpty(project.get("name"), name));
            row.put("产品组", unmatched ? "NA" : na(groupOf(project)));
            row.put("PM", na(project.get("pm")));
            row.put("PDM", na(project.get("pdm")));
            row.put("项目号", project.get("projectNo"));
            row.put("转产状态", firstNonEmpty(project.get("transferStatus"), "未转"));
            Map<String, BigDecimal> stock = lookupNested(stockByProject, name, project);
            putAmt(row, "原材料库存价值", get(stock, "原材料"));
            putAmt(row, "半成品库存价值", get(stock, "半成品"));
            putAmt(row, "成品库存价值", get(stock, "成品"));
            Map<String, BigDecimal> consume = lookupNested(consumeByProject, name, project);
            putAmt(row, "库存 无法消耗", get(consume, "无法消耗"));
            putAmt(row, "库存 缓慢消耗", get(consume, "缓慢消耗"));
            putAmt(row, "库存 正常消耗", get(consume, "正常消耗"));
            putAmt(row, "WIP价值", getAmt(wipByProject, firstNonEmpty(project.get("projectNo"), name)));
            putAmt(row, "OPO价值", lookupOpoAmt(opoByProject, name, project));
            Map<Integer, BigDecimal> months = lookupRdMonths(rdMonths, name, project);
            if (months != null) {
                for (int i = 0; i < MONTHS.length; i++) {
                    putAmt(row, MONTHS[i], months.get(Integer.valueOf(i + 1)));
                }
            }
            Map<String, BigDecimal> fees = lookupRdFees(rdFees, name, project);
            if (fees != null) {
                for (String fee : FEE_COLS) {
                    putAmt(row, fee, fees.get(fee));
                }
            }
            row.put("MC", na(project.get("mc")));
            putAmt(row, "SAP工单-发料", get(sapByProject, project.get("projectNo")));
            putAmt(row, "物耗预算 Y26", lookupBudget(budgetByProject, name, project));
            applyClassFormulas(row);
            compactZeros(row);
            return row;
    }

    private static List<Map<String, Object>> analysisRows(List<Map<String, Object>> classRows,
                                                          List<Map<String, Object>> cdRollup,
                                                          boolean expandCdOtherChildren) {
        Map<String, List<Map<String, Object>>> byGroup = new TreeMap<String, List<Map<String, Object>>>(groupComparator());
        for (Map<String, Object> row : classRows) {
            if (isClassSectionRow(row)) {
                continue;
            }
            if (Boolean.TRUE.equals(row.get("_cdRollup"))) {
                continue;
            }
            String group = text(row.get("产品组"));
            if (!byGroup.containsKey(group)) {
                byGroup.put(group, new ArrayList<Map<String, Object>>());
            }
            byGroup.get(group).add(row);
        }
        if (cdRollup == null) {
            cdRollup = Collections.emptyList();
        }
        Map<String, Object> cdOtherClass = cdRollup.isEmpty() ? null : buildCdOtherClassRow(cdRollup);
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        List<Map<String, Object>> nonCoherent = new ArrayList<Map<String, Object>>();
        for (Map.Entry<String, List<Map<String, Object>>> entry : byGroup.entrySet()) {
            if (!"相干".equals(entry.getKey())) {
                nonCoherent.addAll(entry.getValue());
            }
        }
        if (cdOtherClass != null) {
            nonCoherent.add(cdOtherClass);
        }
        List<Map<String, Object>> layerTotals = new ArrayList<Map<String, Object>>();
        if (!nonCoherent.isEmpty()) {
            Map<String, Object> top = summaryRow("非相干 汇总", "非相干 汇总", nonCoherent);
            markOutline(top, 1, "non-coherent", "");
            rows.add(top);
            layerTotals.add(top);
        }
        for (Map.Entry<String, List<Map<String, Object>>> entry : byGroup.entrySet()) {
            if (isCoherentGroup(entry.getKey())) {
                continue;
            }
            if ("其他".equals(entry.getKey())) {
                addGroupBlock(rows, entry.getKey(), entry.getValue(), 2, "non-coherent", cdRollup,
                        expandCdOtherChildren);
            } else {
                addGroupBlock(rows, entry.getKey(), entry.getValue(), 2, "non-coherent", null,
                        expandCdOtherChildren);
            }
        }
        List<Map<String, Object>> coherent = byGroup.get("相干");
        if (coherent != null && !coherent.isEmpty()) {
            Map<String, Object> top = summaryRow("相干 汇总", "相干 汇总", coherent);
            markOutline(top, 1, "coherent", "");
            rows.add(top);
            layerTotals.add(top);
            for (Map<String, Object> detail : coherent) {
                Map<String, Object> line = toAnalysisRow(detail);
                markOutline(line, 2, "coherent:" + text(detail.get("项目清单")), "coherent");
                rows.add(line);
            }
        }
        if (!layerTotals.isEmpty()) {
            Map<String, Object> total = summaryRow("合计", "合计", layerTotals);
            markOutline(total, 1, "total", "");
            rows.add(total);
        }
        return rows;
    }

    private static boolean isClassSectionRow(Map<String, Object> row) {
        Object level = row.get("_level");
        return (level instanceof Number) && ((Number) level).intValue() == 1;
    }

    private static void addGroupBlock(List<Map<String, Object>> rows, String group,
                                      List<Map<String, Object>> details, int groupLevel, String parent,
                                      List<Map<String, Object>> cdRollup,
                                      boolean expandCdOtherChildren) {
        String groupId = "group:" + group;
        List<Map<String, Object>> sumSources = new ArrayList<Map<String, Object>>(details);
        if ("其他".equals(group) && cdRollup != null && !cdRollup.isEmpty()) {
            sumSources.add(buildCdOtherClassRow(cdRollup));
        }
        Map<String, Object> sum = summaryRow(group + "汇总", group + "汇总", sumSources);
        markOutline(sum, groupLevel, groupId, parent);
        rows.add(sum);
        for (Map<String, Object> detail : details) {
            Map<String, Object> line = toAnalysisRow(detail);
            markOutline(line, groupLevel + 1, groupId + ":" + text(detail.get("项目清单")), groupId);
            rows.add(line);
        }
        if ("其他".equals(group) && cdRollup != null && !cdRollup.isEmpty()) {
            appendCdOtherBlock(rows, groupId, groupLevel, cdRollup, expandCdOtherChildren);
        }
    }

    private static List<Map<String, Object>> extractCdRollupFromDetails(List<Map<String, Object>> details) {
        List<Map<String, Object>> cd = new ArrayList<Map<String, Object>>();
        if (details == null || details.isEmpty()) {
            return cd;
        }
        Iterator<Map<String, Object>> it = details.iterator();
        while (it.hasNext()) {
            Map<String, Object> row = it.next();
            if (Boolean.TRUE.equals(row.get("_cdRollup"))) {
                cd.add(row);
                it.remove();
            }
        }
        cd.sort(new Comparator<Map<String, Object>>() {
            public int compare(Map<String, Object> a, Map<String, Object> b) {
                return text(a.get("项目清单")).compareTo(text(b.get("项目清单")));
            }
        });
        return cd;
    }

    private static Map<String, Object> buildCdOtherClassRow(List<Map<String, Object>> cdDetails) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("项目2-合并", CD_OTHER_LABEL);
        row.put("项目清单", CD_OTHER_LABEL);
        row.put("产品组", "其他");
        row.put("项目号", CD_OTHER_LABEL);
        row.put("转产状态", "NA");
        row.put("PM", "NA");
        row.put("PDM", "NA");
        row.put("MC", "NA");
        sumNumeric(row, cdDetails);
        applyClassFormulas(row);
        refreshBudgetRate(row, false);
        compactZeros(row);
        return row;
    }

    private static void appendCdOtherBlock(List<Map<String, Object>> rows, String groupId,
                                           int groupLevel,
                                           List<Map<String, Object>> cdClassDetails,
                                           boolean expandChildren) {
        Map<String, Object> cdOther = toAnalysisRow(buildCdOtherClassRow(cdClassDetails));
        String cdId = groupId + ":cd-other";
        markOutline(cdOther, groupLevel + 1, cdId, groupId);
        rows.add(cdOther);
        if (!expandChildren) {
            return;
        }
        for (Map<String, Object> detail : cdClassDetails) {
            Map<String, Object> child = toAnalysisRow(detail);
            markOutline(child, groupLevel + 2, cdId + ":" + text(detail.get("项目清单")), cdId);
            rows.add(child);
        }
    }

    private static boolean hasCdConsumeAmounts(String name,
                                               Map<String, Map<Integer, BigDecimal>> rdMonthsCd,
                                               Map<String, Map<String, BigDecimal>> rdFeesCd) {
        Map<Integer, BigDecimal> months = lookupRdMonths(rdMonthsCd, name, null);
        if (months != null) {
            for (BigDecimal amt : months.values()) {
                if (amt != null && amt.compareTo(BigDecimal.ZERO) != 0) {
                    return true;
                }
            }
        }
        Map<String, BigDecimal> fees = lookupRdFees(rdFeesCd, name, null);
        if (fees != null) {
            for (BigDecimal amt : fees.values()) {
                if (amt != null && amt.compareTo(BigDecimal.ZERO) != 0) {
                    return true;
                }
            }
        }
        return false;
    }

    /** 仅 CD 物耗份额：库存/OPO/WIP/预算仍留在原项目行。 */
    private static Map<String, Object> classCdPortionRow(String name,
                                                         Map<String, Map<String, String>> projectByKey,
                                                         Map<String, Map<Integer, BigDecimal>> rdMonthsCd,
                                                         Map<String, Map<String, BigDecimal>> rdFeesCd) {
        Map<String, String> project = findProject(projectByKey, name);
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        boolean unmatched = "NA".equalsIgnoreCase(name);
        row.put("项目2-合并", unmatched ? "未匹配"
                : firstNonEmpty(project.get("merged"), firstNonEmpty(project.get("name"), name)));
        row.put("项目清单", unmatched ? "未匹配" : firstNonEmpty(project.get("name"), name));
        row.put("产品组", unmatched ? "NA" : na(groupOf(project)));
        row.put("PM", na(project.get("pm")));
        row.put("PDM", na(project.get("pdm")));
        row.put("项目号", project.get("projectNo"));
        row.put("转产状态", firstNonEmpty(project.get("transferStatus"), "未转"));
        row.put("MC", na(project.get("mc")));
        Map<Integer, BigDecimal> months = lookupRdMonths(rdMonthsCd, name, project);
        if (months != null) {
            for (int i = 0; i < MONTHS.length; i++) {
                putAmt(row, MONTHS[i], months.get(Integer.valueOf(i + 1)));
            }
        }
        Map<String, BigDecimal> fees = lookupRdFees(rdFeesCd, name, project);
        if (fees != null) {
            for (String fee : FEE_COLS) {
                putAmt(row, fee, fees.get(fee));
            }
        }
        applyClassFormulas(row);
        compactZeros(row);
        return row;
    }

    static Map<String, Map<Integer, BigDecimal>> rdConsumeMonthsForTest(List<Map<String, Object>> consume,
                                                                       boolean cdOnly) {
        return rdConsumeMonths(consume, cdOnly);
    }

    static Map<String, Map<String, BigDecimal>> rdConsumeFeesForTest(List<Map<String, Object>> consume,
                                                                    boolean cdOnly) {
        return rdConsumeFees(consume, cdOnly);
    }

    private static Map<String, Object> summaryRow(String productGroup, String projectName,
                                                  List<Map<String, Object>> details) {
        List<Map<String, Object>> lines = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> detail : details) {
            lines.add(toAnalysisRow(detail));
        }
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("产品组", productGroup);
        row.put("项目清单", projectName);
        sumNumeric(row, lines);
        applyAnalysisFormulas(row);
        refreshBudgetRate(row, true);
        compactZeros(row);
        return row;
    }

    private static void markOutline(Map<String, Object> row, int level, String id, String parent) {
        row.put("_level", Integer.valueOf(level));
        row.put("_id", id);
        row.put("_parent", parent == null ? "" : parent);
    }

    private static Map<String, Object> toAnalysisRow(Map<String, Object> classRow) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("产品组", classRow.get("产品组"));
        row.put("转产状态", classRow.get("转产状态"));
        row.put("项目清单", classRow.get("项目清单"));
        row.put("项目号", classRow.get("项目号"));
        row.put("MC", classRow.get("MC"));
        row.put("PM", classRow.get("PM"));
        row.put("PDM", classRow.get("PDM"));
        copyValue(row, "2026预算", classRow.get("物耗预算 Y26"));
        copyValue(row, "物耗财务-合计", classRow.get("物耗-合计 1月~6月"));
        copyValue(row, "生产交付类（EO/CR/CO/RO）", classRow.get("生产交付类（EO/CR/CO/RO）"));
        copyValue(row, "实验类（实验工单/快速验证/超快验证/一次性辅助料）",
                classRow.get("实验类（实验工单/快速验证/超快验证/一次性辅助料）"));
        copyValue(row, "DPA/PVT领料", classRow.get("DPA/PVT领料"));
        copyValue(row, "ECX 报废", classRow.get("ECX 报废"));
        copyValue(row, "MFG charge", classRow.get("MFG charge"));
        copyValue(row, "WaferQual", classRow.get("WaferQual"));
        copyValue(row, "分/盘/开/搭/取/样品/外/外", classRow.get("分/盘/开/搭/取/样品/外/外"));
        copyValue(row, "辅耗材", classRow.get("辅耗材"));
        copyValue(row, "胶水", classRow.get("胶水"));
        copyValue(row, "二供领料（器件中心二供）", classRow.get("二供领料（器件中心二供）"));
        copyValue(row, "物耗内部-合计", classRow.get("物耗内部-合计"));
        copyValue(row, "费用类-合计", classRow.get("费用类-合计"));
        copyValue(row, "账面值 生产类-待入库", classRow.get("生产类-待入库"));
        copyValue(row, "生产类-发料值", classRow.get("生产类-发料"));
        copyValue(row, "实验类-发料值", classRow.get("实验类-发料"));
        copyValue(row, "生产类-待入库", classRow.get("生产类-待入库"));
        copyValue(row, "生产类-发料", classRow.get("生产类-发料"));
        copyValue(row, "SAP工单-发料", classRow.get("SAP工单-发料"));
        copyValue(row, "实验类-发料", classRow.get("实验类-发料"));
        copyValue(row, "暂估待产出", classRow.get("暂估待产出"));
        copyValue(row, "24年12月末研发产出暂估差异", classRow.get("24年12月末研发产出暂估差异"));
        copyValue(row, "25年12月末研发产出暂估差异", classRow.get("25年12月末研发产出暂估差异"));
        copyValue(row, "物耗-说明", classRow.get("物耗- 说明"));
        copyValue(row, "生产损耗", classRow.get("生产损耗"));
        copyValue(row, "实验类-调整", classRow.get("实验类-调整"));
        copyValue(row, "专项类-合计", classRow.get("专项类-合计"));
        copyValue(row, "TLL", classRow.get("TLL"));
        copyValue(row, "较验2-TLL", classRow.get("较验2-TLL"));
        copyValue(row, "价值合计 （库存+OPO+WIP）", classRow.get("价值合计 （库存+OPO+WIP）"));
        copyValue(row, "原材料库存价值", classRow.get("原材料库存价值"));
        copyValue(row, "半成品库存价值", classRow.get("半成品库存价值"));
        copyValue(row, "成品库存价值", classRow.get("成品库存价值"));
        copyValue(row, "库存总价值", classRow.get("库存总价值"));
        copyValue(row, "库存 无法消耗", classRow.get("库存 无法消耗"));
        copyValue(row, "库存 缓慢消耗", classRow.get("库存 缓慢消耗"));
        copyValue(row, "库存 正常消耗", classRow.get("库存 正常消耗"));
        copyValue(row, "WIP价值", classRow.get("WIP价值"));
        copyValue(row, "OPO价值", classRow.get("OPO价值"));
        for (String month : MONTHS) {
            copyValue(row, month, classRow.get(month));
        }
        applyAnalysisFormulas(row);
        compactZeros(row);
        return row;
    }

    private static void sumNumeric(Map<String, Object> target, List<Map<String, Object>> details) {
        Set<String> keys = new LinkedHashSet<String>();
        for (Map<String, Object> detail : details) {
            for (String key : detail.keySet()) {
                if (key != null && !key.startsWith("_") && !SKIP_SUM_KEYS.contains(key)) {
                    keys.add(key);
                }
            }
        }
        for (String key : keys) {
            if (STOCK_EXCLUDE_UNMATCHED_KEYS.contains(key)) {
                putAmt(target, key, sumExcludingUnmatchedStock(details, key));
            } else {
                putAmt(target, key, sum(details, key));
            }
        }
    }

    private static boolean isUnmatchedProjectRow(Map<String, Object> row) {
        return "未匹配".equals(text(row.get("项目清单")));
    }

    private static boolean isUnmatchedInventoryLine(Map<String, Object> row) {
        if (isUnmatchedProjectRow(row)) {
            return true;
        }
        String project = text(row.get("项目"));
        if ("NA".equalsIgnoreCase(project) || "未匹配".equals(project)) {
            return true;
        }
        return "NA".equalsIgnoreCase(text(row.get("ProjectLookup")));
    }

    private static BigDecimal sumExcludingUnmatchedStock(List<Map<String, Object>> rows, String key) {
        BigDecimal total = BigDecimal.ZERO;
        for (Map<String, Object> row : rows) {
            if (isUnmatchedProjectRow(row)) {
                continue;
            }
            total = total.add(num(row.get(key)));
        }
        return total;
    }

    private static void refreshBudgetRate(Map<String, Object> row, boolean analysis) {
        BigDecimal budget = num(row.get(analysis ? "2026预算" : "物耗预算 Y26"));
        BigDecimal consume = num(row.get(analysis ? "物耗财务-合计" : "物耗-合计 1月~6月"));
        if (budget.compareTo(BigDecimal.ZERO) > 0) {
            row.put("预算使用率", consume.divide(budget, 6, BigDecimal.ROUND_HALF_UP));
        } else {
            row.remove("预算使用率");
        }
    }

    private static Map<String, BigDecimal> indexBudgets(List<Map<String, Object>> budgets,
                                                        Map<String, Map<String, String>> projectByKey) {
        Map<String, BigDecimal> result = new HashMap<String, BigDecimal>();
        if (budgets == null) {
            return result;
        }
        for (Map<String, Object> row : budgets) {
            String name = firstBudgetText(row, "ProjectName", "项目", "项目名称", "项目清单");
            String budgetNo = PvaProjectText.stripObProjectNoSuffix(
                    firstBudgetText(row, "ProjectNo", "项目号", "ProjectCode"));
            if (name.isEmpty() && budgetNo.isEmpty()) {
                continue;
            }
            BigDecimal amt = num(firstBudgetValue(row, "BudgetAmt", "预算", "Budget"));
            if (amt.compareTo(BigDecimal.ZERO) == 0) {
                continue;
            }
            String key = name.isEmpty()
                    ? canonicalName(budgetNo, projectByKey)
                    : canonicalName(name, projectByKey);
            if (key.isEmpty() && !budgetNo.isEmpty()) {
                key = budgetNo;
            }
            result.put(key, nvl(result.get(key)).add(amt));
        }
        return result;
    }

    private static BigDecimal lookupBudget(Map<String, BigDecimal> budgetByProject, String name,
                                           Map<String, String> project) {
        BigDecimal amt = getBudget(budgetByProject, name);
        if (amt.compareTo(BigDecimal.ZERO) != 0) {
            return amt;
        }
        String[] keys = new String[]{
                project.get("merged"), project.get("name"), project.get("projectNo")
        };
        for (String key : keys) {
            amt = getBudget(budgetByProject, key);
            if (amt.compareTo(BigDecimal.ZERO) != 0) {
                return amt;
            }
        }
        return BigDecimal.ZERO;
    }

    private static BigDecimal getBudget(Map<String, BigDecimal> map, String key) {
        if (map == null || key == null) {
            return BigDecimal.ZERO;
        }
        String want = key.trim();
        if (want.isEmpty()) {
            return BigDecimal.ZERO;
        }
        BigDecimal direct = map.get(want);
        if (direct != null && direct.compareTo(BigDecimal.ZERO) != 0) {
            return direct;
        }
        for (Map.Entry<String, BigDecimal> entry : map.entrySet()) {
            if (entry.getKey() != null && want.equalsIgnoreCase(entry.getKey().trim())) {
                return nvl(entry.getValue());
            }
        }
        return BigDecimal.ZERO;
    }

    private static String firstBudgetText(Map<String, Object> row, String... keys) {
        Object value = firstBudgetValue(row, keys);
        return value == null ? "" : String.valueOf(value).trim();
    }

    private static Object firstBudgetValue(Map<String, Object> row, String... keys) {
        if (row == null) {
            return null;
        }
        for (String key : keys) {
            Object value = row.get(key);
            if (value != null && !"".equals(String.valueOf(value).trim())) {
                return value;
            }
        }
        for (String key : keys) {
            for (Map.Entry<String, Object> entry : row.entrySet()) {
                if (entry.getKey() != null && key.equalsIgnoreCase(entry.getKey())
                        && entry.getValue() != null && !"".equals(String.valueOf(entry.getValue()).trim())) {
                    return entry.getValue();
                }
            }
        }
        return null;
    }

    /** -OB 明细行合并后重算物耗月度合计（分类汇总列）。 */
    static void refreshClassConsumeTotals(Map<String, Object> row) {
        if (row == null) {
            return;
        }
        BigDecimal monthSum = BigDecimal.ZERO;
        for (String month : MONTHS) {
            monthSum = monthSum.add(num(row.get(month)));
        }
        putAmt(row, "物耗-合计 1月~6月", monthSum);
        refreshBudgetRate(row, false);
    }

    private static void applyClassFormulas(Map<String, Object> row) {
        BigDecimal raw = num(row.get("原材料库存价值"));
        BigDecimal semi = num(row.get("半成品库存价值"));
        BigDecimal fin = num(row.get("成品库存价值"));
        BigDecimal stock = raw.add(semi).add(fin);
        BigDecimal wip = num(row.get("WIP价值"));
        BigDecimal opo = num(row.get("OPO价值"));
        putAmt(row, "库存总价值", stock);
        alignConsumeToStock(row);
        putAmt(row, "价值合计 （库存+OPO+WIP）", stock.add(wip).add(opo));
        BigDecimal monthSum = BigDecimal.ZERO;
        for (String month : MONTHS) {
            monthSum = monthSum.add(num(row.get(month)));
        }
        putAmt(row, "物耗-合计 1月~6月", monthSum);
        refreshBudgetRate(row, false);
        applyConsumeDerived(row, monthSum);
    }

    private static void applyAnalysisFormulas(Map<String, Object> row) {
        BigDecimal raw = num(row.get("原材料库存价值"));
        BigDecimal semi = num(row.get("半成品库存价值"));
        BigDecimal fin = num(row.get("成品库存价值"));
        BigDecimal stock = raw.add(semi).add(fin);
        putAmt(row, "库存总价值", stock);
        alignConsumeToStock(row);
        putAmt(row, "价值合计 （库存+OPO+WIP）",
                stock.add(num(row.get("WIP价值"))).add(num(row.get("OPO价值"))));
        BigDecimal monthSum = BigDecimal.ZERO;
        for (String month : MONTHS) {
            monthSum = monthSum.add(num(row.get(month)));
        }
        putAmt(row, "物耗财务-合计", monthSum);
        putAmt(row, "账面值 生产类-待入库", num(row.get("生产类-待入库")));
        BigDecimal sapIssue = num(row.get("SAP工单-发料"));
        BigDecimal experimentTotal =
                num(row.get("实验类（实验工单/快速验证/超快验证/一次性辅助料）"));
        BigDecimal experimentInbound = num(row.get("实验类-待入库"));
        putAmt(row, "SAP工单-发料", sapIssue);
        // 发料值 = SQL「生产类+生产类」发料列 + SAP工单发料（不再用 生产交付类-待入库 反推）
        putAmt(row, "生产类-发料值", num(row.get("生产类-发料")).add(sapIssue));
        putAmt(row, "实验类-发料值", experimentTotal.subtract(experimentInbound));
        putAmt(row, "费用类-合计", sumFeeTotal(row));
        putAmt(row, "生产类-暂估损失",
                num(row.get("生产类-发料值")).multiply(PRODUCTION_ESTIMATE_RATE));
        putAmt(row, "物耗内部-合计",
                num(row.get("费用类-合计")).add(num(row.get("生产类-暂估损失"))));
        refreshBudgetRate(row, true);
        applyConsumeDerived(row, monthSum);
    }

    /** 按消耗规则加总（与明细「无法/缓慢/正常消耗」筛选合计同一口径）。 */
    private static void alignConsumeToStock(Map<String, Object> row) {
        BigDecimal none = clampAmt(num(row.get("库存 无法消耗")));
        BigDecimal slow = clampAmt(num(row.get("库存 缓慢消耗")));
        BigDecimal normal = clampAmt(num(row.get("库存 正常消耗")));
        putAmt(row, "库存 无法消耗", none);
        putAmt(row, "库存 缓慢消耗", slow);
        putAmt(row, "库存 正常消耗", normal);
    }

    private static BigDecimal clampAmt(BigDecimal amt) {
        return amt.compareTo(BigDecimal.ZERO) < 0 ? BigDecimal.ZERO : amt;
    }

    private static void applyConsumeDerived(Map<String, Object> row, BigDecimal monthSum) {
        BigDecimal experiment = num(row.get("实验类（实验工单/快速验证/超快验证/一次性辅助料）"));
        putAmt(row, "实验类-调整", experiment);
        BigDecimal special = num(row.get("DPA/PVT领料"))
                .add(num(row.get("ECX 报废")))
                .add(num(row.get("MFG charge")))
                .add(num(row.get("WaferQual")))
                .add(num(row.get("分/盘/开/搭/取/样品/外/外")))
                .add(num(row.get("辅耗材")))
                .add(num(row.get("胶水")))
                .add(num(row.get("二供领料（器件中心二供）")))
                .add(num(row.get("暂估待产出")));
        putAmt(row, "专项类-合计", special);
        putAmt(row, "生产损耗", monthSum.subtract(experiment).subtract(special));
        putAmt(row, "TLL", monthSum);
        putAmt(row, "较验2-TLL", monthSum);
    }

    private static BigDecimal sumFeeTotal(Map<String, Object> row) {
        BigDecimal total = BigDecimal.ZERO;
        for (String col : FEE_TOTAL_COLS) {
            total = total.add(num(row.get(col)));
        }
        return total;
    }

    private static final String[] RD_DETAIL_FEE_COLS = {
            "生产类", "生产类-入库", "实验工单+验证领料", "实验类-入库",
            "DPA+PVT", "ECX 报废", "MFG charge", "WaferQual",
            "分/盘/开/搭/取/样品/外/外", "辅耗材", "胶水", "二供领料（器件中心二供）"
    };

    private static List<PvaReportService.ReportBlock> consumePivots(Facts facts) {
        List<PvaReportService.ReportBlock> blocks = new ArrayList<PvaReportService.ReportBlock>();
        blocks.add(rdConsumeProjectBlock(facts));
        blocks.add(rdConsumeDetailBlock(facts));
        return blocks;
    }

    private static PvaReportService.ReportBlock rdConsumeProjectBlock(Facts facts) {
        Map<String, Map<String, Object>> grouped = new LinkedHashMap<String, Map<String, Object>>();
        for (Map<String, Object> src : facts.consume) {
            if (shouldExcludeConsumeRow(src) || !isDetailPivotRow(src)) {
                continue;
            }
            String project = rdProjectName(src);
            if (project.isEmpty()) {
                continue;
            }
            int month = parsePeriodMonth(src.get("PeriodMonth"));
            if (month < 1) {
                continue;
            }
            Map<String, Object> row = grouped.get(project);
            if (row == null) {
                row = new LinkedHashMap<String, Object>();
                row.put("项目描述（维护）", project);
                row.put("维护项目号", PvaProjectText.stripObProjectNoSuffix(text(src.get("MaintProjectNo"))));
                grouped.put(project, row);
            }
            String monthKey = month + "月";
            row.put(monthKey, nvl(num(row.get(monthKey))).add(rdAmt(src)));
            row.put("合计", nvl(num(row.get("合计"))).add(rdAmt(src)));
        }
        List<String> columns = new ArrayList<String>(Arrays.asList("项目描述（维护）", "维护项目号"));
        for (int i = 1; i <= 12; i++) {
            columns.add(i + "月");
        }
        columns.add("合计");
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>(grouped.values());
        for (Map<String, Object> row : rows) {
            compactZeros(row);
        }
        return block("透视汇总-分项目", Collections.<String>emptyList(), columns, rows);
    }

    private static PvaReportService.ReportBlock rdConsumeDetailBlock(Facts facts) {
        Map<String, Map<String, Object>> grouped = new LinkedHashMap<String, Map<String, Object>>();
        for (Map<String, Object> src : facts.consume) {
            if (shouldExcludeConsumeRow(src) || !isDetailPivotRow(src)) {
                continue;
            }
            String project = rdProjectName(src);
            int month = parsePeriodMonth(src.get("PeriodMonth"));
            if (project.isEmpty() || month < 1) {
                continue;
            }
            String maintNo = PvaProjectText.stripObProjectNoSuffix(text(src.get("MaintProjectNo")));
            String mapKey = month + "\u0001" + project + "\u0001" + maintNo;
            Map<String, Object> row = grouped.get(mapKey);
            if (row == null) {
                row = new LinkedHashMap<String, Object>();
                row.put("期间", Integer.valueOf(month));
                row.put("项目描述（维护）", project);
                row.put("维护项目号", maintNo);
                grouped.put(mapKey, row);
            }
            String feeCol = detailPivotFeeColumn(text(src.get("FeeType3")), text(src.get("FeeTypeDetail")));
            if (!feeCol.isEmpty()) {
                row.put(feeCol, nvl(num(row.get(feeCol))).add(rdAmt(src)));
            }
            row.put("总计", nvl(num(row.get("总计"))).add(rdAmt(src)));
        }
        List<String> columns = new ArrayList<String>(Arrays.asList("期间", "项目描述（维护）", "维护项目号"));
        columns.addAll(Arrays.asList(RD_DETAIL_FEE_COLS));
        columns.add("总计");
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>(grouped.values());
        for (Map<String, Object> row : rows) {
            compactZeros(row);
        }
        return block("透视汇总-明细", Arrays.asList("期间", "项目描述（维护）"), columns, rows);
    }

    private static List<PvaReportService.ReportBlock> inventoryPivots(Facts facts) {
        List<PvaReportService.ReportBlock> blocks = new ArrayList<PvaReportService.ReportBlock>();
        blocks.add(block("库存价值", Arrays.asList("项目组"),
                Arrays.asList("项目", "原材料", "半成品", "成品", "总计", "状态", "是否转产"),
                stockValueCrosstab(facts)));
        blocks.add(block("项目消耗", Arrays.asList("项目组", "物料分类", "处理建议"),
                Arrays.asList("项目", "项目号", "无法消耗", "正常消耗", "缓慢消耗", "总计"),
                consumeCrosstab(facts)));
        blocks.add(aggregate("料号分布", Arrays.asList("项目组", "物料分类"),
                Arrays.asList("物料号"), matchedInventory(facts.inventory),
                new String[]{"价值-本月", "AmtWithin180Days", "Amt181To360Days", "Amt361To540Days", "AmtOver541Days"},
                new String[]{"价值-本月", "180天内金额", "181-360天金额", "361-540天金额", "541天以上金额"}));
        blocks.add(aggregate("品类分布", Arrays.asList("项目组", "物料分类", "处理建议"),
                Arrays.asList("品类"), matchedInventory(facts.inventory),
                new String[]{"价值-本月"}, new String[]{"库存总价值"}));
        blocks.add(aggregate("物料组品类", Arrays.asList("项目组", "物料分类", "处理建议"),
                Arrays.asList("品类", "物料组描述"), matchedInventory(facts.inventory),
                new String[]{"价值-本月"}, new String[]{"库存总价值"}));
        blocks.add(aggregate("项目组汇总", Collections.<String>emptyList(),
                Arrays.asList("项目组"), matchedInventory(facts.inventory),
                new String[]{"价值-本月"}, new String[]{"库存总价值"}));
        return blocks;
    }

    private static List<PvaReportService.ReportBlock> opoPivots(Facts facts) {
        // 与 OPO 明细 / 分类汇总分项目一致，保留全部行
        List<Map<String, Object>> opo = facts.opo == null
                ? Collections.<Map<String, Object>>emptyList() : facts.opo;
        List<PvaReportService.ReportBlock> blocks = new ArrayList<PvaReportService.ReportBlock>();
        blocks.add(aggregate("OPO价值", Arrays.asList("物料分类"),
                Arrays.asList("项目", "状态", "是否转产"), opo,
                new String[]{"价值-本月"}, new String[]{"价值-本月"}));
        blocks.add(aggregate("价值对比", Arrays.asList("项目组"),
                Arrays.asList("项目"), opo,
                new String[]{"价值-本月"}, new String[]{"价值-本月"}));
        blocks.add(aggregate("料号分布", Arrays.asList("项目组"),
                Arrays.asList("物料号"), opo,
                new String[]{"价值-本月", "OpenQty"}, new String[]{"价值-本月", "未清数量"}));
        blocks.add(aggregate("品类分布", Arrays.asList("项目组"),
                Arrays.asList("品类"), opo,
                new String[]{"价值-本月"}, new String[]{"价值-本月"}));
        blocks.add(aggregate("项目组汇总", Collections.<String>emptyList(),
                Arrays.asList("项目组"), opo,
                new String[]{"价值-本月"}, new String[]{"价值-本月"}));
        blocks.add(aggregate("品类物料组", Arrays.asList("项目组"),
                Arrays.asList("品类", "物料组描述"), opo,
                new String[]{"价值-本月"}, new String[]{"价值-本月"}));
        return blocks;
    }

    private static List<PvaReportService.ReportBlock> wipPivots(Facts facts) {
        List<PvaReportService.ReportBlock> blocks = new ArrayList<PvaReportService.ReportBlock>();
        blocks.add(aggregate("WIP价值", Arrays.asList("产品组", "工单归类", "项目组"),
                Arrays.asList("项目名称"), facts.wip,
                new String[]{"本周WIP总金额"}, new String[]{"本周WIP总金额"}));
        blocks.add(aggregate("价值对比", Arrays.asList("项目组"),
                Arrays.asList("工单类型", "项目名称"), facts.wip,
                new String[]{"上周WIP总金额", "本周WIP总金额", "差异"},
                new String[]{"上周WIP总金额", "本周WIP总金额", "差异"}));
        return blocks;
    }

    private static List<Map<String, Object>> matchedInventory(List<Map<String, Object>> inventory) {
        List<Map<String, Object>> kept = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> row : inventory) {
            if (!isUnmatchedInventoryLine(row)) {
                kept.add(row);
            }
        }
        return kept;
    }

    private static List<Map<String, Object>> stockValueCrosstab(Facts facts) {
        Map<String, Map<String, String>> projectByKey = indexProjects(facts.projects);
        Map<String, Map<String, BigDecimal>> stockByProject = new LinkedHashMap<String, Map<String, BigDecimal>>();
        allocateInventoryShares(facts.inventory, facts.versionNo, projectByKey, stockByProject, null);
        Map<String, Map<String, Object>> byProject = new LinkedHashMap<String, Map<String, Object>>();
        for (Map.Entry<String, Map<String, BigDecimal>> entry : stockByProject.entrySet()) {
            String name = entry.getKey();
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("项目", name);
            row.put("原材料", nvl(entry.getValue().get("原材料")));
            row.put("半成品", nvl(entry.getValue().get("半成品")));
            row.put("成品", nvl(entry.getValue().get("成品")));
            byProject.put(name, row);
        }
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>(byProject.values());
        for (Map<String, Object> row : rows) {
            putAmt(row, "总计", num(row.get("原材料")).add(num(row.get("半成品"))).add(num(row.get("成品"))));
            compactZeros(row);
        }
        return rows;
    }

    private static List<Map<String, Object>> consumeCrosstab(Facts facts) {
        Map<String, Map<String, Object>> byProject = new LinkedHashMap<String, Map<String, Object>>();
        for (Map<String, Object> src : facts.inventory) {
            String project = text(src.get("项目"));
            if (project.isEmpty()) {
                continue;
            }
            Map<String, Object> row = byProject.get(project);
            if (row == null) {
                row = new LinkedHashMap<String, Object>();
                row.put("项目组", src.get("项目组"));
                row.put("物料分类", src.get("物料分类"));
                row.put("处理建议", src.get("处理建议"));
                row.put("项目", project);
                row.put("项目号", src.get("项目号"));
                row.put("无法消耗", BigDecimal.ZERO);
                row.put("正常消耗", BigDecimal.ZERO);
                row.put("缓慢消耗", BigDecimal.ZERO);
                row.put("总计", BigDecimal.ZERO);
                byProject.put(project, row);
            }
            BigDecimal amt = num(src.get("价值-本月"));
            row.put("总计", num(row.get("总计")).add(amt));
            String rule = normalizeConsume(text(src.get("消耗规则")));
            if (!rule.isEmpty()) {
                row.put(rule, num(row.get(rule)).add(amt));
            }
        }
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>(byProject.values());
        for (Map<String, Object> row : rows) {
            compactZeros(row);
        }
        return rows;
    }

    private static PvaReportService.ReportBlock aggregate(String name, List<String> filters,
                                                          List<String> rowFields,
                                                          List<Map<String, Object>> source,
                                                          String[] valueKeys, String[] valueNames) {
        Map<String, Map<String, Object>> grouped = new LinkedHashMap<String, Map<String, Object>>();
        for (Map<String, Object> src : source) {
            StringBuilder key = new StringBuilder();
            for (String field : filters) {
                key.append(text(src.get(field))).append('\u0001');
            }
            for (String field : rowFields) {
                key.append(text(src.get(field))).append('\u0001');
            }
            String mapKey = key.toString();
            Map<String, Object> row = grouped.get(mapKey);
            if (row == null) {
                row = new LinkedHashMap<String, Object>();
                for (String field : filters) {
                    row.put(field, src.get(field));
                }
                for (String field : rowFields) {
                    row.put(field, src.get(field));
                }
                for (String valueName : valueNames) {
                    row.put(valueName, BigDecimal.ZERO);
                }
                grouped.put(mapKey, row);
            }
            for (int i = 0; i < valueKeys.length; i++) {
                row.put(valueNames[i], num(row.get(valueNames[i])).add(num(src.get(valueKeys[i]))));
            }
        }
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>(grouped.values());
        for (Map<String, Object> row : rows) {
            compactZeros(row);
        }
        List<String> columns = new ArrayList<String>(rowFields);
        for (String valueName : valueNames) {
            if (!columns.contains(valueName)) {
                columns.add(valueName);
            }
        }
        return block(name, filters, columns, rows);
    }

    private static PvaReportService.ReportBlock block(String name, List<String> filters,
                                                      List<String> columns, List<Map<String, Object>> rows) {
        return new PvaReportService.ReportBlock(name, filters, columns, "", "", rows);
    }

    private static List<String> buildClassColumns() {
        List<String> cols = new ArrayList<String>(Arrays.asList(
                "项目2-合并", "项目清单", "产品组", "PM", "PDM", "项目号", "转产状态", "物耗预算 Y26",
                "价值合计 （库存+OPO+WIP）", "库存总价值", "原材料库存价值", "半成品库存价值", "成品库存价值",
                "库存 无法消耗", "库存 缓慢消耗", "库存 正常消耗", "WIP价值", "OPO价值",
                "物耗-合计 1月~6月"));
        cols.addAll(Arrays.asList(MONTHS));
        cols.addAll(Arrays.asList("物耗- 说明", "预算使用率", "MC",
                "生产交付类（EO/CR/CO/RO）",
                "实验类（实验工单/快速验证/超快验证/一次性辅助料）",
                "专项类-合计", "DPA/PVT领料", "ECX 报废", "MFG charge", "WaferQual",
                "分/盘/开/搭/取/样品/外/外", "辅耗材", "胶水", "二供领料（器件中心二供）", "暂估待产出",
                "生产损耗", "实验类-调整", "TLL", "较验2-TLL",
                "25年12月末研发产出暂估差异", "生产类-待入库", "生产类-发料", "SAP工单-发料", "实验类-发料"));
        return cols;
    }

    private static List<String> buildAnalysisColumns() {
        List<String> cols = new ArrayList<String>(Arrays.asList(
                "产品组", "转产状态", "项目清单", "项目号", "MC", "PM", "PDM", "预算使用率", "2026预算",
                "物耗财务-合计"));
        cols.addAll(Arrays.asList(MONTHS));
        cols.addAll(Arrays.asList(
                "生产交付类（EO/CR/CO/RO）",
                "费用类-合计",
                "实验类（实验工单/快速验证/超快验证/一次性辅助料）", "DPA/PVT领料", "ECX 报废",
                "MFG charge", "WaferQual", "分/盘/开/搭/取/样品/外/外", "辅耗材", "胶水",
                "二供领料（器件中心二供）",
                "物耗内部-合计",
                "账面值 生产类-待入库", "生产类-发料值", "实验类-发料值", "生产类-暂估损失",
                "生产类-发料", "SAP工单-发料",
                "价值合计 （库存+OPO+WIP）", "库存总价值",
                "原材料库存价值", "半成品库存价值", "成品库存价值",
                "库存 无法消耗", "库存 缓慢消耗", "库存 正常消耗",
                "WIP价值", "OPO价值"));
        return cols;
    }

    private static Map<String, Map<String, String>> indexProjects(List<Map<String, Object>> projects) {
        Map<String, Map<String, String>> result = new HashMap<String, Map<String, String>>();
        for (Map<String, Object> row : projects) {
            Map<String, String> info = new HashMap<String, String>();
            info.put("merged", text(row.get("ProjectNameMerged")));
            info.put("name", text(row.get("ProjectName")));
            info.put("pm", text(row.get("Pm2")));
            info.put("pdm", firstNonEmpty(text(row.get("Pdm2")), text(row.get("Pdm"))));
            info.put("mc", text(row.get("Mc")));
            info.put("projectNo", text(row.get("ProjectNo")));
            info.put("transferStatus", text(row.get("TransferStatus")));
            info.put("group", text(row.get("ProductGroup4")));
            String code = text(row.get("ProjectCode")).trim();
            String name = text(row.get("ProjectName")).trim();
            String merged = text(row.get("ProjectNameMerged")).trim();
            String projectNo = text(row.get("ProjectNo")).trim();
            String alias = text(row.get("ProjectAlias")).trim();
            putProjectKey(result, code, info);
            putProjectKey(result, name, info);
            putProjectKey(result, merged, info);
            putProjectKey(result, projectNo, info);
            putProjectKey(result, alias, info);
            String baseNo = PvaProjectText.stripObProjectNoSuffix(projectNo);
            if (!baseNo.isEmpty() && !baseNo.equalsIgnoreCase(projectNo)) {
                if (PvaProjectText.hasObProjectNoSuffix(projectNo)) {
                    putProjectKeyIfAbsent(result, baseNo, info);
                } else {
                    putProjectKey(result, baseNo, info);
                }
            }
            String baseCode = PvaProjectText.stripObProjectNoSuffix(code);
            if (!baseCode.isEmpty() && !baseCode.equalsIgnoreCase(code)) {
                if (PvaProjectText.hasObProjectNoSuffix(code)) {
                    putProjectKeyIfAbsent(result, baseCode, info);
                } else {
                    putProjectKey(result, baseCode, info);
                }
            }
        }
        return result;
    }

    private static void putProjectKeyIfAbsent(Map<String, Map<String, String>> index, String key,
                                              Map<String, String> info) {
        if (key == null || key.isEmpty() || "NA".equalsIgnoreCase(key.trim())) {
            return;
        }
        index.putIfAbsent(key, info);
    }

    private static void putProjectKey(Map<String, Map<String, String>> index, String key,
                                      Map<String, String> info) {
        if (key == null || key.isEmpty() || "NA".equalsIgnoreCase(key.trim())) {
            return;
        }
        index.putIfAbsent(key, info);
    }

    private static Map<String, String> findProject(Map<String, Map<String, String>> index, String name) {
        if (name == null) {
            return Collections.<String, String>emptyMap();
        }
        String want = name.trim();
        if (want.isEmpty()) {
            return Collections.<String, String>emptyMap();
        }
        Map<String, String> found = index.get(want);
        if (found != null) {
            return found;
        }
        for (Map.Entry<String, Map<String, String>> entry : index.entrySet()) {
            if (entry.getKey() != null && want.equalsIgnoreCase(entry.getKey().trim())) {
                return entry.getValue();
            }
        }
        String base = PvaProjectText.stripObProjectNoSuffix(want);
        if (!base.isEmpty() && !base.equalsIgnoreCase(want)) {
            found = index.get(base);
            if (found != null) {
                return found;
            }
            for (Map.Entry<String, Map<String, String>> entry : index.entrySet()) {
                if (entry.getKey() != null && base.equalsIgnoreCase(entry.getKey().trim())) {
                    return entry.getValue();
                }
            }
        }
        return Collections.<String, String>emptyMap();
    }

    private static String canonicalName(String name, Map<String, Map<String, String>> projectByKey) {
        Map<String, String> project = findProject(projectByKey, name);
        String pname = text(project.get("name"));
        if (!pname.isEmpty()) {
            return pname;
        }
        String merged = text(project.get("merged"));
        if (!merged.isEmpty()) {
            return merged;
        }
        String no = text(project.get("projectNo"));
        if (!no.isEmpty()) {
            return no;
        }
        return name == null ? "" : name.trim();
    }

    private static boolean versionMatches(Map<String, Object> row, String versionNo) {
        if (versionNo == null || versionNo.trim().isEmpty()) {
            return true;
        }
        String rowVersion = text(row.get("VersionNo"));
        if (rowVersion.isEmpty()) {
            return true;
        }
        return versionNo.trim().equals(rowVersion.trim());
    }

    /** 库存按行上已落库的项目号整行归到该项目，不再按工厂/库位一对一拆分。 */
    private static void allocateInventoryShares(List<Map<String, Object>> inventory, String versionNo,
                                                Map<String, Map<String, String>> projectByKey,
                                                Map<String, Map<String, BigDecimal>> stockByProject,
                                                Map<String, Map<String, BigDecimal>> consumeByProject) {
        for (Map<String, Object> row : inventory) {
            if (!versionMatches(row, versionNo)) {
                continue;
            }
            addLineToProjects(row, Collections.singletonList(rowProjectKey(row, projectByKey)),
                    stockByProject, consumeByProject);
        }
    }

    private static String rowProjectKey(Map<String, Object> row, Map<String, Map<String, String>> projectByKey) {
        String no = PvaProjectText.stripObProjectNoSuffix(
                firstNonEmpty(text(row.get("ProjectNo")), text(row.get("项目号"))));
        String name = firstNonEmpty(text(row.get("ProjectName")), text(row.get("项目")));
        if (no.isEmpty() && name.startsWith("[")) {
            int end = name.indexOf(']');
            if (end > 1) {
                no = name.substring(1, end).trim();
                name = name.substring(end + 1).trim();
            }
        }
        String official = officialName(firstNonEmpty(no, name), projectByKey);
        if (!official.isEmpty() && !"NA".equalsIgnoreCase(official) && !"未匹配".equals(official)) {
            return official;
        }
        return "未匹配";
    }

    /** 一侧有项目却没有库存、另一侧有多余行时，挪一行过去，保证一对一。 */
    private static void rebalanceRegionLines(List<Map<String, Object>> chinaLines,
                                             List<Map<String, Object>> thaiLines,
                                             List<String> china, List<String> thai) {
        while (!thai.isEmpty() && thaiLines.isEmpty() && chinaLines.size() > china.size()) {
            thaiLines.add(chinaLines.remove(chinaLines.size() - 1));
        }
        while (!china.isEmpty() && chinaLines.isEmpty() && thaiLines.size() > thai.size()) {
            chinaLines.add(thaiLines.remove(thaiLines.size() - 1));
        }
    }

    /**
     * 行数=项目数：整行一对一。行数更多：同库位第二笔起轮询，单库位给第一个项目。
     */
    private static void assignLinesToGroup(List<Map<String, Object>> lines, List<String> projects,
                                           Map<String, Map<String, BigDecimal>> stockByProject,
                                           Map<String, Map<String, BigDecimal>> consumeByProject) {
        if (lines == null || lines.isEmpty() || projects == null || projects.isEmpty()) {
            return;
        }
        sortStockLines(lines);
        int n = projects.size();
        if (n == 1 || lines.size() < n) {
            for (Map<String, Object> line : lines) {
                addLineToProjects(line, projects, stockByProject, consumeByProject);
            }
            return;
        }
        if (lines.size() == n) {
            for (int i = 0; i < lines.size(); i++) {
                addLineToProjects(lines.get(i), Collections.singletonList(projects.get(i)),
                        stockByProject, consumeByProject);
            }
            return;
        }
        Map<String, List<Map<String, Object>>> byWarehouse = new LinkedHashMap<String, List<Map<String, Object>>>();
        for (Map<String, Object> line : lines) {
            String warehouse = warehouseKey(line);
            List<Map<String, Object>> group = byWarehouse.get(warehouse);
            if (group == null) {
                group = new ArrayList<Map<String, Object>>();
                byWarehouse.put(warehouse, group);
            }
            group.add(line);
        }
        for (List<Map<String, Object>> group : byWarehouse.values()) {
            Collections.sort(group, plantThenAmount());
            if (group.size() == 1) {
                addLineToProjects(group.get(0), Collections.singletonList(projects.get(0)),
                        stockByProject, consumeByProject);
                continue;
            }
            for (int i = 0; i < group.size(); i++) {
                addLineToProjects(group.get(i), Collections.singletonList(projects.get(i % n)),
                        stockByProject, consumeByProject);
            }
        }
    }

    private static Comparator<Map<String, Object>> plantThenAmount() {
        return new Comparator<Map<String, Object>>() {
            public int compare(Map<String, Object> a, Map<String, Object> b) {
                int plant = plantCode(a.get("Plant")).compareTo(plantCode(b.get("Plant")));
                if (plant != 0) {
                    return plant;
                }
                return num(a.get("价值-本月")).compareTo(num(b.get("价值-本月")));
            }
        };
    }

    private static void sortProjects(List<String> projects, Map<String, Map<String, String>> projectByKey) {
        Collections.sort(projects, new Comparator<String>() {
            public int compare(String a, String b) {
                String na = text(findProject(projectByKey, a).get("projectNo"));
                String nb = text(findProject(projectByKey, b).get("projectNo"));
                if (na.isEmpty()) {
                    na = text(a);
                }
                if (nb.isEmpty()) {
                    nb = text(b);
                }
                int byNo = na.compareToIgnoreCase(nb);
                return byNo != 0 ? byNo : text(a).compareToIgnoreCase(text(b));
            }
        });
    }

    private static void sortStockLines(List<Map<String, Object>> lines) {
        Collections.sort(lines, new Comparator<Map<String, Object>>() {
            public int compare(Map<String, Object> a, Map<String, Object> b) {
                int plant = plantCode(a.get("Plant")).compareTo(plantCode(b.get("Plant")));
                if (plant != 0) {
                    return plant;
                }
                int loc = warehouseKey(a).compareTo(warehouseKey(b));
                if (loc != 0) {
                    return loc;
                }
                return num(b.get("价值-本月")).compareTo(num(a.get("价值-本月")));
            }
        });
    }

    private static void addLineToProjects(Map<String, Object> line, List<String> projects,
                                          Map<String, Map<String, BigDecimal>> stockByProject,
                                          Map<String, Map<String, BigDecimal>> consumeByProject) {
        if (projects == null || projects.isEmpty()) {
            return;
        }
        BigDecimal share = splitAmount(num(line.get("价值-本月")), projects.size());
        String kind = stockKind(line);
        String consume = normalizeConsume(text(line.get("消耗规则")));
        for (String project : projects) {
            add(stockByProject, project, kind, share);
            // 与库存明细/导出 Excel 一致：按「消耗规则」汇总全部物料分类（含半成品/成品），不限原材料
            if (consumeByProject != null && !consume.isEmpty()) {
                add(consumeByProject, project, consume, share);
            }
        }
    }

    private static boolean isThaiPlant(Object plant) {
        return "5000".equals(plantCode(plant));
    }

    private static String warehouseKey(Map<String, Object> line) {
        String warehouse = text(line.get("StorageLocation"));
        if (warehouse.isEmpty()) {
            warehouse = text(line.get("库位"));
        }
        return plantCode(warehouse);
    }

    private static String plantCode(Object plant) {
        String raw = text(plant);
        if (raw.isEmpty()) {
            return "";
        }
        int dot = raw.indexOf('.');
        if (dot > 0) {
            raw = raw.substring(0, dot);
        }
        return raw;
    }

    private static boolean isThailandDc(String projectKey, Map<String, Map<String, String>> projectByKey) {
        Map<String, String> project = findProject(projectByKey, projectKey);
        String name = (text(project.get("name")) + " " + (projectKey == null ? "" : projectKey)).toUpperCase();
        if (name.contains("-TH") || name.contains("泰国")) {
            return true;
        }
        String no = text(project.get("projectNo"));
        if (no.isEmpty()) {
            no = projectKey == null ? "" : projectKey.trim();
        }
        return no.length() >= 2 && (no.charAt(0) == 'L' || no.charAt(0) == 'l');
    }

    private static List<String> uniqueOfficialProjects(List<String> keys,
                                                       Map<String, Map<String, String>> projectByKey) {
        LinkedHashSet<String> out = new LinkedHashSet<String>();
        for (String key : keys) {
            String name = officialName(key, projectByKey);
            if (!name.isEmpty() && !"NA".equalsIgnoreCase(name)) {
                out.add(name);
            }
        }
        return new ArrayList<String>(out);
    }

    /** 同一采购订单+行项目只保留较新年月，避免多 sheet 快照把 OPO 价值加两遍。 */
    private static List<Map<String, Object>> uniqueOpoRows(List<Map<String, Object>> rows) {
        if (rows == null || rows.size() < 2) {
            return rows;
        }
        Map<String, Map<String, Object>> kept = new LinkedHashMap<String, Map<String, Object>>();
        for (Map<String, Object> row : rows) {
            String key = opoLineKey(row);
            Map<String, Object> old = kept.get(key);
            if (old == null || opoRowNewer(row, old)) {
                kept.put(key, row);
            }
        }
        return new ArrayList<Map<String, Object>>(kept.values());
    }

    private static String opoLineKey(Map<String, Object> row) {
        String po = text(row.get("PurchaseOrder"));
        if (po.isEmpty()) {
            po = text(row.get("采购订单"));
        }
        String item = text(row.get("ItemNo"));
        if (item.isEmpty()) {
            item = text(row.get("行项目号"));
        }
        String mat = text(row.get("MaterialNo"));
        if (mat.isEmpty()) {
            mat = text(row.get("物料号"));
        }
        if (po.isEmpty() && item.isEmpty() && mat.isEmpty()) {
            return "row-" + System.identityHashCode(row);
        }
        return po + "\u0001" + item + "\u0001" + mat;
    }

    private static boolean opoRowNewer(Map<String, Object> row, Map<String, Object> old) {
        return opoYearMonth(row) >= opoYearMonth(old);
    }

    private static int opoYearMonth(Map<String, Object> row) {
        int year = (int) num(row.get("Year")).intValue();
        if (year == 0) {
            year = (int) num(row.get("年")).intValue();
        }
        String month = text(row.get("Month"));
        if (month.isEmpty()) {
            month = text(row.get("月"));
        }
        month = month.replace(".0", "").trim();
        int m = 0;
        try {
            if (!month.isEmpty()) {
                m = Integer.parseInt(month);
            }
        } catch (NumberFormatException ignored) {
            m = 0;
        }
        return year * 100 + m;
    }

    private static String normalizeConsume(String rule) {
        if ("无法消耗".equals(rule) || "缓慢消耗".equals(rule) || "正常消耗".equals(rule)) {
            return rule;
        }
        return "";
    }

    private static BigDecimal splitAmount(BigDecimal amt, int n) {
        if (n <= 1) {
            return nvl(amt);
        }
        return nvl(amt).divide(BigDecimal.valueOf(n), 6, BigDecimal.ROUND_HALF_UP);
    }

    private static String partKey(Map<String, Object> row) {
        String part = text(row.get("物料号"));
        if (part.isEmpty()) {
            part = text(row.get("MaterialNo"));
        }
        return part.replace(" ", "").replace("\u00A0", "");
    }

    /** 只认物料号项目表写进「匹配项目号」的项目，库存/OPO 在 enrich 时已分开。 */
    private static List<String> mappedProjectNos(Map<String, Object> row) {
        LinkedHashSet<String> keys = new LinkedHashSet<String>();
        String mapped = text(row.get("匹配项目号"));
        if (mapped.isEmpty()) {
            return new ArrayList<String>(keys);
        }
        String[] parts = mapped.split(",");
        for (int i = 0; i < parts.length; i++) {
            String key = parts[i].trim();
            if (!key.isEmpty() && !"NA".equalsIgnoreCase(key)) {
                keys.add(key);
            }
        }
        return new ArrayList<String>(keys);
    }

    private static List<String> stockMatchKeys(Map<String, Object> row) {
        return mappedProjectNos(row);
    }

    private static String officialName(String name, Map<String, Map<String, String>> projectByKey) {
        if (name == null) {
            return "";
        }
        String want = name.trim();
        if (want.isEmpty() || "NA".equalsIgnoreCase(want)) {
            return "";
        }
        Map<String, String> found = projectByKey.get(want);
        String pname = text(found == null ? null : found.get("name"));
        return pname.isEmpty() ? want : pname;
    }

    private static Map<String, BigDecimal> remapSumOfficial(Map<String, BigDecimal> source,
                                                            Map<String, Map<String, String>> projectByKey) {
        Map<String, BigDecimal> result = new LinkedHashMap<String, BigDecimal>();
        for (Map.Entry<String, BigDecimal> entry : source.entrySet()) {
            String raw = entry.getKey();
            String key = officialName(raw, projectByKey);
            if (key.isEmpty()) {
                if (raw != null && "NA".equalsIgnoreCase(raw.trim())) {
                    result.put("NA", nvl(result.get("NA")).add(nvl(entry.getValue())));
                }
                continue;
            }
            result.put(key, nvl(result.get(key)).add(nvl(entry.getValue())));
        }
        return result;
    }

    private static Map<String, Map<String, BigDecimal>> remapNestedOfficial(
            Map<String, Map<String, BigDecimal>> source,
            Map<String, Map<String, String>> projectByKey) {
        Map<String, Map<String, BigDecimal>> result = new LinkedHashMap<String, Map<String, BigDecimal>>();
        for (Map.Entry<String, Map<String, BigDecimal>> entry : source.entrySet()) {
            String raw = entry.getKey();
            String key = officialName(raw, projectByKey);
            if (key.isEmpty() && raw != null && "NA".equalsIgnoreCase(raw.trim())) {
                key = "NA";
            }
            if (key.isEmpty() || entry.getValue() == null) {
                continue;
            }
            Map<String, BigDecimal> inner = result.get(key);
            if (inner == null) {
                inner = new HashMap<String, BigDecimal>();
                result.put(key, inner);
            }
            for (Map.Entry<String, BigDecimal> dim : entry.getValue().entrySet()) {
                inner.put(dim.getKey(), nvl(inner.get(dim.getKey())).add(nvl(dim.getValue())));
            }
        }
        return result;
    }

    private static Map<String, BigDecimal> lookupNested(Map<String, Map<String, BigDecimal>> map,
                                                        String name, Map<String, String> project) {
        Map<String, BigDecimal> found = getNested(map, project == null ? null : project.get("projectNo"));
        if (found != null) {
            return found;
        }
        found = getNested(map, name);
        if (found != null) {
            return found;
        }
        return getNested(map, project == null ? null : project.get("name"));
    }

    private static Map<String, BigDecimal> getNested(Map<String, Map<String, BigDecimal>> map, String key) {
        if (map == null || key == null || key.trim().isEmpty()) {
            return null;
        }
        return map.get(key.trim());
    }

    private static BigDecimal lookupAmt(Map<String, BigDecimal> map, String name, Map<String, String> project) {
        BigDecimal amt = getAmt(map, project == null ? null : project.get("projectNo"));
        if (amt.compareTo(BigDecimal.ZERO) != 0) {
            return amt;
        }
        amt = getAmt(map, name);
        if (amt.compareTo(BigDecimal.ZERO) != 0) {
            return amt;
        }
        return getAmt(map, project == null ? null : project.get("name"));
    }

    private static BigDecimal getAmt(Map<String, BigDecimal> map, String key) {
        if (map == null || key == null || key.trim().isEmpty()) {
            return BigDecimal.ZERO;
        }
        return nvl(map.get(key.trim()));
    }

    /** 与 OPO 明细同源：逐行「价值-本月」按项目清单归集，不去重丢行。 */
    private static Map<String, BigDecimal> sumOpoByProject(List<Map<String, Object>> opo, String versionNo,
                                                           Map<String, Map<String, String>> projectByKey) {
        Map<String, BigDecimal> opoByProject = new LinkedHashMap<String, BigDecimal>();
        if (opo == null) {
            return opoByProject;
        }
        for (Map<String, Object> row : opo) {
            if (!versionMatches(row, versionNo)) {
                continue;
            }
            String project = rowProjectKey(row, projectByKey);
            opoByProject.put(project, nvl(opoByProject.get(project)).add(num(row.get("价值-本月"))));
        }
        return opoByProject;
    }

    private static BigDecimal lookupOpoAmt(Map<String, BigDecimal> opoByProject, String name,
                                           Map<String, String> project) {
        BigDecimal amt = getAmt(opoByProject, name);
        if (amt.compareTo(BigDecimal.ZERO) != 0) {
            return amt;
        }
        if (project == null) {
            return BigDecimal.ZERO;
        }
        amt = getAmt(opoByProject, project.get("name"));
        if (amt.compareTo(BigDecimal.ZERO) != 0) {
            return amt;
        }
        return getAmt(opoByProject, project.get("merged"));
    }

    /** WIP 按项目号加总本周 WIP 总金额，不按项目名合并。 */
    private static Map<String, BigDecimal> sumWipByProjectNo(List<Map<String, Object>> wip, String versionNo,
                                                             Map<String, Map<String, String>> projectByKey) {
        Map<String, BigDecimal> result = new LinkedHashMap<String, BigDecimal>();
        if (wip == null) {
            return result;
        }
        for (Map<String, Object> row : wip) {
            if (!versionMatches(row, versionNo)) {
                continue;
            }
            String code = PvaProjectText.stripObProjectNoSuffix(text(row.get("ProjectCode")));
            if (code.isEmpty()) {
                code = PvaProjectText.stripObProjectNoSuffix(text(row.get("项目代码")));
            }
            if (code.isEmpty()) {
                code = PvaProjectText.stripObProjectNoSuffix(text(row.get("项目号")));
            }
            if (code.isEmpty() || "NA".equalsIgnoreCase(code)) {
                continue;
            }
            Map<String, String> project = findProject(projectByKey, code);
            String projectNo = PvaProjectText.stripObProjectNoSuffix(text(project.get("projectNo")));
            if (projectNo.isEmpty()) {
                projectNo = code;
            }
            BigDecimal amt = num(row.get("WipTotalAmt"));
            if (amt.compareTo(BigDecimal.ZERO) == 0) {
                amt = num(row.get("WIP总金额"));
            }
            if (amt.compareTo(BigDecimal.ZERO) == 0) {
                amt = num(row.get("本周WIP总金额"));
            }
            result.put(projectNo, nvl(result.get(projectNo)).add(amt));
        }
        return result;
    }

    private static Map<String, BigDecimal> sumByFirst(List<Map<String, Object>> rows,
                                                      String[] keyFields, String[] valueFields) {
        Map<String, BigDecimal> result = new HashMap<String, BigDecimal>();
        if (rows == null) {
            return result;
        }
        for (Map<String, Object> row : rows) {
            String key = "";
            for (String field : keyFields) {
                key = text(row.get(field));
                if (!key.isEmpty() && !"NA".equalsIgnoreCase(key)) {
                    break;
                }
            }
            if (key.isEmpty() || "NA".equalsIgnoreCase(key)) {
                continue;
            }
            BigDecimal amt = BigDecimal.ZERO;
            for (String field : valueFields) {
                amt = num(row.get(field));
                if (amt.compareTo(BigDecimal.ZERO) != 0) {
                    break;
                }
            }
            result.put(key, nvl(result.get(key)).add(amt));
        }
        return result;
    }

    private static void addCanonicalNames(Set<String> names, List<Map<String, Object>> projects,
                                          Map<String, Map<String, String>> projectByKey) {
        if (projects == null) {
            return;
        }
        for (Map<String, Object> row : projects) {
            String raw = firstNonEmpty(text(row.get("ProjectName")),
                    firstNonEmpty(text(row.get("ProjectNameMerged")), text(row.get("ProjectCode"))));
            String canon = canonicalName(raw, projectByKey);
            if (!canon.isEmpty() && !"NA".equalsIgnoreCase(canon)) {
                names.add(canon);
            }
        }
    }

    private static void removePlaceholderProjectNames(Set<String> names) {
        for (Iterator<String> iterator = names.iterator(); iterator.hasNext();) {
            String name = iterator.next();
            if (name.contains("汇总") || name.contains("以上") || name.contains("以下")) {
                iterator.remove();
            }
        }
    }

    private static Map<String, BigDecimal> remapSum(Map<String, BigDecimal> source,
                                                    Map<String, Map<String, String>> projectByKey) {
        Map<String, BigDecimal> result = new LinkedHashMap<String, BigDecimal>();
        for (Map.Entry<String, BigDecimal> entry : source.entrySet()) {
            String key = canonicalName(entry.getKey(), projectByKey);
            if (key.isEmpty()) {
                continue;
            }
            result.put(key, nvl(result.get(key)).add(nvl(entry.getValue())));
        }
        return result;
    }

    private static Map<String, Map<String, BigDecimal>> remapNested(
            Map<String, Map<String, BigDecimal>> source,
            Map<String, Map<String, String>> projectByKey) {
        Map<String, Map<String, BigDecimal>> result = new LinkedHashMap<String, Map<String, BigDecimal>>();
        for (Map.Entry<String, Map<String, BigDecimal>> entry : source.entrySet()) {
            String key = canonicalName(entry.getKey(), projectByKey);
            if (key.isEmpty() || entry.getValue() == null) {
                continue;
            }
            Map<String, BigDecimal> inner = result.get(key);
            if (inner == null) {
                inner = new HashMap<String, BigDecimal>();
                result.put(key, inner);
            }
            for (Map.Entry<String, BigDecimal> dim : entry.getValue().entrySet()) {
                inner.put(dim.getKey(), nvl(inner.get(dim.getKey())).add(nvl(dim.getValue())));
            }
        }
        return result;
    }

    private static Map<String, Map<Integer, BigDecimal>> remapIntNested(
            Map<String, Map<Integer, BigDecimal>> source,
            Map<String, Map<String, String>> projectByKey) {
        Map<String, Map<Integer, BigDecimal>> result = new LinkedHashMap<String, Map<Integer, BigDecimal>>();
        for (Map.Entry<String, Map<Integer, BigDecimal>> entry : source.entrySet()) {
            String key = canonicalName(entry.getKey(), projectByKey);
            if (key.isEmpty() || entry.getValue() == null) {
                continue;
            }
            Map<Integer, BigDecimal> inner = result.get(key);
            if (inner == null) {
                inner = new HashMap<Integer, BigDecimal>();
                result.put(key, inner);
            }
            for (Map.Entry<Integer, BigDecimal> dim : entry.getValue().entrySet()) {
                inner.put(dim.getKey(), nvl(inner.get(dim.getKey())).add(nvl(dim.getValue())));
            }
        }
        return result;
    }

    private static String groupOf(Map<String, String> project) {
        String group = project.get("group");
        if (group == null || group.isEmpty()) {
            return "其他";
        }
        // 成研项目并入「其他」，不再单独成组
        if (group.contains("成研")) {
            return "其他";
        }
        return group;
    }

    private static boolean isCoherentGroup(String group) {
        return "相干".equals(text(group));
    }

    private static Comparator<String> groupComparator() {
        return new Comparator<String>() {
            public int compare(String a, String b) {
                int rank = Integer.compare(groupRank(a), groupRank(b));
                if (rank != 0) {
                    return rank;
                }
                return String.valueOf(a).compareTo(String.valueOf(b));
            }
        };
    }

    private static int groupRank(String group) {
        if (group != null && group.startsWith("1.6T")) {
            return 0;
        }
        if ("相干".equals(group)) {
            return 80;
        }
        if ("其他".equals(group)) {
            return 90;
        }
        return 40 + Math.abs(group == null ? 0 : group.hashCode() % 20);
    }

    private static String stockKind(Map<String, Object> line) {
        return PvaStockKind.of(line);
    }

    private static Map<String, BigDecimal> sumBy(List<Map<String, Object>> rows, String keyField, String valueField) {
        Map<String, BigDecimal> result = new HashMap<String, BigDecimal>();
        for (Map<String, Object> row : rows) {
            String key = text(row.get(keyField));
            if (key.isEmpty()) {
                continue;
            }
            result.put(key, nvl(result.get(key)).add(num(row.get(valueField))));
        }
        return result;
    }

    private static Map<String, BigDecimal> sumSapWorkOrder(List<Map<String, Object>> rows, String versionNo) {
        Map<String, BigDecimal> result = new HashMap<String, BigDecimal>();
        String targetYear = versionNo == null || versionNo.length() < 4
                ? "" : versionNo.substring(0, 4);
        for (Map<String, Object> row : rows) {
            String projectNo = PvaProjectText.stripObProjectNoSuffix(text(row.get("ProjectNo")));
            String moveType = text(row.get("MoveType"));
            if (projectNo.isEmpty() || isInboundMoveType(moveType)
                    || !targetYear.equals(postingYear(row.get("PostingDate")))) {
                continue;
            }
            BigDecimal amount = num(row.get("Amount"));
            if ("USD".equalsIgnoreCase(text(row.get("Currency")))) {
                amount = amount.multiply(USD_RATE);
            }
            result.put(projectNo, nvl(result.get(projectNo)).add(amount));
        }
        return result;
    }

    private static String postingYear(Object value) {
        String text = text(value);
        return text.length() >= 4 ? text.substring(0, 4) : "";
    }

    private static boolean isInboundMoveType(String moveType) {
        try {
            BigDecimal value = new BigDecimal(moveType);
            return value.compareTo(new BigDecimal("101")) == 0
                    || value.compareTo(new BigDecimal("102")) == 0
                    || value.compareTo(new BigDecimal("103")) == 0;
        } catch (NumberFormatException ex) {
            return "101".equals(moveType) || "102".equals(moveType) || "103".equals(moveType);
        }
    }

    private static void add(Map<String, Map<String, BigDecimal>> map, String project, String dim, BigDecimal amt) {
        Map<String, BigDecimal> inner = map.get(project);
        if (inner == null) {
            inner = new HashMap<String, BigDecimal>();
            map.put(project, inner);
        }
        inner.put(dim, nvl(inner.get(dim)).add(nvl(amt)));
    }

    /**
     * @param cdOnly true=仅 SpecialAdj=CD；false=排除 CD（留在原项目）
     */
    private static Map<String, Map<Integer, BigDecimal>> rdConsumeMonths(List<Map<String, Object>> consume,
                                                                       boolean cdOnly) {
        Map<String, Map<Integer, BigDecimal>> result = new LinkedHashMap<String, Map<Integer, BigDecimal>>();
        for (Map<String, Object> src : consume) {
            if (shouldExcludeConsumeRow(src)) {
                continue;
            }
            if (!isDetailPivotRow(src)) {
                continue;
            }
            if (isSpecialAdjCd(src) != cdOnly) {
                continue;
            }
            String project = rdProjectName(src);
            int month = parsePeriodMonth(src.get("PeriodMonth"));
            if (project.isEmpty() || month < 1) {
                continue;
            }
            Map<Integer, BigDecimal> inner = result.get(project);
            if (inner == null) {
                inner = new HashMap<Integer, BigDecimal>();
                result.put(project, inner);
            }
            Integer key = Integer.valueOf(month);
            inner.put(key, nvl(inner.get(key)).add(rdAmt(src)));
        }
        return result;
    }

    /**
     * @param cdOnly true=仅 SpecialAdj=CD；false=排除 CD（留在原项目）
     */
    private static Map<String, Map<String, BigDecimal>> rdConsumeFees(List<Map<String, Object>> consume,
                                                                     boolean cdOnly) {
        Map<String, Map<String, BigDecimal>> result = new LinkedHashMap<String, Map<String, BigDecimal>>();
        for (Map<String, Object> src : consume) {
            if (shouldExcludeConsumeRow(src)) {
                continue;
            }
            if (isSpecialAdjCd(src) != cdOnly) {
                continue;
            }
            String project = rdProjectName(src);
            if (project.isEmpty()) {
                continue;
            }
            BigDecimal amt = rdAmt(src);
            String special = specialFeeColumn(src);
            if (special != null) {
                add(result, project, special, amt);
                continue;
            }
            if (!isDetailPivotRow(src)) {
                continue;
            }
            // 透视汇总-明细的列维度是「费用类型3」和「费用类型细化」，
            // 不能再用费用大类过滤，否则实验类/专项类会被漏掉。
            String fee = analysisFeeColumn(text(src.get("FeeType3")), text(src.get("FeeTypeDetail")));
            if (fee != null) {
                add(result, project, fee, amt);
            }
            String issue = issueFeeColumn(src);
            if (issue != null) {
                add(result, project, issue, amt);
            }
        }
        return result;
    }

    private static boolean isExpenseCategory(String category) {
        return category != null && category.replace(" ", "").contains("费用消耗类");
    }

    private static boolean isFinanceMonthRow(Map<String, Object> row) {
        return !shouldExcludeConsumeRow(row)
                && !isSpecialAdjCd(row)
                && isBlankFlag(row.get("SpecialAdj"))
                && isExpenseCategory(text(row.get("FeeCategory")));
    }

    private static boolean isDetailPivotRow(Map<String, Object> row) {
        if (shouldExcludeConsumeRow(row) || !isBlankFlag(row.get("WoYear2025"))) {
            return false;
        }
        return isBlankFlag(row.get("SpecialAdj")) || isSpecialAdjCd(row);
    }

    private static boolean shouldExcludeConsumeRow(Map<String, Object> row) {
        return isSpecialAdjY(row);
    }

    private static boolean isSpecialAdjY(Map<String, Object> row) {
        return "Y".equals(normalizedSpecialAdj(row == null ? null : row.get("SpecialAdj")));
    }

    private static boolean isSpecialAdjCd(Map<String, Object> row) {
        return "CD".equals(normalizedSpecialAdj(row == null ? null : row.get("SpecialAdj")));
    }

    private static String normalizedSpecialAdj(Object value) {
        if (isBlankFlag(value)) {
            return "";
        }
        return text(value).toUpperCase(Locale.ROOT);
    }

    private static boolean isBlankFlag(Object value) {
        String s = text(value);
        return s.isEmpty() || "(空白)".equals(s) || "(blank)".equalsIgnoreCase(s);
    }

    static boolean isDetailPivotRowForTest(Map<String, Object> row) {
        return isDetailPivotRow(row);
    }

    static boolean shouldExcludeConsumeRowForTest(Map<String, Object> row) {
        return shouldExcludeConsumeRow(row);
    }

    private static String rdProjectName(Map<String, Object> row) {
        String name = text(row.get("MaintProjectName"));
        if (!name.isEmpty()) {
            return name;
        }
        return text(row.get("项目描述（维护）"));
    }

    private static BigDecimal rdAmt(Map<String, Object> row) {
        BigDecimal amt = num(row.get("ReportCnyAmt"));
        if (amt.compareTo(BigDecimal.ZERO) != 0) {
            return amt;
        }
        return num(row.get("报表货币值￥"));
    }

    private static int parsePeriodMonth(Object value) {
        if (value == null) {
            return 0;
        }
        String s = String.valueOf(value).trim().replace("月", "");
        if (s.endsWith(".0")) {
            s = s.substring(0, s.length() - 2);
        }
        try {
            int n = new BigDecimal(s).intValue();
            return n >= 1 && n <= 12 ? n : 0;
        } catch (Exception e) {
            return 0;
        }
    }

    private static String detailPivotFeeColumn(String type3, String detail) {
        String t = type3 == null ? "" : type3.trim();
        String d = detail == null ? "" : detail.trim();
        if ("入库".equals(d)) {
            return t.contains("实验") ? "实验类-入库" : "生产类-入库";
        }
        if (d.contains("DPA") || d.contains("PVT")) {
            return "DPA+PVT";
        }
        if (d.contains("ECX")) {
            return "ECX 报废";
        }
        if (d.contains("MFG")) {
            return "MFG charge";
        }
        if (d.toLowerCase(java.util.Locale.ROOT).contains("wafer")) {
            return "WaferQual";
        }
        if (d.contains("分/盘") || d.contains("样品")) {
            return "分/盘/开/搭/取/样品/外/外";
        }
        if (d.contains("辅耗材")) {
            return "辅耗材";
        }
        if (d.contains("胶水")) {
            return "胶水";
        }
        if (d.contains("二供")) {
            return "二供领料（器件中心二供）";
        }
        if (d.contains("实验工单") || d.contains("验证")) {
            return "实验工单+验证领料";
        }
        if ("生产类".equals(d) || ("生产类".equals(t) && d.isEmpty())) {
            return "生产类";
        }
        return d;
    }

    private static String specialFeeColumn(Map<String, Object> src) {
        if (shouldExcludeConsumeRow(src) || isSpecialAdjCd(src)) {
            return null;
        }
        String special = text(src.get("SpecialAdj"));
        String year25 = text(src.get("WoYear2025"));
        if (special.contains("24") || text(src.get("FeeTypeDetail")).contains("24年")) {
            return "24年12月末研发产出暂估差异";
        }
        if (!isBlankFlag(year25) || special.contains("25")) {
            return "25年12月末研发产出暂估差异";
        }
        if (!isBlankFlag(special)) {
            return "暂估待产出";
        }
        return null;
    }

    /**
     * 生产类发料 / 待入库口径（按版本 VersionNo + 项目 MaintProjectName 汇总；SpecialAdj=Y 已在入口排除）：
     * - 生产交付类：FeeType3 = 生产类
     * - 生产类-发料：FeeType3 = 生产类 AND FeeTypeDetail = 生产类
     * - 生产类-待入库：FeeType3 = 生产类 AND FeeTypeDetail = 入库
     */
    private static String issueFeeColumn(Map<String, Object> src) {
        String type3 = text(src.get("FeeType3"));
        String detail = text(src.get("FeeTypeDetail"));
        String inbound = text(src.get("FeeTypeInboundSplit"));

        if (inbound.contains("SAP") || detail.contains("SAP")) {
            return "SAP工单-发料";
        }
        // 入库拆分列有明确标签时优先
        if (!isBlankFlag(inbound)) {
            if (inbound.contains("待入库") || "入库".equals(inbound)) {
                return type3.contains("实验") ? "实验类-待入库" : "生产类-待入库";
            }
            if (inbound.contains("实验") && (inbound.contains("发料") || inbound.contains("入库"))) {
                return "实验类-发料";
            }
            if (inbound.contains("发料")) {
                return "生产类-发料";
            }
        }
        if ("生产类".equals(type3)) {
            if ("入库".equals(detail)) {
                return "生产类-待入库";
            }
            if ("生产类".equals(detail)) {
                return "生产类-发料";
            }
            return null;
        }
        if (type3.contains("实验")) {
            if ("入库".equals(detail) || detail.contains("待入库")) {
                return "实验类-待入库";
            }
            if (detail.contains("发料") || detail.contains("实验")) {
                return "实验类-发料";
            }
        }
        return null;
    }

    private static String analysisFeeColumn(String type3, String detail) {
        String t = type3 == null ? "" : type3.trim();
        String d = detail == null ? "" : detail.trim();
        // 透视表的生产交付类/实验类按「费用类型3」汇总，
        // 同一项目（项目描述（维护）+维护项目号）下不再受费用类型细化影响。
        if ("生产类".equals(t)) {
            return "生产交付类（EO/CR/CO/RO）";
        }
        if ("实验类".equals(t)) {
            return "实验类（实验工单/快速验证/超快验证/一次性辅助料）";
        }
        if ("入库".equals(d)) {
            return null;
        }
        if (d.contains("DPA") || d.contains("PVT")) {
            return "DPA/PVT领料";
        }
        if (d.contains("ECX")) {
            return "ECX 报废";
        }
        if (d.contains("MFG")) {
            return "MFG charge";
        }
        if (d.toLowerCase(java.util.Locale.ROOT).contains("wafer")) {
            return "WaferQual";
        }
        if (d.contains("分/盘") || d.contains("样品")) {
            return "分/盘/开/搭/取/样品/外/外";
        }
        if (d.contains("辅耗材")) {
            return "辅耗材";
        }
        if (d.contains("胶水")) {
            return "胶水";
        }
        if (d.contains("二供")) {
            return "二供领料（器件中心二供）";
        }
        if (d.contains("实验工单") || d.contains("验证") || t.contains("实验")) {
            return "实验类（实验工单/快速验证/超快验证/一次性辅助料）";
        }
        if ("生产类".equals(d) || "生产类".equals(t)) {
            return "生产交付类（EO/CR/CO/RO）";
        }
        return null;
    }

    private static Map<Integer, BigDecimal> lookupRdMonths(Map<String, Map<Integer, BigDecimal>> map,
                                                           String name, Map<String, String> project) {
        Map<Integer, BigDecimal> found = map.get(name);
        if (found != null || project == null) {
            return found;
        }
        found = map.get(project.get("merged"));
        if (found != null) {
            return found;
        }
        return map.get(project.get("name"));
    }

    private static Map<String, BigDecimal> lookupRdFees(Map<String, Map<String, BigDecimal>> map,
                                                        String name, Map<String, String> project) {
        Map<String, BigDecimal> found = map.get(name);
        if (found != null || project == null) {
            return found;
        }
        found = map.get(project.get("merged"));
        if (found != null) {
            return found;
        }
        return map.get(project.get("name"));
    }

    private static BigDecimal get(Map<String, BigDecimal> map, String key) {
        if (map == null) {
            return BigDecimal.ZERO;
        }
        return nvl(map.get(key));
    }

    private static BigDecimal sum(List<Map<String, Object>> rows, String key) {
        BigDecimal total = BigDecimal.ZERO;
        for (Map<String, Object> row : rows) {
            total = total.add(num(row.get(key)));
        }
        return total;
    }

    private static List<String> usedColumns(List<String> columns, List<Map<String, Object>> rows) {
        List<String> used = new ArrayList<String>();
        for (String column : columns) {
            if (keepAlways(column)) {
                used.add(column);
                continue;
            }
            boolean any = false;
            for (Map<String, Object> row : rows) {
                Object value = row.get(column);
                if (value != null && !"".equals(String.valueOf(value))) {
                    any = true;
                    break;
                }
            }
            if (any) {
                used.add(column);
            }
        }
        return used.isEmpty() ? columns : used;
    }

    private static boolean keepAlways(String column) {
        return "项目2-合并".equals(column)
                || "项目清单".equals(column)
                || "产品组".equals(column)
                || "PM".equals(column)
                || "PDM".equals(column)
                || "项目号".equals(column)
                || "转产状态".equals(column)
                || "MC".equals(column);
    }

    private static void putAmt(Map<String, Object> row, String key, BigDecimal value) {
        if (value == null || value.compareTo(BigDecimal.ZERO) == 0) {
            return;
        }
        row.put(key, value);
    }

    private static void copyValue(Map<String, Object> row, String key, Object value) {
        if (isBlankAmount(value)) {
            return;
        }
        row.put(key, value);
    }

    private static void compactZeros(Map<String, Object> row) {
        List<String> remove = new ArrayList<String>();
        for (Map.Entry<String, Object> entry : row.entrySet()) {
            Object value = entry.getValue();
            if ("预算使用率".equals(entry.getKey())) {
                continue;
            }
            if (value instanceof BigDecimal && ((BigDecimal) value).compareTo(BigDecimal.ZERO) == 0) {
                remove.add(entry.getKey());
            } else if (value instanceof Number && ((Number) value).doubleValue() == 0d) {
                remove.add(entry.getKey());
            }
        }
        for (String key : remove) {
            row.remove(key);
        }
    }

    private static boolean isBlankAmount(Object value) {
        if (value == null) {
            return true;
        }
        if (value instanceof BigDecimal) {
            return ((BigDecimal) value).compareTo(BigDecimal.ZERO) == 0;
        }
        if (value instanceof Number) {
            return ((Number) value).doubleValue() == 0d;
        }
        return "".equals(String.valueOf(value).trim());
    }

    private static String text(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private static String na(String value) {
        return value == null || value.isEmpty() ? "NA" : value;
    }

    private static String firstNonEmpty(String a, String b) {
        return a == null || a.isEmpty() ? (b == null ? "" : b) : a;
    }

    private static BigDecimal num(Object value) {
        if (value instanceof BigDecimal) {
            return (BigDecimal) value;
        }
        if (value instanceof Number) {
            return BigDecimal.valueOf(((Number) value).doubleValue());
        }
        return BigDecimal.ZERO;
    }

    private static BigDecimal nvl(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
