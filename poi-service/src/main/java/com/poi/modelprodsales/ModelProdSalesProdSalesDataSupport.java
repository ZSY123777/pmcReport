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

/**
 * 从「产销数据 / 月集成」Sheet 抽取数据套（每套业务分类行随厂别扩展），供产销表表头与数据区使用。
 */
public final class ModelProdSalesProdSalesDataSupport {

    private ModelProdSalesProdSalesDataSupport() {
    }

    /**
     * 产销表（厂别）动态列覆盖的两个自然年，<strong>不随月向前滚</strong>。
     * <ul>
     *   <li>1 月：上年 + 当年（例：2027-01 → 2026、2027）</li>
     *   <li>2026 年及更早的 2～12 月：当年 + 次年（例：2026-09 → 2026、2027）</li>
     *   <li>2027 年起的 2～12 月：与同年 1 月相同，锁定上年 + 当年（例：2027-02 → 2026、2027，不滚成 2027、2028）</li>
     * </ul>
     * 项目周列是这三年再加紧接着的下一年，见 {@link #projectWeekYears}。
     */
    public static List<Integer> yearsCoveringRollingWindow(YearMonth periodYm) {
        YearMonth ym = periodYm != null ? periodYm : YearMonth.now();
        int y = ym.getYear();
        if (ym.getMonthValue() == 1 || y >= 2027) {
            return List.of(y - 1, y);
        }
        return List.of(y, y + 1);
    }

    /**
     * 项目表周列覆盖的自然年：厂别两个自然年，再加紧接着的下一年，每月四周，不按所选月截断。
     * 厂别为 2026、2027 时，项目是 2026、2027、2028。
     */
    public static List<Integer> projectWeekYears(YearMonth periodYm) {
        List<Integer> plant = yearsCoveringRollingWindow(periodYm);
        int first = plant.get(0);
        int last = plant.get(plant.size() - 1) + 1;
        List<Integer> years = new ArrayList<>();
        for (int y = first; y <= last; y++) {
            years.add(y);
        }
        return years;
    }

    /**
     * 分厂、集团汇总该用的年。月版本早于配置的生效起始月时，仍走 {@link #yearsCoveringRollingWindow}。
     */
    public static List<Integer> plantYearsForPeriod(YearMonth periodYm) {
        YearMonth ym = periodYm != null ? periodYm : YearMonth.now();
        ModelProdSalesYearWindowSupport.Snapshot snap = yearWindow();
        if (snap.beforeEffective(ym)) {
            return yearsCoveringRollingWindow(ym);
        }
        return new ArrayList<Integer>(snap.plantYears);
    }

    /**
     * 项目表该用的年。月版本早于配置的生效起始月时，仍走 {@link #projectWeekYears}。
     */
    public static List<Integer> projectYearsForPeriod(YearMonth periodYm) {
        YearMonth ym = periodYm != null ? periodYm : YearMonth.now();
        ModelProdSalesYearWindowSupport.Snapshot snap = yearWindow();
        if (snap.beforeEffective(ym)) {
            return projectWeekYears(ym);
        }
        return new ArrayList<Integer>(snap.projectYears);
    }

    private static ModelProdSalesYearWindowSupport.Snapshot yearWindow() {
        ModelProdSalesYearWindowSupport support = ModelProdSalesYearWindowSupport.tryGet();
        if (support == null) {
            return ModelProdSalesYearWindowSupport.defaults();
        }
        return support.current();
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
        // 填写模板 / 上传落库已统一为「项目」
        sheet = ModelProdSalesConstants.findProjectSummarySheet(wb);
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
     * 按固定表头行（第 14 行）与套内业务分类抽取数据套（兼容扩厂前后套长）。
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
        int modelCol = indexOfHeader(header, "机种-DP/MRP");
        int customerCol = indexOfHeader(header, "客户");
        int configCol = indexOfHeader(header, "配置");
        int bizCol = indexOfHeader(header, "业务分类");
        if (modelCol < 0 || customerCol < 0 || configCol < 0) {
            return out;
        }
        int majorCol = indexOfHeader(header, "大机种");
        if (majorCol < 0) {
            majorCol = modelCol;
        }
        Map<String, Integer> colByHeader = new LinkedHashMap<>();
        short lastCell = header.getLastCellNum();
        for (int c = 0; c < lastCell; c++) {
            String text = ModelProdSalesCellReader.read(sheet, headerRow0, c);
            if (text != null && !text.isBlank()) {
                colByHeader.putIfAbsent(text.trim(), c);
            }
        }
        int last = sheet.getLastRowNum();
        for (int r = headerRow0 + 1; r <= last; ) {
            if (bizCol >= 0) {
                String headBiz = ModelProdSalesCellReader.read(sheet, r, bizCol);
                if (!ModelProdSalesConstants.isSalesForecastBizCategory(headBiz)) {
                    r++;
                    continue;
                }
            }
            int setSize = bizCol >= 0
                    ? com.poi.modelprodsales.integrate.ModelProdSalesBizSuiteWalkSupport
                    .suiteLengthAt(sheet, r, bizCol, last)
                    : ModelProdSalesConstants.activeDateTemplateBizCategories().length;
            if (setSize <= 0) {
                break;
            }
            String major = ModelProdSalesCellReader.read(sheet, r, majorCol);
            String model = ModelProdSalesCellReader.read(sheet, r, modelCol);
            String customer = ModelProdSalesCellReader.read(sheet, r, customerCol);
            String config = ModelProdSalesCellReader.read(sheet, r, configCol);
            if (isBlank(major) && isBlank(model) && isBlank(customer) && isBlank(config)) {
                // 可能未对齐套边界：若业务分类列像首行则仍尝试
                if (bizCol >= 0) {
                    String biz = ModelProdSalesCellReader.read(sheet, r, bizCol);
                    if (!ModelProdSalesConstants.isSalesForecastBizCategory(biz)) {
                        r += setSize;
                        continue;
                    }
                } else {
                    r += setSize;
                    continue;
                }
            }
            Map<String, String> fixedFields = new LinkedHashMap<>();
            for (String h : ModelProdSalesHeaderCatalog.fillFixedHeaders()) {
                if (ModelProdSalesConstants.COL_BIZ_CATEGORY.equals(h)) {
                    continue;
                }
                Integer c = ModelProdSalesConstants.findHeaderCol(colByHeader, h);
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
                r += setSize;
                continue;
            }
            // 不按产品唯一键去重：同键多套并存（唯一键=全部项目信息列，仅标识）
            out.add(record);
            r += setSize;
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
