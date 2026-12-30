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

import javax.annotation.PostConstruct;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 表头配置：读库展开（列字母/序号/分行合并/隐藏/组合）+ 保存编辑。
 */
@Component
public class ModelProdSalesHeaderMetaSupport {

    @Autowired
    private ModelProdSalesHeaderStepMapper stepMapper;

    @Autowired
    private ModelProdSalesHeaderColMapper colMapper;

    /** 项目信息在线填写：首次未勾必填时，按语义种上原先那几列。 */
    private static final String[] SUITE_REQUIRED_SEEDS = {
            "部门", "速率", "项目号", "RD/智禾 PC", "大机种", "机种-DP/MRP", "客户", "配置"
    };

    @PostConstruct
    void publishHeaderNames() {
        ensureGroupScope();
        ensureSheetShape();
        ensureLinkKeys();
        ensureSuiteRequiredDefaults();
        refreshAliasCache();
    }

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
     * 保存可编辑字段：表头名，以及固定列从左到右的顺序。
     * 顺序按表头名同步到项目表和填写模板。月份、周仍排在固定列后面。
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> saveColEdits(List<Map<String, Object>> edits, List<Long> order) {
        boolean hasEdits = edits != null && !edits.isEmpty();
        boolean hasOrder = order != null && !order.isEmpty();
        if (!hasEdits && !hasOrder) {
            throw new IllegalArgumentException("没有可保存的修改");
        }
        int updated = 0;
        if (hasEdits) {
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
                    String old = row.getHeaderName() == null ? "" : row.getHeaderName().trim();
                    if (!name.equals(old)) {
                        applyRename(row, name);
                        row = colMapper.selectById(id);
                        if (row == null || !Boolean.TRUE.equals(row.getEnabled())) {
                            throw new IllegalArgumentException("配置行不存在 id=" + id);
                        }
                    }
                }
                if (edit.containsKey("row_mode")) {
                    String mode = String.valueOf(edit.get("row_mode")).trim();
                    if (!"分行".equals(mode) && !"合并".equals(mode)) {
                        throw new IllegalArgumentException("row_mode 只能是 分行/合并 id=" + id);
                    }
                    row.setRowMode(mode);
                }
                if (edit.containsKey("link_key")) {
                    String linkKey = String.valueOf(edit.get("link_key")).trim();
                    if (!StringUtils.hasText(linkKey)) {
                        throw new IllegalArgumentException("关联不能是空的");
                    }
                    row.setLinkKey(linkKey);
                }
                if (edit.containsKey("is_hidden")) {
                    Object h = edit.get("is_hidden");
                    boolean hidden = h instanceof Boolean ? (Boolean) h
                            : "1".equals(String.valueOf(h)) || "true".equalsIgnoreCase(String.valueOf(h))
                            || "隐藏".equals(String.valueOf(h));
                    row.setIsHidden(hidden);
                }
                if (edit.containsKey("is_required")) {
                    Object r = edit.get("is_required");
                    boolean required = r instanceof Boolean ? (Boolean) r
                            : "1".equals(String.valueOf(r)) || "true".equalsIgnoreCase(String.valueOf(r))
                            || "必填".equals(String.valueOf(r));
                    row.setIsRequired(required);
                }
                row.setUpdatedAt(LocalDateTime.now());
                colMapper.updateById(row);
                updated++;
            }
        }
        int moved = hasOrder ? applyColumnOrder(order) : 0;
        refreshAliasCache();
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("updated", updated);
        meta.put("moved", moved);
        return meta;
    }

    /**
     * 按配置顺序重排固定列。项目、分厂、集团汇总各排各的，不带动另一套。
     * 月份、周的展开列不参与换位。
     */
    private int applyColumnOrder(List<Long> orderedIds) {
        List<ModelProdSalesHeaderCol> all = colMapper.selectEnabled();
        if (all == null) {
            all = Collections.emptyList();
        }
        Map<Long, ModelProdSalesHeaderCol> byId = new HashMap<Long, ModelProdSalesHeaderCol>();
        for (ModelProdSalesHeaderCol row : all) {
            if (row != null && row.getId() != null) {
                byId.put(row.getId(), row);
            }
        }
        Map<String, List<ModelProdSalesHeaderCol>> grouped = new LinkedHashMap<String, List<ModelProdSalesHeaderCol>>();
        Set<Long> seen = new HashSet<Long>();
        for (Long id : orderedIds) {
            if (id == null || !seen.add(id)) {
                throw new IllegalArgumentException("列顺序有重复");
            }
            ModelProdSalesHeaderCol row = byId.get(id);
            if (row == null || (row.getExpandRule() != null && !row.getExpandRule().isBlank())) {
                throw new IllegalArgumentException("只能调整固定列的位置");
            }
            String scope = row.getScopeKey() == null ? "" : row.getScopeKey();
            List<ModelProdSalesHeaderCol> bucket = grouped.get(scope);
            if (bucket == null) {
                bucket = new ArrayList<ModelProdSalesHeaderCol>();
                grouped.put(scope, bucket);
            }
            bucket.add(row);
        }
        int moved = 0;
        for (Map.Entry<String, List<ModelProdSalesHeaderCol>> entry : grouped.entrySet()) {
            List<ModelProdSalesHeaderCol> fixed = fixedRows(all, entry.getKey());
            if (entry.getValue().size() != fixed.size()) {
                throw new IllegalArgumentException("列顺序不完整");
            }
            moved += writeFixedPositions(entry.getValue());
        }
        return moved;
    }

    /** 按给定表头顺序重排。顺序里没有的列，保持原来的相对位置，接在后面。 */
    static List<String> alignHeaderOrder(List<String> currentNames, List<String> canonicalOrder) {
        List<String> current = currentNames == null ? Collections.<String>emptyList() : currentNames;
        List<String> order = canonicalOrder == null ? Collections.<String>emptyList() : canonicalOrder;
        List<String> out = new ArrayList<String>();
        boolean[] used = new boolean[current.size()];
        for (String want : order) {
            for (int i = 0; i < current.size(); i++) {
                if (used[i]) {
                    continue;
                }
                if (ModelProdSalesHeaderNames.same(want, current.get(i))) {
                    out.add(current.get(i));
                    used[i] = true;
                    break;
                }
            }
        }
        for (int i = 0; i < current.size(); i++) {
            if (!used[i]) {
                out.add(current.get(i));
            }
        }
        return out;
    }

    private static List<ModelProdSalesHeaderCol> fixedRows(List<ModelProdSalesHeaderCol> all, String scope) {
        List<ModelProdSalesHeaderCol> out = new ArrayList<ModelProdSalesHeaderCol>();
        for (ModelProdSalesHeaderCol row : all) {
            if (row == null || !scope.equals(row.getScopeKey())) {
                continue;
            }
            if (row.getExpandRule() != null && !row.getExpandRule().isBlank()) {
                continue;
            }
            if (row.getColIndex() == null) {
                continue;
            }
            out.add(row);
        }
        out.sort(Comparator.comparing(ModelProdSalesHeaderCol::getColIndex));
        return out;
    }

    private int writeFixedPositions(List<ModelProdSalesHeaderCol> rows) {
        LocalDateTime now = LocalDateTime.now();
        int n = 0;
        for (int i = 0; i < rows.size(); i++) {
            ModelProdSalesHeaderCol row = rows.get(i);
            row.setColIndex(i);
            row.setColLetter(excelColLetter(i));
            row.setSortOrder(i + 1);
            row.setUpdatedAt(now);
            colMapper.updateById(row);
            n++;
        }
        return n;
    }

    /** 只改这一套里的这一列，项目、分厂、集团汇总互不带动。旧名记在这一列上。 */
    private void applyRename(ModelProdSalesHeaderCol source, String newName) {
        if (source == null) {
            return;
        }
        String scope = source.getScopeKey();
        List<ModelProdSalesHeaderCol> rows = colMapper.selectByScope(scope);
        if (rows != null) {
            for (ModelProdSalesHeaderCol row : rows) {
                if (row == null || !newName.equals(text(row.getHeaderName()))) {
                    continue;
                }
                if (source.getId() != null && source.getId().equals(row.getId())) {
                    continue;
                }
                throw new IllegalArgumentException("这一套里已经有表头「" + newName + "」");
            }
        }
        String oldName = text(source.getHeaderName());
        source.setFormerNames(appendFormer(source.getFormerNames(), oldName, newName));
        source.setHeaderName(newName);
        source.setUpdatedAt(LocalDateTime.now());
        colMapper.updateById(source);
    }

    void refreshAliasCache() {
        try {
            List<ModelProdSalesHeaderCol> rows = colMapper.selectEnabled();
            Map<String, Map<String, String>> scopes = new LinkedHashMap<String, Map<String, String>>();
            Map<String, String> masterByLink = new LinkedHashMap<String, String>();
            Map<String, String> crossLink = new LinkedHashMap<String, String>();
            if (rows != null) {
                for (ModelProdSalesHeaderCol row : rows) {
                    if (row == null || !StringUtils.hasText(row.getHeaderName())) {
                        continue;
                    }
                    if (row.getExpandRule() != null && !row.getExpandRule().isBlank()) {
                        continue;
                    }
                    String current = row.getHeaderName().trim();
                    String scope = row.getScopeKey() == null ? "" : row.getScopeKey();
                    String link = row.getLinkKey() == null ? "" : row.getLinkKey().trim();
                    if ("master".equals(scope) && !link.isEmpty() && !masterByLink.containsKey(link)) {
                        masterByLink.put(link, current);
                    }
                    Map<String, String> map = scopes.get(scope);
                    if (map == null) {
                        map = new LinkedHashMap<String, String>();
                        scopes.put(scope, map);
                    }
                    for (String former : splitFormers(row.getFormerNames())) {
                        if (!former.equals(current)) {
                            map.put(former, current);
                        }
                    }
                }
                // fill/plant/group 与 master 同 link 但现名不同时（如 fill=小机种、master=大机种），
                // 旧表按 fill 原名也能对上项目现名，对齐不会丢列。
                for (ModelProdSalesHeaderCol row : rows) {
                    if (row == null || !StringUtils.hasText(row.getHeaderName())) {
                        continue;
                    }
                    if (row.getExpandRule() != null && !row.getExpandRule().isBlank()) {
                        continue;
                    }
                    String scope = row.getScopeKey() == null ? "" : row.getScopeKey();
                    if ("master".equals(scope) || "public".equals(scope)) {
                        continue;
                    }
                    String link = row.getLinkKey() == null ? "" : row.getLinkKey().trim();
                    if (link.isEmpty()) {
                        continue;
                    }
                    String masterName = masterByLink.get(link);
                    if (masterName == null || masterName.isEmpty()) {
                        continue;
                    }
                    String other = row.getHeaderName().trim();
                    if (!other.isEmpty() && !other.equals(masterName) && !crossLink.containsKey(other)) {
                        crossLink.put(other, masterName);
                    }
                }
            }
            ModelProdSalesHeaderNames.installScopes(scopes);
            ModelProdSalesHeaderNames.install(crossLink);
        } catch (RuntimeException ex) {
            ModelProdSalesHeaderNames.installScopes(Collections.<String, Map<String, String>>emptyMap());
            ModelProdSalesHeaderNames.install(Collections.<String, String>emptyMap());
        }
    }

    /** 集团汇总还没有自己的表头时，按当前分厂表头复制一份。之后两套各自改。 */
    void ensureGroupScope() {
        try {
            List<ModelProdSalesHeaderCol> group = colMapper.selectByScope("group");
            if (group != null && !group.isEmpty()) {
                return;
            }
            List<ModelProdSalesHeaderCol> plant = colMapper.selectByScope("plant");
            if (plant == null || plant.isEmpty()) {
                return;
            }
            LocalDateTime now = LocalDateTime.now();
            for (ModelProdSalesHeaderCol source : plant) {
                if (source == null) {
                    continue;
                }
                ModelProdSalesHeaderCol copy = new ModelProdSalesHeaderCol();
                copy.setScopeKey("group");
                copy.setSectionName("集团汇总");
                copy.setSortOrder(source.getSortOrder());
                copy.setColLetter(source.getColLetter());
                copy.setColIndex(source.getColIndex());
                copy.setHeaderName(source.getHeaderName());
                copy.setFormerNames(source.getFormerNames());
                copy.setLinkKey(source.getLinkKey());
                copy.setRowMode(source.getRowMode());
                copy.setIsHidden(Boolean.TRUE.equals(source.getIsHidden()));
                copy.setIsRequired(Boolean.TRUE.equals(source.getIsRequired()));
                copy.setExpandRule(source.getExpandRule());
                copy.setEnabled(source.getEnabled() == null ? Boolean.TRUE : source.getEnabled());
                copy.setRemark(source.getRemark());
                copy.setUpdatedAt(now);
                colMapper.insert(copy);
            }
        } catch (RuntimeException ex) {
            // 表还没建好时不挡启动
        }
    }

    /**
     * 倍数只留在项目和填写模板。分厂、集团汇总没有这一列。
     * 集团汇总没有周日期，分厂仍保留。
     */
    void ensureSheetShape() {
        try {
            for (String scope : new String[] {"plant", "group"}) {
                List<ModelProdSalesHeaderCol> rows = colMapper.selectByScope(scope);
                if (rows == null || rows.isEmpty()) {
                    continue;
                }
                List<Integer> removed = new ArrayList<Integer>();
                LocalDateTime now = LocalDateTime.now();
                for (ModelProdSalesHeaderCol row : rows) {
                    if (row == null || !omitFromScope(scope, row)) {
                        continue;
                    }
                    if (row.getColIndex() != null && !hasExpand(row)) {
                        removed.add(row.getColIndex());
                    }
                    row.setEnabled(Boolean.FALSE);
                    row.setUpdatedAt(now);
                    colMapper.updateById(row);
                }
                if (removed.isEmpty()) {
                    continue;
                }
                List<ModelProdSalesHeaderCol> left = colMapper.selectByScope(scope);
                if (left == null) {
                    continue;
                }
                for (ModelProdSalesHeaderCol row : left) {
                    if (row == null || row.getColIndex() == null) {
                        continue;
                    }
                    int shift = 0;
                    for (Integer index : removed) {
                        if (index != null && index < row.getColIndex()) {
                            shift++;
                        }
                    }
                    if (shift == 0) {
                        continue;
                    }
                    int next = row.getColIndex() - shift;
                    row.setColIndex(next);
                    row.setColLetter(excelColLetter(next));
                    if (!hasExpand(row)) {
                        row.setSortOrder(next + 1);
                    }
                    row.setUpdatedAt(now);
                    colMapper.updateById(row);
                }
            }
        } catch (RuntimeException ex) {
            // 表还没建好时不挡启动
        }
    }

    /** 分厂和集团汇总不保留倍数。集团汇总再去掉周日期。 */
    static boolean omitFromScope(String scope, ModelProdSalesHeaderCol row) {
        if (row == null || scope == null) {
            return false;
        }
        if (("plant".equals(scope) || "group".equals(scope)) && isMultiplier(row)) {
            return true;
        }
        return "group".equals(scope) && isWeekColumn(row);
    }

    private static boolean isMultiplier(ModelProdSalesHeaderCol row) {
        if (ModelProdSalesHeaderNames.same(row.getHeaderName(), "倍数")) {
            return true;
        }
        for (String former : splitFormers(row.getFormerNames())) {
            if ("倍数".equals(former)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isWeekColumn(ModelProdSalesHeaderCol row) {
        if ("plant_weeks".equals(text(row.getExpandRule()))) {
            return true;
        }
        return "周日期".equals(text(row.getHeaderName()));
    }

    private static boolean hasExpand(ModelProdSalesHeaderCol row) {
        return row.getExpandRule() != null && !row.getExpandRule().isBlank();
    }

    /** 还没有关联键的列，用最早的旧名，没有旧名就用当前表头。三套里对得上的列会得到同一个键。 */
    void ensureLinkKeys() {
        try {
            List<ModelProdSalesHeaderCol> rows = colMapper.selectEnabled();
            if (rows == null) {
                return;
            }
            LocalDateTime now = LocalDateTime.now();
            for (ModelProdSalesHeaderCol row : rows) {
                if (row == null || StringUtils.hasText(row.getLinkKey())) {
                    continue;
                }
                List<String> formers = splitFormers(row.getFormerNames());
                String key = formers.isEmpty() ? text(row.getHeaderName()) : formers.get(0);
                if (!StringUtils.hasText(key)) {
                    key = "col-" + row.getId();
                }
                row.setLinkKey(key);
                row.setUpdatedAt(now);
                colMapper.updateById(row);
            }
        } catch (RuntimeException ex) {
            // 列还没加上时不挡启动
        }
    }

    /**
     * 项目信息在线填写的必填表头：读 master 里勾了必填的现名。
     * 列尚未加上或还没勾过时，按种子语义对照现名回退。
     */
    public String[] suiteRequiredHeaders() {
        try {
            List<ModelProdSalesHeaderCol> rows = colMapper.selectByScope("master");
            if (rows == null || rows.isEmpty()) {
                return SUITE_REQUIRED_SEEDS.clone();
            }
            List<String> marked = new ArrayList<String>();
            for (ModelProdSalesHeaderCol row : rows) {
                if (row == null || !Boolean.TRUE.equals(row.getIsRequired()) || hasExpand(row)) {
                    continue;
                }
                String name = text(row.getHeaderName());
                if (StringUtils.hasText(name) && !marked.contains(name)) {
                    marked.add(name);
                }
            }
            if (!marked.isEmpty()) {
                return marked.toArray(new String[0]);
            }
            return resolveRequiredSeeds(rows);
        } catch (RuntimeException ex) {
            return SUITE_REQUIRED_SEEDS.clone();
        }
    }

    /** 库里还没有任何必填勾选时，按种子语义写一次 master.is_required。 */
    void ensureSuiteRequiredDefaults() {
        try {
            List<ModelProdSalesHeaderCol> rows = colMapper.selectByScope("master");
            if (rows == null || rows.isEmpty()) {
                return;
            }
            for (ModelProdSalesHeaderCol row : rows) {
                if (row != null && Boolean.TRUE.equals(row.getIsRequired())) {
                    return;
                }
            }
            LocalDateTime now = LocalDateTime.now();
            for (ModelProdSalesHeaderCol row : rows) {
                if (row == null || hasExpand(row) || !matchesRequiredSeed(row)) {
                    continue;
                }
                row.setIsRequired(Boolean.TRUE);
                row.setUpdatedAt(now);
                colMapper.updateById(row);
            }
        } catch (RuntimeException ex) {
            // 列还没加上时不挡启动
        }
    }

    private static String[] resolveRequiredSeeds(List<ModelProdSalesHeaderCol> rows) {
        List<String> out = new ArrayList<String>();
        for (String seed : SUITE_REQUIRED_SEEDS) {
            String current = null;
            for (ModelProdSalesHeaderCol row : rows) {
                if (row == null || hasExpand(row) || !matchesRequiredSeed(row, seed)) {
                    continue;
                }
                current = text(row.getHeaderName());
                break;
            }
            String name = StringUtils.hasText(current) ? current : seed;
            if (!out.contains(name)) {
                out.add(name);
            }
        }
        return out.toArray(new String[0]);
    }

    private static boolean matchesRequiredSeed(ModelProdSalesHeaderCol row) {
        for (String seed : SUITE_REQUIRED_SEEDS) {
            if (matchesRequiredSeed(row, seed)) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchesRequiredSeed(ModelProdSalesHeaderCol row, String seed) {
        if (row == null || !StringUtils.hasText(seed)) {
            return false;
        }
        if (ModelProdSalesHeaderNames.same(row.getHeaderName(), seed)) {
            return true;
        }
        for (String former : splitFormers(row.getFormerNames())) {
            if (ModelProdSalesHeaderNames.same(former, seed)) {
                return true;
            }
        }
        return false;
    }

    static String sectionTitle(String scope, String stored) {
        if ("master".equals(scope)) {
            return "项目";
        }
        if ("plant".equals(scope)) {
            return "分厂";
        }
        if ("group".equals(scope)) {
            return "集团汇总";
        }
        return stored;
    }

    static List<String> splitFormers(String stored) {
        List<String> out = new ArrayList<>();
        if (!StringUtils.hasText(stored)) {
            return out;
        }
        String[] parts = stored.split("[\\r\\n|]+");
        for (String part : parts) {
            if (part == null) {
                continue;
            }
            String name = part.trim();
            if (!name.isEmpty() && !out.contains(name)) {
                out.add(name);
            }
        }
        return out;
    }

    static String appendFormer(String stored, String oldName, String newName) {
        LinkedHashSet<String> names = new LinkedHashSet<>(splitFormers(stored));
        names.remove(newName);
        if (StringUtils.hasText(oldName) && !oldName.trim().equals(newName)) {
            names.add(oldName.trim());
        }
        while (joinFormers(names) != null && joinFormers(names).length() > 500 && names.size() > 1) {
            names.remove(names.iterator().next());
        }
        return joinFormers(names);
    }

    private static String joinFormers(LinkedHashSet<String> names) {
        if (names == null || names.isEmpty()) {
            return null;
        }
        return String.join("\n", names);
    }

    private static String text(String value) {
        return value == null ? "" : value.trim();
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
     * 填写模板固定列：列位置仍按填写这一套，和「项目」同一关联的列用项目里的现名。
     * 项目没有的列（类别、周）保持填写这一套自己的名字。
     */
    public String[] fillTemplateHeaders() {
        String[] fill = fixedHeaderNames("fill");
        String[] master;
        try {
            master = fixedHeaderNames("master");
        } catch (RuntimeException ex) {
            return fill;
        }
        return overlayByLink(fill, linkKeys("fill", fill.length), master, linkKeys("master", master.length));
    }

    /** 同一 link_key 用项目表头现名盖住填写列名。关联对不上的列保持原名。 */
    static String[] overlayByLink(String[] fillNames, String[] fillLinks,
                                   String[] masterNames, String[] masterLinks) {
        if (fillNames == null) {
            return new String[0];
        }
        String[] out = fillNames.clone();
        Map<String, String> nameByLink = new LinkedHashMap<String, String>();
        if (masterNames != null && masterLinks != null) {
            int n = Math.min(masterNames.length, masterLinks.length);
            for (int i = 0; i < n; i++) {
                String link = masterLinks[i] == null ? "" : masterLinks[i].trim();
                String name = masterNames[i] == null ? "" : masterNames[i].trim();
                if (!link.isEmpty() && !name.isEmpty() && !nameByLink.containsKey(link)) {
                    nameByLink.put(link, name);
                }
            }
        }
        if (fillLinks == null) {
            return out;
        }
        int n = Math.min(out.length, fillLinks.length);
        for (int i = 0; i < n; i++) {
            String link = fillLinks[i] == null ? "" : fillLinks[i].trim();
            if (link.isEmpty()) {
                continue;
            }
            String projectName = nameByLink.get(link);
            if (projectName != null && !projectName.isEmpty()) {
                out[i] = projectName;
            }
        }
        return out;
    }

    private String[] linkKeys(String scope, int length) {
        String[] links = new String[Math.max(0, length)];
        for (int i = 0; i < links.length; i++) {
            links[i] = "";
        }
        List<ModelProdSalesHeaderCol> cols;
        try {
            cols = loadScope(scope);
        } catch (RuntimeException ex) {
            return links;
        }
        for (ModelProdSalesHeaderCol c : cols) {
            if (c.getExpandRule() != null && !c.getExpandRule().isBlank()) {
                continue;
            }
            if (c.getColIndex() == null || c.getColIndex() < 0 || c.getColIndex() >= links.length) {
                continue;
            }
            links[c.getColIndex()] = c.getLinkKey() == null ? "" : c.getLinkKey().trim();
        }
        return links;
    }

    /**
     * 这一列在当前表头配置里能对上的名字：现名在前，旧名和代码名在后。
     * 宏按这份去认表，不自己写死表头。
     */
    public List<String> headerAliases(String scope, String canonical) {
        if ("业务分类".equals(canonical)) {
            return new ArrayList<String>(headerAliases(scope, "类别"));
        }
        List<ModelProdSalesHeaderCol> cols;
        try {
            cols = loadScope(scope);
        } catch (RuntimeException ex) {
            cols = Collections.emptyList();
        }
        return aliasesOf(scope, canonical, cols);
    }

    /**
     * 同一套表头只读一次库，再按列角色拆别名。宏配置一次要很多列，走这里。
     * 旧的 {@link #headerAliases(String, String)} 仍按原来每次读库。
     */
    public Map<String, List<String>> headerAliasesForScope(String scope, String[] canonicals) {
        Map<String, List<String>> out = new LinkedHashMap<String, List<String>>();
        if (canonicals == null) {
            return out;
        }
        List<ModelProdSalesHeaderCol> cols;
        try {
            cols = loadScope(scope);
        } catch (RuntimeException ex) {
            cols = Collections.emptyList();
        }
        for (String canonical : canonicals) {
            if (canonical == null) {
                continue;
            }
            String role = "业务分类".equals(canonical) ? "类别" : canonical;
            out.put(canonical, aliasesOf(scope, role, cols));
        }
        return out;
    }

    private List<String> aliasesOf(String scope, String canonical, List<ModelProdSalesHeaderCol> cols) {
        LinkedHashSet<String> out = new LinkedHashSet<String>();
        if (cols != null) {
            for (ModelProdSalesHeaderCol col : cols) {
                if (col == null || hasExpand(col)) {
                    continue;
                }
                String shown = col.getHeaderName() == null ? "" : col.getHeaderName().trim();
                String link = col.getLinkKey() == null ? "" : col.getLinkKey().trim();
                String key = link.isEmpty() ? shown : link;
                boolean hit = canonical.equals(key)
                        || canonical.equals(ModelProdSalesHeaderNames.canonical(scope, key))
                        || (!shown.isEmpty()
                        && canonical.equals(ModelProdSalesHeaderNames.canonical(scope, shown)));
                if (!hit) {
                    continue;
                }
                if (!shown.isEmpty()) {
                    out.add(shown);
                }
                for (String former : splitFormers(col.getFormerNames())) {
                    if (former != null && !former.trim().isEmpty()) {
                        out.add(former.trim());
                    }
                }
            }
        }
        Map<String, String> labels = ModelProdSalesHeaderNames.currentLabels(scope);
        String current = labels == null ? null : labels.get(canonical);
        if (current != null && !current.trim().isEmpty()) {
            out.add(current.trim());
        }
        if ("类别".equals(canonical)) {
            out.add("业务分类");
        }
        out.add(canonical);
        return new ArrayList<String>(out);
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
                return java.util.Arrays.asList("master", "plant", "group");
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
            m.put("section_name", sectionTitle(scope, c.getSectionName()));
            m.put("col_letter", c.getColLetter());
            m.put("col_index", c.getColIndex());
            m.put("col_no", c.getColIndex() == null ? null : c.getColIndex() + 1);
            m.put("header_name", c.getHeaderName());
            m.put("former_names", splitFormers(c.getFormerNames()));
            m.put("link_key", c.getLinkKey() == null ? "" : c.getLinkKey().trim());
            m.put("row_mode", c.getRowMode());
            m.put("is_hidden", Boolean.TRUE.equals(c.getIsHidden()));
            m.put("is_required", Boolean.TRUE.equals(c.getIsRequired()));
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
            boolean required = Boolean.TRUE.equals(def.getIsRequired());
            if (rule.isEmpty()) {
                int idx = def.getColIndex() != null ? def.getColIndex() : nextIndex;
                String letter = def.getColLetter();
                if (letter == null || letter.isBlank()) {
                    letter = excelColLetter(idx);
                }
                cells.add(cell(def.getId(), letter, idx, def.getHeaderName(), def.getRowMode(), hidden, required, false, true,
                        splitFormers(def.getFormerNames())));
                nextIndex = idx + 1;
                continue;
            }
            List<String> names = expandNames(rule, period, def.getHeaderName());
            boolean nameEditable = isNameEditableRule(rule);
            int start = def.getColIndex() != null ? def.getColIndex() : nextIndex;
            List<String> formers = splitFormers(def.getFormerNames());
            String configured = def.getHeaderName() == null ? "" : def.getHeaderName().trim();
            for (int i = 0; i < names.size(); i++) {
                int idx = start + i;
                String shown = names.get(i);
                cells.add(cell(def.getId(), excelColLetter(idx), idx, shown, def.getRowMode(),
                        hidden, required, true, nameEditable, shown.equals(configured) ? formers : Collections.<String>emptyList()));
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
                for (Integer y : ModelProdSalesProdSalesDataSupport.plantYearsForPeriod(period)) {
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
                for (Integer y : ModelProdSalesProdSalesDataSupport.plantYearsForPeriod(period)) {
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
                    for (int w = 0; w < ModelProdSalesLayout.WEEKS_PER_MONTH; w++) {
                        out.add(ModelProdSalesLayout.weekHeaderText(ym.getYear(), ym.getMonthValue(), w));
                    }
                }
                return out;
            }
            default:
                throw new IllegalStateException("未知 expand_rule=" + rule);
        }
    }

    private static Map<String, Object> cell(Long configId, String col, int index, String name,
                                            String rowMode, boolean hidden, boolean required, boolean dynamic,
                                            boolean nameEditable, List<String> formerNames) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("config_id", configId);
        m.put("col", col == null ? "" : col);
        m.put("index", index);
        m.put("col_no", index + 1);
        m.put("name", name == null ? "" : name);
        m.put("former_names", formerNames == null ? Collections.<String>emptyList() : formerNames);
        m.put("row_mode", rowMode == null ? "" : rowMode);
        m.put("is_hidden", hidden);
        m.put("visibility", hidden ? "隐藏" : "显示");
        m.put("is_required", required);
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
            case "总生产周期":
                return "";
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
