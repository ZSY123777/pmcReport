package com.poi.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.poi.entity.OutThDetail;
import com.poi.entity.OutThForm;
import com.poi.entity.OutThFormLine;
import com.poi.entity.OutThFormMergeSplitLog;
import com.poi.entity.OutThFormOpLog;
import com.poi.entity.OutThFormShare;
import com.poi.entity.OutThFormStatusLog;
import com.poi.entity.OutThFormTodo;
import com.poi.mapper.OutThDetailMapper;
import com.poi.mapper.OutThFormLineMapper;
import com.poi.mapper.OutThFormMapper;
import com.poi.mapper.OutThFormMergeSplitLogMapper;
import com.poi.mapper.OutThFormOpLogMapper;
import com.poi.mapper.OutThFormShareMapper;
import com.poi.mapper.OutThFormStatusLogMapper;
import com.poi.mapper.OutThFormTodoMapper;
import com.poi.outth.OutThFormFields;
import com.poi.outth.OutThOpChangeDiff;
import com.poi.outth.OutThUnifiedFields;
import com.poi.feishu.OutThFormChangeNotifyService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** OutTH 单据头/明细领域操作 */
@Component
public class OutThFormOperations {
    private static final String DEFAULT_STATUS = "待办";
    private static final String SCOPE_MINE = "mine";
    private static final String SCOPE_TODO = "todo";
    private static final String SCOPE_ALL = "all";
    private static final Set<String> ALLOWED_STATUSES = Set.of("待办", "已外发", "结案");
    private static final List<String> STATUS_ORDER = List.of("待办", "已外发", "结案");

    @Autowired
    private OutThFormMapper outThFormMapper;
    @Autowired
    private OutThFormLineMapper outThFormLineMapper;
    @Autowired
    private OutThFormStatusLogMapper outThFormStatusLogMapper;
    @Autowired
    private OutThFormMergeSplitLogMapper outThFormMergeSplitLogMapper;
    @Autowired
    private OutThFormTodoMapper outThFormTodoMapper;
    @Autowired
    private OutThFormOpLogMapper outThFormOpLogMapper;
    @Autowired
    private OutThDetailMapper outThDetailMapper;
    @Autowired
    private OutThFormShareMapper outThFormShareMapper;
    @Autowired(required = false)
    private OutThFormChangeNotifyService outThFormChangeNotifyService;
    @Autowired
    private com.poi.mtrpart.MtrPartQueryService mtrPartQueryService;

    private static final int OP_LOG_DETAIL_SOFT_MAX = 20000;
    /** 支持 【料号 xxx · 第n行】字段：「旧」→「新」；也兼容旧格式无【】 */
    private static final Pattern CHANGE_BIT_PATTERN =
            Pattern.compile("(?:【([^】]*)】)?([^；【]+?)：「([^」]*)」→「([^」]*)」");

