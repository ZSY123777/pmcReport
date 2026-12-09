package com.poi.modelprodsales;

import com.poi.entity.ModelProdSalesTopLayoutRow;
import com.poi.mapper.ModelProdSalesTopLayoutMapper;
import com.poi.modelprodsales.integrate.ModelProdSalesLayout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import javax.annotation.PostConstruct;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 上部 Total 配置。表是空的就用代码里的默认：集团 6 类，部门量产、RD、智禾。 */
@Component
public class ModelProdSalesTopLayoutSupport {

    private static volatile ModelProdSalesTopLayoutSupport INSTANCE;

    @Autowired
    private ModelProdSalesTopLayoutMapper mapper;

    private volatile ModelProdSalesTopLayout cached;
    private volatile boolean loaded;

    @PostConstruct
    void register() {
        INSTANCE = this;
        cachedOrDefault();
    }

    public static ModelProdSalesTopLayoutSupport tryGet() {
        return INSTANCE;
    }

    public ModelProdSalesTopLayout cachedOrDefault() {
        if (loaded && cached != null) {
            return cached;
        }
        synchronized (this) {
            if (loaded && cached != null) {
                return cached;
            }
            try {
                cached = read();
                loaded = true;
                return cached;
            } catch (RuntimeException ex) {
                return ModelProdSalesTopLayout.defaults();
            }
        }
    }

    public Map<String, Object> view() {
        ModelProdSalesTopLayout layout = cachedOrDefault();
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("topGroupCatalog", ModelProdSalesLayout.DEPT_TOTAL_LABELS.clone());
        out.put("topGroupLabels", layout.groupLabels());
        out.put("topDeptLabels", layout.deptLabels());
        out.put("topDeptNames", layout.deptNames());
        List<List<String>> sets = new ArrayList<List<String>>();
        List<String> own = new ArrayList<String>();
        for (int i = 0; i < layout.deptNames().length; i++) {
            List<String> one = new ArrayList<String>();
            String[] labels = layout.labelsForDept(i);
            for (int n = 0; n < labels.length; n++) {
                one.add(labels[n]);
                own.add(i + "|" + labels[n]);
            }
            sets.add(one);
        }
        out.put("topDeptLabelSets", sets);
        out.put("topDeptOwn", own);
        out.put("topDeptBlockRows", layout.deptBlockRows());
        out.put("topReconcileRow", layout.reconcileExcel());
        out.put("topHeaderRow", layout.headerExcel());
        out.put("topDataStartRow", layout.dataStartExcel());
        List<Map<String, Object>> blocks = new ArrayList<Map<String, Object>>();
        List<String> names = layout.blockNames();
        List<int[]> spans = layout.blocks();
        for (int i = 0; i < names.size() && i < spans.size(); i++) {
            Map<String, Object> block = new LinkedHashMap<String, Object>();
            block.put("name", names.get(i));
            block.put("startRow", spans.get(i)[0]);
            block.put("rowCount", spans.get(i)[1]);
            blocks.add(block);
        }
        out.put("topBlocks", blocks);
        out.put("topSource", layout.sameAsDefault() && !stored() ? "default" : "db");
        return out;
    }

