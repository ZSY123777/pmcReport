package com.poi.modelprodsales;

import com.poi.modelprodsales.integrate.ModelProdSalesCellReader;
import com.poi.modelprodsales.integrate.ModelProdSalesProductKey;
import com.poi.modelprodsales.integrate.ModelProdSalesRecord;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * 从「产销数据 / 月集成」Sheet 抽取数据套（每套 14 行业务分类），供产销表表头与数据区使用。
 */
public final class ModelProdSalesProdSalesDataSupport {

    private ModelProdSalesProdSalesDataSupport() {
    }

    /**
     * 月版本锚点覆盖的自然年（用于产销表动态列）：
     * 过期历史（本年优先，1–3 月可含上年）+ 向前滚 {@link ModelProdSalesPersonalDateTemplateSupport#ROLLING_MONTHS} 月。
     */
    public static List<Integer> yearsCoveringRollingWindow(YearMonth periodYm) {
        YearMonth ym = periodYm != null ? periodYm : YearMonth.now();
        Set<Integer> years = new TreeSet<>();
        for (YearMonth cur : ModelProdSalesPersonalDateTemplateSupport.resolveHistoryMonths(ym)) {
            years.add(cur.getYear());
        }
        for (YearMonth cur : ModelProdSalesPersonalDateTemplateSupport.resolveRollingMonths(ym)) {
            years.add(cur.getYear());
        }
        return new ArrayList<>(years);
    }

    public static List<ModelProdSalesRecord> extractRecords(Workbook wb) {
        if (wb == null) {
            return List.of();
        }
        Sheet sheet = findProdSalesSheet(wb);
        if (sheet == null) {
            return List.of();
        }
        return extractRecords(sheet);
    }

    public static Sheet findProdSalesSheet(Workbook wb) {
        if (wb == null) {
            return null;
        }
        String exact = ModelProdSalesConstants.SHEET_PROD_SALES_DATA;
        Sheet sheet = wb.getSheet(exact);
        if (sheet != null) {
            return sheet;
        }
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet s = wb.getSheetAt(i);
            if (s != null && s.getSheetName() != null && s.getSheetName().contains(exact)) {
                return s;
            }
        }
        return null;
    }

    /**
     * 按固定表头行（第 10 行）与每套 14 行业务分类抽取数据套。
     * 不按产品唯一键去重；同键多套并存。机种列映射为汇总「机种-DP/MRP」。
     */
    public static List<ModelProdSalesRecord> extractRecords(Sheet sheet) {
        List<ModelProdSalesRecord> out = new ArrayList<>();
        if (sheet == null) {
            return out;
        }
        int headerRow0 = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
        Row header = sheet.getRow(headerRow0);
        if (header == null) {
            return out;
        }
        int majorCol = indexOfHeader(header, "大机种");
        int modelCol = indexOfHeader(header, "机种");
        int customerCol = indexOfHeader(header, "客户");
        int configCol = indexOfHeader(header, "配置");
        int bizCol = indexOfHeader(header, "业务分类");
        if (majorCol < 0 || modelCol < 0 || customerCol < 0 || configCol < 0) {
            return out;
        }
        Map<String, Integer> colByHeader = new LinkedHashMap<>();
        short lastCell = header.getLastCellNum();
        for (int c = 0; c < lastCell; c++) {
            String text = ModelProdSalesCellReader.read(sheet, headerRow0, c);
            if (text != null && !text.isBlank()) {
                colByHeader.putIfAbsent(text.trim(), c);
            }
        }
        int setSize = ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES.length;
        int last = sheet.getLastRowNum();
        for (int r = headerRow0 + 1; r <= last; r += setSize) {
            String major = ModelProdSalesCellReader.read(sheet, r, majorCol);
            String model = ModelProdSalesCellReader.read(sheet, r, modelCol);
            String customer = ModelProdSalesCellReader.read(sheet, r, customerCol);
            String config = ModelProdSalesCellReader.read(sheet, r, configCol);
            if (isBlank(major) && isBlank(model) && isBlank(customer) && isBlank(config)) {
                // 可能未对齐套边界：若业务分类列像首行则仍尝试
                if (bizCol >= 0) {
                    String biz = ModelProdSalesCellReader.read(sheet, r, bizCol);
                    if (!ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES[0].equals(biz)) {
                        continue;
                    }
                } else {
                    continue;
                }
            }
            Map<String, String> fixedFields = new LinkedHashMap<>();
            for (String h : ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS) {
                if (ModelProdSalesConstants.COL_BIZ_CATEGORY.equals(h)) {
                    continue;
                }
                Integer c = colByHeader.get(h);
                if (c == null) {
                    continue;
                }
                String v = ModelProdSalesCellReader.read(sheet, r, c);
                if (v != null && !v.isBlank()) {
                    fixedFields.put(h, v.trim());
                }
            }
            ModelProdSalesRecord record = new ModelProdSalesRecord(
                    major, model, customer, config, null, Integer.valueOf(r), null, null, false, fixedFields);
            if (!record.hasAnyKey() && ModelProdSalesProductKey.isBlank(record.productUniqueKey())) {
                continue;
            }
            // 不按产品唯一键去重：同键多套并存（唯一键=全部主数据列，仅标识）
            out.add(record);
        }
        return out;
    }

    private static int indexOfHeader(Row header, String name) {
        if (header == null || name == null) {
            return -1;
        }
        short last = header.getLastCellNum();
        for (int c = 0; c < last; c++) {
            String text = ModelProdSalesCellReader.read(header.getSheet(), header.getRowNum(), c);
            if (name.equals(text)) {
                return c;
            }
        }
        return -1;
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