    public Map<String, Object> listForms(String startMonth, String endMonth, String scope, String username, Set<String> customsModels) {
        String[] normalized = normalizeRange(startMonth, endMonth);
        String scopeKey = normalizeScope(scope);
        boolean mineOnly = SCOPE_MINE.equals(scopeKey);
        boolean todoOnly = SCOPE_TODO.equals(scopeKey);
        String actor = s(username);
        // SQL 仍按 month_key 取覆盖月份，再按出苏州日期精确到日过滤
        List<OutThForm> forms = safeSelectFormsByMonth(coveringMonth(normalized[0]), coveringMonth(normalized[1]));
        Set<Long> sharedFormIds = mineOnly ? loadSharedFormIds(actor) : Collections.emptySet();
        if (mineOnly) {
            forms = forms.stream()
                    .filter(f -> isMineOrShared(f, actor, sharedFormIds))
                    .collect(Collectors.toList());
        }
        forms.sort(Comparator
                .comparing(OutThForm::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(OutThForm::getId, Comparator.nullsLast(Comparator.reverseOrder())));
        Map<Long, Long> todoMap = loadFormTodoMap();
        if (todoOnly) {
            forms = forms.stream()
                    .filter(f -> f.getId() != null && todoMap.containsKey(f.getId()))
                    .collect(Collectors.toList());
        }
        Map<Long, String> lastStatusAtMap = loadLastStatusAtMap();
        Map<Long, List<String>> sharesByForm = loadSharesByFormIds(
                forms.stream().map(OutThForm::getId).filter(id -> id != null).collect(Collectors.toSet()));
        List<Map<String, Object>> list = new ArrayList<>();
        for (OutThForm form : forms) {
            List<OutThFormLine> lines = safeSelectLines(form.getId());
            applyCustomsOnLines(lines, customsModels);
            Long todoId = form.getId() == null ? null : todoMap.get(form.getId());
            Map<String, Object> m = OutThFormFields.toFormMap(form, lines, todoId != null);
            overlayLegacyDetailFieldsOnFormLines(m, lines);
            if (todoId != null) m.put("todoId", todoId);
            if (form.getId() != null && lastStatusAtMap.containsKey(form.getId())) {
                m.put("lastStatusAt", lastStatusAtMap.get(form.getId()));
            } else {
                m.put("lastStatusAt", "");
            }
            applyFirstMaterialSuzhouDate(m, lines);
            applyShareFields(m, form, actor, sharesByForm);
            if (!inDateRange(s(m.get("actualSuzhouDate")), s(form.getMonthKey()), normalized[0], normalized[1])) {
                continue;
            }
            list.add(m);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("formList", list);
        out.put("startMonth", normalized[0]);
        out.put("endMonth", normalized[1]);
        out.put("scope", scopeKey);
        return out;
    }

    public Map<String, Object> getForm(Long id, Set<String> customsModels) {
        return getForm(id, customsModels, "");
    }

    public Map<String, Object> getForm(Long id, Set<String> customsModels, String username) {
        OutThForm form = outThFormMapper.selectById(id);
        if (form == null) return null;
        List<OutThFormLine> lines = safeSelectLines(id);
        applyCustomsOnLines(lines, customsModels);
        OutThFormTodo todo = outThFormTodoMapper.selectByFormId(id);
        Map<String, Object> m = OutThFormFields.toFormMap(form, lines, todo != null);
        overlayLegacyDetailFieldsOnFormLines(m, lines);
        if (todo != null) m.put("todoId", todo.getId());
        Map<Long, String> lastStatusAtMap = loadLastStatusAtMap();
        m.put("lastStatusAt", form.getId() == null ? "" : lastStatusAtMap.getOrDefault(form.getId(), ""));
        applyFirstMaterialSuzhouDate(m, lines);
        Map<Long, List<String>> sharesByForm = loadSharesByFormIds(
                form.getId() == null ? Collections.emptySet() : Set.of(form.getId()));
        applyShareFields(m, form, s(username), sharesByForm);
        return m;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> createForm(Map<String, Object> payload, String fallbackMonth, String username, Set<String> customsModels) {
        throw new IllegalArgumentException("请从物料列表勾选创建单据，不再支持空白手填建单");
    }

    /** 从无表单物料（out_th_detail）勾选创建单据并挂接 */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> createFormFromDetails(List<Long> detailIds, Map<String, Object> header,
                                                     String fallbackMonth, String username, Set<String> customsModels) {
        String actor = s(username);
        if (actor.isEmpty()) throw new IllegalArgumentException("未登录");
        if (detailIds == null || detailIds.isEmpty()) throw new IllegalArgumentException("请至少选择一条物料");
        Set<Long> linked = loadLinkedLegacyDetailIds();
        List<OutThDetail> details = new ArrayList<>();
        for (Long did : detailIds) {
            if (did == null || did <= 0) continue;
            if (linked.contains(did)) {
                throw new IllegalArgumentException("物料已挂表单，不可重复关联：" + did);
            }
            OutThDetail d = outThDetailMapper.selectById(did);
            if (d == null) throw new IllegalArgumentException("物料不存在：" + did);
            details.add(d);
        }
        if (details.isEmpty()) throw new IllegalArgumentException("请至少选择一条有效物料");

        OutThForm form = new OutThForm();
        form.setFormNo(nextFormNo());
        form.setStatus(DEFAULT_STATUS);
        OutThFormFields.applyHeader(form, header == null ? Map.of() : header);
        // 出苏州日期取自首条物料，仅用于 month_key；不再依赖表单头存储
        String materialDate = s(details.get(0).getActualSuzhouDate());
        if (materialDate.isEmpty()) materialDate = s(details.get(0).getOutSendTime());
        String firstSuzhouDate = requireDateYmdOrEmpty(materialDate, "出苏州日期（取自首条物料）");
        form.setArriveThailandDate(requireDateYmdOrEmpty(s(form.getArriveThailandDate()), "到泰国厂区日期"));
        String fb = s(fallbackMonth).isEmpty() ? normalizeMonth(null) : normalizeMonth(fallbackMonth);
        form.setMonthKey(resolveMonthKey(firstSuzhouDate, fb));
        stampCreateForm(form, actor);
        outThFormMapper.insert(form);

        List<Map<String, Object>> lineRows = new ArrayList<>();
        for (OutThDetail d : details) {
            Map<String, Object> row = OutThUnifiedFields.toRowMap(d, OutThFormFields.normalizeFormStatus(d.getStatus()));
            row.put("legacyDetailId", d.getId());
            lineRows.add(row);
        }
        saveLines(form.getId(), lineRows, customsModels, true);
        List<String> modelBits = new ArrayList<>();
        for (OutThDetail d : details) {
            String model = s(d.getModel());
            if (!model.isEmpty() && modelBits.size() < 12) modelBits.add(model);
        }
        String createDetail = "从物料列表勾选创建，挂接 " + details.size() + " 行";
        if (!modelBits.isEmpty()) {
            createDetail += "：" + String.join("、", modelBits);
            if (details.size() > modelBits.size()) createDetail += " 等";
        }
        writeOpLog(form.getId(), form.getFormNo(), "create", createDetail, null, actor);
        Map<String, Object> createdForm = getForm(form.getId(), customsModels);
        // 推送图：表一物料明细（新增物料列）+ 表二表单信息（台账表单表头）
        notifyCreatedSafe(form.getFormNo(), form.getId(), details.size(), actor, lineRows, createdForm);
        return createdForm;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> updateForm(Long id, Map<String, Object> payload, String fallbackMonth, String username, Set<String> customsModels) {
        String actor = s(username);
        if (actor.isEmpty()) throw new IllegalArgumentException("未登录");
        OutThForm form = outThFormMapper.selectById(id);
        if (form == null) return null;
        String keptCreatedBy = form.getCreatedBy();
        java.time.LocalDateTime keptCreatedAt = form.getCreatedAt();
        Map<String, Object> headerBefore = headerSnapshot(form);
        List<OutThFormLine> linesBefore = safeSelectLines(id);
        Map<Long, Map<String, Object>> lineBeforeById = new LinkedHashMap<>();
        for (OutThFormLine line : linesBefore) {
            if (line == null || line.getId() == null) continue;
            lineBeforeById.put(line.getId(), snapshotLineForDiff(form, line));
        }
        OutThFormFields.applyHeader(form, payload);
        form.setArriveThailandDate(requireDateYmdOrEmpty(s(form.getArriveThailandDate()), "到泰国厂区日期"));
        String fb = s(fallbackMonth).isEmpty() ? s(form.getMonthKey()) : normalizeMonth(fallbackMonth);
        if (fb.isEmpty()) fb = normalizeMonth(null);
        if (payload.containsKey("lines")) {
            List<Map<String, Object>> lineRows = extractLines(payload);
            if (lineRows.isEmpty()) throw new IllegalArgumentException("请至少保留一条明细");
            String status = OutThFormFields.normalizeFormStatus(form.getStatus());
            if (!"待办".equals(status)) {
                throw new IllegalArgumentException("仅「待办」状态单据可增删明细行");
            }
            upsertLines(id, lineRows, customsModels);
            reconcileLegacyDetailsAfterLineUpsert(id, form, linesBefore, lineRows, actor, customsModels);
        }
        refreshFormMonthKeyFromFirstMaterial(form, fb);
        preserveFormAuditFields(form, keptCreatedBy, keptCreatedAt);
        stampUpdateForm(form, actor);
        outThFormMapper.updateById(form);

        List<String> changeBits = new ArrayList<>();
        List<Map<String, Object>> changeItems = new ArrayList<>();
        Map<String, Object> headerAfter = headerSnapshot(form);
        List<String> headerBits = OutThOpChangeDiff.diffHeader(headerBefore, headerAfter);
        String headerScope = OutThOpChangeDiff.headerScope();
        changeBits.addAll(OutThOpChangeDiff.prefixScope(headerScope, headerBits));
        changeItems.addAll(OutThOpChangeDiff.withScope(
                OutThOpChangeDiff.diffHeaderItems(headerBefore, headerAfter), headerScope, ""));
        if (payload.containsKey("lines")) {
            List<OutThFormLine> linesAfter = safeSelectLines(id);
            Set<Long> afterIds = new LinkedHashSet<>();
            for (OutThFormLine line : linesAfter) {
                if (line == null || line.getId() == null) continue;
                afterIds.add(line.getId());
                Map<String, Object> afterSnap = snapshotLineForDiff(form, line);
                Map<String, Object> beforeSnap = lineBeforeById.get(line.getId());
                String model = s(line.getModel());
                String scope = OutThOpChangeDiff.lineScope(model, line.getLineNo());
                if (beforeSnap == null) {
                    changeBits.add("【" + scope + "】新增明细：「（空）」→「"
                            + (model.isEmpty() ? ("#" + line.getId()) : model) + "」");
                    Map<String, Object> addItem = new LinkedHashMap<>();
                    addItem.put("label", "新增明细");
                    addItem.put("before", "");
                    addItem.put("after", model.isEmpty() ? ("#" + line.getId()) : model);
                    addItem.put("scope", scope);
                    addItem.put("model", model);
                    changeItems.add(addItem);
                    continue;
                }
                List<String> lineBits = OutThOpChangeDiff.diffBusiness(beforeSnap, afterSnap);
                if (!lineBits.isEmpty()) {
                    changeBits.addAll(OutThOpChangeDiff.prefixScope(scope, lineBits));
                    changeItems.addAll(OutThOpChangeDiff.withScope(
                            OutThOpChangeDiff.diffBusinessItems(beforeSnap, afterSnap), scope, model));
                }
            }
            for (Map.Entry<Long, Map<String, Object>> e : lineBeforeById.entrySet()) {
                if (afterIds.contains(e.getKey())) continue;
                String model = OutThUnifiedFields.s(e.getValue().get("model"));
                Object lineNoRaw = e.getValue().get("lineNo");
                Integer lineNo = null;
                if (lineNoRaw instanceof Number) lineNo = ((Number) lineNoRaw).intValue();
                String scope = OutThOpChangeDiff.lineScope(model, lineNo);
                changeBits.add("【" + scope + "】删除明细：「"
                        + (model.isEmpty() ? ("#" + e.getKey()) : model) + "」→「（空）」");
                Map<String, Object> delItem = new LinkedHashMap<>();
                delItem.put("label", "删除明细");
                delItem.put("before", model.isEmpty() ? ("#" + e.getKey()) : model);
                delItem.put("after", "");
                delItem.put("scope", scope);
                delItem.put("model", model);
                changeItems.add(delItem);
            }
        }
        String logDetail = changeBits.isEmpty()
                ? "保存单据（无字段变化）"
                : OutThOpChangeDiff.buildDetail("保存单据", changeBits);
        writeOpLog(id, form.getFormNo(), "update", logDetail, changeItems, actor);
        return getForm(id, customsModels);
    }

    /**
     * 已挂表单的物料行编辑：只更新对应 form_line + legacy detail，绝不删其它明细。
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> updateFormBoundDetailLine(Long formId, Long legacyDetailId, Map<String, Object> row,
                                                         String fallbackMonth, String username, Set<String> customsModels) {
        String actor = s(username);
        if (actor.isEmpty()) throw new IllegalArgumentException("未登录");
        if (formId == null || formId <= 0) throw new IllegalArgumentException("单据无效");
        if (legacyDetailId == null || legacyDetailId <= 0) throw new IllegalArgumentException("物料 id 无效");
        OutThForm form = outThFormMapper.selectById(formId);
        if (form == null) throw new IllegalArgumentException("单据不存在");

        OutThFormLine target = null;
        for (OutThFormLine line : safeSelectLines(formId)) {
            if (line != null && legacyDetailId.equals(line.getLegacyDetailId())) {
                target = line;
                break;
            }
        }
        if (target == null) {
            throw new IllegalArgumentException("单据下未找到关联物料 id=" + legacyDetailId);
        }

        Map<String, Object> beforeSnap = snapshotLineForDiff(form, target);
        Map<String, Object> lineRow = row == null ? Map.of() : new LinkedHashMap<>(row);
        lineRow.put("legacyDetailId", legacyDetailId);
        OutThFormFields.applyLine(target, lineRow);
        OutThFormFields.assertLineVersionInRevs(lineRow, mtrPartQueryService);
        OutThFormFields.applyCustomsFromRegistry(target, customsModels);
        target.setUpdatedAt(LocalDateTime.now());
        outThFormLineMapper.updateById(target);

        // 单头仅保留到厂/备注；出苏州日期改为由首条物料决定
        boolean formChanged = false;
        String suzhou = requireDateYmdOrEmpty(s(lineRow.get("actualSuzhouDate")), "出苏州日期");
        String arrive = requireDateYmdOrEmpty(s(lineRow.get("arriveThailandDate")), "到泰国厂区日期");
        String remark = s(lineRow.get("remark"));
        OutThDetail detail = outThDetailMapper.selectById(legacyDetailId);
        if (detail != null) {
            String keptCreatedBy = detail.getCreatedBy();
            java.time.LocalDateTime keptCreatedAt = detail.getCreatedAt();
            OutThUnifiedFields.applyToDetail(detail, lineRow);
            if (!suzhou.isEmpty()) {
                detail.setActualSuzhouDate(suzhou);
                detail.setOutSendTime(suzhou);
                detail.setMonthKey(resolveMonthKey(suzhou, s(detail.getMonthKey())));
            }
            if (!arrive.isEmpty()) {
                detail.setArriveThailandDate(arrive);
                detail.setDemandArriveTime(arrive);
            }
            detail.setRemark(remark);
            detail.setCustomsInfo(s(target.getCustomsInfo()));
            detail.setWaybillNo(s(target.getWaybillNo()));
            detail.setOaNo(s(target.getOaNo()));
            detail.setMcSyncNotice(s(target.getMcSyncNotice()));
            detail.setUpdatedAt(LocalDateTime.now());
            detail.setUpdatedBy(actor);
            outThDetailMapper.updateById(detail);
        }
        if (!suzhou.isEmpty()) {
            String fb = s(fallbackMonth).isEmpty() ? s(form.getMonthKey()) : normalizeMonth(fallbackMonth);
            if (fb.isEmpty()) fb = normalizeMonth(null);
            refreshFormMonthKeyFromFirstMaterial(form, fb);
            formChanged = true;
        }
        if (formChanged) {
            stampUpdateForm(form, actor);
            outThFormMapper.updateById(form);
        }

        Map<String, Object> afterSnap = snapshotLineForDiff(form, target);
        List<String> changeBits = OutThOpChangeDiff.diffBusiness(beforeSnap, afterSnap);
        String model = s(target.getModel());
        String scope = OutThOpChangeDiff.lineScope(model, target.getLineNo());
        List<Map<String, Object>> changeItems = OutThOpChangeDiff.withScope(
                OutThOpChangeDiff.diffBusinessItems(beforeSnap, afterSnap), scope, model);
        String summary = "编辑挂表物料：" + scope;
        String logDetail = changeBits.isEmpty()
                ? summary + "（无字段变化）"
                : OutThOpChangeDiff.buildDetail(summary, OutThOpChangeDiff.prefixScope(scope, changeBits));
        writeOpLog(formId, form.getFormNo(), "update", logDetail, changeItems, actor);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", legacyDetailId);
        out.put("formId", formId);
        out.put("lineId", target.getId());
        out.put("viaForm", true);
        out.put("formNo", s(form.getFormNo()));
        return out;
    }

    /**
     * PMC 从物料列表删除已挂表单的单行：删 form_line + legacy detail，单据至少保留一条明细。
     */
    @Transactional(rollbackFor = Exception.class)
    public boolean deleteFormBoundDetail(Long legacyDetailId, String username) {
        String actor = s(username);
        if (actor.isEmpty()) throw new IllegalArgumentException("未登录");
        if (legacyDetailId == null || legacyDetailId <= 0) return false;

        QueryWrapper<OutThFormLine> qw = new QueryWrapper<>();
        qw.eq("legacy_detail_id", legacyDetailId).last("OFFSET 0 ROWS FETCH NEXT 1 ROWS ONLY");
        OutThFormLine targetLine = outThFormLineMapper.selectOne(qw);
        if (targetLine == null) {
            throw new IllegalArgumentException("未找到挂表物料 id=" + legacyDetailId);
        }
        OutThForm form = outThFormMapper.selectById(targetLine.getFormId());
        if (form == null) {
            throw new IllegalArgumentException("单据不存在");
        }
        String status = OutThFormFields.normalizeFormStatus(form.getStatus());
        if (!"待办".equals(status)) {
            throw new IllegalArgumentException("仅「待办」状态单据下的物料可删除");
        }
        List<OutThFormLine> allLines = safeSelectLines(form.getId());
        if (allLines.size() <= 1) {
            throw new IllegalArgumentException("单据至少保留一条明细；要删整张单请用「删除单据」");
        }
        outThFormLineMapper.deleteById(targetLine.getId());
        if (outThDetailMapper.deleteById(legacyDetailId) <= 0) {
            throw new IllegalArgumentException("删除物料失败 id=" + legacyDetailId);
        }
        renumberLines(form.getId());
        String model = s(targetLine.getModel());
        writeOpLog(form.getId(), s(form.getFormNo()), "delete",
                "删除挂表物料：料号 " + (model.isEmpty() ? ("#" + legacyDetailId) : model)
                        + "（物料id=" + legacyDetailId + "）",
                null, actor);
        return true;
    }

    /**
     * 删除单据，并同时物理删除关联物料明细（物料必须挂单据，不允许解绑为无单号）。
     */
    @Transactional(rollbackFor = Exception.class)
    public boolean deleteForm(Long id, String username) {
        if (id == null) return false;
        String actor = s(username);
        OutThForm form = outThFormMapper.selectById(id);
        if (form == null) return false;
        String status = OutThFormFields.normalizeFormStatus(form.getStatus());
        if (!"待办".equals(status)) {
            throw new IllegalArgumentException("仅「待办」状态的单据可删除；已外发/结案不可直接删除");
        }
        List<OutThFormLine> lines = safeSelectLines(id);
        List<Long> legacyIds = new ArrayList<>();
        List<String> modelBits = new ArrayList<>();
        for (OutThFormLine line : lines) {
            Long legacyId = line == null ? null : line.getLegacyDetailId();
            if (legacyId != null && legacyId > 0) legacyIds.add(legacyId);
            String model = line == null ? "" : s(line.getModel());
            if (!model.isEmpty() && modelBits.size() < 12) modelBits.add(model);
        }
        List<String> models = collectLineModels(lines);
        int touched = legacyIds.size();
        String formNo = s(form.getFormNo());
        outThFormLineMapper.deleteByFormId(id);
        outThFormTodoMapper.deleteByFormId(id);
        try { outThFormStatusLogMapper.deleteByFormId(id); } catch (Exception ignore) { /* 表未就绪 */ }
        // 保留操作日志：删除后仍可按单号追溯新增/修改/删除记录
        try { outThFormShareMapper.deleteByFormId(id); } catch (Exception ignore) { /* 表未就绪 */ }
        boolean ok = outThFormMapper.deleteById(id) > 0;
        if (ok && !legacyIds.isEmpty()) {
            for (Long legacyId : legacyIds) {
                try {
                    outThDetailMapper.deleteById(legacyId);
                } catch (Exception ex) {
                    throw new IllegalArgumentException("删除关联物料失败（id=" + legacyId + "）：" + ex.getMessage());
                }
            }
        }
        if (ok) {
            String delDetail = "删除单据，并删除关联物料 " + touched + " 行";
            if (!modelBits.isEmpty()) {
                delDetail += "：" + String.join("、", modelBits);
                if (touched > modelBits.size()) delDetail += " 等";
            }
            writeOpLog(id, formNo, "delete", delDetail, null, actor);
            notifyDeletedSafe(List.of(formNo), actor, s(form.getCreatedBy()), models);
        }
        return ok;
    }

    private OutThDetail buildDetailFromLine(OutThForm form, OutThFormLine line, String actor) {
        OutThDetail d = new OutThDetail();
        d.setMonthKey(s(form.getMonthKey()));
        d.setActualSuzhouDate(s(form.getActualSuzhouDate()));
        d.setOutSendTime(s(form.getActualSuzhouDate()));
        d.setArriveThailandDate(s(form.getArriveThailandDate()));
        d.setDemandArriveTime(s(form.getArriveThailandDate()));
        d.setRemark(s(form.getRemark()));
        d.setWaybillNo(s(line.getWaybillNo()));
        d.setOaNo(s(line.getOaNo()));
        d.setMcSyncNotice(s(line.getMcSyncNotice()));
        d.setProject(s(line.getProject()));
        d.setProjectNo(s(line.getProjectNo()));
        d.setProductGroup(s(line.getProductGroup()));
        d.setPoSample(s(line.getPoSample()));
        d.setModel(s(line.getModel()));
        d.setVersion(s(line.getVersion()));
        d.setDescription(s(line.getDescription()));
        d.setBoxCount(s(line.getBoxCount()));
        d.setQuantityPc(s(line.getQuantityPc()));
        d.setReceiver(s(line.getReceiver()));
        d.setPmc(s(line.getPmc()));
        d.setOutsourceStaff(s(line.getOutsourceStaff()));
        d.setCustomsInfo(s(line.getCustomsInfo()));
        d.setUrgencyLevel(s(line.getUrgencyLevel()));
        d.setTypeName(s(line.getTypeName()));
        d.setQuarter(s(line.getQuarter()));
        d.setStatus(OutThFormFields.normalizeFormStatus(form.getStatus()));
        d.setCreatedBy(actor);
        d.setUpdatedBy(actor);
        d.setCreatedAt(LocalDateTime.now());
        d.setUpdatedAt(LocalDateTime.now());
        return d;
    }

    private Set<Long> loadLinkedLegacyDetailIds() {
        Set<Long> linked = new LinkedHashSet<>();
        try {
            List<Long> ids = outThFormLineMapper.selectAllLegacyDetailIds();
            if (ids != null) {
                for (Long id : ids) {
                    if (id != null && id > 0) linked.add(id);
                }
            }
        } catch (Exception ignore) { /* 表未就绪 */ }
        return linked;
    }

    /** 展示用出苏州日期：始终取首条物料（legacy detail），不依赖表单头字段 */
    private void applyFirstMaterialSuzhouDate(Map<String, Object> formMap, List<OutThFormLine> lines) {
        if (formMap == null) return;
        String date = resolveFirstMaterialSuzhouDate(lines);
        formMap.put("actualSuzhouDate", date);
        formMap.put("actualSuzhouDateFromMaterial", !date.isEmpty());
    }

    /** getForm/listForms 返回的 lines：把 legacy detail 里的行级日期/备注 overlay 回去。 */
    @SuppressWarnings("unchecked")
    private void overlayLegacyDetailFieldsOnFormLines(Map<String, Object> formMap, List<OutThFormLine> lines) {
        if (formMap == null || lines == null || lines.isEmpty()) return;
        Object raw = formMap.get("lines");
        if (!(raw instanceof List<?>)) return;
        List<?> rawList = (List<?>) raw;
        if (rawList.isEmpty()) return;
        Map<Long, OutThDetail> legacyById = loadLegacyDetailsByIds(lines);
        int size = Math.min(lines.size(), rawList.size());
        for (int i = 0; i < size; i++) {
            Object item = rawList.get(i);
            if (!(item instanceof Map<?, ?>)) continue;
            Map<String, Object> row = (Map<String, Object>) item;
            OutThFormLine line = lines.get(i);
            if (line == null) continue;
            overlayLegacyDetailFields(row, legacyById.get(line.getLegacyDetailId()));
        }
    }

    /** 表单 month_key 跟首条物料走；若首条无日期则保留 fallback 月份。 */
    private void refreshFormMonthKeyFromFirstMaterial(OutThForm form, String fallbackMonth) {
        if (form == null || form.getId() == null) return;
        String fb = s(fallbackMonth);
        if (fb.isEmpty()) fb = normalizeMonth(null);
        String date = resolveFirstMaterialSuzhouDate(safeSelectLines(form.getId()));
        form.setMonthKey(resolveMonthKey(date, fb));
    }

    private String resolveFirstMaterialSuzhouDate(List<OutThFormLine> lines) {
        if (lines == null || lines.isEmpty()) return "";
        OutThFormLine first = lines.stream()
                .filter(l -> l != null)
                .sorted(Comparator.comparing(l -> l.getLineNo() == null ? Integer.MAX_VALUE : l.getLineNo()))
                .findFirst()
                .orElse(null);
        if (first == null || first.getLegacyDetailId() == null || first.getLegacyDetailId() <= 0) return "";
        OutThDetail detail = outThDetailMapper.selectById(first.getLegacyDetailId());
        if (detail == null) return "";
        return OutThUnifiedFields.firstNonEmpty(s(detail.getActualSuzhouDate()), s(detail.getOutSendTime()));
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> changeFormStatus(Long formId, String toStatus, String reason, String arriveThailandDate, String username, Set<String> customsModels) {
        String actor = s(username);
        if (actor.isEmpty()) throw new IllegalArgumentException("未登录");
        if (formId == null || formId <= 0) throw new IllegalArgumentException("单据 ID 无效");
        String next = OutThFormFields.normalizeFormStatus(toStatus);
        if (!ALLOWED_STATUSES.contains(next)) throw new IllegalArgumentException("目标状态不合法，可选：待办 / 已外发 / 结案");
        String why = s(reason);
        if (why.length() > 500) throw new IllegalArgumentException("变更原因不能超过 500 字");
        OutThForm form = outThFormMapper.selectById(formId);
        if (form == null) throw new IllegalArgumentException("单据不存在");
        String from = OutThFormFields.normalizeFormStatus(form.getStatus());
        if (from.equals(next)) throw new IllegalArgumentException("目标状态与当前状态相同，无需变更");
        validateStatusStep(from, next);
        if ("已外发".equals(next) || "结案".equals(next)) {
            requireCustomsReady(formId, form.getFormNo(), customsModels);
        }
        if ("已外发".equals(next)) {
            requireExtendedEntryDone(formId, form.getFormNo());
        }
        if ("结案".equals(next)) {
            String arrive = s(arriveThailandDate);
            if (arrive.isEmpty()) {
                throw new IllegalArgumentException("结案须填写到厂日期");
            }
            arrive = requireDateYmdOrEmpty(arrive, "到厂日期");
            if (arrive.isEmpty()) {
                throw new IllegalArgumentException("到厂日期无效，请重新选择");
            }
            form.setArriveThailandDate(arrive);
        }
        form.setStatus(next);
        stampUpdateForm(form, actor);
        outThFormMapper.updateById(form);
        OutThFormStatusLog logRow = new OutThFormStatusLog();
        logRow.setFormId(formId);
        logRow.setFromStatus(from);
        logRow.setToStatus(next);
        logRow.setReason(why);
        logRow.setUsername(actor);
        logRow.setCreatedAt(LocalDateTime.now());
        outThFormStatusLogMapper.insert(logRow);
        writeOpLog(formId, form.getFormNo(), "status", from + " → " + next, actor);
        clearFormTodoAfterStatusChange(formId, form.getFormNo(), actor);
        notifyStatusSafe(form.getFormNo(), from, next, why, actor, s(form.getCreatedBy()));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", logRow.getId());
        out.put("formId", formId);
        out.put("fromStatus", from);
        out.put("toStatus", next);
        out.put("reason", why);
        out.put("username", actor);
        out.put("arriveThailandDate", s(form.getArriveThailandDate()));
        out.put("createdAt", OutThUnifiedFields.formatDateTime(logRow.getCreatedAt()));
        return out;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> splitForm(Long formId, List<Long> lineIds, String reason, String mode, String username, Set<String> customsModels) {
        String actor = s(username);
        if (formId == null || formId <= 0) throw new IllegalArgumentException("单据 ID 无效");
        if (lineIds == null || lineIds.isEmpty()) throw new IllegalArgumentException("请选择要拆出的明细行");
        OutThForm source = outThFormMapper.selectById(formId);
        if (source == null) throw new IllegalArgumentException("来源单据不存在");
        String sourceStatus = OutThFormFields.normalizeFormStatus(source.getStatus());
        if ("结案".equals(sourceStatus)) {
            throw new IllegalArgumentException("结案单据不可拆单");
        }
        List<OutThFormLine> allLines = safeSelectLines(formId);
        if (allLines.size() <= 1) throw new IllegalArgumentException("仅一条明细时无法拆单");
        Set<Long> pick = new LinkedHashSet<>();
        for (Long lid : lineIds) {
            if (lid != null && lid > 0) pick.add(lid);
        }
        if (pick.isEmpty()) throw new IllegalArgumentException("请选择要拆出的明细行");
        boolean eachLine = "each".equalsIgnoreCase(s(mode));
        if (!eachLine && pick.size() >= allLines.size()) {
            throw new IllegalArgumentException("合并拆到一张新单时不能全选，请改用「每行一张新单」或保留至少一行");
        }
        List<OutThFormLine> moveLines = allLines.stream().filter(l -> pick.contains(l.getId())).collect(Collectors.toList());
        if (moveLines.size() != pick.size()) throw new IllegalArgumentException("部分明细行不存在");

        List<Long> targetIds = new ArrayList<>();
        if (eachLine) {
            for (OutThFormLine line : moveLines) {
                OutThForm target = copyHeader(source);
                target.setFormNo(nextSplitFormNo(source.getFormNo()));
                // 新单沿用原单状态 / 日期 / 备注等；明细行内容随行迁移（紧急程度等）
                target.setStatus(OutThFormFields.normalizeFormStatus(source.getStatus()));
                stampCreateForm(target, actor);
                outThFormMapper.insert(target);
                line.setFormId(target.getId());
                line.setLineNo(1);
                // 报关资料按料号清单重新匹配，不沿用旧值
                OutThFormFields.applyCustomsFromRegistry(line, customsModels);
                line.setUpdatedAt(LocalDateTime.now());
                outThFormLineMapper.updateById(line);
                refreshFormMonthKeyFromFirstMaterial(target, s(source.getMonthKey()));
                outThFormMapper.updateById(target);
                syncLegacyDetailAfterSplit(line, target);
                targetIds.add(target.getId());
            }
        } else {
            OutThForm target = copyHeader(source);
            target.setFormNo(nextSplitFormNo(source.getFormNo()));
            target.setStatus(OutThFormFields.normalizeFormStatus(source.getStatus()));
            stampCreateForm(target, actor);
            outThFormMapper.insert(target);
            int no = 1;
            for (OutThFormLine line : moveLines) {
                line.setFormId(target.getId());
                line.setLineNo(no++);
                OutThFormFields.applyCustomsFromRegistry(line, customsModels);
                line.setUpdatedAt(LocalDateTime.now());
                outThFormLineMapper.updateById(line);
                syncLegacyDetailAfterSplit(line, target);
            }
            refreshFormMonthKeyFromFirstMaterial(target, s(source.getMonthKey()));
            outThFormMapper.updateById(target);
            targetIds.add(target.getId());
        }

        List<OutThFormLine> remain = safeSelectLines(formId);
        if (remain.isEmpty()) {
            outThFormTodoMapper.deleteByFormId(formId);
            outThFormMapper.deleteById(formId);
        } else {
            renumberLines(formId);
            refreshFormMonthKeyFromFirstMaterial(source, s(source.getMonthKey()));
            outThFormMapper.updateById(source);
        }
        // 拆单结果侧：原单保留时写入「原单 + 新单」，便于追溯展示全部单号
        List<Long> resultIds = new ArrayList<>();
        if (!remain.isEmpty()) {
            resultIds.add(formId);
        }
        resultIds.addAll(targetIds);
        writeMergeSplitLog("split", List.of(formId), resultIds, reason, actor);
        String resultNos = resultIds.stream()
                .map(id -> {
                    if (!remain.isEmpty() && id.equals(formId)) return s(source.getFormNo());
                    OutThForm f = outThFormMapper.selectById(id);
                    return f != null ? s(f.getFormNo()) : "";
                })
                .filter(n -> !n.isEmpty())
                .collect(Collectors.joining("、"));
        writeOpLog(formId, source.getFormNo(), "split",
                resultNos.isEmpty()
                        ? ("拆单，新单 " + targetIds.size() + " 张" + (remain.isEmpty() ? "" : "；原号保留"))
                        : ("拆单：" + source.getFormNo() + " → " + resultNos),
                actor);
        for (Long tid : targetIds) {
            OutThForm t = outThFormMapper.selectById(tid);
            if (t != null) {
                writeOpLog(tid, t.getFormNo(), "split", "由 " + s(source.getFormNo()) + " 拆出", actor);
            }
        }
        List<String> newNos = targetIds.stream()
                .map(outThFormMapper::selectById)
                .filter(t -> t != null)
                .map(t -> s(t.getFormNo()))
                .filter(n -> !n.isEmpty())
                .collect(Collectors.toList());
        notifySplitSafe(s(source.getFormNo()), newNos, reason, actor, s(source.getCreatedBy()),
                collectLineModels(allLines));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("sourceFormId", remain.isEmpty() ? null : formId);
        out.put("sourceDeleted", remain.isEmpty());
        out.put("targetFormIds", targetIds);
        out.put("movedLineCount", moveLines.size());
        out.put("splitMode", eachLine ? "each" : "group");
        if (!targetIds.isEmpty()) {
            out.put("targetForm", getForm(targetIds.get(0), customsModels));
        }
        return out;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> mergeForms(List<Long> formIds, String reason, String username, Set<String> customsModels) {
        String actor = s(username);
        if (formIds == null || formIds.size() < 2) throw new IllegalArgumentException("合单至少选择两张单据");
        LinkedHashSet<Long> ids = new LinkedHashSet<>();
        for (Long id : formIds) {
            if (id != null && id > 0) ids.add(id);
        }
        if (ids.size() < 2) throw new IllegalArgumentException("合单至少选择两张单据");
        List<OutThForm> forms = new ArrayList<>();
        for (Long id : ids) {
            OutThForm f = outThFormMapper.selectById(id);
            if (f == null) throw new IllegalArgumentException("单据不存在：" + id);
            forms.add(f);
        }
        Set<String> statusSet = new LinkedHashSet<>();
        for (OutThForm f : forms) {
            String st = OutThFormFields.normalizeFormStatus(f.getStatus());
            if ("结案".equals(st)) {
                throw new IllegalArgumentException("结案单据不可合单：" + s(f.getFormNo()));
            }
            statusSet.add(st);
        }
        if (statusSet.size() > 1) {
            throw new IllegalArgumentException("合单要求各单状态一致（当前含：" + String.join("、", statusSet) + "）");
        }
        String commonStatus = statusSet.iterator().next();
        OutThForm target = copyHeader(forms.get(0));
        target.setFormNo(nextFormNo());
        target.setStatus(commonStatus);
        stampCreateForm(target, actor);
        outThFormMapper.insert(target);
        int lineNo = 1;
        LinkedHashSet<String> mergedModels = new LinkedHashSet<>();
        for (Long id : ids) {
            List<OutThFormLine> lines = safeSelectLines(id);
            for (OutThFormLine line : lines) {
                String model = s(line.getModel());
                if (!model.isEmpty()) mergedModels.add(model);
                line.setFormId(target.getId());
                line.setLineNo(lineNo++);
                line.setUpdatedAt(LocalDateTime.now());
                outThFormLineMapper.updateById(line);
            }
        }
        refreshFormMonthKeyFromFirstMaterial(target, s(forms.get(0).getMonthKey()));
        outThFormMapper.updateById(target);
        writeMergeSplitLog("merge", new ArrayList<>(ids), List.of(target.getId()), reason, actor);
        String mergedFrom = forms.stream().map(f -> s(f.getFormNo())).filter(n -> !n.isEmpty()).collect(Collectors.joining("、"));
        for (Long id : ids) {
            OutThForm src = outThFormMapper.selectById(id);
            if (src != null) {
                writeOpLog(id, src.getFormNo(), "merge",
                        "并入新单 " + target.getFormNo() + "（原号作废）", actor);
            }
            outThFormTodoMapper.deleteByFormId(id);
            outThFormMapper.deleteById(id);
        }
        writeOpLog(target.getId(), target.getFormNo(), "merge",
                mergedFrom.isEmpty()
                        ? ("合单生成新单号（原号作废），来源 " + ids.size() + " 张")
                        : ("合单：" + mergedFrom + " → " + target.getFormNo() + "（原号作废）"),
                actor);
        List<String> sourceNos = forms.stream().map(f -> s(f.getFormNo())).filter(n -> !n.isEmpty()).collect(Collectors.toList());
        notifyMergeSafe(sourceNos, s(target.getFormNo()), reason, actor, s(target.getCreatedBy()),
                new ArrayList<>(mergedModels));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("sourceFormIds", new ArrayList<>(ids));
        out.put("targetFormId", target.getId());
        out.put("targetForm", getForm(target.getId(), customsModels));
        return out;
    }

    public Map<String, Object> listLedgerReadonly(String startMonth, String endMonth, String scope, String username, Set<String> customsModels) {
        String[] normalized = normalizeRange(startMonth, endMonth);
        String scopeKey = normalizeScope(scope);
        boolean mineOnly = SCOPE_MINE.equals(scopeKey);
        boolean todoOnly = SCOPE_TODO.equals(scopeKey);
        String actor = s(username);
        List<OutThForm> forms = safeSelectFormsByMonth(coveringMonth(normalized[0]), coveringMonth(normalized[1]));
        Set<Long> sharedFormIds = mineOnly ? loadSharedFormIds(actor) : Collections.emptySet();
        if (mineOnly) {
            forms = forms.stream()
                    .filter(f -> isMineOrShared(f, actor, sharedFormIds))
                    .collect(Collectors.toList());
        }
        Map<Long, Long> todoMap = loadFormTodoMap();
        if (todoOnly) {
            forms = forms.stream()
                    .filter(f -> f.getId() != null && todoMap.containsKey(f.getId()))
                    .collect(Collectors.toList());
        }
        // 先收集全部明细行，再批量取 legacy detail，避免物料台账被「表单头日期」盖成同一天
        List<OutThFormLine> allLines = new ArrayList<>();
        Map<Long, OutThForm> formById = new LinkedHashMap<>();
        for (OutThForm form : forms) {
            if (form.getId() == null) continue;
            formById.put(form.getId(), form);
            List<OutThFormLine> lines = safeSelectLines(form.getId());
            applyCustomsOnLines(lines, customsModels);
            allLines.addAll(lines);
        }
        Map<Long, OutThDetail> legacyById = loadLegacyDetailsByIds(allLines);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (OutThFormLine line : allLines) {
            OutThForm form = formById.get(line.getFormId());
            if (form == null) continue;
            Long todoId = form.getId() == null ? null : todoMap.get(form.getId());
            Map<String, Object> row = OutThFormFields.toLedgerRow(form, line, todoId != null, todoId);
            overlayLegacyDetailFields(row, legacyById.get(line.getLegacyDetailId()));
            if (!inDateRange(s(row.get("actualSuzhouDate")), s(form.getMonthKey()), normalized[0], normalized[1])) {
                continue;
            }
            rows.add(row);
        }
        rows.sort((a, b) -> {
            String da = toComparableYmd(s(a.get("actualSuzhouDate")));
            String db = toComparableYmd(s(b.get("actualSuzhouDate")));
            return db.compareTo(da);
        });
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("detailList", rows);
        out.put("startMonth", normalized[0]);
        out.put("endMonth", normalized[1]);
        out.put("scope", scopeKey);
        return out;
    }

    /** 批量加载 form_line.legacy_detail_id → out_th_detail */
    private Map<Long, OutThDetail> loadLegacyDetailsByIds(List<OutThFormLine> lines) {
        Map<Long, OutThDetail> out = new LinkedHashMap<>();
        if (lines == null || lines.isEmpty()) return out;
        Set<Long> ids = new LinkedHashSet<>();
        for (OutThFormLine line : lines) {
            Long id = line == null ? null : line.getLegacyDetailId();
            if (id != null && id > 0) ids.add(id);
        }
        if (ids.isEmpty()) return out;
        try {
            List<OutThDetail> details = outThDetailMapper.selectBatchIds(ids);
            if (details != null) {
                for (OutThDetail d : details) {
                    if (d != null && d.getId() != null) out.put(d.getId(), d);
                }
            }
        } catch (Exception ignore) { /* 表未就绪 */ }
        return out;
    }

    /**
     * 物料台账行：出苏州/到泰国/备注以关联物料表为准（新增时按行填写），
     * 表单头日期仅作无 legacy 时的兜底。扩展字段优先明细行，其次关联物料。
     */
    private void overlayLegacyDetailFields(Map<String, Object> row, OutThDetail detail) {
        if (row == null || detail == null) return;
        String suzhou = OutThUnifiedFields.firstNonEmpty(s(detail.getActualSuzhouDate()), s(detail.getOutSendTime()));
        String arrive = OutThUnifiedFields.firstNonEmpty(s(detail.getArriveThailandDate()), s(detail.getDemandArriveTime()));
        if (!suzhou.isEmpty()) {
            row.put("actualSuzhouDate", suzhou);
            row.put("actualSuzhouDateFromMaterial", true);
        }
        if (!arrive.isEmpty()) {
            row.put("arriveThailandDate", arrive);
        }
        String remark = s(detail.getRemark());
        if (!remark.isEmpty()) {
            row.put("remark", remark);
        }
        String waybill = OutThUnifiedFields.firstNonEmpty(s(row.get("waybillNo")), s(detail.getWaybillNo()));
        if (!waybill.isEmpty()) row.put("waybillNo", waybill);
        String oa = OutThUnifiedFields.firstNonEmpty(s(row.get("oaNo")), s(detail.getOaNo()));
        if (!oa.isEmpty()) row.put("oaNo", oa);
        String mc = OutThUnifiedFields.firstNonEmpty(s(row.get("mcSyncNotice")), s(detail.getMcSyncNotice()));
        if (!mc.isEmpty()) row.put("mcSyncNotice", mc);
        String factory = s(detail.getFactoryArea());
        String sap = s(detail.getWarehouseType());
        if (!factory.isEmpty()) row.put("factoryCode", factory);
        if (!sap.isEmpty()) row.put("warehouseLocation", sap);
        String creator = s(detail.getCreatedBy());
        if (!creator.isEmpty()) row.put("createdBy", creator);
        if (detail.getCreatedAt() != null) {
            row.put("createdAt", OutThUnifiedFields.formatDateTime(detail.getCreatedAt()));
        }
    }

    private static void preserveDetailAuditFields(OutThDetail e, String createdBy, LocalDateTime createdAt) {
        if (e == null) return;
        if (!s(createdBy).isEmpty()) e.setCreatedBy(s(createdBy));
        if (createdAt != null) e.setCreatedAt(createdAt);
    }

    private static void preserveFormAuditFields(OutThForm e, String createdBy, LocalDateTime createdAt) {
        if (e == null) return;
        if (!s(createdBy).isEmpty()) e.setCreatedBy(s(createdBy));
        if (createdAt != null) e.setCreatedAt(createdAt);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> saveExtendedEntries(List<Map<String, Object>> rows, String username, Set<String> customsModels) {
        String actor = s(username);
        if (actor.isEmpty()) throw new IllegalArgumentException("未登录");
        if (rows == null || rows.isEmpty()) throw new IllegalArgumentException("请先填写要保存的数据");
        int updated = 0;
        List<String> errors = new ArrayList<>();
        LinkedHashSet<String> okFormNos = new LinkedHashSet<>();
        List<String> okLineBits = new ArrayList<>();
        Map<String, List<String>> extendedBitsByForm = new LinkedHashMap<>();
        Set<Long> usedLineIds = new LinkedHashSet<>();
        for (int i = 0; i < rows.size(); i++) {
            Map<String, Object> row = rows.get(i);
            try {
                String formNo = saveSingleExtendedEntry(row, actor, customsModels, usedLineIds);
                updated++;
                if (!formNo.isEmpty()) {
                    okFormNos.add(formNo);
                    extendedBitsByForm.computeIfAbsent(formNo, k -> new ArrayList<>()).add(extendedContentLine(row));
                }
                String model = s(row.get("model"));
                if (!model.isEmpty() && okLineBits.size() < 8) {
                    okLineBits.add(formNo + "/" + model);
                }
            } catch (IllegalArgumentException ex) {
                errors.add("第 " + (i + 1) + " 行：" + ex.getMessage());
            }
        }
        if (updated == 0) {
            throw new IllegalArgumentException(errors.isEmpty() ? "未保存任何记录" : errors.get(0));
        }
        // 录入历史：每次批量保存只记一条
        String formNosJoined = String.join("、", okFormNos);
        if (formNosJoined.length() > 200) {
            formNosJoined = formNosJoined.substring(0, 200) + "…共" + okFormNos.size() + "单";
        }
        StringBuilder batchDetail = new StringBuilder();
        batchDetail.append("批量扩展录入：成功 ").append(updated).append(" 行");
        if (!errors.isEmpty()) {
            batchDetail.append("，失败 ").append(errors.size()).append(" 行");
        }
        batchDetail.append("；单号 ").append(okFormNos.size()).append(" 个");
        if (!okLineBits.isEmpty()) {
            batchDetail.append("（").append(String.join("，", okLineBits));
            if (updated > okLineBits.size()) batchDetail.append(" 等");
            batchDetail.append("）");
        }
        writeOpLog(null, formNosJoined, "extended_batch", batchDetail.toString(), actor);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("updatedCount", updated);
        out.put("errorCount", errors.size());
        out.put("errors", errors);
        out.put("formNos", new ArrayList<>(okFormNos));
        promoteSavedFormsToSent(okFormNos, extendedBitsByForm, actor, customsModels, out);
        return out;
    }

    /** 扩展录入保存成功的单据：待办且扩展录入已齐则自动转为已外发，并私信创建人录入内容。 */
    private void promoteSavedFormsToSent(Set<String> formNos, Map<String, List<String>> contentByForm,
                                         String actor, Set<String> customsModels, Map<String, Object> out) {
        List<String> changed = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        List<Map<String, Object>> failed = new ArrayList<>();
        if (formNos != null) {
            for (String formNo : formNos) {
                if (s(formNo).isEmpty()) continue;
                OutThForm form = outThFormMapper.selectOne(new QueryWrapper<OutThForm>()
                        .eq("form_no", formNo)
                        .orderByDesc("id")
                        .last("OFFSET 0 ROWS FETCH NEXT 1 ROWS ONLY"));
                if (form == null || form.getId() == null) continue;
                String status = OutThFormFields.normalizeFormStatus(form.getStatus());
                String statusNote;
                if ("结案".equals(status)) {
                    skipped.add(formNo);
                    statusNote = "单据已结案，未改状态";
                } else if ("已外发".equals(status)) {
                    skipped.add(formNo);
                    statusNote = "单据已是已外发";
                } else {
                    try {
                        changeFormStatus(form.getId(), "已外发", "扩展录入保存后自动转为已外发",
                                null, actor, customsModels);
                        changed.add(formNo);
                        statusNote = "已自动转为已外发";
                    } catch (IllegalArgumentException ex) {
                        Map<String, Object> fail = new LinkedHashMap<>();
                        fail.put("formNo", formNo);
                        fail.put("message", ex.getMessage());
                        failed.add(fail);
                        statusNote = "未转为已外发：" + ex.getMessage();
                    }
                }
                List<String> bits = contentByForm == null ? List.of() : contentByForm.getOrDefault(formNo, List.of());
                notifyExtendedSafe(formNo, bits, statusNote, actor, s(form.getCreatedBy()));
            }
        }
        out.put("statusChanged", changed);
        out.put("statusSkipped", skipped);
        out.put("statusFailed", failed);
    }

    private static String extendedContentLine(Map<String, Object> row) {
        String model = s(row == null ? null : row.get("model"));
        List<String> parts = new ArrayList<>();
        appendNamed(parts, "运单号", row == null ? null : row.get("waybillNo"));
        appendNamed(parts, "PO&样品", row == null ? null : row.get("poSample"));
        appendNamed(parts, "版本", row == null ? null : row.get("version"));
        appendNamed(parts, "仓位", row == null ? null : row.get("warehouseLocation"));
        appendNamed(parts, "数量（PC）", row == null ? null : row.get("quantityPc"));
        appendNamed(parts, "物料备注", row == null ? null : row.get("remark"));
        appendNamed(parts, "OA号", row == null ? null : row.get("oaNo"));
        String head = model.isEmpty() ? "明细" : ("料号 " + model);
        return parts.isEmpty() ? head : head + "：" + String.join("，", parts);
    }

    private static void appendNamed(List<String> parts, String label, Object raw) {
        String v = s(raw);
        if (v.isEmpty() || parts == null) return;
        parts.add(label + " " + v);
    }

    /** @return 实际保存的单号 */
    private String saveSingleExtendedEntry(Map<String, Object> row, String actor, Set<String> customsModels,
                                           Set<Long> usedLineIds) {
        String formNo = s(row.get("formNo"));
        String model = s(row.get("model"));
        if (formNo.isEmpty()) throw new IllegalArgumentException("请填写单号");
        if (model.isEmpty()) throw new IllegalArgumentException("请填写料号");
        OutThForm form = outThFormMapper.selectOne(new QueryWrapper<OutThForm>()
                .eq("form_no", formNo)
                .orderByDesc("id")
                .last("OFFSET 0 ROWS FETCH NEXT 1 ROWS ONLY"));
        if (form == null || form.getId() == null) {
            throw new IllegalArgumentException("未找到单号：" + formNo);
        }
        List<OutThFormLine> lines = safeSelectLines(form.getId());
        OutThFormLine target = resolveExtendedTargetLine(row, model, lines, usedLineIds);
        if (target == null) {
            Long askedLineId = parseLongId(row.get("lineId"));
            if (askedLineId == null) askedLineId = parseLongId(row.get("id"));
            if (askedLineId != null) {
                throw new IllegalArgumentException("单号 " + formNo + " 下未找到明细行 id=" + askedLineId
                        + "（料号 " + model + "）");
            }
            Long askedLegacy = parseLongId(row.get("legacyDetailId"));
            if (askedLegacy != null) {
                throw new IllegalArgumentException("单号 " + formNo + " 下未找到关联物料 id=" + askedLegacy
                        + "（料号 " + model + "）");
            }
            throw new IllegalArgumentException("单号 " + formNo + " 下未找到可匹配的料号：" + model
                    + "（同料号多行时请从「选择单号」重新载入后再保存）");
        }
        if (target.getId() != null) usedLineIds.add(target.getId());
        Map<String, Object> beforeSnap = snapshotLineForDiff(form, target);
        String suzhou = requireDateYmdOrEmpty(s(row.get("actualSuzhouDate")), "实际出苏州日期");
        String arrive = requireDateYmdOrEmpty(s(row.get("arriveThailandDate")), "到泰国厂区日期");
        boolean formChanged = false;
        // 扩展录入：行级日期/备注只写对应物料；表单仅维护 month_key / 状态等依赖字段
        String remark = s(row.get("remark"));
        if (!suzhou.isEmpty()) {
            refreshFormMonthKeyFromFirstMaterial(form, s(form.getMonthKey()));
            formChanged = true;
        }
        if (formChanged) {
            stampUpdateForm(form, actor);
            outThFormMapper.updateById(form);
        }

        String poSample = meaningful(OutThUnifiedFields.normalizePoSample(row.get("poSample")));
        if (poSample.isEmpty()) {
            throw new IllegalArgumentException("请填写必填项：「PO&样品」");
        }
        OutThUnifiedFields.validatePoSample(poSample);
        target.setPoSample(poSample);
        String version = meaningful(s(row.get("version")));
        if (version.isEmpty()) {
            throw new IllegalArgumentException("请填写必填项：「版本」");
        }
        target.setVersion(version);
        String waybillNo = meaningful(s(row.get("waybillNo")));
        if (!waybillNo.isEmpty()) { target.setWaybillNo(waybillNo); }
        String qty = meaningful(OutThUnifiedFields.firstNonEmpty(s(row.get("quantityPc")), s(row.get("quantity"))));
        if (!qty.isEmpty()) { target.setQuantityPc(qty); }
        String boxCount = meaningful(s(row.get("boxCount")));
        if (!boxCount.isEmpty()) { target.setBoxCount(boxCount); }
        String receiver = meaningful(s(row.get("receiver")));
        if (!receiver.isEmpty()) { target.setReceiver(receiver); }
        String outsourceStaff = meaningful(s(row.get("outsourceStaff")));
        if (!outsourceStaff.isEmpty()) { target.setOutsourceStaff(outsourceStaff); }
        String productGroup = meaningful(s(row.get("productGroup")));
        if (!productGroup.isEmpty()) { target.setProductGroup(productGroup); }
        String typeName = meaningful(s(row.get("typeName")));
        if (!typeName.isEmpty()) { target.setTypeName(typeName); }
        String quarter = meaningful(s(row.get("quarter")));
        if (!quarter.isEmpty()) { target.setQuarter(quarter); }
        String oaNo = meaningful(s(row.get("oaNo")));
        if (!oaNo.isEmpty()) { target.setOaNo(oaNo); }
        String mcSync = meaningful(s(row.get("mcSyncNotice")));
        if (!mcSync.isEmpty()) { target.setMcSyncNotice(mcSync); }
        String warehouseSap = meaningful(OutThUnifiedFields.firstNonEmpty(
                s(row.get("warehouseLocation")), s(row.get("sapLocation"))));
        String factoryCode = OutThUnifiedFields.firstNonEmpty(s(row.get("factoryCode")), "1000");
        OutThFormFields.applyCustomsFromRegistry(target, customsModels);
        target.setUpdatedAt(LocalDateTime.now());
        int updatedRows = outThFormLineMapper.updateById(target);
        if (updatedRows <= 0) {
            throw new IllegalArgumentException("明细行更新失败（id=" + target.getId() + "，料号 " + model + "）");
        }
        OutThFormLine verify = outThFormLineMapper.selectById(target.getId());
        if (verify != null && !waybillNo.isEmpty() && s(verify.getWaybillNo()).isEmpty()) {
            throw new IllegalArgumentException("运单号未能写入明细行 id=" + target.getId() + "，请检查库表列 waybill_no");
        }
        if (target.getLegacyDetailId() != null && target.getLegacyDetailId() > 0) {
            try {
                OutThDetail detail = outThDetailMapper.selectById(target.getLegacyDetailId());
                if (detail != null) {
                    String keptCreatedBy = detail.getCreatedBy();
                    LocalDateTime keptCreatedAt = detail.getCreatedAt();
                    if (!suzhou.isEmpty()) {
                        detail.setActualSuzhouDate(suzhou);
                        detail.setOutSendTime(suzhou);
                        detail.setMonthKey(resolveMonthKey(suzhou, s(detail.getMonthKey())));
                    }
                    if (!arrive.isEmpty()) {
                        detail.setArriveThailandDate(arrive);
                        detail.setDemandArriveTime(arrive);
                    }
                    if (!poSample.isEmpty()) detail.setPoSample(target.getPoSample());
                    if (!version.isEmpty()) detail.setVersion(target.getVersion());
                    if (!waybillNo.isEmpty()) detail.setWaybillNo(target.getWaybillNo());
                    if (!qty.isEmpty()) {
                        detail.setQuantityPc(target.getQuantityPc());
                        detail.setQuantity(target.getQuantityPc());
                    }
                    if (!boxCount.isEmpty()) detail.setBoxCount(target.getBoxCount());
                    if (!receiver.isEmpty()) detail.setReceiver(target.getReceiver());
                    if (!outsourceStaff.isEmpty()) detail.setOutsourceStaff(target.getOutsourceStaff());
                    if (!productGroup.isEmpty()) detail.setProductGroup(target.getProductGroup());
                    if (!typeName.isEmpty()) detail.setTypeName(target.getTypeName());
                    if (!quarter.isEmpty()) detail.setQuarter(target.getQuarter());
                    if (!oaNo.isEmpty()) detail.setOaNo(target.getOaNo());
                    if (!mcSync.isEmpty()) detail.setMcSyncNotice(target.getMcSyncNotice());
                    if (!warehouseSap.isEmpty()) {
                        detail.setFactoryArea(factoryCode);
                        detail.setWarehouseType(warehouseSap);
                    }
                    if (row.containsKey("remark")) detail.setRemark(remark);
                    detail.setCustomsInfo(s(target.getCustomsInfo()));
                    preserveDetailAuditFields(detail, keptCreatedBy, keptCreatedAt);
                    detail.setUpdatedAt(LocalDateTime.now());
                    detail.setUpdatedBy(actor);
                    outThDetailMapper.updateById(detail);
                }
            } catch (Exception ignore) {
                /* 关联物料表缺列/异常时不阻断扩展录入主路径（form_line 已更新） */
            }
        } else if (!warehouseSap.isEmpty()) {
            throw new IllegalArgumentException("料号 " + model + " 无关联物料行，无法保存仓位");
        }

        Map<String, Object> afterSnap = snapshotLineForDiff(form, target);
        // 扩展录入可能只改 detail 上的仓位/日期/备注，再叠一次
        if (!warehouseSap.isEmpty()) afterSnap.put("warehouseLocation", warehouseSap);
        if (!factoryCode.isEmpty() && !warehouseSap.isEmpty()) afterSnap.put("factoryCode", factoryCode);
        if (!suzhou.isEmpty()) afterSnap.put("actualSuzhouDate", suzhou);
        if (!arrive.isEmpty()) afterSnap.put("arriveThailandDate", arrive);
        if (row.containsKey("remark")) afterSnap.put("remark", remark);
        List<String> changeBits = OutThOpChangeDiff.diffBusiness(beforeSnap, afterSnap);
        String scope = OutThOpChangeDiff.lineScope(model, target.getLineNo());
        List<Map<String, Object>> changeItems = OutThOpChangeDiff.withScope(
                OutThOpChangeDiff.diffBusinessItems(beforeSnap, afterSnap), scope, model);
        String summary = "扩展录入：" + scope;
        String logDetail = changeBits.isEmpty()
                ? summary + "（仅刷新报关或无字段变化）"
                : OutThOpChangeDiff.buildDetail(summary, OutThOpChangeDiff.prefixScope(scope, changeBits));
        writeOpLog(form.getId(), form.getFormNo(), "update", logDetail, changeItems, actor);
        return s(form.getFormNo());
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> pushFormsToTodo(List<Long> formIds, String username) {
        String actor = s(username);
        if (actor.isEmpty()) throw new IllegalArgumentException("未登录");
        if (formIds == null || formIds.isEmpty()) throw new IllegalArgumentException("请先勾选单据");
        int created = 0;
        int skipped = 0;
        List<Long> todoIds = new ArrayList<>();
        for (Long formId : formIds) {
            if (formId == null || formId <= 0) { skipped++; continue; }
            if (outThFormMapper.selectById(formId) == null) { skipped++; continue; }
            if (outThFormTodoMapper.selectByFormId(formId) != null) { skipped++; continue; }
            OutThFormTodo todo = new OutThFormTodo();
            todo.setFormId(formId);
            todo.setCreatedBy(actor);
            todo.setCreatedAt(LocalDateTime.now());
            outThFormTodoMapper.insert(todo);
            created++;
            todoIds.add(todo.getId());
            OutThForm f = outThFormMapper.selectById(formId);
            writeOpLog(formId, f == null ? "" : f.getFormNo(), "todo_add", "加入待办", actor);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("createdCount", created);
        out.put("skippedCount", skipped);
        out.put("todoIds", todoIds);
        return out;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> removeFormsFromTodo(List<Long> formIds, String username) {
        if (formIds == null || formIds.isEmpty()) throw new IllegalArgumentException("请先勾选待办单据");
        String actor = s(username);
        int removed = 0;
        for (Long formId : formIds) {
            if (formId == null) continue;
            OutThForm f = outThFormMapper.selectById(formId);
            int n = outThFormTodoMapper.deleteByFormId(formId);
            if (n > 0) {
                removed += n;
                writeOpLog(formId, f == null ? "" : f.getFormNo(), "todo_remove", "取消待办", actor);
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("removedCount", removed);
        return out;
    }

    public List<Map<String, Object>> listFormOpLogs(Long formId) {
        if (formId == null || formId <= 0) return List.of();
        try {
            List<OutThFormOpLog> rows = outThFormOpLogMapper.selectByFormId(formId);
            return toOpLogMaps(rows);
        } catch (Exception e) {
            return List.of();
        }
    }

    /** 全局操作记录：新增/修改/删除等（含已删单据、无单号物料） */
    public List<Map<String, Object>> listRecentOpLogs(String keyword, Integer limit) {
        int lim = limit == null ? 200 : Math.min(Math.max(limit, 1), 500);
        try {
            QueryWrapper<OutThFormOpLog> qw = new QueryWrapper<>();
            String kw = s(keyword);
            if (!kw.isEmpty()) {
                qw.and(w -> w.like("form_no", kw).or().like("username", kw).or().like("detail", kw)
                        .or().like("op_type", kw));
            }
            qw.orderByDesc("id").last("OFFSET 0 ROWS FETCH NEXT " + lim + " ROWS ONLY");
            return toOpLogMaps(outThFormOpLogMapper.selectList(qw));
        } catch (Exception e) {
            return List.of();
        }
    }

    /** 扩展录入历史：每次批量保存一条（op_type=extended_batch） */
    public List<Map<String, Object>> listExtendedEntryHistory(String keyword, Integer limit) {
        int lim = limit == null ? 200 : Math.min(Math.max(limit, 1), 500);
        try {
            QueryWrapper<OutThFormOpLog> qw = new QueryWrapper<>();
            qw.eq("op_type", "extended_batch");
            String kw = s(keyword);
            if (!kw.isEmpty()) {
                qw.and(w -> w.like("form_no", kw).or().like("username", kw).or().like("detail", kw));
            }
            qw.orderByDesc("id").last("OFFSET 0 ROWS FETCH NEXT " + lim + " ROWS ONLY");
            return toOpLogMaps(outThFormOpLogMapper.selectList(qw));
        } catch (Exception e) {
            return List.of();
        }
    }

    private List<Map<String, Object>> toOpLogMaps(List<OutThFormOpLog> rows) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (rows == null) return out;
        for (OutThFormOpLog row : rows) {
            if (row == null) continue;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", row.getId());
            m.put("formId", row.getFormId());
            m.put("formNo", s(row.getFormNo()));
            String opType = s(row.getOpType());
            m.put("opType", opType);
            m.put("opTypeLabel", opTypeLabel(opType));
            m.put("detail", s(row.getDetail()));
            m.put("changes", parseChangesFromDetail(row.getDetail()));
            m.put("username", s(row.getUsername()));
            m.put("createdAt", OutThUnifiedFields.formatDateTime(row.getCreatedAt()));
            out.add(m);
        }
        return out;
    }

    private static String opTypeLabel(String opType) {
        String t = s(opType);
        if ("create".equals(t)) return "新增";
        if ("update".equals(t)) return "修改";
        if ("delete".equals(t)) return "删除";
        if ("status".equals(t)) return "状态";
        if ("split".equals(t)) return "拆单";
        if ("merge".equals(t)) return "合单";
        if ("todo_add".equals(t)) return "加待办";
        if ("todo_remove".equals(t)) return "取消待办";
        if ("extended_batch".equals(t)) return "扩展录入";
        return t.isEmpty() ? "操作" : t;
    }

    /** 从摘要文本解析字段变更；同料号多行拆成多组，绝不按料号合并 */
    private static List<Map<String, Object>> parseChangesFromDetail(String detail) {
        String text = s(detail);
        if (text.isEmpty()) return List.of();
        List<Map<String, Object>> out = new ArrayList<>();
        String lastScope = "";
        Map<String, Integer> modelOccur = new LinkedHashMap<>();
        Matcher matcher = CHANGE_BIT_PATTERN.matcher(text);
        while (matcher.find()) {
            String bracketScope = s(matcher.group(1));
            String rawLabel = s(matcher.group(2));
            String before = s(matcher.group(3));
            String after = s(matcher.group(4));
            if ("（空）".equals(before)) before = "";
            if ("（空）".equals(after)) after = "";

            String scope = "";
            String label = rawLabel;

            if (!bracketScope.isEmpty()) {
                // 新格式：【料号 xxx · 第n行】字段
                scope = resolveBracketScope(bracketScope, modelOccur, lastScope);
                int colon = rawLabel.lastIndexOf('：');
                if (colon >= 0) {
                    String tail = rawLabel.substring(colon + 1).trim();
                    if (!tail.isEmpty()) label = tail;
                }
            } else {
                Matcher legacy = Pattern.compile("^改明细「([^」]*)」(?:：)?(.*)$").matcher(rawLabel);
                if (legacy.matches()) {
                    // 旧格式：每个「改明细」开启一组（同料号也拆开）
                    String model = s(legacy.group(1));
                    String mk = model.isEmpty() ? "_" : model;
                    int n = modelOccur.merge(mk, 1, Integer::sum);
                    scope = (model.isEmpty() ? "未知料号" : ("料号 " + model)) + " · 第" + n + "处";
                    label = s(legacy.group(2));
                    if (label.isEmpty()) label = "字段";
                } else {
                    int colon = rawLabel.lastIndexOf('：');
                    if (colon >= 0) {
                        String tail = rawLabel.substring(colon + 1).trim();
                        if (!tail.isEmpty()) label = tail;
                    }
                    scope = lastScope;
                }
            }

            if (scope.isEmpty() && (label.contains("到泰国") || "备注".equals(label) || "月份".equals(label))) {
                scope = OutThOpChangeDiff.headerScope();
            }
            if (scope.isEmpty()) scope = lastScope;
            if (!scope.isEmpty()) lastScope = scope;

            Map<String, Object> item = new LinkedHashMap<>();
            item.put("label", label.isEmpty() ? "字段" : label);
            item.put("before", before);
            item.put("after", after);
            item.put("scope", scope);
            item.put("groupKey", scope);
            String model = modelKeyFromScope(scope);
            if (!model.isEmpty()) item.put("model", model);
            out.add(item);
        }
        return out;
    }

    /**
     * 【归属】解析：已带「第n行/处」则原样使用；纯「料号 X」则与上一条同料号同组，
     * 若与上一条不同组则新开「第n处」。
     */
    private static String resolveBracketScope(String bracketScope, Map<String, Integer> modelOccur, String lastScope) {
        String scope = s(bracketScope);
        if (scope.isEmpty()) return "";
        if ("单头".equals(scope)) return scope;
        if (scope.contains("第") && (scope.contains("行") || scope.contains("处"))) {
            String mk = modelKeyFromScope(scope);
            if (!mk.isEmpty()) {
                int shown = parseOccurNumber(scope);
                if (shown > 0) {
                    Integer cur = modelOccur.get(mk);
                    if (cur == null || shown > cur) modelOccur.put(mk, shown);
                }
            }
            return scope;
        }
        String mk = modelKeyFromScope(scope);
        if (mk.isEmpty() && scope.startsWith("料号")) {
            mk = scope.substring(2).trim();
        }
        if (mk.isEmpty()) return scope;
        if (!lastScope.isEmpty() && mk.equals(modelKeyFromScope(lastScope))) {
            return lastScope;
        }
        int n = modelOccur.merge(mk, 1, Integer::sum);
        return "料号 " + mk + " · 第" + n + "处";
    }

    private static int parseOccurNumber(String scope) {
        Matcher m = Pattern.compile("第(\\d+)[行处]").matcher(s(scope));
        if (m.find()) {
            try {
                return Integer.parseInt(m.group(1));
            } catch (Exception ignore) {
                return 0;
            }
        }
        return 0;
    }

    private static String modelKeyFromScope(String scope) {
        String sc = s(scope);
        if (!sc.startsWith("料号 ")) return "";
        String rest = sc.substring("料号 ".length()).trim();
        int dot = rest.indexOf('·');
        return (dot >= 0 ? rest.substring(0, dot) : rest).trim();
    }

    private Map<String, Object> headerSnapshot(OutThForm form) {
        Map<String, Object> m = new LinkedHashMap<>();
        if (form == null) return m;
        m.put("arriveThailandDate", s(form.getArriveThailandDate()));
        m.put("remark", s(form.getRemark()));
        m.put("monthKey", s(form.getMonthKey()));
        return m;
    }

    private Map<String, Object> snapshotLineForDiff(OutThForm form, OutThFormLine line) {
        Map<String, Object> m = OutThFormFields.toLineMap(line, form);
        if (line == null) return m;
        Long legacyId = line.getLegacyDetailId();
        if (legacyId == null || legacyId <= 0) return m;
        try {
            OutThDetail detail = outThDetailMapper.selectById(legacyId);
            if (detail == null) return m;
            Map<String, Object> d = OutThUnifiedFields.toRowMap(detail,
                    OutThFormFields.normalizeFormStatus(form == null ? null : form.getStatus()));
            m.put("actualSuzhouDate", d.get("actualSuzhouDate"));
            m.put("arriveThailandDate", d.get("arriveThailandDate"));
            m.put("remark", d.get("remark"));
            m.put("warehouseLocation", d.get("warehouseLocation"));
            m.put("factoryCode", d.get("factoryCode"));
            for (String key : List.of("waybillNo", "oaNo", "mcSyncNotice", "productGroup", "boxCount",
                    "receiver", "outsourceStaff", "typeName", "quarter", "quantityPc", "version", "poSample")) {
                if (s(m.get(key)).isEmpty() && !s(d.get(key)).isEmpty()) {
                    m.put(key, d.get(key));
                }
            }
        } catch (Exception ignore) {
            /* 缺列时用行快照即可 */
        }
        return m;
    }

    /**
     * 单号变更追溯：合单/拆单/创建链条（含已作废原号）。
     */
    public Map<String, Object> listFormNoTrace(Long formId) {
        if (formId == null || formId <= 0) {
            throw new IllegalArgumentException("单据 ID 无效");
        }
        OutThForm current = outThFormMapper.selectById(formId);
        String currentNo = current != null ? s(current.getFormNo()) : lookupFormNo(formId);

        List<OutThFormMergeSplitLog> allMs;
        try {
            allMs = outThFormMergeSplitLogMapper.selectList(
                    new QueryWrapper<OutThFormMergeSplitLog>().orderByAsc("created_at", "id"));
        } catch (Exception e) {
            allMs = List.of();
        }

        Set<Long> relatedIds = expandRelatedFormIds(formId, allMs);
        List<Map<String, Object>> events = new ArrayList<>();

        for (Long fid : relatedIds) {
            try {
                for (OutThFormOpLog op : outThFormOpLogMapper.selectByFormId(fid)) {
                    if (!"create".equals(s(op.getOpType()))) continue;
                    Map<String, Object> e = new LinkedHashMap<>();
                    e.put("id", "create-" + op.getId());
                    e.put("eventType", "create");
                    e.put("formNo", s(op.getFormNo()));
                    e.put("formId", fid);
                    e.put("fromFormNos", List.of());
                    e.put("toFormNos", List.of(s(op.getFormNo())));
                    e.put("summary", "创建单号 " + s(op.getFormNo()));
                    e.put("detail", s(op.getDetail()));
                    e.put("username", s(op.getUsername()));
                    e.put("createdAt", OutThUnifiedFields.formatDateTime(op.getCreatedAt()));
                    e.put("sortAt", op.getCreatedAt());
                    events.add(e);
                }
            } catch (Exception ignore) {
                /* op 表未建 */
            }
        }

        for (OutThFormMergeSplitLog log : allMs) {
            Set<Long> srcIds = parseFormIdTokens(log.getSourceFormIds());
            Set<Long> tgtIds = parseFormIdTokens(log.getTargetFormIds());
            boolean touches = srcIds.stream().anyMatch(relatedIds::contains)
                    || tgtIds.stream().anyMatch(relatedIds::contains);
            if (!touches) continue;

            List<String> fromNos = parseFormNoTokens(log.getSourceFormIds(), srcIds);
            List<String> toNos = parseFormNoTokens(log.getTargetFormIds(), tgtIds);
            String op = s(log.getOpType());
            // 兼容旧拆单日志：结果侧只记了新单，展示时补上原单（原号保留语义）
            if ("split".equals(op)) {
                toNos = enrichSplitResultFormNos(fromNos, toNos, srcIds, tgtIds);
            }
            Map<String, Object> e = new LinkedHashMap<>();
            e.put("id", log.getId());
            e.put("eventType", op);
            e.put("fromFormNos", fromNos);
            e.put("toFormNos", toNos);
            e.put("fromFormIds", new ArrayList<>(srcIds));
            e.put("toFormIds", new ArrayList<>(tgtIds));
            if ("merge".equals(op)) {
                e.put("summary", "合单：" + String.join("、", fromNos) + " → " + String.join("、", toNos));
            } else if ("split".equals(op)) {
                e.put("summary", "拆单：" + String.join("、", fromNos) + " → " + String.join("、", toNos));
            } else {
                e.put("summary", op + "：" + String.join("、", fromNos) + " → " + String.join("、", toNos));
            }
            e.put("username", s(log.getUsername()));
            e.put("createdAt", OutThUnifiedFields.formatDateTime(log.getCreatedAt()));
            e.put("sortAt", log.getCreatedAt());
            events.add(e);
        }

        events.sort(Comparator.comparing(
                m -> (LocalDateTime) m.get("sortAt"),
                Comparator.nullsLast(Comparator.naturalOrder())));
        events.forEach(m -> m.remove("sortAt"));

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("formId", formId);
        out.put("currentFormNo", currentNo);
        out.put("lineageSummary", buildFormNoLineageSummary(formId, currentNo, allMs));
        out.put("formStatusByNo", buildFormStatusByNo(events, currentNo, current));
        out.put("events", events);
        return out;
    }

    /**
     * 追溯表中仍存活（库中有记录）的单号 → 状态；供前端给未作废单号打状态小标。
     */
    private Map<String, String> buildFormStatusByNo(List<Map<String, Object>> events,
                                                     String currentNo, OutThForm current) {
        LinkedHashSet<String> nos = new LinkedHashSet<>();
        if (!s(currentNo).isEmpty()) {
            nos.add(s(currentNo));
        }
        for (Map<String, Object> ev : events) {
            Object from = ev.get("fromFormNos");
            Object to = ev.get("toFormNos");
            if (from instanceof List) {
                for (Object o : (List<?>) from) {
                    String n = s(o == null ? null : String.valueOf(o));
                    if (!n.isEmpty()) nos.add(n);
                }
            }
            if (to instanceof List) {
                for (Object o : (List<?>) to) {
                    String n = s(o == null ? null : String.valueOf(o));
                    if (!n.isEmpty()) nos.add(n);
                }
            }
            String fn = s(ev.get("formNo") == null ? null : String.valueOf(ev.get("formNo")));
            if (!fn.isEmpty()) nos.add(fn);
        }
        Map<String, String> statusByNo = new LinkedHashMap<>();
        if (current != null && !s(current.getFormNo()).isEmpty()) {
            statusByNo.put(s(current.getFormNo()), OutThFormFields.normalizeFormStatus(current.getStatus()));
        }
        for (String no : nos) {
            if (statusByNo.containsKey(no)) continue;
            try {
                List<OutThForm> found = outThFormMapper.selectList(new QueryWrapper<OutThForm>()
                        .eq("form_no", no));
                if (found != null && !found.isEmpty()) {
                    statusByNo.put(no, OutThFormFields.normalizeFormStatus(found.get(0).getStatus()));
                }
            } catch (Exception ignore) {
                /* 查不到则不写入，前端按「已删除」处理 */
            }
        }
        return statusByNo;
    }

    private Set<Long> expandRelatedFormIds(Long formId, List<OutThFormMergeSplitLog> allMs) {
        Set<Long> related = new LinkedHashSet<>();
        related.add(formId);
        boolean changed = true;
        while (changed) {
            changed = false;
            for (OutThFormMergeSplitLog log : allMs) {
                Set<Long> src = parseFormIdTokens(log.getSourceFormIds());
                Set<Long> tgt = parseFormIdTokens(log.getTargetFormIds());
                if (tgt.stream().anyMatch(related::contains)) {
                    for (Long id : src) {
                        if (related.add(id)) changed = true;
                    }
                }
                if (src.stream().anyMatch(related::contains)) {
                    for (Long id : tgt) {
                        if (related.add(id)) changed = true;
                    }
                }
            }
        }
        return related;
    }

    private String buildFormNoLineageSummary(Long formId, String currentNo, List<OutThFormMergeSplitLog> allMs) {
        List<String> chain = new ArrayList<>();
        chain.add(s(currentNo).isEmpty() ? String.valueOf(formId) : currentNo);
        Long cursor = formId;
        Set<Long> visited = new LinkedHashSet<>();
        visited.add(formId);
        for (int guard = 0; guard < 20; guard++) {
            OutThFormMergeSplitLog hit = null;
            for (OutThFormMergeSplitLog log : allMs) {
                Set<Long> src = parseFormIdTokens(log.getSourceFormIds());
                Set<Long> tgt = parseFormIdTokens(log.getTargetFormIds());
                if (!tgt.contains(cursor)) continue;
                // 拆单原单保留时 target 含自身：追溯跳过，避免 A→A
                if ("split".equals(s(log.getOpType())) && src.contains(cursor)) continue;
                hit = log;
                break;
            }
            if (hit == null) break;
            Set<Long> srcIds = parseFormIdTokens(hit.getSourceFormIds());
            List<String> srcNos = parseFormNoTokens(hit.getSourceFormIds(), srcIds);
            if (srcNos.isEmpty()) break;
            String parent = "merge".equals(s(hit.getOpType()))
                    ? String.join("+", srcNos)
                    : srcNos.get(0);
            chain.add(0, parent);
            Long next = srcIds.stream().filter(id -> !visited.contains(id)).findFirst().orElse(null);
            if (next == null) break;
            visited.add(next);
            cursor = next;
        }
        if (chain.size() <= 1) return chain.get(0);
        return String.join(" → ", chain);
    }

    private Set<Long> parseFormIdTokens(String raw) {
        Set<Long> out = new LinkedHashSet<>();
        for (String token : s(raw).split(",")) {
            String t = token.trim();
            if (t.isEmpty()) continue;
            int colon = t.indexOf(':');
            String idPart = colon >= 0 ? t.substring(0, colon).trim() : t;
            try {
                long id = Long.parseLong(idPart);
                if (id > 0) out.add(id);
            } catch (NumberFormatException ignore) {
                /* skip */
            }
        }
        return out;
    }

    /**
     * 拆单展示：结果侧应为「原单 + 新单」（原号保留语义）。
     * 兼容旧日志 target 只记新单的情况；原单随后被合单删掉也不影响展示。
     */
    private List<String> enrichSplitResultFormNos(List<String> fromNos, List<String> toNos, Set<Long> srcIds, Set<Long> tgtIds) {
        List<String> out = new ArrayList<>();
        boolean alreadyHasSource = srcIds.stream().anyMatch(tgtIds::contains);
        // 新日志已把原单写入 target 时，toNos 已含原号，不必再从头插入 fromNos 之外的重复项
        if (!alreadyHasSource) {
            for (String fn : fromNos) {
                if (!s(fn).isEmpty() && !out.contains(fn)) out.add(fn);
            }
        }
        for (String tn : toNos) {
            if (!s(tn).isEmpty() && !out.contains(tn)) out.add(tn);
        }
        if (out.isEmpty() && toNos != null) {
            out.addAll(toNos);
        }
        return out;
    }

    private List<String> parseFormNoTokens(String raw, Set<Long> ids) {
        Map<Long, String> mapped = new LinkedHashMap<>();
        for (String token : s(raw).split(",")) {
            String t = token.trim();
            if (t.isEmpty()) continue;
            int colon = t.indexOf(':');
            if (colon <= 0) continue;
            try {
                long id = Long.parseLong(t.substring(0, colon).trim());
                String no = t.substring(colon + 1).trim();
                if (!no.isEmpty()) mapped.put(id, no);
            } catch (NumberFormatException ignore) {
                /* skip */
            }
        }
        List<String> nos = new ArrayList<>();
        for (Long id : ids) {
            String no = mapped.get(id);
            if (no == null || no.isEmpty()) no = lookupFormNo(id);
            if (!no.isEmpty()) nos.add(no);
        }
        return nos;
    }

    private String lookupFormNo(Long formId) {
        if (formId == null || formId <= 0) return "";
        OutThForm f = outThFormMapper.selectById(formId);
        if (f != null && !s(f.getFormNo()).isEmpty()) return s(f.getFormNo());
        try {
            for (OutThFormOpLog row : outThFormOpLogMapper.selectByFormId(formId)) {
                if (!s(row.getFormNo()).isEmpty()) return s(row.getFormNo());
            }
        } catch (Exception ignore) {
            /* skip */
        }
        return String.valueOf(formId);
    }

    private String formatFormIdNoTokens(List<Long> ids) {
        if (ids == null || ids.isEmpty()) return "";
        return ids.stream()
                .filter(id -> id != null && id > 0)
                .map(id -> id + ":" + lookupFormNo(id))
                .collect(Collectors.joining(","));
    }

    private void clearFormTodoAfterStatusChange(Long formId, String formNo, String actor) {
        if (formId == null || formId <= 0) return;
        try {
            if (outThFormTodoMapper.selectByFormId(formId) == null) return;
            outThFormTodoMapper.deleteByFormId(formId);
            writeOpLog(formId, formNo, "todo_remove", "状态变更后自动取消重点待办", actor);
        } catch (Exception ignore) {
            /* 非关键路径 */
        }
    }

    private static OutThFormLine resolveExtendedTargetLine(Map<String, Object> row, String model,
                                                           List<OutThFormLine> lines, Set<Long> usedLineIds) {
        if (lines == null || lines.isEmpty()) return null;
        Long lineId = parseLongId(row.get("lineId"));
        if (lineId == null) lineId = parseLongId(row.get("id"));
        if (lineId != null && lineId > 0) {
            for (OutThFormLine line : lines) {
                if (line != null && lineId.equals(line.getId())) return line;
            }
            // 已明确指定行 id，却不在该单下：禁止回落到同料号其它行，避免写错行
            return null;
        }
        Long legacyId = parseLongId(row.get("legacyDetailId"));
        if (legacyId != null && legacyId > 0) {
            for (OutThFormLine line : lines) {
                if (line != null && legacyId.equals(line.getLegacyDetailId())
                        && (line.getId() == null || usedLineIds == null || !usedLineIds.contains(line.getId()))) {
                    return line;
                }
            }
            return null;
        }
        // 无行 id：按料号依次匹配尚未占用的明细，支持同料号多行
        for (OutThFormLine line : lines) {
            if (line == null) continue;
            if (!model.equalsIgnoreCase(s(line.getModel()))) continue;
            if (line.getId() != null && usedLineIds != null && usedLineIds.contains(line.getId())) continue;
            return line;
        }
        return null;
    }

    private static Long parseLongId(Object raw) {
        if (raw == null) return null;
        if (raw instanceof Number) {
            long v = ((Number) raw).longValue();
            return v > 0 ? v : null;
        }
        String t = s(raw);
        if (t.isEmpty()) return null;
        try {
            long v = Long.parseLong(t);
            return v > 0 ? v : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** 扩展录入：空白占位「/」「-」视为未填 */
    private static String meaningful(String raw) {
        String t = s(raw);
        if (t.isEmpty() || "/".equals(t) || "-".equals(t) || "—".equals(t) || "－".equals(t)) return "";
        return t;
    }

    private void writeOpLog(Long formId, String formNo, String opType, String detail, String username) {
        writeOpLog(formId, formNo, opType, detail, null, username);
    }

    /** 对外：物料无单号时的增删改也可落操作日志 */
    public void writeMaterialOpLog(Long formId, String formNo, String opType, String detail,
                                   List<Map<String, Object>> changes, String username) {
        writeOpLog(formId, formNo, opType, detail, changes, username);
    }

    private void writeOpLog(Long formId, String formNo, String opType, String detail,
                            List<Map<String, Object>> changes, String username) {
        try {
            OutThFormOpLog log = new OutThFormOpLog();
            log.setFormId(formId);
            log.setFormNo(s(formNo));
            log.setOpType(s(opType));
            String d = s(detail);
            // 若摘要未含字段级片段，但传入了 changes，则拼进 detail 便于解析展示
            if ((changes != null && !changes.isEmpty()) && !CHANGE_BIT_PATTERN.matcher(d).find()) {
                List<String> bits = new ArrayList<>();
                for (Map<String, Object> c : changes) {
                    if (c == null) continue;
                    String label = OutThUnifiedFields.s(c.get("label"));
                    if (label.isEmpty()) continue;
                    String bv = OutThUnifiedFields.s(c.get("before"));
                    String av = OutThUnifiedFields.s(c.get("after"));
                    String scope = OutThUnifiedFields.s(c.get("scope"));
                    String bit = label + "：「" + (bv.isEmpty() ? "（空）" : bv) + "」→「"
                            + (av.isEmpty() ? "（空）" : av) + "」";
                    if (!scope.isEmpty()) bit = "【" + scope + "】" + bit;
                    bits.add(bit);
                }
                if (!bits.isEmpty()) {
                    d = OutThOpChangeDiff.buildDetail(d, bits);
                }
            }
            if (d.length() > OP_LOG_DETAIL_SOFT_MAX) {
                d = d.substring(0, OP_LOG_DETAIL_SOFT_MAX - 1) + "…";
            }
            log.setDetail(d);
            log.setUsername(s(username));
            log.setCreatedAt(LocalDateTime.now());
            outThFormOpLogMapper.insert(log);
        } catch (Exception ignore) {
            /* 日志表未建时不阻断主流程 */
        }
    }

    private void notifyStatusSafe(String formNo, String from, String to, String reason,
                                  String username, String createdBy) {
        if (outThFormChangeNotifyService == null) return;
        try {
            outThFormChangeNotifyService.notifyStatusChange(formNo, from, to, reason, username, createdBy);
        } catch (Exception ignore) {
            /* 飞书失败不阻断 */
        }
    }

    private void notifyExtendedSafe(String formNo, List<String> lines, String statusNote,
                                    String username, String createdBy) {
        if (outThFormChangeNotifyService == null) return;
        try {
            outThFormChangeNotifyService.notifyExtendedEntry(formNo, lines, statusNote, username, createdBy);
        } catch (Exception ignore) {
            /* 飞书失败不阻断 */
        }
    }

    private void notifyAdminRemarkSafe(String formNo, String formRemark, List<String> lineBits,
                                       String username, String createdBy) {
        if (outThFormChangeNotifyService == null) return;
        try {
            outThFormChangeNotifyService.notifyAdminRemark(formNo, formRemark, lineBits, username, createdBy);
        } catch (Exception ignore) {
            /* 飞书失败不阻断 */
        }
    }

    /**
     * 物料管理员备注：表单备注写单头，物料备注写对应物料行。
     * formRemark 键缺省则不改单头；lines 缺省则不改行备注。
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> saveAdminRemarks(Long formId, Map<String, Object> payload, String username, Set<String> customsModels) {
        String actor = s(username);
        if (actor.isEmpty()) throw new IllegalArgumentException("未登录");
        if (formId == null || formId <= 0) throw new IllegalArgumentException("单据 ID 无效");
        if (payload == null) throw new IllegalArgumentException("请填写备注");
        OutThForm form = outThFormMapper.selectById(formId);
        if (form == null) throw new IllegalArgumentException("单据不存在");

        List<String> bits = new ArrayList<>();
        boolean any = false;
        if (payload.containsKey("formRemark")) {
            String before = s(form.getRemark());
            String next = s(payload.get("formRemark"));
            if (next.length() > 2000) throw new IllegalArgumentException("表单备注不能超过 2000 字");
            if (!before.equals(next)) {
                form.setRemark(next);
                stampUpdateForm(form, actor);
                outThFormMapper.updateById(form);
                bits.add("表单备注：「" + (before.isEmpty() ? "（空）" : before) + "」→「"
                        + (next.isEmpty() ? "（空）" : next) + "」");
                any = true;
            }
        }
        if (payload.containsKey("lines")) {
            Object raw = payload.get("lines");
            if (!(raw instanceof List<?>)) throw new IllegalArgumentException("物料备注格式无效");
            List<OutThFormLine> lines = safeSelectLines(formId);
            Map<Long, OutThFormLine> byId = new LinkedHashMap<>();
            for (OutThFormLine line : lines) {
                if (line != null && line.getId() != null) byId.put(line.getId(), line);
            }
            for (Object item : (List<?>) raw) {
                if (!(item instanceof Map<?, ?>)) continue;
                Map<?, ?> row = (Map<?, ?>) item;
                Long lineId = parseLongId(row.get("id"));
                if (lineId == null) lineId = parseLongId(row.get("lineId"));
                if (lineId == null) throw new IllegalArgumentException("物料备注缺少明细行 id");
                OutThFormLine line = byId.get(lineId);
                if (line == null) throw new IllegalArgumentException("单据下未找到明细行 id=" + lineId);
                String next = s(row.get("remark"));
                if (next.length() > 2000) throw new IllegalArgumentException("物料备注不能超过 2000 字");
                Long legacyId = line.getLegacyDetailId();
                if (legacyId == null || legacyId <= 0) {
                    throw new IllegalArgumentException("料号 " + s(line.getModel()) + " 无关联物料行，无法保存物料备注");
                }
                OutThDetail detail = outThDetailMapper.selectById(legacyId);
                if (detail == null) {
                    throw new IllegalArgumentException("料号 " + s(line.getModel()) + " 的物料行不存在");
                }
                String before = s(detail.getRemark());
                if (before.equals(next)) continue;
                String keptCreatedBy = detail.getCreatedBy();
                LocalDateTime keptCreatedAt = detail.getCreatedAt();
                detail.setRemark(next);
                preserveDetailAuditFields(detail, keptCreatedBy, keptCreatedAt);
                detail.setUpdatedAt(LocalDateTime.now());
                detail.setUpdatedBy(actor);
                outThDetailMapper.updateById(detail);
                String model = s(line.getModel());
                String scope = model.isEmpty() ? ("行" + line.getLineNo()) : model;
                bits.add("物料备注 " + scope + "：「" + (before.isEmpty() ? "（空）" : before) + "」→「"
                        + (next.isEmpty() ? "（空）" : next) + "」");
                any = true;
            }
        }
        String creator = s(form.getCreatedBy());
        String creatorNotifyReason = "";
        boolean creatorNotifyQueued = false;
        if (any) {
            String detail = OutThOpChangeDiff.buildDetail("物料管理员备注", bits);
            writeOpLog(formId, form.getFormNo(), "update", detail, actor);
            creatorNotifyReason = outThFormChangeNotifyService == null
                    ? "通知服务不可用"
                    : outThFormChangeNotifyService.creatorDmBlockReason(creator, "admin_remark");
            creatorNotifyQueued = creatorNotifyReason.isEmpty();
            if (creatorNotifyQueued) {
                notifyAdminRemarkSafe(form.getFormNo(), s(form.getRemark()), bits, actor, creator);
            }
        }
        Map<String, Object> result = getForm(formId, customsModels);
        if (result != null) {
            result.put("adminRemarkChanged", any);
            result.put("creatorNotifyQueued", creatorNotifyQueued);
            result.put("creatorNotifyReason", creatorNotifyReason);
        }
        return result;
    }

    private void notifyCreatedSafe(String formNo, Long formId, int lineCount, String username,
                                   List<Map<String, Object>> materialRows, Map<String, Object> formRow) {
        if (outThFormChangeNotifyService == null) return;
        try {
            outThFormChangeNotifyService.notifyCreated(formNo, formId, lineCount, username, materialRows, formRow);
        } catch (Exception ignore) {
            /* 飞书失败不阻断 */
        }
    }

    private void notifySplitSafe(String sourceNo, List<String> targetNos, String reason,
                                 String username, String createdBy, List<String> models) {
        if (outThFormChangeNotifyService == null) return;
        try {
            outThFormChangeNotifyService.notifySplit(sourceNo, targetNos, reason, username, createdBy, models);
        } catch (Exception ignore) {
            /* 飞书失败不阻断 */
        }
    }

    private void notifyMergeSafe(List<String> sourceNos, String targetNo, String reason,
                                 String username, String createdBy, List<String> models) {
        if (outThFormChangeNotifyService == null) return;
        try {
            outThFormChangeNotifyService.notifyMerge(sourceNos, targetNo, reason, username, createdBy, models);
        } catch (Exception ignore) {
            /* 飞书失败不阻断 */
        }
    }

    private void notifyDeletedSafe(List<String> formNos, String username, String createdBy, List<String> models) {
        if (outThFormChangeNotifyService == null) return;
        try {
            outThFormChangeNotifyService.notifyDeleted(formNos, username, createdBy, models);
        } catch (Exception ignore) {
            /* 飞书失败不阻断 */
        }
    }

    public List<Map<String, Object>> listFormStatusLogs(Long formId) {
        if (formId == null || formId <= 0) return List.of();
        List<OutThFormStatusLog> rows = outThFormStatusLogMapper.selectByFormId(formId);
        List<Map<String, Object>> out = new ArrayList<>();
        for (OutThFormStatusLog row : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", row.getId());
            m.put("formId", row.getFormId());
            m.put("fromStatus", OutThFormFields.normalizeFormStatus(row.getFromStatus()));
            m.put("toStatus", OutThFormFields.normalizeFormStatus(row.getToStatus()));
            m.put("reason", s(row.getReason()));
            m.put("username", s(row.getUsername()));
            m.put("createdAt", OutThUnifiedFields.formatDateTime(row.getCreatedAt()));
            out.add(m);
        }
        return out;
    }

    public List<String> listFormMonths() {
        try {
            List<String> months = outThFormMapper.selectDistinctMonthKeys();
            LinkedHashSet<String> set = new LinkedHashSet<>();
            if (months != null) {
                for (String m : months) {
                    String n = normalizeMonth(m);
                    if (!n.isEmpty()) set.add(n);
                }
            }
            return new ArrayList<>(set);
        } catch (Exception e) {
            return List.of();
        }
    }

    public Map<String, Object> aggregateFormStatusCounts() {
        try {
            return aggregateStatusCounts(outThFormMapper.countGroupByStatus());
        } catch (Exception e) {
            return emptyStatusCounts();
        }
    }

    public Map<String, Object> aggregateFormStatusCountsByCreator(String createdBy) {
        String creator = s(createdBy);
        if (creator.isEmpty()) {
            return emptyStatusCounts();
        }
        try {
            return aggregateStatusCounts(outThFormMapper.countGroupByStatusForUserIncludingShares(creator));
        } catch (Exception e) {
            try {
                return aggregateStatusCounts(outThFormMapper.countGroupByStatusForCreator(creator));
            } catch (Exception e2) {
                return emptyStatusCounts();
            }
        }
    }

    public int countFormTodoMarked() {
        try {
            return outThFormTodoMapper.countMarked();
        } catch (Exception e) {
            return 0;
        }
    }

    private List<OutThForm> safeSelectFormsByMonth(String start, String end) {
        try {
            return outThFormMapper.selectByMonthRange(start, end);
        } catch (Exception e) {
            return List.of();
        }
    }

    private List<OutThFormLine> safeSelectLines(Long formId) {
        try {
            return outThFormLineMapper.selectByFormId(formId);
        } catch (Exception e) {
            return List.of();
        }
    }

    private void saveLines(Long formId, List<Map<String, Object>> lineRows, Set<String> customsModels, boolean validate) {
        int no = 1;
        LocalDateTime now = LocalDateTime.now();
        for (Map<String, Object> row : lineRows) {
            OutThFormLine line = new OutThFormLine();
            line.setFormId(formId);
            line.setLineNo(no++);
            if (validate) OutThFormFields.applyLine(line, row);
            else OutThFormFields.applyLine(line, row);
            if (validate) OutThFormFields.assertLineVersionInRevs(row, mtrPartQueryService);
            OutThFormFields.applyCustomsFromRegistry(line, customsModels);
            line.setCreatedAt(now);
            line.setUpdatedAt(now);
            Object legacy = row.get("legacyDetailId");
            if (legacy instanceof Number) line.setLegacyDetailId(((Number) legacy).longValue());
            else {
                Long legacyId = parseLongId(legacy);
                if (legacyId != null) line.setLegacyDetailId(legacyId);
            }
            outThFormLineMapper.insert(line);
        }
    }

    /**
     * 按行 upsert：有 id 则更新原行，无 id 则新增；payload 中不存在的旧行删除。
     * 避免「删光再插」导致行 id 漂移、同料号串行。
     */
    private void upsertLines(Long formId, List<Map<String, Object>> lineRows, Set<String> customsModels) {
        List<OutThFormLine> existing = safeSelectLines(formId);
        Map<Long, OutThFormLine> byId = new LinkedHashMap<>();
        for (OutThFormLine line : existing) {
            if (line != null && line.getId() != null) byId.put(line.getId(), line);
        }
        Set<Long> keepIds = new LinkedHashSet<>();
        int no = 1;
        LocalDateTime now = LocalDateTime.now();
        for (Map<String, Object> row : lineRows) {
            Long lineId = parseLongId(row.get("id"));
            if (lineId == null) lineId = parseLongId(row.get("lineId"));
            OutThFormLine line = lineId != null ? byId.get(lineId) : null;
            boolean isNew = line == null;
            if (isNew) {
                line = new OutThFormLine();
                line.setFormId(formId);
                line.setCreatedAt(now);
            }
            line.setLineNo(no++);
            OutThFormFields.applyLine(line, row);
            OutThFormFields.assertLineVersionInRevs(row, mtrPartQueryService);
            OutThFormFields.applyCustomsFromRegistry(line, customsModels);
            Long legacyId = parseLongId(row.get("legacyDetailId"));
            if (legacyId != null) line.setLegacyDetailId(legacyId);
            line.setUpdatedAt(now);
            if (isNew) {
                outThFormLineMapper.insert(line);
            } else {
                outThFormLineMapper.updateById(line);
            }
            if (line.getId() != null) keepIds.add(line.getId());
        }
        for (OutThFormLine old : existing) {
            if (old == null || old.getId() == null) continue;
            if (keepIds.contains(old.getId())) continue;
            outThFormLineMapper.deleteById(old.getId());
        }
    }

    /** 表单保存后：删掉的行同步删物料；新增行写入物料并挂 legacy_detail_id；其余行更新。 */
    private void reconcileLegacyDetailsAfterLineUpsert(Long formId, OutThForm form, List<OutThFormLine> linesBefore,
                                                      List<Map<String, Object>> lineRows, String actor,
                                                      Set<String> customsModels) {
        if (formId == null || form == null) return;
        List<OutThFormLine> linesAfter = safeSelectLines(formId);
        Set<Long> afterLegacyIds = new LinkedHashSet<>();
        for (OutThFormLine line : linesAfter) {
            if (line != null && line.getLegacyDetailId() != null && line.getLegacyDetailId() > 0) {
                afterLegacyIds.add(line.getLegacyDetailId());
            }
        }
        for (OutThFormLine old : linesBefore) {
            if (old == null) continue;
            Long legacyId = old.getLegacyDetailId();
            if (legacyId == null || legacyId <= 0) continue;
            if (afterLegacyIds.contains(legacyId)) continue;
            try {
                outThDetailMapper.deleteById(legacyId);
            } catch (Exception ex) {
                throw new IllegalArgumentException("删除物料行失败（id=" + legacyId + "）：" + ex.getMessage());
            }
        }
        String fb = s(form.getMonthKey());
        if (fb.isEmpty()) fb = normalizeMonth(null);
        for (OutThFormLine line : linesAfter) {
            if (line == null) continue;
            if (line.getLegacyDetailId() != null && line.getLegacyDetailId() > 0) continue;
            Map<String, Object> payload = findPayloadRowForLine(line, lineRows);
            if (payload == null) {
                throw new IllegalArgumentException("第 " + line.getLineNo() + " 行保存数据未对齐，请关闭弹窗后重试");
            }
            OutThUnifiedFields.validateRequired(payload);
            OutThDetail detail = buildDetailFromLine(form, line, actor);
            OutThUnifiedFields.applyToDetail(detail, payload);
            String suzhou = requireDateYmdOrEmpty(s(payload.get("actualSuzhouDate")), "出苏州日期");
            if (!suzhou.isEmpty()) {
                detail.setActualSuzhouDate(suzhou);
                detail.setOutSendTime(suzhou);
                detail.setMonthKey(resolveMonthKey(suzhou, fb));
            } else if (detail.getMonthKey() == null || s(detail.getMonthKey()).isEmpty()) {
                detail.setMonthKey(fb);
            }
            String arrive = requireDateYmdOrEmpty(s(payload.get("arriveThailandDate")), "到泰国厂区日期");
            detail.setArriveThailandDate(arrive);
            detail.setDemandArriveTime(arrive);
            detail.setRemark(s(payload.get("remark")));
            detail.setCustomsInfo(s(line.getCustomsInfo()));
            detail.setStatus(OutThFormFields.normalizeFormStatus(form.getStatus()));
            outThDetailMapper.insert(detail);
            line.setLegacyDetailId(detail.getId());
            line.setUpdatedAt(LocalDateTime.now());
            outThFormLineMapper.updateById(line);
        }
        syncLegacyDetailsFromFormLines(formId, form, lineRows, actor);
    }

    /** 表单保存后：只把行级字段同步回对应物料，禁止整单备注/日期覆盖所有行。 */
    private void syncLegacyDetailsFromFormLines(Long formId, OutThForm form, List<Map<String, Object>> lineRows, String actor) {
        if (formId == null) return;
        List<Map<String, Object>> payloadRows = lineRows == null ? List.of() : lineRows;
        for (OutThFormLine line : safeSelectLines(formId)) {
            if (line == null || line.getLegacyDetailId() == null || line.getLegacyDetailId() <= 0) continue;
            try {
                OutThDetail detail = outThDetailMapper.selectById(line.getLegacyDetailId());
                if (detail == null) continue;
                String keptCreatedBy = detail.getCreatedBy();
                LocalDateTime keptCreatedAt = detail.getCreatedAt();
                Map<String, Object> payload = findPayloadRowForLine(line, payloadRows);
                if (form != null) {
                    detail.setStatus(OutThFormFields.normalizeFormStatus(form.getStatus()));
                }
                detail.setProject(s(line.getProject()));
                detail.setProjectNo(s(line.getProjectNo()));
                detail.setProductGroup(s(line.getProductGroup()));
                detail.setPoSample(s(line.getPoSample()));
                detail.setModel(s(line.getModel()));
                detail.setVersion(s(line.getVersion()));
                detail.setDescription(s(line.getDescription()));
                detail.setBoxCount(s(line.getBoxCount()));
                detail.setQuantityPc(s(line.getQuantityPc()));
                detail.setQuantity(s(line.getQuantityPc()));
                detail.setWaybillNo(s(line.getWaybillNo()));
                detail.setReceiver(s(line.getReceiver()));
                detail.setPmc(s(line.getPmc()));
                detail.setOutsourceStaff(s(line.getOutsourceStaff()));
                detail.setOaNo(s(line.getOaNo()));
                detail.setMcSyncNotice(s(line.getMcSyncNotice()));
                detail.setCustomsInfo(s(line.getCustomsInfo()));
                detail.setUrgencyLevel(s(line.getUrgencyLevel()));
                detail.setTypeName(s(line.getTypeName()));
                detail.setQuarter(s(line.getQuarter()));
                if (payload != null) {
                    String suzhou = requireDateYmdOrEmpty(s(payload.get("actualSuzhouDate")), "出苏州日期");
                    if (!suzhou.isEmpty()) {
                        detail.setActualSuzhouDate(suzhou);
                        detail.setOutSendTime(suzhou);
                        detail.setMonthKey(resolveMonthKey(suzhou, s(detail.getMonthKey())));
                    }
                    String arrive = requireDateYmdOrEmpty(s(payload.get("arriveThailandDate")), "到泰国厂区日期");
                    detail.setArriveThailandDate(arrive);
                    detail.setDemandArriveTime(arrive);
                    detail.setRemark(s(payload.get("remark")));
                    String factory = OutThUnifiedFields.firstNonEmpty(s(payload.get("factoryCode")), "1000");
                    String sap = OutThUnifiedFields.firstNonEmpty(s(payload.get("warehouseLocation")), s(payload.get("sapLocation")));
                    if (!sap.isEmpty()) {
                        detail.setFactoryArea(factory);
                        detail.setWarehouseType(sap);
                    }
                }
                preserveDetailAuditFields(detail, keptCreatedBy, keptCreatedAt);
                detail.setUpdatedAt(LocalDateTime.now());
                detail.setUpdatedBy(s(actor));
                outThDetailMapper.updateById(detail);
            } catch (Exception ignore) {
                /* 关联物料同步失败不阻断主流程 */
            }
        }
    }

    private Map<String, Object> findPayloadRowForLine(OutThFormLine line, List<Map<String, Object>> rows) {
        if (line == null || rows == null || rows.isEmpty()) return null;
        Long legacyId = line.getLegacyDetailId();
        Long lineId = line.getId();
        Integer lineNo = line.getLineNo();
        for (Map<String, Object> row : rows) {
            if (row == null) continue;
            Long rowLegacyId = parseLongId(row.get("legacyDetailId"));
            if (legacyId != null && legacyId > 0 && legacyId.equals(rowLegacyId)) return row;
            Long rowLineId = parseLongId(row.get("id"));
            if (lineId != null && lineId.equals(rowLineId)) return row;
        }
        // 新增行 upsert 后才有 id，前端 payload 无 id，按 lineNo 对齐（与保存时 idx+1 一致）
        if (lineNo != null && lineNo > 0) {
            for (Map<String, Object> row : rows) {
                if (row == null) continue;
                Long rowNo = parseLongId(row.get("lineNo"));
                if (rowNo != null && rowNo.intValue() == lineNo) return row;
            }
        }
        return null;
    }

    private void renumberLines(Long formId) {
        List<OutThFormLine> lines = safeSelectLines(formId);
        int no = 1;
        for (OutThFormLine line : lines) {
            line.setLineNo(no++);
            line.setUpdatedAt(LocalDateTime.now());
            outThFormLineMapper.updateById(line);
        }
    }

    private OutThForm copyHeader(OutThForm src) {
        OutThForm f = new OutThForm();
        f.setMonthKey(s(src.getMonthKey()));
        f.setArriveThailandDate(s(src.getArriveThailandDate()));
        f.setRemark(s(src.getRemark()));
        return f;
    }

    /** 拆单后：关联物料行同步单头日期/状态，报关按新匹配结果回写；紧急程度等行字段保持不变 */
    private void syncLegacyDetailAfterSplit(OutThFormLine line, OutThForm target) {
        if (line == null || target == null) return;
        Long legacyId = line.getLegacyDetailId();
        if (legacyId == null || legacyId <= 0) return;
        OutThDetail d = outThDetailMapper.selectById(legacyId);
        if (d == null) return;
        d.setStatus(OutThFormFields.normalizeFormStatus(target.getStatus()));
        d.setCustomsInfo(s(line.getCustomsInfo()));
        d.setUrgencyLevel(s(line.getUrgencyLevel()));
        d.setUpdatedAt(LocalDateTime.now());
        outThDetailMapper.updateById(d);
    }

    private void writeMergeSplitLog(String opType, List<Long> sources, List<Long> targets, String reason, String username) {
        OutThFormMergeSplitLog log = new OutThFormMergeSplitLog();
        log.setOpType(opType);
        log.setSourceFormIds(formatFormIdNoTokens(sources));
        log.setTargetFormIds(formatFormIdNoTokens(targets));
        log.setReason(s(reason));
        log.setUsername(s(username));
        log.setCreatedAt(LocalDateTime.now());
        outThFormMergeSplitLogMapper.insert(log);
    }

    /**
     * 新单号：YYMMDD + 三位序号，如 260721001。
     * 拆单：在来源单号基础上加 _1、_2、_3…（来源单保留原号）。
     * 合单：重新取当日新序号。
     */
    private String nextFormNo() {
        String day = LocalDate.now().format(DateTimeFormatter.ofPattern("yyMMdd"));
        int max = 0;
        try {
            List<String> nos = outThFormMapper.selectFormNosStartingWith(day);
            if (nos != null) {
                for (String no : nos) {
                    String base = formNoBase(no);
                    if (base.length() == 9 && base.startsWith(day) && base.substring(6).chars().allMatch(Character::isDigit)) {
                        try {
                            int seq = Integer.parseInt(base.substring(6));
                            if (seq > max) max = seq;
                        } catch (NumberFormatException ignore) {
                            /* skip */
                        }
                    }
                }
            }
        } catch (Exception e) {
            max = (int) (System.currentTimeMillis() % 900);
        }
        int n = max + 1;
        if (n > 999) {
            throw new IllegalArgumentException("当日单号已用尽（最多 999）");
        }
        return day + String.format("%03d", n);
    }

    private String nextSplitFormNo(String sourceFormNo) {
        String base = formNoBase(sourceFormNo);
        if (base.isEmpty()) {
            return nextFormNo();
        }
        int max = 0;
        try {
            List<String> nos = outThFormMapper.selectFormNosStartingWith(base);
            if (nos != null) {
                String prefix = base + "_";
                for (String no : nos) {
                    if (no == null || !no.startsWith(prefix)) continue;
                    String suf = no.substring(prefix.length());
                    if (suf.matches("\\d+")) {
                        try {
                            int v = Integer.parseInt(suf);
                            if (v > max) max = v;
                        } catch (NumberFormatException ignore) {
                            /* skip */
                        }
                    }
                }
            }
        } catch (Exception ignore) {
            /* 表未就绪时从 1 起 */
        }
        return base + "_" + (max + 1);
    }

    /** 去掉拆单后缀：260721001_2 → 260721001 */
    private static String formNoBase(String formNo) {
        String s = s(formNo);
        if (s.isEmpty()) return "";
        int idx = s.lastIndexOf('_');
        if (idx > 0) {
            String suffix = s.substring(idx + 1);
            if (!suffix.isEmpty() && suffix.chars().allMatch(Character::isDigit)) {
                return s.substring(0, idx);
            }
        }
        return s;
    }

    private Map<Long, Long> loadFormTodoMap() {
        Map<Long, Long> map = new LinkedHashMap<>();
        try {
            List<Map<String, Object>> marks = outThFormTodoMapper.selectTodoMarks();
            if (marks != null) {
                for (Map<String, Object> row : marks) {
                    if (row == null) continue;
                    Object fid = row.get("formId");
                    if (fid == null) fid = row.get("FORMID");
                    Object tid = row.get("todoId");
                    if (tid == null) tid = row.get("TODOID");
                    if (fid instanceof Number && tid instanceof Number) {
                        map.put(((Number) fid).longValue(), ((Number) tid).longValue());
                    }
                }
            }
        } catch (Exception ignore) { /* 表未建 */ }
        return map;
    }

    private Map<Long, String> loadLastStatusAtMap() {
        Map<Long, String> map = new LinkedHashMap<>();
        try {
            List<Map<String, Object>> rows = outThFormStatusLogMapper.selectLatestAtByForm();
            if (rows != null) {
                for (Map<String, Object> row : rows) {
                    if (row == null) continue;
                    Object fid = row.get("formId");
                    if (fid == null) fid = row.get("FORMID");
                    Object at = row.get("lastAt");
                    if (at == null) at = row.get("LASTAT");
                    if (fid instanceof Number && at != null) {
                        map.put(((Number) fid).longValue(), OutThUnifiedFields.formatDateTime(at));
                    }
                }
            }
        } catch (Exception ignore) { /* 表未建 */ }
        return map;
    }

    private void applyCustomsOnLines(List<OutThFormLine> lines, Set<String> customsModels) {
        if (lines == null) return;
        for (OutThFormLine line : lines) {
            OutThFormFields.applyCustomsFromRegistry(line, customsModels);
        }
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> extractLines(Map<String, Object> payload) {
        Object raw = payload == null ? null : payload.get("lines");
        if (!(raw instanceof List)) return List.of();
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object o : (List<?>) raw) {
            if (o instanceof Map) out.add((Map<String, Object>) o);
        }
        return out;
    }

    private static void validateStatusStep(String from, String to) {
        int fromIdx = STATUS_ORDER.indexOf(from);
        int toIdx = STATUS_ORDER.indexOf(to);
        if (fromIdx < 0 || toIdx < 0) throw new IllegalArgumentException("状态不合法");
        if (Math.abs(toIdx - fromIdx) != 1) throw new IllegalArgumentException("状态只能逐级变更（上一步或下一步），不能跳步");
    }

    /**
     * 转为「已外发 / 结案」前：各明细料号须命中报关资料清单（报关=有）。
     */
    private void requireCustomsReady(Long formId, String formNo, Set<String> customsModels) {
        List<OutThFormLine> lines = safeSelectLines(formId);
        if (lines == null || lines.isEmpty()) {
            throw new IllegalArgumentException("单据无明细，无法变更状态");
        }
        List<String> missing = new ArrayList<>();
        for (OutThFormLine line : lines) {
            if (line == null) continue;
            if (OutThUnifiedFields.matchesCustomsModel(line.getModel(), customsModels)) continue;
            String model = s(line.getModel());
            missing.add(model.isEmpty() ? ("行" + (line.getLineNo() == null ? "?" : line.getLineNo())) : model);
        }
        if (missing.isEmpty()) return;
        String no = s(formNo);
        String prefix = no.isEmpty() ? "该单" : ("单号 " + no);
        String models = missing.size() <= 5
                ? String.join("、", missing)
                : String.join("、", missing.subList(0, 5)) + " 等" + missing.size() + " 条";
        throw new IllegalArgumentException(prefix + " 报关资料未齐（明细须全部为「有」）后再改状态，请先在「报关资料」维护料号：" + models);
    }

    /**
     * 转为「已外发」前：各明细须已做扩展录入（至少运单号）。
     * 运单号是外发在途的核心字段，空则视为未扩展录入。
     */
    private void requireExtendedEntryDone(Long formId, String formNo) {
        List<OutThFormLine> lines = safeSelectLines(formId);
        if (lines == null || lines.isEmpty()) {
            throw new IllegalArgumentException("单据无明细，无法改为已外发");
        }
        List<String> missing = new ArrayList<>();
        for (OutThFormLine line : lines) {
            if (line == null) continue;
            if (!s(line.getWaybillNo()).isEmpty()) continue;
            String model = s(line.getModel());
            missing.add(model.isEmpty() ? ("行" + (line.getLineNo() == null ? "?" : line.getLineNo())) : model);
        }
        if (missing.isEmpty()) return;
        String no = s(formNo);
        String prefix = no.isEmpty() ? "该单" : ("单号 " + no);
        String models = missing.size() <= 5
                ? String.join("、", missing)
                : String.join("、", missing.subList(0, 5)) + " 等" + missing.size() + " 条";
        throw new IllegalArgumentException(prefix + " 尚未完成扩展录入（明细须填写运单号）后再改为已外发：料号 " + models);
    }

    private static Map<String, Object> emptyStatusCounts() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("total", 0);
        m.put("待办", 0);
        m.put("已外发", 0);
        m.put("结案", 0);
        return m;
    }

    private static Map<String, Object> aggregateStatusCounts(List<Map<String, Object>> rows) {
        Map<String, Object> out = emptyStatusCounts();
        int total = 0;
        if (rows != null) {
            for (Map<String, Object> row : rows) {
                if (row == null) continue;
                Object nameObj = row.get("statusName");
                if (nameObj == null) nameObj = row.get("STATUSNAME");
                Object cntObj = row.get("cnt");
                if (cntObj == null) cntObj = row.get("CNT");
                String st = OutThFormFields.normalizeFormStatus(nameObj == null ? "" : String.valueOf(nameObj));
                int cnt = 0;
                if (cntObj instanceof Number) cnt = ((Number) cntObj).intValue();
                else if (cntObj != null) {
                    try { cnt = Integer.parseInt(String.valueOf(cntObj).trim()); } catch (Exception ignore) { cnt = 0; }
                }
                total += cnt;
                Object prev = out.get(st);
                int base = prev instanceof Number ? ((Number) prev).intValue() : 0;
                if (out.containsKey(st)) out.put(st, base + cnt);
            }
        }
        out.put("total", total);
        return out;
    }

    private static String[] normalizeRange(String startMonth, String endMonth) {
        String start = normalizeToYmd(startMonth, true);
        String end = normalizeToYmd(endMonth, false);
        if (start.compareTo(end) > 0) {
            String tmp = start; start = end; end = tmp;
        }
        return new String[]{start, end};
    }

    private static String normalizeToYmd(String raw, boolean startOfPeriod) {
        String text = s(raw).replace("/", "-").trim();
        LocalDate now = LocalDate.now();
        if (text.isEmpty()) {
            if (startOfPeriod) return now.minusMonths(3).withDayOfMonth(1).toString();
            LocalDate end = now.plusMonths(3);
            return end.withDayOfMonth(end.lengthOfMonth()).toString();
        }
        String ymd = toComparableYmd(text);
        if (!ymd.isEmpty()) return ymd;
        String[] p = text.split("-");
        if (p.length >= 2) {
            int y = toInt(p[0]);
            int m = toInt(p[1]);
            if (y > 0 && m >= 1 && m <= 12) {
                LocalDate first = LocalDate.of(y, m, 1);
                return startOfPeriod ? first.toString() : first.withDayOfMonth(first.lengthOfMonth()).toString();
            }
        }
        return startOfPeriod ? now.withDayOfMonth(1).toString() : now.toString();
    }

    private static String coveringMonth(String ymdOrMonth) {
        String t = s(ymdOrMonth).replace("/", "-");
        return t.length() >= 7 ? t.substring(0, 7) : normalizeMonth(t);
    }

    private static boolean inDateRange(String dateText, String monthKeyFallback, String startYmd, String endYmd) {
        String day = toComparableYmd(dateText);
        if (day.isEmpty()) {
            String mk = s(monthKeyFallback).replace("/", "-");
            if (mk.length() >= 7) day = mk.substring(0, 7) + "-01";
        }
        if (day.isEmpty()) return false;
        return day.compareTo(startYmd) >= 0 && day.compareTo(endYmd) <= 0;
    }

    private static String toComparableYmd(String dateText) {
        String t = s(dateText).replace("/", "-").replace(".", "-").trim();
        if (t.isEmpty()) return "";
        String[] p = t.split("-");
        if (p.length < 3) return "";
        int y = toInt(p[0]);
        int m = toInt(p[1]);
        int d = toInt(p[2].replaceAll("[^0-9].*$", ""));
        if (y <= 0 || m < 1 || m > 12 || d < 1 || d > 31) return "";
        try {
            return LocalDate.of(y, m, d).toString();
        } catch (Exception e) {
            return "";
        }
    }

    private static String normalizeMonth(String month) {
        String text = s(month).replace("/", "-");
        if (text.isEmpty()) {
            LocalDate now = LocalDate.now();
            return String.format("%04d-%02d", now.getYear(), now.getMonthValue());
        }
        String ymd = toComparableYmd(text);
        if (!ymd.isEmpty()) return ymd.substring(0, 7);
        String[] p = text.split("-");
        if (p.length >= 2) {
            int y = toInt(p[0]);
            int m = toInt(p[1]);
            if (y > 0 && m >= 1 && m <= 12) return String.format("%04d-%02d", y, m);
        }
        return text.length() >= 7 ? text.substring(0, 7) : text;
    }

    private static String resolveMonthKey(String dateText, String fallback) {
        String month = extractMonthFromDateStr(dateText);
        return month.isEmpty() ? normalizeMonth(fallback) : month;
    }

    private static String extractMonthFromDateStr(String dateText) {
        String t = s(dateText);
        if (t.isEmpty()) return "";
        String[] p = t.replace("/", "-").split("-");
        if (p.length < 2) return "";
        int y = toInt(p[0]);
        int m = toInt(p[1]);
        if (y <= 0 || m < 1 || m > 12) return "";
        return String.format("%04d-%02d", y, m);
    }

    private static String requireDateYmdOrEmpty(String raw, String fieldLabel) {
        String t = s(raw).trim();
        if (t.isEmpty()) return "";
        t = t.replace('／', '/').replace('∕', '/');
        String[] p = t.replace('-', '/').replace('.', '/').replace("年", "/").replace("月", "/").replace("日", "").split("/");
        if (p.length == 2) {
            int yy = toInt(p[0]);
            int mm = toInt(p[1]);
            if (yy >= 1900 && yy <= 2100 && mm >= 1 && mm <= 12) return String.format("%04d/%02d/01", yy, mm);
        }
        if (p.length < 3) throw new IllegalArgumentException(fieldLabel + "「" + raw + "」格式无效，请使用 YYYY/MM/DD");
        int y = toInt(p[0]);
        int m = toInt(p[1]);
        int d = toInt(p[2]);
        if (y < 1900 || y > 2100 || m < 1 || m > 12 || d < 1 || d > 31) {
            throw new IllegalArgumentException(fieldLabel + "「" + raw + "」不是有效日期");
        }
        try { LocalDate.of(y, m, d); } catch (Exception ex) {
            throw new IllegalArgumentException(fieldLabel + "「" + raw + "」不是有效日期");
        }
        return String.format("%04d/%02d/%02d", y, m, d);
    }

    private static void stampCreateForm(OutThForm e, String username) {
        LocalDateTime now = LocalDateTime.now();
        e.setCreatedAt(now);
        e.setUpdatedAt(now);
        e.setCreatedBy(s(username));
        e.setUpdatedBy(s(username));
    }

    private static void stampUpdateForm(OutThForm e, String username) {
        e.setUpdatedAt(LocalDateTime.now());
        e.setUpdatedBy(s(username));
    }

    private static boolean isMineOrShared(OutThForm form, String actor, Set<Long> sharedFormIds) {
        if (form == null) return false;
        if (actor.equalsIgnoreCase(s(form.getCreatedBy()))) return true;
        Long id = form.getId();
        return id != null && sharedFormIds != null && sharedFormIds.contains(id);
    }

    private Set<Long> loadSharedFormIds(String username) {
        String actor = s(username);
        if (actor.isEmpty()) return Collections.emptySet();
        try {
            List<Long> ids = outThFormShareMapper.selectFormIdsBySharedTo(actor);
            if (ids == null || ids.isEmpty()) return Collections.emptySet();
            return new LinkedHashSet<>(ids);
        } catch (Exception e) {
            return Collections.emptySet();
        }
    }

    private Map<Long, List<String>> loadSharesByFormIds(Set<Long> formIds) {
        Map<Long, List<String>> out = new LinkedHashMap<>();
        if (formIds == null || formIds.isEmpty()) return out;
        for (Long formId : formIds) {
            if (formId == null) continue;
            try {
                List<OutThFormShare> rows = outThFormShareMapper.selectByFormId(formId);
                if (rows == null || rows.isEmpty()) {
                    out.put(formId, Collections.emptyList());
                    continue;
                }
                List<String> names = new ArrayList<>();
                for (OutThFormShare row : rows) {
                    String u = s(row.getSharedTo());
                    if (!u.isEmpty()) names.add(u);
                }
                out.put(formId, names);
            } catch (Exception e) {
                out.put(formId, Collections.emptyList());
            }
        }
        return out;
    }

    private static void applyShareFields(Map<String, Object> m, OutThForm form, String actor,
                                         Map<Long, List<String>> sharesByForm) {
        if (m == null) return;
        Long formId = form == null ? null : form.getId();
        List<String> sharedWith = formId == null || sharesByForm == null
                ? Collections.emptyList()
                : sharesByForm.getOrDefault(formId, Collections.emptyList());
        m.put("sharedWith", sharedWith);
        boolean sharedToMe = false;
        if (!s(actor).isEmpty() && sharedWith != null) {
            for (String u : sharedWith) {
                if (actor.equalsIgnoreCase(s(u))) {
                    sharedToMe = true;
                    break;
                }
            }
        }
        m.put("sharedToMe", sharedToMe);
    }

    /** 列出某单分享用户（表不存在时返回空） */
    public List<String> listFormShareUsernames(Long formId) {
        if (formId == null || formId <= 0) return Collections.emptyList();
        try {
            List<OutThFormShare> rows = outThFormShareMapper.selectByFormId(formId);
            if (rows == null || rows.isEmpty()) return Collections.emptyList();
            List<String> out = new ArrayList<>();
            for (OutThFormShare row : rows) {
                String u = s(row.getSharedTo());
                if (!u.isEmpty()) out.add(u);
            }
            return out;
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    /** 全量覆盖分享名单；返回最新名单 */
    @Transactional(rollbackFor = Exception.class)
    public List<String> replaceFormShares(Long formId, List<String> usernames, String grantedBy) {
        if (formId == null || formId <= 0) {
            throw new IllegalArgumentException("单据不存在");
        }
        OutThForm form = outThFormMapper.selectById(formId);
        if (form == null) {
            throw new IllegalArgumentException("单据不存在");
        }
        String actor = s(grantedBy);
        LinkedHashSet<String> unique = new LinkedHashSet<>();
        if (usernames != null) {
            for (String raw : usernames) {
                String u = s(raw);
                if (u.isEmpty()) continue;
                if (u.equalsIgnoreCase(s(form.getCreatedBy()))) continue; // 创建人不必分享给自己
                unique.add(u);
            }
        }
        try {
            outThFormShareMapper.deleteByFormId(formId);
        } catch (Exception e) {
            throw new IllegalArgumentException("保存失败：请先执行表单分享表 SQL 补丁");
        }
        LocalDateTime now = LocalDateTime.now();
        for (String u : unique) {
            OutThFormShare row = new OutThFormShare();
            row.setFormId(formId);
            row.setSharedTo(u);
            row.setGrantedBy(actor);
            row.setCreatedAt(now);
            try {
                outThFormShareMapper.insert(row);
            } catch (Exception e) {
                throw new IllegalArgumentException("保存分享失败：" + e.getMessage());
            }
        }
        return new ArrayList<>(unique);
    }

    public boolean isFormSharedTo(Long formId, String username) {
        if (formId == null || formId <= 0 || s(username).isEmpty()) return false;
        try {
            return outThFormShareMapper.countByFormIdAndSharedTo(formId, s(username)) > 0;
        } catch (Exception e) {
            return false;
        }
    }

    private static int toInt(String v) {
        try { return Integer.parseInt(s(v)); } catch (Exception e) { return 0; }
    }

    private static String normalizeScope(String scope) {
        String v = s(scope).toLowerCase(java.util.Locale.ROOT);
        if (SCOPE_MINE.equals(v)) return SCOPE_MINE;
        if (SCOPE_TODO.equals(v)) return SCOPE_TODO;
        return SCOPE_ALL;
    }

    private static String s(Object v) {
        return v == null ? "" : String.valueOf(v).trim();
    }

    /** 明细行 → 料号列表（去重、非空、保序）。 */
    private static List<String> collectLineModels(List<OutThFormLine> lines) {
        if (lines == null || lines.isEmpty()) return new ArrayList<>();
        LinkedHashSet<String> set = new LinkedHashSet<>();
        for (OutThFormLine line : lines) {
            String model = line == null ? "" : s(line.getModel());
            if (!model.isEmpty()) set.add(model);
        }
        return new ArrayList<>(set);
    }
}
