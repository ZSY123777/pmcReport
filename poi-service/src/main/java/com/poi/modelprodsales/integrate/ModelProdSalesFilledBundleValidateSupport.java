package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 第三步「生成产销表」前：校验已填写的项目汇总/月集成。
 * <ul>
 *   <li>销售预测业务分类括号内须唯一模糊匹配 1000/2000/5000/6000</li>
 *   <li>同套同列：瓶颈物料 ≤ 投产计划-DP 计算值（销售÷(光良率×模良率)）</li>
 * </ul>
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
        if (header == null) {
            return;
        }
        Map<String, Integer> colByHeader = new LinkedHashMap<String, Integer>();
        List<Integer> dynCols = new ArrayList<Integer>();
        short last = header.getLastCellNum();
        int fixedColCount = ModelProdSalesHeaderCatalog.fillFixedCount();
        for (int c = 0; c < last; c++) {
            String h = ModelProdSalesCellReader.read(sheet, headerRow0, c);
            if (h == null || h.trim().isEmpty()) {
                continue;
            }
            String t = h.trim();
            colByHeader.putIfAbsent(t, c);
            if (c >= fixedColCount) {
                dynCols.add(c);
            }
        }
        Integer bizCol = colByHeader.get(ModelProdSalesConstants.COL_BIZ_CATEGORY);
        Integer modelCol = ModelProdSalesConstants.findHeaderCol(colByHeader, "机种-DP/MRP");
        Integer customerCol = colByHeader.get("客户");
        Integer projectCol = ModelProdSalesConstants.findHeaderCol(colByHeader, "项目号");
        if (bizCol == null) {
            return;
        }
        int setSize = ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES.length;
        int lastRow = sheet.getLastRowNum();
        List<String> errors = new ArrayList<String>();

        for (int r = headerRow0 + 1; r <= lastRow; ) {
            String biz = ModelProdSalesCellReader.read(sheet, r, bizCol);
            if (!ModelProdSalesConstants.isSalesForecastBizCategory(biz)) {
                r++;
                continue;
            }
            String salesBiz = biz == null ? "" : biz.trim();
            String plant = ModelProdSalesConstants.parseExclusiveSalesForecastPlant(salesBiz);
            String projectHint = projectHint(sheet, r, projectCol, modelCol, customerCol);
            if (plant == null) {
                errors.add(projectHint + "业务分类「" + salesBiz + "」须改为「销售预测（厂别）」，"
                        + "括号内唯一模糊匹配 1000/2000/5000/6000 之一（可夹杂其他字符，不可多个）");
            }

            Map<String, Integer> bizRows = new LinkedHashMap<String, Integer>();
            for (int i = 0; i < setSize && r + i <= lastRow; i++) {
                String b = ModelProdSalesCellReader.read(sheet, r + i, bizCol);
                if (b != null && !b.trim().isEmpty()) {
                    bizRows.putIfAbsent(b.trim(), Integer.valueOf(r + i));
                }
            }
            Integer bnRow = findBizRow(bizRows, "瓶颈物料");
            Integer oyRow = findBizRow(bizRows, "Optics良率");
            Integer myRow = findBizRow(bizRows, "Module 良率");
            Integer salesRow = Integer.valueOf(r);

            for (Integer col : dynCols) {
                if (col == null) {
                    continue;
                }
                Double sales = readNumber(sheet, salesRow, col);
                Double bn = bnRow == null ? null : readNumber(sheet, bnRow, col);
                Double oy = oyRow == null ? null : readNumber(sheet, oyRow, col);
                Double my = myRow == null ? null : readNumber(sheet, myRow, col);
                if (bn == null || sales == null || oy == null || my == null) {
                    continue;
                }
                if (sales.doubleValue() <= 0 || oy.doubleValue() <= 0 || my.doubleValue() <= 0) {
                    continue;
                }
                double dp = sales.doubleValue() / (oy.doubleValue() * my.doubleValue());
                if (bn.doubleValue() > dp + 0.51) {
                    String label = ModelProdSalesCellReader.read(sheet, headerRow0, col);
                    errors.add(projectHint + "列「" + (label == null ? col : label.trim())
                            + "」：瓶颈投产-物料(" + formatNum(bn) + ") > 投产计划-DP("
                            + formatNum(Double.valueOf(dp)) + ")。须满足 瓶颈投产-物料 ≤ 投产计划-DP");
                }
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

    private static Integer findBizRow(Map<String, Integer> bizRows, String want) {
        if (bizRows == null || want == null) {
            return null;
        }
        Integer exact = bizRows.get(want);
        if (exact != null) {
            return exact;
        }
        String compactWant = compact(want);
        for (Map.Entry<String, Integer> e : bizRows.entrySet()) {
            if (e.getKey() == null) {
                continue;
            }
            if (compact(e.getKey()).equals(compactWant)) {
                return e.getValue();
            }
            if (ModelProdSalesConstants.isSalesForecastBizCategory(want)
                    && ModelProdSalesConstants.isSalesForecastBizCategory(e.getKey())) {
                return e.getValue();
            }
        }
        return null;
    }

    private static String compact(String s) {
        return s == null ? "" : s.replace(" ", "").replace("\u3000", "").trim().toUpperCase();
    }

    private static Double readNumber(Sheet sheet, int row0, int col) {
        String text = ModelProdSalesCellReader.read(sheet, row0, col);
        if (text == null) {
            return null;
        }
        String t = text.trim();
        if (t.isEmpty() || "-".equals(t) || "—".equals(t) || "－".equals(t)) {
            return null;
        }
        String compact = t.replace("%", "").replace(",", "").trim();
        boolean pct = t.contains("%");
        try {
            double v = Double.parseDouble(compact);
            if (pct) {
                v = v / 100.0;
            }
            if (Double.isNaN(v)) {
                return null;
            }
            return Double.valueOf(v);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String formatNum(Double v) {
        if (v == null) {
            return "-";
        }
        double d = v.doubleValue();
        if (Math.rint(d) == d) {
            return String.valueOf((long) d);
        }
        return String.format(java.util.Locale.ROOT, "%.4f", d);
    }
}
