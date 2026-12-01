package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesPersonalDateTemplateSupport;
import org.apache.poi.ss.usermodel.Workbook;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 最终导出工作簿裁剪与命名。
 * <ul>
 *   <li>公共数据区 Sheet → 保留</li>
 *   <li>月集成 →「项目」（写公式前已重命名；此处兜底；兼容旧名「项目汇总」）</li>
 *   <li>「集团汇总」→ 保留（独立生成，非克隆汇总）</li>
 *   <li>最终「1000」「2000」… → 保留；公式直链「项目」</li>
   *   <li>已有的「汇总」留下，不隐藏、不置灰；代码不再新建。「PCS_DP_DETAIL」、适配器临时三表、误用的合并 Sheet → 删除</li>
 * </ul>
 */
public final class ModelProdSalesFinalWorkbookTrimSupport {

    private static final Set<String> ADAPTER_TEMP_SHEETS = new HashSet<String>(Arrays.asList(
            ModelProdSalesConstants.SHEET_SALES_FORECAST,
            ModelProdSalesConstants.SHEET_PLANT_MASTER,
            ModelProdSalesConstants.SHEET_YIELD_CYCLE
    ));

    private ModelProdSalesFinalWorkbookTrimSupport() {
    }

    /** @return 最终 Sheet 名列表 */
    public static List<String> trimToProdSalesAndOutputs(Workbook wb, boolean formulaMode,
                                                         ModelProdSalesIntegrateLog log) {
        List<String> finalNames = new ArrayList<>();
        if (wb == null) {
            return finalNames;
        }
        for (int i = wb.getNumberOfSheets() - 1; i >= 0; i--) {
            String name = wb.getSheetName(i);
            if (ADAPTER_TEMP_SHEETS.contains(name)
                    || isLegacyCombinedPlantSheet(name)
                    || shouldDropFromFinal(name)) {
                wb.removeSheetAt(i);
            }
        }
        dropEmpty5001(wb);
        renameMonthlyBundleToProjectSummary(wb, log);
        // 项目源自个人产销数据：表头/组合同填写模板（含当月前历史周 + 大纲）
        alignProjectSheetToFillTemplate(wb, log);
        orderFinalSheets(wb);
        hideSummarySheet(wb);
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            finalNames.add(wb.getSheetName(i));
        }
        if (log != null) {
            log.info("最终 Sheet（项目 + 集团汇总 + 产销xxxx；汇总由宏生成；无 PCS_DP_DETAIL）" + finalNames
                    + (formulaMode ? " [公式版·直链项目]" : " [数据版]"));
        }
        return finalNames;
    }

    /** 5001 没有内容就不留在结果里。只有表头「说明」也算没有。 */
    public static void dropEmpty5001(Workbook wb) {
        if (wb == null) {
            return;
        }
        for (int i = wb.getNumberOfSheets() - 1; i >= 0; i--) {
            if (!ModelProdSalesConstants.isPublicTailSheet(wb.getSheetName(i))) {
                continue;
            }
            if (!sheetHasPayload(wb.getSheetAt(i))) {
                wb.removeSheetAt(i);
            }
        }
    }

    private static boolean sheetHasPayload(org.apache.poi.ss.usermodel.Sheet sheet) {
        if (sheet == null) {
            return false;
        }
        int last = sheet.getLastRowNum();
        for (int r = 0; r <= last; r++) {
            org.apache.poi.ss.usermodel.Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            short n = row.getLastCellNum();
            for (int c = 0; c < n; c++) {
                org.apache.poi.ss.usermodel.Cell cell = row.getCell(c);
                if (cell == null) {
                    continue;
                }
                org.apache.poi.ss.usermodel.CellType type = cell.getCellType();
                if (type == org.apache.poi.ss.usermodel.CellType.FORMULA
                        || type == org.apache.poi.ss.usermodel.CellType.NUMERIC
                        || type == org.apache.poi.ss.usermodel.CellType.BOOLEAN) {
                    return true;
                }
                if (type == org.apache.poi.ss.usermodel.CellType.STRING) {
                    String text = cell.getStringCellValue();
                    if (text != null) {
                        String trimmed = text.trim();
                        if (!trimmed.isEmpty() && !"说明".equals(trimmed)) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    /** 终表不留 PCS_DP_DETAIL。「汇总」留下，由 {@link #hideSummarySheet} 隐藏。 */
    private static boolean shouldDropFromFinal(String name) {
        if (name == null) {
            return false;
        }
        return ModelProdSalesConstants.sheetNameMatchesSlot(
                name.trim(), ModelProdSalesConstants.SHEET_PCS_DP_DETAIL);
    }

    /**
     * 「汇总」由宏「生成汇总」写出，代码不生成、不置灰、不保护，也不再隐藏。
     * 方法留下，避免旧调用点还去藏页签。
     */
    public static void hideSummarySheet(Workbook wb) {
        if (wb == null) {
            return;
        }
        String name = ModelProdSalesConstants.findSummarySheetName(wb);
        if (name == null) {
            return;
        }
        int idx = wb.getSheetIndex(name);
        if (idx < 0) {
            return;
        }
        int active = wb.getActiveSheetIndex();
        if (active < 0 || active >= wb.getNumberOfSheets()
                || wb.isSheetHidden(active) || wb.isSheetVeryHidden(active)) {
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                if (!wb.isSheetHidden(i) && !wb.isSheetVeryHidden(i)) {
                    wb.setActiveSheet(i);
                    wb.setSelectedTab(i);
                    break;
                }
            }
        }
    }

    private static void alignProjectSheetToFillTemplate(Workbook wb, ModelProdSalesIntegrateLog log) {
        org.apache.poi.ss.usermodel.Sheet project = ModelProdSalesConstants.findProjectSummarySheet(wb);
        if (project == null) {
            return;
        }
        YearMonth anchor = ModelProdSalesLayout.periodAnchor();
        boolean realigned = ModelProdSalesPersonalDateTemplateSupport.ensureProjectSheetMatchesFill(
                project, anchor);
        if (log != null) {
            if (realigned) {
                log.info("项目：已按产销数据标准补齐当月前历史周表头，并应用填写模板列组合");
            } else if (anchor != null) {
                log.info("项目：锚点 " + anchor + " 历史周列组合已与产销数据对齐（默认折叠）");
            } else {
                log.info("项目：历史周列组合已与产销数据对齐（默认折叠）");
            }
        }
    }

    private static boolean isLegacyCombinedPlantSheet(String name) {
        if (name == null) {
            return false;
        }
        for (String legacy : ModelProdSalesConstants.LEGACY_COMBINED_PLANT_SHEETS) {
            if (legacy.equals(name.trim())) {
                return true;
            }
        }
        return false;
    }

    private static void renameMonthlyBundleToProjectSummary(Workbook wb, ModelProdSalesIntegrateLog log) {
        int prodIdx = wb.getSheetIndex(ModelProdSalesConstants.SHEET_PROD_SALES_DATA);
        // 兼容旧文件已命名为「产销汇总」的月集成
        if (prodIdx < 0) {
            int legacySummary = wb.getSheetIndex(ModelProdSalesConstants.SUMMARY_SHEET_NAME_LEGACY);
            // 仅当还没有厂别加总表、且存在名为产销汇总、结构像月集成时——无法可靠区分。
            // 写公式前 IntegrateEngine 已改成「项目」；此处只处理仍叫「产销数据」的。
            if (legacySummary >= 0
                    && ModelProdSalesConstants.findProjectSummarySheetIndex(wb) < 0) {
                // 若已有产销xxxx，则「产销汇总」多半是加总表，勿改名
                boolean hasPlant = false;
                for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                    if (ModelProdSalesConstants.isPlantOutputSheetName(wb.getSheetName(i))) {
                        hasPlant = true;
                        break;
                    }
                }
                if (!hasPlant) {
                    wb.setSheetName(legacySummary, ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
                    if (log != null) {
                        log.info("月集成「产销汇总」→「"
                                + ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME + "」");
                    }
                }
            }
            // 旧名「项目汇总」→「项目」
            renameLegacyProjectSheet(wb, log);
            return;
        }
        int projectIdx = ModelProdSalesConstants.findProjectSummarySheetIndex(wb);
        if (projectIdx >= 0 && projectIdx != prodIdx) {
            wb.removeSheetAt(projectIdx);
            prodIdx = wb.getSheetIndex(ModelProdSalesConstants.SHEET_PROD_SALES_DATA);
            if (prodIdx < 0) {
                return;
            }
        }
        String current = wb.getSheetName(prodIdx);
        if (!ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME.equals(current)) {
            wb.setSheetName(prodIdx, ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            if (log != null) {
                log.info("月集成 Sheet「" + current + "」→「"
                        + ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME + "」");
            }
        }
        renameLegacyProjectSheet(wb, log);
    }

    /** 若仍存在历史名「项目汇总」且无「项目」，改名为「项目」。 */
    private static void renameLegacyProjectSheet(Workbook wb, ModelProdSalesIntegrateLog log) {
        int legacyIdx = wb.getSheetIndex(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME_LEGACY);
        if (legacyIdx < 0) {
            return;
        }
        int modernIdx = wb.getSheetIndex(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
        if (modernIdx >= 0 && modernIdx != legacyIdx) {
            wb.removeSheetAt(legacyIdx);
            return;
        }
        if (modernIdx < 0) {
            wb.setSheetName(legacyIdx, ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            if (log != null) {
                log.info("Sheet「"
                        + ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME_LEGACY + "」→「"
                        + ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME + "」");
            }
        }
    }

    /**
     * 厂别页签顺序：先按产销配置（含中文厂名），配置外的数字厂号再按数值排。
     * 5001 不走这里。
     */
    public static int plantConfigOrder(String name) {
        String code = sheetPlantCode(name);
        String[] plants = ModelProdSalesConstants.activeSalesForecastPlantIds();
        for (int i = 0; i < plants.length; i++) {
            if (plants[i] != null && plants[i].equals(code)) {
                return i;
            }
        }
        int numeric = plantSheetSortKey(name);
        if (numeric == Integer.MAX_VALUE) {
            return 20_000;
        }
        return 10_000 + numeric;
    }

    private static String sheetPlantCode(String name) {
        if (name == null) {
            return "";
        }
        String t = name.trim();
        String prefix = ModelProdSalesConstants.OUTPUT_SHEET_PREFIX_LEGACY;
        if (t.startsWith(prefix) && t.length() > prefix.length()) {
            return t.substring(prefix.length()).trim();
        }
        return t;
    }

    /** 厂别页签按厂别号数值排，空表也不打乱。5001 不走这里。 */
    public static int plantSheetSortKey(String name) {
        if (name == null) {
            return Integer.MAX_VALUE;
        }
        String t = name.trim();
        int end = t.length();
        int start = end;
        while (start > 0 && Character.isDigit(t.charAt(start - 1))) {
            start--;
        }
        if (start == end) {
            return Integer.MAX_VALUE;
        }
        try {
            return Integer.parseInt(t.substring(start));
        } catch (NumberFormatException ex) {
            return Integer.MAX_VALUE;
        }
    }

    private static void orderFinalSheets(Workbook wb) {
        List<String> publicFront = new ArrayList<>();
        List<String> publicTail = new ArrayList<>();
        List<String> plantNames = new ArrayList<>();
        boolean hasProject = false;
        boolean hasGroupSummary = false;
        boolean hasSummary = false;
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            String name = wb.getSheetName(i);
            if (ModelProdSalesConstants.isProjectSummarySheetName(name)) {
                hasProject = true;
            } else if (ModelProdSalesConstants.isSummarySheetName(name)) {
                hasSummary = true;
            } else if (ModelProdSalesConstants.isGroupSummarySheetName(name)) {
                hasGroupSummary = true;
            } else if (ModelProdSalesSummaryModuleRollupSupport.countsAsPlantResultSheet(
                    wb.getSheet(name))) {
                plantNames.add(name);
            } else if (ModelProdSalesConstants.isPublicTailSheet(name)) {
                publicTail.add(name);
            } else if (ModelProdSalesConstants.isSortMapSheet(name)) {
                // 末尾单独放，不进公共区前面
            } else if (!ModelProdSalesConstants.isSummarySheetName(name)
                    && !ModelProdSalesConstants.sheetNameMatchesSlot(
                    name, ModelProdSalesConstants.SHEET_PCS_DP_DETAIL)) {
                publicFront.add(name);
            }
        }
        int order = 0;
        for (String name : publicFront) {
            if (wb.getSheetIndex(name) >= 0) {
                wb.setSheetOrder(name, order++);
            }
        }
        int projectIdx = ModelProdSalesConstants.findProjectSummarySheetIndex(wb);
        if (hasProject && projectIdx >= 0) {
            wb.setSheetOrder(wb.getSheetName(projectIdx), order++);
        }
        if (hasGroupSummary
                && wb.getSheetIndex(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME) >= 0) {
            wb.setSheetOrder(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME, order++);
        }
        if (hasSummary) {
            String summaryName = ModelProdSalesConstants.findSummarySheetName(wb);
            if (summaryName != null && wb.getSheetIndex(summaryName) >= 0) {
                wb.setSheetOrder(summaryName, order++);
            }
        }
        plantNames.sort(Comparator.comparingInt(ModelProdSalesFinalWorkbookTrimSupport::plantConfigOrder)
                .thenComparing(n -> n == null ? "" : n));
        for (String name : plantNames) {
            if (wb.getSheetIndex(name) >= 0) {
                wb.setSheetOrder(name, order++);
            }
        }
        // 5001 等透传公共 Sheet：始终放在标准厂别表之后，不参与公式
        for (String name : publicTail) {
            if (wb.getSheetIndex(name) >= 0) {
                wb.setSheetOrder(name, order++);
            }
        }
        if (wb.getSheetIndex(ModelProdSalesConstants.SHEET_SORT_MAP) >= 0) {
            wb.setSheetOrder(ModelProdSalesConstants.SHEET_SORT_MAP, wb.getNumberOfSheets() - 1);
        }
    }
}
