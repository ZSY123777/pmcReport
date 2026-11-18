package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesPlantConfigSupport;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 第三步「生成产销表」前：校验已填写的项目汇总/月集成。
 * <ul>
 *   <li>销售预测业务分类括号内须唯一模糊匹配当前产销配置厂别号</li>
 *   <li>表内投产厂别 / 销售预测厂别须 ⊆ 产销配置</li>
 * </ul>
 * <p>「瓶颈投产-物料 ≤ 投产计划-DP」在厂别表（或汇总表）写出求值后校验，
 * 见 {@link ModelProdSalesPlantBottleneckDpValidateSupport}。</p>
 */
public final class ModelProdSalesFilledBundleValidateSupport {

    private ModelProdSalesFilledBundleValidateSupport() {
    }

    public static void validate(Sheet sheet) {
        if (sheet == null) {
            return;
        }
        int headerRow0 = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
        Row header = sheet.getRow(headerRow0);
        if (header == null || !rowHasBizCategory(header)) {
            int found = findBizCategoryHeaderRow(sheet);
            if (found < 0) {
                return;
            }
            headerRow0 = found;
            header = sheet.getRow(headerRow0);
        }
        if (header == null) {
            return;
        }
        Map<String, Integer> colByHeader = new LinkedHashMap<String, Integer>();
        short last = header.getLastCellNum();
        for (int c = 0; c < last; c++) {
            String h = ModelProdSalesCellReader.read(sheet, headerRow0, c);
            if (h == null || h.trim().isEmpty()) {
                continue;
            }
            colByHeader.putIfAbsent(h.trim(), c);
        }
        Integer bizCol = colByHeader.get(ModelProdSalesConstants.COL_BIZ_CATEGORY);
        Integer modelCol = ModelProdSalesConstants.findHeaderCol(colByHeader, "机种-DP/MRP");
        Integer customerCol = colByHeader.get("客户");
        Integer projectCol = ModelProdSalesConstants.findHeaderCol(colByHeader, "项目号");
        if (bizCol == null) {
            return;
        }
        int lastRow = sheet.getLastRowNum();
        List<String> errors = new ArrayList<String>();

        for (int r = headerRow0 + 1; r <= lastRow; ) {
            String biz = ModelProdSalesCellReader.read(sheet, r, bizCol);
            if (!ModelProdSalesConstants.isSalesForecastBizCategory(biz)) {
                r++;
                continue;
            }
            int setSize = ModelProdSalesBizSuiteWalkSupport.suiteLengthAt(sheet, r, bizCol, lastRow);
            if (setSize <= 0) {
                break;
            }
            String salesBiz = biz == null ? "" : biz.trim();
            String plant = ModelProdSalesConstants.parseExclusiveSalesForecastPlant(salesBiz);
            String projectHint = projectHint(sheet, r, projectCol, modelCol, customerCol);
            if (plant == null) {
                errors.add(projectHint + "业务分类「" + salesBiz + "」须写成「销售预测（厂别）」。"
                        + "括号内写一个厂别名即可，对不上当前配置（"
                        + ModelProdSalesConstants.salesForecastPlantIdsJoined()
                        + "）也会按原名保留；不要留「需填写厂别」，也不要写多个厂别。");
            }
            r += setSize;
        }

        if (!errors.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            sb.append("生成产销表校验未通过（共 ").append(errors.size()).append(" 条）：\n");
            int limit = Math.min(errors.size(), 20);
            for (int i = 0; i < limit; i++) {
                sb.append(i + 1).append(". ").append(errors.get(i)).append('\n');
            }
            if (errors.size() > limit) {
                sb.append("…其余 ").append(errors.size() - limit).append(" 条省略");
            }
            throw new IllegalArgumentException(sb.toString().trim());
        }
        ModelProdSalesPlantConfigSupport plantCfg = ModelProdSalesPlantConfigSupport.tryGet();
        if (plantCfg != null) {
            plantCfg.assertSheetPlantsMatchConfig(sheet, bizCol);
        }
    }

    private static boolean rowHasBizCategory(Row header) {
        if (header == null) {
            return false;
        }
        short last = header.getLastCellNum();
        for (int c = 0; c < last; c++) {
            String h = ModelProdSalesCellReader.read(header.getSheet(), header.getRowNum(), c);
            if (h != null && ModelProdSalesConstants.COL_BIZ_CATEGORY.equals(h.trim())) {
                return true;
            }
        }
        return false;
    }

    private static int findBizCategoryHeaderRow(Sheet sheet) {
        int max = Math.min(sheet.getLastRowNum(), 40);
        for (int r = 0; r <= max; r++) {
            Row row = sheet.getRow(r);
            if (rowHasBizCategory(row)) {
                return r;
            }
        }
        return -1;
    }

    private static String projectHint(Sheet sheet, int row0,
                                      Integer projectCol, Integer modelCol, Integer customerCol) {
        StringBuilder sb = new StringBuilder();
        String project = projectCol == null ? null : ModelProdSalesCellReader.read(sheet, row0, projectCol);
        String model = modelCol == null ? null : ModelProdSalesCellReader.read(sheet, row0, modelCol);
        String customer = customerCol == null ? null : ModelProdSalesCellReader.read(sheet, row0, customerCol);
        if (project != null && !project.trim().isEmpty()) {
            sb.append("项目号 ").append(project.trim()).append(' ');
        }
        if (model != null && !model.trim().isEmpty()) {
            sb.append("机种 ").append(model.trim()).append(' ');
        }
        if (customer != null && !customer.trim().isEmpty()) {
            sb.append("客户 ").append(customer.trim()).append(' ');
        }
        if (sb.length() == 0) {
            sb.append("第 ").append(row0 + 1).append(" 行 ");
        }
        return sb.toString();
    }
}