    @Transactional(rollbackFor = Exception.class)
    public void replace(List<String> groupLabels, List<String> deptNames, List<String> deptLabels,
                        String username) {
        ModelProdSalesTopLayout layout = ModelProdSalesTopLayout.normalize(groupLabels, deptNames, deptLabels);
        mapper.deleteAll();
        LocalDateTime now = LocalDateTime.now();
        String actor = StringUtils.hasText(username) ? username.trim() : null;
        String[] groups = layout.groupLabels();
        for (int i = 0; i < groups.length; i++) {
            insert("group", groups[i], i + 1, actor, now);
        }
        String[] labels = layout.deptLabels();
        for (int i = 0; i < labels.length; i++) {
            insert("deptcat", labels[i], i + 1, actor, now);
        }
        String[] depts = layout.deptNames();
        for (int i = 0; i < depts.length; i++) {
            insert("dept", depts[i], i + 1, actor, now);
        }
        synchronized (this) {
            cached = layout;
            loaded = true;
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void replaceEach(List<String> groupLabels, List<String> deptNames, List<List<String>> deptLabelSets,
                            String username) {
        ModelProdSalesTopLayout layout = ModelProdSalesTopLayout.normalizeEach(groupLabels, deptNames, deptLabelSets);
        mapper.deleteAll();
        LocalDateTime now = LocalDateTime.now();
        String actor = StringUtils.hasText(username) ? username.trim() : null;
        String[] groups = layout.groupLabels();
        for (int i = 0; i < groups.length; i++) {
            insert("group", groups[i], i + 1, actor, now);
        }
        String[] depts = layout.deptNames();
        for (int i = 0; i < depts.length; i++) {
            insert("dept", depts[i], i + 1, actor, now);
            String[] labels = layout.labelsForDept(i);
            for (int n = 0; n < labels.length; n++) {
                insert("dcat", i + "|" + labels[n], n + 1, actor, now);
            }
        }
        synchronized (this) {
            cached = layout;
            loaded = true;
        }
    }

    private void insert(String kind, String label, int sortNo, String actor, LocalDateTime now) {
        ModelProdSalesTopLayoutRow row = new ModelProdSalesTopLayoutRow();
        row.setKind(kind);
        row.setLabel(label);
        row.setSortNo(sortNo);
        row.setUpdatedBy(actor);
        row.setUpdatedAt(now);
        mapper.insert(row);
    }

    private ModelProdSalesTopLayout read() {
        List<ModelProdSalesTopLayoutRow> rows = mapper.selectAllOrdered();
        if (rows == null || rows.isEmpty()) {
            return ModelProdSalesTopLayout.defaults();
        }
        List<String> groups = new ArrayList<String>();
        List<String> depts = new ArrayList<String>();
        List<String> deptLabels = new ArrayList<String>();
        List<String> own = new ArrayList<String>();
        boolean sawDeptLabels = false;
        for (ModelProdSalesTopLayoutRow row : rows) {
            if (row == null || row.getLabel() == null) {
                continue;
            }
            if ("dept".equals(row.getKind())) {
                depts.add(row.getLabel());
            } else if ("dcat".equals(row.getKind())) {
                own.add(row.getLabel());
            } else if ("deptcat".equals(row.getKind())) {
                sawDeptLabels = true;
                deptLabels.add(row.getLabel());
            } else if ("group".equals(row.getKind())) {
                groups.add(row.getLabel());
            }
        }
        if (groups.isEmpty() || depts.isEmpty()) {
            return ModelProdSalesTopLayout.defaults();
        }
        if (!own.isEmpty()) {
            List<List<String>> sets = new ArrayList<List<String>>();
            for (int i = 0; i < depts.size(); i++) {
                sets.add(new ArrayList<String>());
            }
            for (String line : own) {
                int bar = line.indexOf('|');
                if (bar <= 0) {
                    continue;
                }
                int index;
                try {
                    index = Integer.parseInt(line.substring(0, bar).trim());
                } catch (NumberFormatException ex) {
                    continue;
                }
                if (index < 0 || index >= sets.size()) {
                    continue;
                }
                sets.get(index).add(line.substring(bar + 1));
            }
            return ModelProdSalesTopLayout.normalizeEach(groups, depts, sets);
        }
        return ModelProdSalesTopLayout.normalize(groups, depts, sawDeptLabels ? deptLabels : null);
    }

    private boolean stored() {
        try {
            List<ModelProdSalesTopLayoutRow> rows = mapper.selectAllOrdered();
            return rows != null && !rows.isEmpty();
        } catch (RuntimeException ex) {
            return false;
        }
    }
}
