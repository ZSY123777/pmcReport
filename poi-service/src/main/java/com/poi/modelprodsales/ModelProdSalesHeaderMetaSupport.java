package com.poi.modelprodsales;

import com.poi.entity.ModelProdSalesHeaderCol;
import com.poi.entity.ModelProdSalesHeaderStep;
import com.poi.mapper.ModelProdSalesHeaderColMapper;
import com.poi.mapper.ModelProdSalesHeaderStepMapper;
import com.poi.modelprodsales.integrate.ModelProdSalesLayout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 表头配置：读库展开（列字母/序号/分行合并/隐藏/组合）+ 保存编辑。
 */
@Component
public class ModelProdSalesHeaderMetaSupport {

    @Autowired
    private ModelProdSalesHeaderStepMapper stepMapper;

    @Autowired
    private ModelProdSalesHeaderColMapper colMapper;

    public Map<String, Object> buildStepMeta(String stepKey, YearMonth periodYm) {
        String key = stepKey == null ? "" : stepKey.trim().toLowerCase(Locale.ROOT);
        ModelProdSalesHeaderStep step = stepMapper.selectByStepKey(key);
        if (step == null) {
            throw new IllegalArgumentException("未知步骤表头：" + stepKey + "（请确认已执行 sql/model_prod_sales_header.sql）");
        }
        YearMonth period = periodYm != null ? periodYm : YearMonth.now();
        List<String> scopes = scopesForStep(key);
        List<Map<String, Object>> tables = new ArrayList<>();
        List<Map<String, Object>> editable = new ArrayList<>();
        for (String scope : scopes) {
            List<ModelProdSalesHeaderCol> cols = colMapper.selectByScope(scope);
            if (cols == null || cols.isEmpty()) {
                throw new IllegalStateException("表头配置为空 scope=" + scope
                        + "，请先在库中执行 sql/model_prod_sales_header.sql");
            }
            tables.add(expandScopeTable(scope, cols, period));
            editable.addAll(toEditableRows(scope, cols));
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("step_key", key);
        out.put("title", step.getTitle());
        out.put("note", step.getNote() == null ? "" : step.getNote());
        out.put("needs_period", Boolean.TRUE.equals(step.getNeedsPeriod()));
        out.put("period", period.toString());
        out.put("tables", tables);
        out.put("editable_rows", editable);
        int maxCols = 0;
        for (Map<String, Object> t : tables) {
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> cells = (List<Map<String, Object>>) t.get("cells");
            if (cells != null) {
                maxCols = Math.max(maxCols, cells.size());
            }
        }
        out.put("col_count", maxCols);
        return out;
    }

    /**
     * 保存可编辑字段：表头名 / 分行|合并 / 隐藏。
     * 动态展开规则行改一次，影响展开出的全部动态列。
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> saveColEdits(List<Map<String, Object>> edits) {
        if (edits == null || edits.isEmpty()) {
            throw new IllegalArgumentException("没有可保存的修改");
        }
        int updated = 0;
        for (Map<String, Object> edit : edits) {
            if (edit == null || edit.get("id") == null) {
                continue;
            }
            Long id = Long.valueOf(String.valueOf(edit.get("id")));
            ModelProdSalesHeaderCol row = colMapper.selectById(id);
            if (row == null || !Boolean.TRUE.equals(row.getEnabled())) {
                throw new IllegalArgumentException("配置行不存在 id=" + id);
            }
            if (edit.containsKey("header_name")) {
                String name = String.valueOf(edit.get("header_name")).trim();
                if (!StringUtils.hasText(name)) {
                    throw new IllegalArgumentException("表头名不能为空 id=" + id);
                }
                row.setHeaderName(name);
            }
            if (edit.containsKey("row_mode")) {
                String mode = String.valueOf(edit.get("row_mode")).trim();
                if (!"分行".equals(mode) && !"合并".equals(mode)) {
                    throw new IllegalArgumentException("row_mode 只能是 分行/合并 id=" + id);
                }
                row.setRowMode(mode);
            }
            if (edit.containsKey("is_hidden")) {
                Object h = edit.get("is_hidden");
                boolean hidden = h instanceof Boolean ? (Boolean) h
                        : "1".equals(String.valueOf(h)) || "true".equalsIgnoreCase(String.valueOf(h))
                        || "隐藏".equals(String.valueOf(h));
                row.setIsHidden(hidden);
            }
            row.setUpdatedAt(LocalDateTime.now());
            colMapper.updateById(row);
            updated++;
        }
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("updated", updated);
        return meta;
    }

    /** 供生成/校验：按 scope 取启用中的配置行（已按 sort_order） */
    public List<ModelProdSalesHeaderCol> loadScope(String scopeKey) {
        List<ModelProdSalesHeaderCol> cols = colMapper.selectByScope(scopeKey);
        if (cols == null || cols.isEmpty()) {
            throw new IllegalStateException("表头配置为空 scope=" + scopeKey);
        }
        return cols;
    }

    /**
     * 固定列（无 expand_rule）表头数组，按列下标对齐；空名保留空串。
     */
    public String[] fixedHeaderNames(String scopeKey) {
        List<ModelProdSalesHeaderCol> cols = loadScope(scopeKey);
        int max = -1;
        for (ModelProdSalesHeaderCol c : cols) {
            if (c.getExpandRule() != null && !c.getExpandRule().isBlank()) {
                continue;
            }
            if (c.getColIndex() != null) {
                max = Math.max(max, c.getColIndex());
            }
        }
        if (max < 0) {
            return new String[0];
        }
        String[] headers = new String[max + 1];
        for (int i = 0; i < headers.length; i++) {
            headers[i] = "";
        }
        for (ModelProdSalesHeaderCol c : cols) {
            if (c.getExpandRule() != null && !c.getExpandRule().isBlank()) {
                continue;
            }
            if (c.getColIndex() == null) {
                continue;
            }
            headers[c.getColIndex()] = c.getHeaderName() == null ? "" : c.getHeaderName();
        }
        return headers;
    }

    public boolean[] fixedMergeFlags(String scopeKey) {
        String[] names = fixedHeaderNames(scopeKey);
        boolean[] merge = new boolean[names.length];
        List<ModelProdSalesHeaderCol> cols = loadScope(scopeKey);
        for (ModelProdSalesHeaderCol c : cols) {
            if (c.getExpandRule() != null && !c.getExpandRule().isBlank()) {
                continue;
            }
            if (c.getColIndex() == null) {
                continue;
            }
            merge[c.getColIndex()] = "合并".equals(c.getRowMode());
        }
        return merge;
    }

    public String expandRuleHeaderName(String scopeKey, String expandRule) {
        if (scopeKey == null || expandRule == null || expandRule.isBlank()) {
            return null;
        }
        for (ModelProdSalesHeaderCol c : loadScope(scopeKey)) {
            if (expandRule.equals(c.getExpandRule())) {
                return c.getHeaderName();
            }
        }
        return null;
    }

    /** 动态展开规则行的隐藏开关（改一次影响该规则展开的全部列） */
    public boolean expandRuleHidden(String scopeKey, String expandRule) {
        if (scopeKey == null || expandRule == null || expandRule.isBlank()) {
            return false;
        }
        for (ModelProdSalesHeaderCol c : loadScope(scopeKey)) {
            if (expandRule.equals(c.getExpandRule())) {
                return Boolean.TRUE.equals(c.getIsHidden());
            }
        }
        return false;
    }

    public boolean[] fixedHiddenFlags(String scopeKey) {
        String[] names = fixedHeaderNames(scopeKey);
        boolean[] hidden = new boolean[names.length];
        List<ModelProdSalesHeaderCol> cols = loadScope(scopeKey);
        for (ModelProdSalesHeaderCol c : cols) {
            if (c.getExpandRule() != null && !c.getExpandRule().isBlank()) {
                continue;
            }
            if (c.getColIndex() == null) {
                continue;
            }
            hidden[c.getColIndex()] = Boolean.TRUE.equals(c.getIsHidden());
        }
        return hidden;
    }

    static List<String> scopesForStep(String stepKey) {
        switch (stepKey) {
            case "public":
                return List.of("public");
            case "master":
                return List.of("master");
            case "export":
            case "output":
            case "confirm":
                return List.of("plant");
            case "rollup":
                return List.of("plant", "fill");
            default:
                throw new IllegalArgumentException("未知步骤：" + stepKey);
        }
    }

    private List<Map<String, Object>> toEditableRows(String scope, List<ModelProdSalesHeaderCol> cols) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (ModelProdSalesHeaderCol c : cols) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", c.getId());
            m.put("scope_key", scope);
            m.put("section_name", c.getSectionName());
            m.put("col_letter", c.getColLetter());
            m.put("col_index", c.getColIndex());
            m.put("col_no", c.getColIndex() == null ? null : c.getColIndex() + 1);
            m.put("header_name", c.getHeaderName());
            m.put("row_mode", c.getRowMode());
            m.put("is_hidden", Boolean.TRUE.equals(c.getIsHidden()));
            m.put("expand_rule", c.getExpandRule());
            m.put("dynamic", c.getExpandRule() != null && !c.getExpandRule().isBlank());
            rows.add(m);
        }
        return rows;
    }

    private Map<String, Object> expandScopeTable(String scope, List<ModelProdSalesHeaderCol> defs, YearMonth period) {
        List<Map<String, Object>> cells = new ArrayList<>();
        String section = null;
        int nextIndex = 0;
        for (ModelProdSalesHeaderCol def : defs) {
            if (section == null && def.getSectionName() != null && !def.getSectionName().isBlank()) {
                section = def.getSectionName().trim();
            }
            String rule = def.getExpandRule() == null ? "" : def.getExpandRule().trim();
            boolean hidden = Boolean.TRUE.equals(def.getIsHidden());
            if (rule.isEmpty()) {
                int idx = def.getColIndex() != null ? def.getColIndex() : nextIndex;
                String letter = def.getColLetter();
                if (letter == null || letter.isBlank()) {
                    letter = excelColLetter(idx);
                }
                cells.add(cell(def.getId(), letter, idx, def.getHeaderName(), def.getRowMode(), hidden, false, true));
                nextIndex = idx + 1;
                continue;
            }
            List<String> names = expandNames(rule, period, def.getHeaderName());
            boolean nameEditable = isNameEditableRule(rule);
            int start = def.getColIndex() != null ? def.getColIndex() : nextIndex;
            for (int i = 0; i < names.size(); i++) {
                int idx = start + i;
                cells.add(cell(def.getId(), excelColLetter(idx), idx, names.get(i), def.getRowMode(),
                        hidden, true, nameEditable));
            }
            nextIndex = start + names.size();
        }
        applyGroups(cells);
        Map<String, Object> table = new LinkedHashMap<>();
        if (section != null) {
            table.put("name", section);
        }
        table.put("scope_key", scope);
        table.put("cells", cells);
        table.put("sample_set", buildSampleSet(scope, cells));
        return table;
    }

    /** 连续相同「隐藏/显示」划为一组：组合1、组合2… */
    private static void applyGroups(List<Map<String, Object>> cells) {
        int groupNo = 0;
        Boolean prevHidden = null;
        for (Map<String, Object> cell : cells) {
            boolean hidden = Boolean.TRUE.equals(cell.get("is_hidden"));
            if (prevHidden == null || hidden != prevHidden) {
                groupNo++;
                prevHidden = hidden;
            }
            String vis = hidden ? "隐藏" : "显示";
            cell.put("visibility", vis);
            cell.put("group_no", groupNo);
            cell.put("group_label", "组合" + groupNo + "(" + vis + ")");
        }
    }

    private static List<String> expandNames(String rule, YearMonth period, String configuredName) {
        switch (rule) {
            case "plant_months": {
                List<String> out = new ArrayList<>();
                for (Integer y : ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(period)) {
                    for (int m = 1; m <= 12; m++) {
                        out.add(ModelProdSalesLayout.monthHeaderText(y, m));
                    }
                }
                return out;
            }
            case "plant_total":
                return List.of(StringUtils.hasText(configuredName) ? configuredName.trim() : "Total");
            case "plant_remark":
                return List.of(StringUtils.hasText(configuredName) ? configuredName.trim() : "备注");
            case "plant_weeks": {
                List<String> out = new ArrayList<>();
                for (Integer y : ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(period)) {
                    for (int m = 1; m <= 12; m++) {
                        for (int w = 0; w < ModelProdSalesLayout.WEEKS_PER_MONTH; w++) {
                            out.add(ModelProdSalesLayout.weekHeaderText(y, m, w));
                        }
                    }
                }
                return out;
            }
            case "fill_history_weeks": {
                List<String> out = new ArrayList<>();
                for (YearMonth ym : ModelProdSalesPersonalDateTemplateSupport.resolveHistoryMonths(period)) {
                    for (int w = 0; w < ModelProdSalesLayout.WEEKS_PER_MONTH; w++) {
                        out.add(ModelProdSalesLayout.weekHeaderText(ym.getYear(), ym.getMonthValue(), w));
                    }
                }
                return out;
            }
            case "fill_near_weeks": {
                List<String> out = new ArrayList<>();
                List<YearMonth> rolling = ModelProdSalesPersonalDateTemplateSupport.resolveRollingMonths(period);
                int near = Math.min(ModelProdSalesPersonalDateTemplateSupport.NEAR_TERM_WEEK_MONTHS, rolling.size());
                for (int i = 0; i < near; i++) {
                    YearMonth ym = rolling.get(i);
                    for (int w = 0; w < ModelProdSalesLayout.WEEKS_PER_MONTH; w++) {
                        out.add(ModelProdSalesLayout.weekHeaderText(ym.getYear(), ym.getMonthValue(), w));
                    }
                }
                return out;
            }
            case "fill_far_months": {
                List<String> out = new ArrayList<>();
                List<YearMonth> rolling = ModelProdSalesPersonalDateTemplateSupport.resolveRollingMonths(period);
                int near = Math.min(ModelProdSalesPersonalDateTemplateSupport.NEAR_TERM_WEEK_MONTHS, rolling.size());
                for (int i = near; i < rolling.size(); i++) {
                    YearMonth ym = rolling.get(i);
                    out.add(ModelProdSalesLayout.monthHeaderText(ym.getYear(), ym.getMonthValue()));
                }
                return out;
            }
            default:
                throw new IllegalStateException("未知 expand_rule=" + rule);
        }
    }

    private static Map<String, Object> cell(Long configId, String col, int index, String name,
                                            String rowMode, boolean hidden, boolean dynamic,
                                            boolean nameEditable) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("config_id", configId);
        m.put("col", col == null ? "" : col);
        m.put("index", index);
        m.put("col_no", index + 1);
        m.put("name", name == null ? "" : name);
        m.put("row_mode", rowMode == null ? "" : rowMode);
        m.put("is_hidden", hidden);
        m.put("visibility", hidden ? "隐藏" : "显示");
        m.put("dynamic", dynamic);
        m.put("name_editable", nameEditable);
        m.put("sample", sampleValueFor(name, 0));
        return m;
    }

    /** 月/周等按期间展开的列名不可手改；固定列与 Total/备注可改 */
    private static boolean isNameEditableRule(String rule) {
        if (rule == null || rule.isBlank()) {
            return true;
        }
        return "plant_total".equals(rule) || "plant_remark".equals(rule);
    }

    /**
     * 完整一套示例：plant=8 类类别；fill=全部业务分类；master/public=单行。
     * 数量列遵守：月份 = 该月四周之和；Total = 全部月份之和。
     */
    private static Map<String, Object> buildSampleSet(String scope, List<Map<String, Object>> cells) {
        List<String> categories = sampleCategories(scope);
        int n = Math.max(1, categories.size());
        List<List<String>> rows = new ArrayList<>();
        for (int r = 0; r < n; r++) {
            rows.add(buildSampleRow(cells, categories, r));
        }
        List<String> values = new ArrayList<>();
        if (!rows.isEmpty()) {
            values.addAll(rows.get(0));
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("categories", categories);
        out.put("values", values);
        out.put("rows", rows);
        out.put("row_count", n);
        out.put("note", "示例数量：月份=该月四周之和；Total=全部月份之和");
        return out;
    }

    private static List<String> buildSampleRow(List<Map<String, Object>> cells,
                                               List<String> categories, int rowInSet) {
        int colCount = cells.size();
        String[] out = new String[colCount];
        long[] weekVals = new long[colCount];
        boolean[] isWeek = new boolean[colCount];
        boolean[] isMonth = new boolean[colCount];
        boolean[] isTotal = new boolean[colCount];
        YearMonth[] weekYm = new YearMonth[colCount];
        YearMonth[] monthYm = new YearMonth[colCount];

        for (int c = 0; c < colCount; c++) {
            Map<String, Object> cell = cells.get(c);
            String name = cell.get("name") == null ? "" : String.valueOf(cell.get("name")).trim();
            String mode = cell.get("row_mode") == null ? "" : String.valueOf(cell.get("row_mode"));
            if (isCategoryHeaderName(name)) {
                out[c] = categories.isEmpty() ? sampleValueFor(name, rowInSet) : categories.get(rowInSet);
                continue;
            }
            if ("合并".equals(mode) && !isPeriodNumericHeader(name)) {
                out[c] = sampleValueFor(name, 0);
                continue;
            }
            if ("备注".equals(name)) {
                out[c] = sampleValueFor(name, rowInSet);
                continue;
            }
            if ("Total".equals(name)) {
                isTotal[c] = true;
                out[c] = "0";
                continue;
            }
            YearMonth ymWeek = parseWeekHeader(name);
            if (ymWeek != null) {
                isWeek[c] = true;
                weekYm[c] = ymWeek;
                int wIdx = parseWeekIndex(name);
                long v = sampleWeekValue(rowInSet, ymWeek, wIdx);
                weekVals[c] = v;
                out[c] = Long.toString(v);
                continue;
            }
            YearMonth ymMonth = parseMonthHeader(name);
            if (ymMonth != null) {
                isMonth[c] = true;
                monthYm[c] = ymMonth;
                out[c] = "0";
                continue;
            }
            out[c] = sampleValueFor(name, rowInSet);
        }

        // 月份 = 该月四个周之和（有周列时）；无对应周则给独立月示意
        java.util.Map<YearMonth, Long> monthFromWeeks = new java.util.LinkedHashMap<>();
        for (int c = 0; c < colCount; c++) {
            if (!isWeek[c] || weekYm[c] == null) {
                continue;
            }
            monthFromWeeks.merge(weekYm[c], weekVals[c], Long::sum);
        }
        long monthTotalSum = 0L;
        boolean anyMonth = false;
        for (int c = 0; c < colCount; c++) {
            if (!isMonth[c] || monthYm[c] == null) {
                continue;
            }
            anyMonth = true;
            Long fromWeeks = monthFromWeeks.get(monthYm[c]);
            long monthVal = fromWeeks != null ? fromWeeks : sampleMonthValueWithoutWeeks(rowInSet, monthYm[c]);
            out[c] = Long.toString(monthVal);
            monthTotalSum += monthVal;
        }
        // Total = 全部月份之和；若无月份列（仅周）则退化为全部周之和
        if (!anyMonth) {
            for (int c = 0; c < colCount; c++) {
                if (isWeek[c]) {
                    monthTotalSum += weekVals[c];
                }
            }
        }
        for (int c = 0; c < colCount; c++) {
            if (isTotal[c]) {
                out[c] = Long.toString(monthTotalSum);
            }
        }

        List<String> row = new ArrayList<>(colCount);
        for (String s : out) {
            row.add(s == null ? "" : s);
        }
        return row;
    }

    private static boolean isPeriodNumericHeader(String name) {
        if (name == null) {
            return false;
        }
        if ("Total".equals(name) || "备注".equals(name)) {
            return true;
        }
        return parseWeekHeader(name) != null || parseMonthHeader(name) != null;
    }

    /** 周表示意：同行同月四周可加总；不同行/月略有差异便于辨认 */
    private static long sampleWeekValue(int rowInSet, YearMonth ym, int weekIndex) {
        int w = weekIndex < 0 ? 0 : weekIndex;
        return (rowInSet + 1L) * 10L + (ym.getMonthValue()) + w;
    }

    private static long sampleMonthValueWithoutWeeks(int rowInSet, YearMonth ym) {
        // 无四周对照时：按「四周同值」口径给月合计示意
        long oneWeek = sampleWeekValue(rowInSet, ym, 0);
        return oneWeek * ModelProdSalesLayout.WEEKS_PER_MONTH;
    }

    /** 周表头如 26/1/1、26/1/8 → YearMonth */
    private static YearMonth parseWeekHeader(String name) {
        if (name == null) {
            return null;
        }
        String[] parts = name.trim().split("/");
        if (parts.length != 3) {
            return null;
        }
        try {
            int yy = Integer.parseInt(parts[0].trim());
            int month = Integer.parseInt(parts[1].trim());
            Integer.parseInt(parts[2].trim());
            if (month < 1 || month > 12) {
                return null;
            }
            int year = yy < 100 ? 2000 + yy : yy;
            return YearMonth.of(year, month);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static int parseWeekIndex(String name) {
        if (name == null) {
            return 0;
        }
        String[] parts = name.trim().split("/");
        if (parts.length != 3) {
            return 0;
        }
        try {
            int day = Integer.parseInt(parts[2].trim());
            if (day <= 1) {
                return 0;
            }
            if (day <= 8) {
                return 1;
            }
            if (day <= 15) {
                return 2;
            }
            return 3;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** 月表头 YYYY-MM */
    private static YearMonth parseMonthHeader(String name) {
        if (name == null) {
            return null;
        }
        String h = name.trim();
        if (h.length() != 7 || h.charAt(4) != '-') {
            return null;
        }
        try {
            return YearMonth.parse(h);
        } catch (Exception e) {
            return null;
        }
    }

    private static List<String> sampleCategories(String scope) {
        if ("plant".equals(scope)) {
            return new ArrayList<>(java.util.Arrays.asList(ModelProdSalesLayout.ITEM_LABELS));
        }
        if ("fill".equals(scope)) {
            return new ArrayList<>(java.util.Arrays.asList(ModelProdSalesConstants.activeDateTemplateBizCategories()));
        }
        return new ArrayList<>();
    }

    private static boolean isCategoryHeaderName(String name) {
        return "类别".equals(name) || "业务分类".equals(name);
    }

    /** 弹窗示例数据：按表头 + 套内行号给示意值（非真实业务） */
    private static String sampleValueFor(String header, int rowInSet) {
        if (header == null || header.isBlank()) {
            return "";
        }
        String h = header.trim();
        switch (h) {
            case "部门":
                return "光学";
            case "速率":
                return "高";
            case "量产PC":
            case "RD/智禾 PC":
            case "未清销售PO":
            case "未清销售PC":
                return "张三";
            case "项目号":
                return "P2026001";
            case "SM/MM":
                return "SM";
            case "平台":
                return "平台A";
            case "大机种":
                return "机种族X";
            case "机种-DP/MRP":
            case "机种":
                return "ABC-1000";
            case "客户":
                return "示例客户";
            case "配置":
                return "标准";
            case "上月未开工单":
            case "WIP(换算成模块产出)":
            case "Module 库存":
            case "VIM库存":
                return "120";
            case "Total良率":
                return "98.5%";
            case "PIC版本":
            case "版本":
                return "V1.0";
            case "倍数":
                return "";
            case "业务分类":
            case "类别":
                return "销售预测";
            case "厂区":
            case "厂区-DP":
                return "1000";
            case "国别":
                return "CN";
            case "系列":
                return "系列A";
            case "光源类型":
                return "LED";
            case "模块类型":
                return "SM";
            case "项目描述":
                return "示例项目描述";
            case "状态":
                return "量产";
            case "应用场景":
                return "车载";
            case "备注":
                return "示例备注";
            case "Total":
                return "0";
            default:
                break;
        }
        return rowInSet == 0 ? "示例" : ("示例" + (rowInSet + 1));
    }

    static String excelColLetter(int index0) {
        if (index0 < 0) {
            return "";
        }
        int n = index0 + 1;
        StringBuilder sb = new StringBuilder();
        while (n > 0) {
            int r = (n - 1) % 26;
            sb.insert(0, (char) ('A' + r));
            n = (n - 1) / 26;
        }
        return sb.toString();
    }
}
