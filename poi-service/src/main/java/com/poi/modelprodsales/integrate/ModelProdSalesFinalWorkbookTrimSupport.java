package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import org.apache.poi.ss.usermodel.Workbook;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 最终导出工作簿裁剪与命名。
 * <ul>
 *   <li>公共数据区 Sheet → 保留</li>
 *   <li>月集成 →「项目汇总」（写公式前已重命名；此处兜底）</li>
 *   <li>「产销汇总」= 项目套，各项 = SUM(产销xxxx) → 保留</li>
 *   <li>最终「产销1000」「产销2000」… → 保留；公式直链「项目汇总」</li>
 *   <li>适配器临时三表、误用的合并 Sheet（产销 / 产销+厂别）→ 删除</li>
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
            if (ADAPTER_TEMP_SHEETS.contains(name) || isLegacyCombinedPlantSheet(name)) {
                wb.removeSheetAt(i);
            }
        }
        renameMonthlyBundleToProjectSummary(wb, log);
        // 项目汇总源自个人产销数据：过期月按周保留；复制 Sheet 会丢大纲，按锚点重折历史周
        foldProjectSummaryHistoryWeeks(wb, log);
        orderFinalSheets(wb);
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            finalNames.add(wb.getSheetName(i));
        }
        if (log != null) {
            log.info("最终 Sheet（公共 + 项目汇总 + 汇总 + 集团汇总 + 产销xxxx）" + finalNames
                    + (formulaMode ? " [公式版·直链项目汇总]" : " [数据版]"));
        }
        return finalNames;
    }

    private static void foldProjectSummaryHistoryWeeks(Workbook wb, ModelProdSalesIntegrateLog log) {
        org.apache.poi.ss.usermodel.Sheet project =
                wb.getSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
        if (project == null) {
            return;
        }
        ModelProdSalesHistoryWeekFoldSupport.collapseWeekColumnsBeforeAnchor(
                project, ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1);
        if (log != null && ModelProdSalesLayout.periodAnchor() != null) {
            log.info("项目汇总：锚点 " + ModelProdSalesLayout.periodAnchor()
                    + " 之前的历史周列已默认折叠隐藏");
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
            int legacy = wb.getSheetIndex(ModelProdSalesConstants.SUMMARY_SHEET_NAME_LEGACY);
            // 仅当还没有厂别加总表、且存在名为产销汇总、结构像月集成时——无法可靠区分。
            // 写公式前 IntegrateEngine 已改成「项目汇总」；此处只处理仍叫「产销数据」的。
            if (legacy >= 0 && wb.getSheetIndex(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME) < 0) {
                // 若已有产销xxxx，则「产销汇总」多半是加总表，勿改名
                boolean hasPlant = false;
                for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                    if (ModelProdSalesConstants.isPlantOutputSheetName(wb.getSheetName(i))) {
                        hasPlant = true;
                        break;
                    }
                }
                if (!hasPlant) {
                    wb.setSheetName(legacy, ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
                    if (log != null) {
                        log.info("月集成「产销汇总」→「"
                                + ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME + "」");
                    }
                }
            }
            return;
        }
        int projectIdx = wb.getSheetIndex(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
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
    }

    private static void orderFinalSheets(Workbook wb) {
        List<String> publicFront = new ArrayList<>();
        List<String> publicTail = new ArrayList<>();
        List<String> plantNames = new ArrayList<>();
        boolean hasProject = false;
        boolean hasPlantRollup = false;
        boolean hasGroupSummary = false;
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            String name = wb.getSheetName(i);
            if (ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME.equals(name)) {
                hasProject = true;
            } else if (ModelProdSalesConstants.isSummarySheetName(name)) {
                hasPlantRollup = true;
            } else if (ModelProdSalesConstants.isGroupSummarySheetName(name)) {
                hasGroupSummary = true;
            } else if (ModelProdSalesConstants.isPlantOutputSheetName(name)) {
                plantNames.add(name);
            } else if (ModelProdSalesConstants.isPublicTailSheet(name)) {
                publicTail.add(name);
            } else {
                publicFront.add(name);
            }
        }
        int order = 0;
        for (String name : publicFront) {
            if (wb.getSheetIndex(name) >= 0) {
                wb.setSheetOrder(name, order++);
            }
        }
        if (hasProject && wb.getSheetIndex(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME) >= 0) {
            wb.setSheetOrder(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME, order++);
        }
        if (hasPlantRollup) {
            String summaryName = ModelProdSalesConstants.findSummarySheetName(wb);
            if (summaryName != null) {
                wb.setSheetOrder(summaryName, order++);
            }
        }
        if (hasGroupSummary
                && wb.getSheetIndex(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME) >= 0) {
            wb.setSheetOrder(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME, order++);
        }
        for (String name : plantNames) {
            if (wb.getSheetIndex(name) >= 0) {
                wb.setSheetOrder(name, order++);
            }
        }
        // 5001 等透传公共 Sheet：始终放末尾，不参与公式
        for (String name : publicTail) {
            if (wb.getSheetIndex(name) >= 0) {
                wb.setSheetOrder(name, order++);
            }
        }
    }
}
