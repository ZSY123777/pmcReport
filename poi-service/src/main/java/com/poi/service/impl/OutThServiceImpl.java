package com.poi.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.poi.entity.OutThBlockedModel;
import com.poi.entity.OutThFormLine;
import com.poi.entity.OutThCustomsModel;
import com.poi.entity.OutThWarehouseLocation;
import com.poi.entity.OutThDetail;
import com.poi.entity.OutThFileRecord;
import com.poi.entity.OutThForm;
import com.poi.entity.OutThPageAdmin;
import com.poi.entity.OutThRemark;
import com.poi.entity.OutThStatusChangeLog;
import com.poi.entity.OutThTodo;
import com.poi.entity.FileVaultUser;
import com.poi.mapper.FileVaultUserMapper;
import com.poi.mapper.OutThBlockedModelMapper;
import com.poi.mapper.OutThCustomsModelMapper;
import com.poi.mapper.OutThWarehouseLocationMapper;
import com.poi.mapper.OutThDetailMapper;
import com.poi.mapper.OutThFormLineMapper;
import com.poi.mapper.OutThFormMapper;
import com.poi.mapper.OutThFileRecordMapper;
import com.poi.mapper.OutThPageAdminMapper;
import com.poi.mapper.OutThRemarkMapper;
import com.poi.mapper.OutThStatusChangeLogMapper;
import com.poi.mapper.OutThTodoMapper;
import com.poi.outth.OutThFormFields;
import com.poi.outth.OutThOpChangeDiff;
import com.poi.outth.OutThRolePermissionService;
import com.poi.outth.OutThUnifiedFields;
import com.poi.service.OutThService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class OutThServiceImpl implements OutThService {
    private static final String DEFAULT_STATUS = "待办";
    private static final String SCOPE_MINE = "mine";
    private static final Set<String> ALLOWED_STATUSES = Set.of("待办", "已外发", "结案");
    private static final String ROLE_PMC = "pmc";
    private static final String ROLE_MATERIAL_ADMIN = "material_admin";
    private static final String ROLE_SUPER_ADMIN = "super_admin";
    private static final String ROLE_VIEWER = "viewer";

    @Autowired
    private OutThDetailMapper outThDetailMapper;
    @Autowired
    private OutThTodoMapper outThTodoMapper;
    @Autowired
    private OutThRemarkMapper outThRemarkMapper;
    @Autowired
    private OutThStatusChangeLogMapper outThStatusChangeLogMapper;
    @Autowired
    private OutThPageAdminMapper outThPageAdminMapper;
    @Autowired
    private OutThBlockedModelMapper outThBlockedModelMapper;
    @Autowired
    private OutThCustomsModelMapper outThCustomsModelMapper;
    @Autowired
    private OutThWarehouseLocationMapper outThWarehouseLocationMapper;
    @Autowired
    private OutThFileRecordMapper outThFileRecordMapper;
    @Autowired
    private FileVaultUserMapper fileVaultUserMapper;
    @Autowired
    private OutThFormOperations outThFormOperations;
    @Autowired
    private OutThFormLineMapper outThFormLineMapper;
    @Autowired
    private OutThFormMapper outThFormMapper;
    @Autowired
    private com.poi.mapper.OutThFormStatusLogMapper outThFormStatusLogMapper;
    @Autowired
    private com.poi.mtrpart.MtrPartQueryService mtrPartQueryService;
    @Autowired
    private OutThRolePermissionService rolePermissionService;

    @Override
    public Map<String, Object> listByMonthRange(String startMonth, String endMonth, String tabName, String scope, String username) {
        String[] normalized = normalizeRange(startMonth, endMonth);
        boolean mineOnly = SCOPE_MINE.equalsIgnoreCase(s(scope));
        String actor = s(username);
        List<OutThDetail> detailEntities = outThDetailMapper.selectAll();
        detailEntities = filterDetailByOutSendMonth(detailEntities, normalized[0], normalized[1]);
        if (mineOnly) {
            detailEntities = detailEntities.stream().filter(r -> actor.equalsIgnoreCase(s(r.getCreatedBy()))).collect(Collectors.toList());
        }
        detailEntities.sort(Comparator.comparing(OutThServiceImpl::sortDateValueFromDetail).reversed());
        Map<Long, Long> todoMarkMap = loadTodoMarkMap();
        Set<String> customsModels = loadCustomsModelKeySet();
        List<Map<String, Object>> detailList = new ArrayList<>();
        for (OutThDetail row : detailEntities) {
            applyCustomsInfoFromRegistry(row, customsModels);
            Map<String, Object> m = OutThUnifiedFields.toRowMap(row, normalizeStatus(row.getStatus()));
            Long todoId = row.getId() == null ? null : todoMarkMap.get(row.getId());
            m.put("inTodo", todoId != null);
            if (todoId != null) {
                m.put("todoId", todoId);
            }
            detailList.add(m);
        }
        // 待办为列表标记；todoList 保留兼容导出（与 inTodo 标记一致）
        boolean canAccessTodo = canAccessTodo(actor);
        List<Map<String, Object>> todoList = new ArrayList<>();
        if (canAccessTodo) {
            for (Map<String, Object> m : detailList) {
                if (Boolean.TRUE.equals(m.get("inTodo"))) {
                    todoList.add(new LinkedHashMap<>(m));
                }
            }
        }
        OutThRemark remark = outThRemarkMapper.selectLatest(s(tabName), normalized[0], normalized[1]);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("detailList", detailList);
        out.put("todoList", todoList);
        out.put("canAccessTodo", canAccessTodo);
        out.put("remark", remark == null ? "" : s(remark.getRemark()));
        out.put("startMonth", normalized[0]);
        out.put("endMonth", normalized[1]);
        out.put("scope", mineOnly ? SCOPE_MINE : "all");
        return out;
    }

    @Override
    public List<String> listAvailableMonths() {
        LinkedHashSet<String> months = new LinkedHashSet<>();
        List<String> detailMonths = outThDetailMapper.selectDistinctMonthKeys();
        if (detailMonths != null) {
            for (String m : detailMonths) {
                String n = normalizeMonth(m);
                if (!n.isEmpty()) months.add(n);
            }
        }
        List<String> todoMonths = outThTodoMapper.selectDistinctMonthKeys();
        if (todoMonths != null) {
            for (String m : todoMonths) {
                String n = normalizeMonth(m);
                if (!n.isEmpty()) months.add(n);
            }
        }
        List<String> formMonths = outThFormOperations.listFormMonths();
        if (formMonths != null) {
            for (String m : formMonths) {
                String n = normalizeMonth(m);
                if (!n.isEmpty()) months.add(n);
            }
        }
        List<String> out = new ArrayList<>(months);
        out.sort(Comparator.naturalOrder());
        return out;
    }

    @Override
    public Map<String, Object> statusStats(String username) {
        String actor = s(username);
        Map<String, Object> result = new LinkedHashMap<>();
        // 顶栏只统计表单头；PMC 仅看自己创建的表单
        Map<String, Object> formCounts = isPmcOnly(actor)
                ? outThFormOperations.aggregateFormStatusCountsByCreator(actor)
                : outThFormOperations.aggregateFormStatusCounts();
        result.put("form", formCounts);
        result.put("detail", formCounts);
        int todoMarked = canAccessTodo(actor)
                ? outThFormOperations.countFormTodoMarked()
                : 0;
        result.put("todoMarked", todoMarked);
        return result;
    }

    @Override
    public Map<String, Object> homeBoard(String username) {
        String actor = s(username);
        Map<String, Object> result = new LinkedHashMap<>();
        boolean allForms = canViewAllHomeBoard(actor);
        Map<String, Object> formCounts;
        try {
            formCounts = allForms
                    ? aggregateStatusCounts(outThFormMapper.countGroupByStatus())
                    : aggregateStatusCounts(outThFormMapper.countGroupByStatusForCreator(actor));
        } catch (Exception e) {
            formCounts = emptyStatusCounts();
        }
        result.put("form", formCounts);
        result.put("scope", allForms ? "all" : "mine");
        result.put("delay", buildShipDelayStats(allForms ? null : actor));
        return result;
    }

    /** 超级管理员 / 物料管理员：首页看板看全部表单 */
    private boolean canViewAllHomeBoard(String username) {
        String actor = s(username);
        if (actor.isEmpty()) return false;
        if (isSuperAdmin(actor)) return true;
        return ROLE_MATERIAL_ADMIN.equals(getOutThRoleCode(actor));
    }

    /**
     * 表单延期统计（按表单数量，出苏州取首条物料）：
     * - createdBy == null：全部单据（超管/物料管理员）
     * - 否则：仅该创建人
     * - 已外发：出苏州 → 首次「已外发」
     * - 仍待办（未外发/未结案）：出苏州 → 今天（延期中）
     */
    private Map<String, Object> buildShipDelayStats(String createdByOrNull) {
        Map<String, Object> delay = new LinkedHashMap<>();
        int[] buckets = new int[4]; // 0-5 / 6-10 / 11-15 / 15+
        List<String> bucketLabels = List.of("0–5天", "6–10天", "11–15天", "15天以上");
        long sum = 0;
        int sample = 0;
        int ongoingCount = 0;
        LocalDate today = LocalDate.now();
        try {
            List<Map<String, Object>> rows = (createdByOrNull == null || createdByOrNull.isEmpty())
                    ? outThFormStatusLogMapper.selectAllShipDelayRows()
                    : outThFormStatusLogMapper.selectCreatorShipDelayRows(createdByOrNull);
            if (rows != null) {
                for (Map<String, Object> row : rows) {
                    if (row == null) continue;
                    LocalDate suzhou = parseFlexibleLocalDate(row.get("suzhouDate"));
                    if (suzhou == null) suzhou = parseFlexibleLocalDate(row.get("SUZHOUDATE"));
                    if (suzhou == null) continue;

                    LocalDate shipped = toLocalDate(row.get("shippedAt"));
                    if (shipped == null) shipped = toLocalDate(row.get("SHIPPEDAT"));
                    String formStatus = s(row.get("formStatus"));
                    if (formStatus.isEmpty()) formStatus = s(row.get("FORMSTATUS"));
                    formStatus = normalizeStatus(formStatus);

                    LocalDate end;
                    boolean ongoing = false;
                    if (shipped != null) {
                        end = shipped;
                    } else if ("待办".equals(formStatus) || formStatus.isEmpty()) {
                        end = today;
                        ongoing = true;
                    } else {
                        continue;
                    }

                    long days = java.time.temporal.ChronoUnit.DAYS.between(suzhou, end);
                    if (days < 0) days = 0;
                    sum += days;
                    sample++;
                    if (ongoing) ongoingCount++;
                    if (days <= 5) buckets[0]++;
                    else if (days <= 10) buckets[1]++;
                    else if (days <= 15) buckets[2]++;
                    else buckets[3]++;
                }
            }
        } catch (Exception ignore) {
            /* 表未就绪或无数据时返回空统计 */
        }
        List<Map<String, Object>> bucketList = new ArrayList<>();
        for (int i = 0; i < bucketLabels.size(); i++) {
            Map<String, Object> b = new LinkedHashMap<>();
            b.put("label", bucketLabels.get(i));
            b.put("count", buckets[i]);
            bucketList.add(b);
        }
        delay.put("buckets", bucketList);
        delay.put("sampleCount", sample);
        delay.put("ongoingCount", ongoingCount);
        delay.put("averageDays", sample == 0 ? null : Math.round(sum * 10.0 / sample) / 10.0);
        return delay;
    }

    private static LocalDate toLocalDate(Object v) {
        if (v == null) return null;
        if (v instanceof LocalDateTime) return ((LocalDateTime) v).toLocalDate();
        if (v instanceof LocalDate) return (LocalDate) v;
        if (v instanceof java.sql.Timestamp) return ((java.sql.Timestamp) v).toLocalDateTime().toLocalDate();
        if (v instanceof java.sql.Date) return ((java.sql.Date) v).toLocalDate();
        if (v instanceof java.util.Date) {
            return ((java.util.Date) v).toInstant().atZone(java.time.ZoneId.systemDefault()).toLocalDate();
        }
        return parseFlexibleLocalDate(v);
    }

    private static LocalDate parseFlexibleLocalDate(Object raw) {
        String t = s(raw).replace('／', '/').replace('∕', '/').replace('-', '/').replace('.', '/');
        t = t.replaceAll("[Tt\\s]+\\d{1,2}:\\d{2}(:\\d{2})?.*$", "").trim();
        if (t.isEmpty()) return null;
        String[] p = t.replace("年", "/").replace("月", "/").replace("日", "").split("/");
        if (p.length < 3) return null;
        try {
            int y = Integer.parseInt(p[0].trim());
            int m = Integer.parseInt(p[1].trim());
            int d = Integer.parseInt(p[2].trim());
            return LocalDate.of(y, m, d);
        } catch (Exception e) {
            return null;
        }
    }

    private Map<Long, Long> loadTodoMarkMap() {
        Map<Long, Long> map = new LinkedHashMap<>();
        List<Map<String, Object>> marks = outThTodoMapper.selectTodoMarks();
        if (marks == null) {
            return map;
        }
        for (Map<String, Object> row : marks) {
            if (row == null) continue;
            Object sd = row.get("sourceDetailId");
            if (sd == null) sd = row.get("SOURCEDETAILID");
            Object tid = row.get("todoId");
            if (tid == null) tid = row.get("TODOID");
            if (sd instanceof Number && tid instanceof Number) {
                map.put(((Number) sd).longValue(), ((Number) tid).longValue());
            }
        }
        return map;
    }

    private static Map<String, Object> emptyStatusCounts() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("total", 0);
        m.put("待办", 0);
        m.put("已外发", 0);
        m.put("结案", 0);
        return m;
    }

    private Map<String, Object> aggregateStatusCounts(List<Map<String, Object>> rows) {
        Map<String, Object> out = emptyStatusCounts();
        int total = 0;
        if (rows != null) {
            for (Map<String, Object> row : rows) {
                if (row == null) continue;
                Object nameObj = row.get("statusName");
                if (nameObj == null) nameObj = row.get("STATUSNAME");
                Object cntObj = row.get("cnt");
                if (cntObj == null) cntObj = row.get("CNT");
                String st = normalizeStatus(nameObj == null ? "" : String.valueOf(nameObj));
                int cnt = 0;
                if (cntObj instanceof Number) {
                    cnt = ((Number) cntObj).intValue();
                } else if (cntObj != null) {
                    try {
                        cnt = Integer.parseInt(String.valueOf(cntObj).trim());
                    } catch (Exception ignore) {
                        cnt = 0;
                    }
                }
                total += cnt;
                Object prev = out.get(st);
                int base = prev instanceof Number ? ((Number) prev).intValue() : 0;
                if (out.containsKey(st)) {
                    out.put(st, base + cnt);
                }
            }
        }
        out.put("total", total);
        return out;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> saveRemark(String tabName, String startMonth, String endMonth, String remark) {
        String[] normalized = normalizeRange(startMonth, endMonth);
        OutThRemark entity = new OutThRemark();
        entity.setTabName(s(tabName));
        entity.setStartMonth(normalized[0]);
        entity.setEndMonth(normalized[1]);
        entity.setRemark(s(remark));
        entity.setCreatedAt(LocalDateTime.now());
        entity.setUpdatedAt(LocalDateTime.now());
        outThRemarkMapper.insert(entity);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", entity.getId());
        out.put("tabName", entity.getTabName());
        return out;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> saveFillData(String tabName, String startMonth, String endMonth, List<Map<String, Object>> rows, String username) {
        if (!"todo".equalsIgnoreCase(s(tabName))) {
            throw new IllegalArgumentException("已禁用列表整月覆盖录入；请用「新增物料」逐条添加（保存后自动生成单号）");
        }
        String[] normalized = normalizeRange(startMonth, endMonth);
        String monthStart = coveringMonth(normalized[0]);
        String monthEnd = coveringMonth(normalized[1]);
        String actor = s(username);
        int saved = 0;
        requireTodoAccess(actor);
        outThTodoMapper.deleteByMonthRange(monthStart, monthEnd);
        for (Map<String, Object> row : rows) {
            OutThTodo e = new OutThTodo();
            populateTodoFromRow(e, row, monthStart);
            applyCustomsInfoFromRegistry(e, loadCustomsModelKeySet());
            e.setStatus(DEFAULT_STATUS);
            stampCreate(e, actor);
            outThTodoMapper.insert(e);
            saved++;
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("savedCount", saved);
        out.put("tabName", tabName);
        return out;
    }

    @Override
    public byte[] exportCsv(String tabName, List<Map<String, Object>> detailList, List<Map<String, Object>> todoList) {
        List<Map<String, Object>> rows = "todo".equalsIgnoreCase(s(tabName)) ? todoList : detailList;
        StringBuilder sb = new StringBuilder();
        appendCsvLine(sb, OutThUnifiedFields.CSV_HEADERS);
        for (Map<String, Object> row : rows) {
            appendCsvLine(sb, OutThUnifiedFields.toCsvCells(row));
        }
        return ("\uFEFF" + sb).getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public byte[] exportAllXlsx(String startMonth, String endMonth, String username,
                                List<String> sheets, List<String> formNos) throws Exception {
        String actor = s(username);
        if (actor.isEmpty()) throw new IllegalArgumentException("未登录");
        requireExport(actor);
        // PMC 仅导出自己创建的单据/物料，与台账可见范围一致；查看角色不可导出
        String exportScope = isPmcOnly(actor) ? SCOPE_MINE : "all";
        Set<String> sheetSet = parseExportSheets(sheets);
        Set<String> customsModels = loadCustomsModelKeySet();
        Set<String> formNoSet = parseExportFormNos(formNos);

        List<Map<String, Object>> formList = null;
        List<Map<String, Object>> materialList = null;
        List<Map<String, Object>> blocked = null;
        List<Map<String, Object>> customs = null;
        List<Map<String, Object>> warehouses = null;

        if (sheetSet.contains("form") || sheetSet.contains("formClosed")) {
            Map<String, Object> formsData = outThFormOperations.listForms(startMonth, endMonth, exportScope, actor, customsModels);
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> rows = (List<Map<String, Object>>) formsData.getOrDefault("formList", List.of());
            formList = rows;
        }
            if (sheetSet.contains("material") || sheetSet.contains("materialClosed")) {
                Map<String, Object> ledger = listLedgerReadonly(startMonth, endMonth, exportScope, actor);
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> rows = (List<Map<String, Object>>) ledger.getOrDefault("detailList", List.of());
                materialList = rows;
            }
        if (sheetSet.contains("blocked")) {
            blocked = listBlockedModels(actor);
        }
        if (sheetSet.contains("customs")) {
            customs = listCustomsModels(actor);
        }
        if (sheetSet.contains("warehouse")) {
            warehouses = listWarehouseLocations(actor);
        }
        if (!formNoSet.isEmpty()) {
            formList = filterExportRowsByFormNos(formList, formNoSet);
            materialList = filterExportRowsByFormNos(materialList, formNoSet);
        }

        try (org.apache.poi.xssf.usermodel.XSSFWorkbook wb = new org.apache.poi.xssf.usermodel.XSSFWorkbook();
             java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream()) {
            // 与页面「表单」列对齐
            List<String> formHeaders = List.of(
                    "单号", "状态", "紧急程度", "待办", "出苏州日期", "到泰国厂区日期",
                    "报关资料", "明细行数", "最近状态变更", "备注", "创建人", "创建时间");
            List<String> formProps = List.of(
                    "formNo", "status", "urgencyLevel", "inTodo", "actualSuzhouDate", "arriveThailandDate",
                    "customsSummary", "lineCount", "lastStatusAt", "remark", "createdBy", "createdAt");
            if (sheetSet.contains("form")) {
                List<Map<String, Object>> active = filterFormsByClosed(formList, false);
                writeSheet(wb, "表单", formHeaders, active, formProps);
            }
            if (sheetSet.contains("formClosed")) {
                List<Map<String, Object>> closed = filterFormsByClosed(formList, true);
                writeSheet(wb, "已完结表单", formHeaders, closed, formProps);
            }
            // 与页面「物料列表」列对齐（出苏州/到厂按行，来自台账 overlay；含仓位=SAP库存地点）
            List<String> materialHeaders = List.of(
                    "单号", "有无表单", "状态", "紧急程度", "仓位",
                    "出苏州日期", "到泰国厂区日期",
                    "运单号",
                    "报关资料", "项目", "项目号", "PO&样品", "料号", "版本", "描述",
                    "箱数", "数量（PC）", "接收人", "PMC", "外发人员", "备注", "类型", "季度",
                    "OA号", "结案流程同步通知MC", "产品组", "创建人");
            List<String> materialProps = List.of(
                    "formNo", "formBound", "status", "urgencyLevel", "warehouseLocation",
                    "actualSuzhouDate", "arriveThailandDate",
                    "waybillNo",
                    "customsInfo", "project", "projectNo", "poSample", "model", "version", "description",
                    "boxCount", "quantityPc", "receiver", "pmc", "outsourceStaff", "remark", "typeName", "quarter",
                    "oaNo", "mcSyncNotice", "productGroup", "createdBy");
            if (sheetSet.contains("material")) {
                List<Map<String, Object>> rows = sortMaterialExportRows(filterMaterialsByClosed(materialList, false));
                writeSheet(wb, "物料列表", materialHeaders, rows, materialProps);
            }
            if (sheetSet.contains("materialClosed")) {
                List<Map<String, Object>> rows = sortMaterialExportRows(filterMaterialsByClosed(materialList, true));
                writeSheet(wb, "已完结物料列表", materialHeaders, rows, materialProps);
            }
            if (sheetSet.contains("blocked")) {
                writeSheet(wb, "暂时无法出口",
                        List.of("料号", "备注", "创建人", "创建时间"),
                        blocked,
                        List.of("model", "remark", "createdBy", "createdAt"));
            }
            if (sheetSet.contains("customs")) {
                writeSheet(wb, "报关资料",
                        List.of("料号", "品名", "确认状态", "创建人", "创建时间"),
                        customs,
                        List.of("model", "productName", "confirmStatus", "createdBy", "createdAt"));
            }
            if (sheetSet.contains("warehouse")) {
                writeSheet(wb, "仓位",
                        List.of("工厂", "SAP库存地点", "仓库名称", "仓库状态", "创建人", "创建时间"),
                        sortWarehouseExportRows(warehouses),
                        List.of("factoryCode", "sapLocation", "warehouseName", "warehouseStatus", "createdBy", "createdAt"));
            }
            if (wb.getNumberOfSheets() == 0) {
                throw new IllegalArgumentException("请至少选择一个有效的工作表");
            }
            wb.write(bos);
            return bos.toByteArray();
        }
    }

    private static final List<String> DEFAULT_EXPORT_SHEETS = List.of(
            "form", "formClosed", "material", "materialClosed", "blocked", "customs", "warehouse");

    private static final Set<String> EXPORT_DATE_PROPS = Set.of("actualSuzhouDate", "arriveThailandDate");
    private static final Set<String> EXPORT_DATETIME_PROPS = Set.of("createdAt", "updatedAt", "lastStatusAt", "uploadedAt");

    private static List<Map<String, Object>> sortWarehouseExportRows(List<Map<String, Object>> rows) {
        if (rows == null || rows.isEmpty()) return List.of();
        List<Map<String, Object>> out = new ArrayList<>(rows);
        out.sort((a, b) -> {
            String sa = s(a == null ? null : a.get("sapLocation"));
            String sb = s(b == null ? null : b.get("sapLocation"));
            int c = sa.compareToIgnoreCase(sb);
            if (c != 0) return c;
            String fa = s(a == null ? null : a.get("factoryCode"));
            String fb = s(b == null ? null : b.get("factoryCode"));
            return fa.compareToIgnoreCase(fb);
        });
        return out;
    }

    private static List<Map<String, Object>> sortMaterialExportRows(List<Map<String, Object>> rows) {
        if (rows == null || rows.isEmpty()) return List.of();
        List<Map<String, Object>> out = new ArrayList<>(rows);
        out.sort((a, b) -> {
            String da = s(a == null ? null : a.get("actualSuzhouDate"));
            String db = s(b == null ? null : b.get("actualSuzhouDate"));
            int c = db.compareTo(da);
            if (c != 0) return c;
            String fa = s(a == null ? null : a.get("formNo"));
            String fb = s(b == null ? null : b.get("formNo"));
            c = fb.compareTo(fa);
            if (c != 0) return c;
            int la = toIntSafe(a == null ? null : a.get("lineNo"));
            int lb = toIntSafe(b == null ? null : b.get("lineNo"));
            return Integer.compare(la, lb);
        });
        return out;
    }

    private static int toIntSafe(Object v) {
        if (v instanceof Number) return ((Number) v).intValue();
        try {
            return Integer.parseInt(s(v));
        } catch (Exception e) {
            return 0;
        }
    }

    private static Set<String> parseExportFormNos(List<String> formNos) {
        LinkedHashSet<String> set = new LinkedHashSet<>();
        if (formNos == null || formNos.isEmpty()) return set;
        for (String raw : formNos) {
            String value = s(raw);
            if (!value.isEmpty()) set.add(value);
        }
        return set;
    }

    private static List<Map<String, Object>> filterExportRowsByFormNos(List<Map<String, Object>> rows, Set<String> formNoSet) {
        if (rows == null || rows.isEmpty() || formNoSet == null || formNoSet.isEmpty()) return rows;
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            if (row == null) continue;
            String formNo = s(row.get("formNo"));
            if (formNoSet.contains(formNo)) out.add(row);
        }
        return out;
    }

    private static List<Map<String, Object>> filterFormsByClosed(List<Map<String, Object>> rows, boolean closedOnly) {
        if (rows == null || rows.isEmpty()) return List.of();
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            String st = OutThFormFields.normalizeFormStatus(row == null ? null : String.valueOf(row.getOrDefault("status", "")));
            boolean isClosed = "结案".equals(st);
            if (closedOnly == isClosed) out.add(row);
        }
        return out;
    }

    /** 已完结物料：有表单且状态为结案；物料列表：其余（含无表单） */
    private static List<Map<String, Object>> filterMaterialsByClosed(List<Map<String, Object>> rows, boolean closedOnly) {
        if (rows == null || rows.isEmpty()) return List.of();
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            if (row == null) continue;
            boolean unbound = Boolean.FALSE.equals(row.get("hasForm"))
                    || "无表单".equals(s(row.get("formBound")))
                    || (row.get("formId") == null && s(row.get("formNo")).isEmpty());
            String st = OutThFormFields.normalizeFormStatus(String.valueOf(row.getOrDefault("status", "")));
            boolean isClosed = !unbound && "结案".equals(st);
            if (closedOnly == isClosed) out.add(row);
        }
        return out;
    }

    private static Set<String> parseExportSheets(List<String> sheets) {
        if (sheets == null || sheets.isEmpty()) {
            return new LinkedHashSet<>(DEFAULT_EXPORT_SHEETS);
        }
        LinkedHashSet<String> set = new LinkedHashSet<>();
        for (String raw : sheets) {
            String key = normalizeExportSheetKey(raw);
            if (key != null) set.add(key);
        }
        if (set.isEmpty()) return new LinkedHashSet<>(DEFAULT_EXPORT_SHEETS);
        return set;
    }

    private static String normalizeExportSheetKey(String raw) {
        String s = s(raw).toLowerCase(java.util.Locale.ROOT);
        if (s.isEmpty()) return null;
        if ("form".equals(s) || "forms".equals(s)) return "form";
        if ("formclosed".equals(s) || "form_closed".equals(s) || "closed".equals(s) || "closedform".equals(s)) return "formClosed";
        if ("materialclosed".equals(s) || "material_closed".equals(s) || "closedmaterial".equals(s) || "detailclosed".equals(s)) return "materialClosed";
        if ("material".equals(s) || "detail".equals(s) || "ledger".equals(s)) return "material";
        if ("blocked".equals(s)) return "blocked";
        if ("customs".equals(s)) return "customs";
        if ("warehouse".equals(s) || "warehouses".equals(s) || "warehouselocation".equals(s)
                || "warehouse_location".equals(s)) return "warehouse";
        return null;
    }

    private static String formatExportCell(String prop, Object v) {
        if (v instanceof Boolean) return Boolean.TRUE.equals(v) ? "是" : "否";
        String text = v == null ? "" : String.valueOf(v).trim();
        if (text.isEmpty()) return "";
        if (EXPORT_DATE_PROPS.contains(prop)) {
            return formatExportDate(text);
        }
        if (EXPORT_DATETIME_PROPS.contains(prop)) {
            return formatExportDateTime(text);
        }
        if ("urgencyLevel".equals(prop)) {
            String u = OutThUnifiedFields.normalizeUrgency(text);
            return u.isEmpty() ? "一般" : u;
        }
        if ("status".equals(prop)) {
            return OutThFormFields.normalizeFormStatus(text);
        }
        if ("customsInfo".equals(prop)) {
            return OutThUnifiedFields.normalizeCustoms(text);
        }
        return text;
    }

    /** 导出日期统一 YYYY/MM/DD */
    private static String formatExportDate(String raw) {
        String t = s(raw).replace('／', '/').replace('∕', '/').replace('-', '/').replace('.', '/');
        t = t.replaceAll("[Tt\\s]+\\d{1,2}:\\d{2}(:\\d{2})?.*$", "").trim();
        String[] p = t.replace("年", "/").replace("月", "/").replace("日", "").split("/");
        if (p.length < 3) return s(raw);
        try {
            int y = Integer.parseInt(p[0].trim());
            int m = Integer.parseInt(p[1].trim());
            int d = Integer.parseInt(p[2].trim());
            if (y < 1900 || y > 2100 || m < 1 || m > 12 || d < 1 || d > 31) return s(raw);
            return String.format("%04d/%02d/%02d", y, m, d);
        } catch (Exception e) {
            return s(raw);
        }
    }

    private static String formatExportDateTime(String raw) {
        String t = s(raw);
        if (t.length() >= 10 && (t.charAt(4) == '-' || t.charAt(4) == '/')) {
            String date = formatExportDate(t.substring(0, 10));
            String rest = t.length() > 10 ? t.substring(10).trim() : "";
            if (rest.startsWith("T")) rest = rest.substring(1).trim();
            if (rest.length() >= 8) return date + " " + rest.substring(0, 8);
            if (!rest.isEmpty()) return date + " " + rest;
            return date;
        }
        return t;
    }

    /** 导出表头：淡绿底色 + 加粗居中 */
    private static org.apache.poi.ss.usermodel.CellStyle createExportHeaderStyle(org.apache.poi.ss.usermodel.Workbook wb) {
        org.apache.poi.ss.usermodel.CellStyle style = wb.createCellStyle();
        style.setFillPattern(org.apache.poi.ss.usermodel.FillPatternType.SOLID_FOREGROUND);
        style.setFillForegroundColor(org.apache.poi.ss.usermodel.IndexedColors.LIGHT_GREEN.getIndex());
        org.apache.poi.ss.usermodel.Font font = wb.createFont();
        font.setBold(true);
        style.setFont(font);
        style.setAlignment(org.apache.poi.ss.usermodel.HorizontalAlignment.CENTER);
        style.setVerticalAlignment(org.apache.poi.ss.usermodel.VerticalAlignment.CENTER);
        return style;
    }

    private static void writeSheet(org.apache.poi.ss.usermodel.Workbook wb, String sheetName,
                                   List<String> headers, List<Map<String, Object>> rows, List<String> props) {
        if (headers == null) headers = List.of();
        if (props == null) props = List.of();
        if (headers.size() != props.size()) {
            throw new IllegalArgumentException(
                    "导出工作表「" + sheetName + "」表头与字段数量不一致："
                            + headers.size() + " vs " + props.size());
        }
        org.apache.poi.ss.usermodel.Sheet sheet = wb.createSheet(sheetName);
        org.apache.poi.ss.usermodel.CellStyle headerStyle = createExportHeaderStyle(wb);
        org.apache.poi.ss.usermodel.Row head = sheet.createRow(0);
        int[] widthChars = new int[headers.size()];
        for (int i = 0; i < headers.size(); i++) {
            org.apache.poi.ss.usermodel.Cell cell = head.createCell(i);
            cell.setCellValue(headers.get(i));
            cell.setCellStyle(headerStyle);
            widthChars[i] = estimateExcelWidthChars(headers.get(i));
        }
        int r = 1;
        if (rows != null) {
            for (Map<String, Object> row : rows) {
                org.apache.poi.ss.usermodel.Row excelRow = sheet.createRow(r++);
                for (int c = 0; c < props.size(); c++) {
                    String prop = props.get(c);
                    Object v = row == null ? null : row.get(prop);
                    String text = formatExportCell(prop, v);
                    excelRow.createCell(c).setCellValue(text);
                    widthChars[c] = Math.max(widthChars[c], estimateExcelWidthChars(text));
                }
            }
        }
        for (int i = 0; i < headers.size(); i++) {
            int min = minExportWidthChars(props.get(i), headers.get(i));
            int max = maxExportWidthChars(props.get(i), headers.get(i));
            int chars = Math.max(min, Math.min(max, widthChars[i] + 2));
            sheet.setColumnWidth(i, Math.min(255 * 256, chars * 256));
        }
    }

    private static int estimateExcelWidthChars(String text) {
        String s = text == null ? "" : text.trim();
        if (s.isEmpty()) return 8;
        int width = 0;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            width += ch <= 0x00ff ? 1 : 2;
        }
        return Math.min(80, width);
    }

    private static int minExportWidthChars(String prop, String header) {
        if (Set.of("actualSuzhouDate", "arriveThailandDate", "createdAt", "updatedAt", "lastStatusAt", "uploadedAt").contains(prop)) return 14;
        if (Set.of("status", "urgencyLevel", "customsInfo", "customsSummary", "inTodo").contains(prop)) return 10;
        if (Set.of("formNo", "model", "projectNo", "oaNo").contains(prop)) return 14;
        return Math.max(10, estimateExcelWidthChars(header));
    }

    private static int maxExportWidthChars(String prop, String header) {
        if (Set.of("description", "remark", "productName", "mcSyncNotice").contains(prop)) return 40;
        if (Set.of("model", "project", "projectNo", "productGroup", "poSample").contains(prop)) return 24;
        if (Set.of("formNo", "waybillNo", "oaNo").contains(prop)) return 20;
        if (Set.of("actualSuzhouDate", "arriveThailandDate", "createdAt", "updatedAt", "lastStatusAt", "uploadedAt").contains(prop)) return 22;
        return Math.max(16, estimateExcelWidthChars(header) + 10);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deleteByMonthRange(String tabName, String startMonth, String endMonth, String username) {
        String[] n = normalizeRange(startMonth, endMonth);
        String monthStart = coveringMonth(n[0]);
        String monthEnd = coveringMonth(n[1]);
        if ("todo".equalsIgnoreCase(s(tabName))) {
            requireTodoAccess(username);
            return outThTodoMapper.deleteByMonthRange(monthStart, monthEnd);
        }
        return outThDetailMapper.deleteByMonthRange(monthStart, monthEnd);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> createDetail(Map<String, Object> row, String fallbackMonth, String username) {
        // 列表录入物料：只写 detail，随后由「新增物料」保存流程自动建单挂单号
        String actor = s(username);
        if (actor.isEmpty()) throw new IllegalArgumentException("未登录");
        requireMaterialCreate(actor);
        String fb = s(fallbackMonth).isEmpty() ? normalizeMonth(null) : normalizeMonth(fallbackMonth);
        OutThDetail e = new OutThDetail();
        populateDetailFromRow(e, row, fb);
        applyCustomsInfoFromRegistry(e, loadCustomsModelKeySet());
        e.setStatus(DEFAULT_STATUS);
        stampCreateDetail(e, actor);
        outThDetailMapper.insert(e);
        Map<String, Object> out = OutThUnifiedFields.toRowMap(e, normalizeStatus(e.getStatus()));
        out.put("hasForm", false);
        out.put("formBound", "无表单");
        out.put("formId", null);
        out.put("formNo", "");
        out.put("viaForm", false);
        String model = s(e.getModel());
        String snap = OutThOpChangeDiff.summarizeSnapshot(out, 10);
        String createDetail = "新增物料：料号 " + (model.isEmpty() ? ("#" + e.getId()) : model)
                + "（物料id=" + e.getId() + "）";
        if (!snap.isEmpty()) createDetail += "；" + snap;
        outThFormOperations.writeMaterialOpLog(null, "物料#" + e.getId(), "create", createDetail, null, actor);
        return out;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> updateDetail(Long id, Map<String, Object> row, String fallbackMonth, String username) {
        Long formId = resolveFormIdByLegacyDetail(id);
        if (formId != null) {
            // 已挂表单：PMC / 物料管理员均可改对应明细行（与编辑单据一致）
            requireFormEdit(username);
            return outThFormOperations.updateFormBoundDetailLine(
                    formId, id, row, fallbackMonth, username, loadCustomsModelKeySet());
        }
        // 无表单物料：仅 PMC / 超级管理员
        requireMaterialCreate(username);
        OutThDetail existing = outThDetailMapper.selectById(id);
        if (existing == null) {
            return null;
        }
        String keptStatus = normalizeStatus(existing.getStatus());
        String keptCreatedBy = existing.getCreatedBy();
        java.time.LocalDateTime keptCreatedAt = existing.getCreatedAt();
        Map<String, Object> beforeSnap = OutThUnifiedFields.toRowMap(existing, keptStatus);
        String fb = s(fallbackMonth).isEmpty() ? s(existing.getMonthKey()) : normalizeMonth(fallbackMonth);
        if (fb.isEmpty()) {
            fb = normalizeMonth(null);
        }
        populateDetailFromRow(existing, row, fb);
        applyCustomsInfoFromRegistry(existing, loadCustomsModelKeySet());
        // 状态只能走独立管理员变更接口
        existing.setStatus(keptStatus);
        preserveDetailAuditFields(existing, keptCreatedBy, keptCreatedAt);
        stampUpdateDetail(existing, username);
        outThDetailMapper.updateById(existing);
        Map<String, Object> afterSnap = OutThUnifiedFields.toRowMap(existing, keptStatus);
        List<String> changeBits = OutThOpChangeDiff.diffBusiness(beforeSnap, afterSnap);
        List<Map<String, Object>> changeItems = OutThOpChangeDiff.diffBusinessItems(beforeSnap, afterSnap);
        String model = s(existing.getModel());
        String scope = OutThOpChangeDiff.lineScope(model, null);
        changeItems = OutThOpChangeDiff.withScope(changeItems, scope, model);
        String summary = "修改物料：" + scope + "（物料id=" + id + "）";
        String logDetail = changeBits.isEmpty()
                ? summary + "（无字段变化）"
                : OutThOpChangeDiff.buildDetail(summary, OutThOpChangeDiff.prefixScope(scope, changeBits));
        outThFormOperations.writeMaterialOpLog(null, "物料#" + id, "update", logDetail, changeItems, username);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", existing.getId());
        out.put("pushedToTodo", false);
        out.put("viaForm", false);
        return out;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean deleteDetailById(Long id, String username) {
        requireDeleteOutTh(username);
        if (id == null) return false;
        if (resolveFormIdByLegacyDetail(id) != null) {
            return outThFormOperations.deleteFormBoundDetail(id, username);
        }
        OutThDetail existing = outThDetailMapper.selectById(id);
        if (existing == null) return false;
        String model = s(existing.getModel());
        boolean ok = outThDetailMapper.deleteById(id) > 0;
        if (ok) {
            outThFormOperations.writeMaterialOpLog(null, "物料#" + id, "delete",
                    "删除物料：料号 " + (model.isEmpty() ? ("#" + id) : model)
                            + "（物料id=" + id + "）",
                    null, username);
        }
        return ok;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> createTodo(Map<String, Object> row, String fallbackMonth, String username) {
        requireTodoAccess(username);
        String fb = s(fallbackMonth).isEmpty() ? normalizeMonth(null) : normalizeMonth(fallbackMonth);
        OutThTodo e = new OutThTodo();
        populateTodoFromRow(e, row, fb);
        applyCustomsInfoFromRegistry(e, loadCustomsModelKeySet());
        e.setStatus(DEFAULT_STATUS);
        stampCreate(e, username);
        outThTodoMapper.insert(e);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", e.getId());
        return out;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> updateTodo(Long id, Map<String, Object> row, String fallbackMonth, String username) {
        requireTodoAccess(username);
        OutThTodo existing = outThTodoMapper.selectById(id);
        if (existing == null) {
            return null;
        }
        String keptStatus = normalizeStatus(existing.getStatus());
        String fb = s(fallbackMonth).isEmpty() ? s(existing.getMonthKey()) : normalizeMonth(fallbackMonth);
        if (fb.isEmpty()) {
            fb = normalizeMonth(null);
        }
        populateTodoFromRow(existing, row, fb);
        applyCustomsInfoFromRegistry(existing, loadCustomsModelKeySet());
        existing.setStatus(keptStatus);
        stampUpdate(existing, username);
        outThTodoMapper.updateById(existing);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", existing.getId());
        return out;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean deleteTodoById(Long id, String username) {
        requireTodoAccess(username);
        return id != null && outThTodoMapper.deleteById(id) > 0;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> changeStatus(String tabName, Long recordId, String toStatus, String reason, String arriveThailandDate, String username) {
        String actor = s(username);
        if (actor.isEmpty()) {
            throw new IllegalArgumentException("未登录，无法变更状态");
        }
        if (recordId == null || recordId <= 0) {
            throw new IllegalArgumentException("记录 ID 无效");
        }
        // 状态变更：由角色权限矩阵 changeStatus 控制
        if (!canManageOutTh(actor)) {
            throw new IllegalArgumentException("无权变更状态");
        }
        String rawTarget = s(toStatus);
        if (!ALLOWED_STATUSES.contains(rawTarget)) {
            throw new IllegalArgumentException("目标状态不合法，可选：待办 / 已外发 / 结案");
        }
        String next = rawTarget;
        String why = s(reason);
        if (why.length() > 500) {
            throw new IllegalArgumentException("变更原因不能超过 500 字");
        }

        OutThDetail detail;
        if ("todo".equalsIgnoreCase(s(tabName))) {
            OutThTodo todoRow = outThTodoMapper.selectById(recordId);
            if (todoRow == null || todoRow.getSourceDetailId() == null) {
                throw new IllegalArgumentException("待办记录不存在或未关联列表");
            }
            detail = outThDetailMapper.selectById(todoRow.getSourceDetailId());
        } else {
            detail = outThDetailMapper.selectById(recordId);
        }
        if (detail == null) {
            throw new IllegalArgumentException("外发单记录不存在");
        }
        String from = normalizeStatus(detail.getStatus());
        if (from.equals(next)) {
            throw new IllegalArgumentException("目标状态与当前状态相同，无需变更");
        }
        validateStatusStep(from, next);

        if ("已外发".equals(next) || "结案".equals(next)) {
            Set<String> customsKeys = loadCustomsModelKeySet();
            if (!OutThUnifiedFields.matchesCustomsModel(detail.getModel(), customsKeys)) {
                String model = s(detail.getModel());
                throw new IllegalArgumentException("报关资料为「无」，无法改为" + next
                        + "。请先在「报关资料」维护料号" + (model.isEmpty() ? "" : ("：" + model)));
            }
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
            detail.setArriveThailandDate(arrive);
        }

        detail.setStatus(next);
        stampUpdateDetail(detail, actor);
        outThDetailMapper.updateById(detail);

        OutThTodo linkedTodo = outThTodoMapper.selectBySourceDetailId(detail.getId());
        if (linkedTodo != null) {
            linkedTodo.setStatus(next);
            if ("结案".equals(next)) {
                linkedTodo.setArriveThailandDate(detail.getArriveThailandDate());
            }
            stampUpdate(linkedTodo, actor);
            outThTodoMapper.updateById(linkedTodo);
        }

        String tab = "detail";
        Long logRecordId = detail.getId();
        OutThStatusChangeLog logRow = new OutThStatusChangeLog();
        logRow.setTabName(tab);
        logRow.setRecordId(logRecordId);
        logRow.setFromStatus(from);
        logRow.setToStatus(next);
        logRow.setReason(why);
        logRow.setUsername(actor);
        logRow.setCreatedAt(LocalDateTime.now());
        outThStatusChangeLogMapper.insert(logRow);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", logRow.getId());
        out.put("tabName", tab);
        out.put("recordId", logRecordId);
        out.put("fromStatus", from);
        out.put("toStatus", next);
        out.put("reason", why);
        out.put("username", actor);
        out.put("arriveThailandDate", s(detail.getArriveThailandDate()));
        out.put("createdAt", OutThUnifiedFields.formatDateTime(logRow.getCreatedAt()));
        return out;
    }

    @Override
    public List<Map<String, Object>> listStatusChangeLogs(String tabName, Long recordId) {
        if (recordId == null || recordId <= 0) {
            return List.of();
        }
        String tab = "todo".equalsIgnoreCase(s(tabName)) ? "todo" : "detail";
        List<OutThStatusChangeLog> rows = outThStatusChangeLogMapper.selectByRecord(tab, recordId);
        List<Map<String, Object>> out = new ArrayList<>();
        for (OutThStatusChangeLog row : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", row.getId());
            m.put("tabName", s(row.getTabName()));
            m.put("recordId", row.getRecordId());
            m.put("fromStatus", normalizeStatus(row.getFromStatus()));
            m.put("toStatus", normalizeStatus(row.getToStatus()));
            m.put("reason", s(row.getReason()));
            m.put("username", s(row.getUsername()));
            m.put("createdAt", OutThUnifiedFields.formatDateTime(row.getCreatedAt()));
            out.add(m);
        }
        return out;
    }

    @Override
    public Map<String, Object> getPageAdminMe(String username) {
        String actor = s(username);
        boolean superAdmin = isSuperAdmin(actor);
        String roleCode = getOutThRoleCode(actor);
        boolean viewer = isViewer(actor);
        boolean pmc = ROLE_PMC.equals(roleCode) && !superAdmin;
        boolean materialAdmin = !viewer && (superAdmin || ROLE_MATERIAL_ADMIN.equals(roleCode));
        Map<String, Boolean> perms = rolePermissionService.permissionsForUser(actor);
        boolean canCreateMaterial = Boolean.TRUE.equals(perms.get(OutThRolePermissionService.P_CREATE_MATERIAL));
        boolean canManage = Boolean.TRUE.equals(perms.get(OutThRolePermissionService.P_CHANGE_STATUS));
        boolean canAccessTodo = Boolean.TRUE.equals(perms.get(OutThRolePermissionService.P_ACCESS_TODO));
        boolean canSplitMerge = Boolean.TRUE.equals(perms.get(OutThRolePermissionService.P_SPLIT_MERGE));
        boolean canDelete = Boolean.TRUE.equals(perms.get(OutThRolePermissionService.P_DELETE));
        boolean canExport = Boolean.TRUE.equals(perms.get(OutThRolePermissionService.P_EXPORT));
        boolean canFormEdit = Boolean.TRUE.equals(perms.get(OutThRolePermissionService.P_FORM_EDIT));
        boolean canEditUrgency = Boolean.TRUE.equals(perms.get(OutThRolePermissionService.P_EDIT_URGENCY));
        boolean canCreateFormFromMaterials = Boolean.TRUE.equals(perms.get(OutThRolePermissionService.P_CREATE_FORM_FROM_MATERIALS));
        boolean canExtendedEntry = Boolean.TRUE.equals(perms.get(OutThRolePermissionService.P_EXTENDED_ENTRY));
        boolean canViewBlocked = Boolean.TRUE.equals(perms.get(OutThRolePermissionService.P_VIEW_BLOCKED));
        boolean canEditBlocked = Boolean.TRUE.equals(perms.get(OutThRolePermissionService.P_EDIT_BLOCKED));
        boolean canViewCustoms = Boolean.TRUE.equals(perms.get(OutThRolePermissionService.P_VIEW_CUSTOMS));
        boolean canEditCustoms = Boolean.TRUE.equals(perms.get(OutThRolePermissionService.P_EDIT_CUSTOMS));
        boolean canViewWarehouse = Boolean.TRUE.equals(perms.get(OutThRolePermissionService.P_VIEW_WAREHOUSE));
        boolean canEditWarehouse = Boolean.TRUE.equals(perms.get(OutThRolePermissionService.P_EDIT_WAREHOUSE));
        boolean canAccessFiles = Boolean.TRUE.equals(perms.get(OutThRolePermissionService.P_ACCESS_FILES));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("username", actor);
        out.put("isSuperAdmin", superAdmin);
        out.put("isGlobalManager", superAdmin);
        out.put("isViewer", viewer);
        out.put("roleCode", roleCode);
        out.put("roleLabel", roleCode.isEmpty() ? "" : roleLabel(roleCode));
        out.put("isPageAdmin", canManage || canAccessTodo || materialAdmin);
        out.put("isPmc", pmc);
        out.put("isMaterialAdmin", materialAdmin);
        out.put("canView", !actor.isEmpty());
        out.put("canCreateMaterial", canCreateMaterial);
        out.put("canManage", canManage);
        out.put("canAccessTodo", canAccessTodo);
        out.put("canSplitMerge", canSplitMerge);
        out.put("canDelete", canDelete);
        out.put("canExport", canExport);
        out.put("canFormEdit", canFormEdit);
        out.put("canEditUrgency", canEditUrgency);
        out.put("canCreateFormFromMaterials", canCreateFormFromMaterials);
        out.put("canExtendedEntry", canExtendedEntry);
        out.put("canViewBlocked", canViewBlocked);
        out.put("canEditBlocked", canEditBlocked);
        out.put("canViewCustoms", canViewCustoms);
        out.put("canEditCustoms", canEditCustoms);
        out.put("canViewWarehouse", canViewWarehouse);
        out.put("canEditWarehouse", canEditWarehouse);
        // 兼容旧前端字段
        out.put("canMaintainConfig", canEditBlocked || canEditWarehouse);
        out.put("canAccessFiles", canAccessFiles);
        out.put("canGrantRoles", superAdmin);
        out.put("canOpenRoleAdmin", superAdmin);
        out.put("permissions", perms);
        return out;
    }

    @Override
    public Map<String, Object> getRolePermissions(String actorUsername) {
        requireGlobalManager(actorUsername);
        return rolePermissionService.getConfigView();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> saveRolePermissions(String actorUsername, Map<String, Object> matrix) {
        requireGlobalManager(actorUsername);
        Map<String, Object> body = matrix == null ? new LinkedHashMap<>() : matrix;
        Object raw = body.get("matrix");
        if (!(raw instanceof Map)) {
            raw = body;
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> matrixMap = (Map<String, Object>) raw;
        return rolePermissionService.saveMatrix(matrixMap, actorUsername);
    }

    @Override
    public List<Map<String, Object>> listPageAdmins(String actorUsername) {
        requireGlobalManager(actorUsername);
        return buildPageAdminRows(true);
    }

    @Override
    public List<Map<String, Object>> listRoleAdminAccounts(String actorUsername) {
        requireGlobalManager(actorUsername);
        List<FileVaultUser> users = fileVaultUserMapper.selectList(
                new QueryWrapper<FileVaultUser>().orderByAsc("username"));
        List<Map<String, Object>> out = new ArrayList<>();
        if (users == null) return out;
        for (FileVaultUser user : users) {
            if (user == null) continue;
            String name = s(user.getUsername());
            if (name.isEmpty()) continue;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("username", name);
            row.put("enabled", user.getEnabled() == null || user.getEnabled());
            row.put("frameworkSuper", rolePermissionService.hasFrameworkSuperRole(name));
            out.add(row);
        }
        return out;
    }

    @Override
    public List<Map<String, Object>> listShareCandidates(String actorUsername) {
        String actor = s(actorUsername);
        if (actor.isEmpty()) throw new IllegalArgumentException("未登录");
        return buildPageAdminRows(false);
    }

    /** @param includeGrantMeta 是否带授权人/时间（仅超管名单用） */
    private List<Map<String, Object>> buildPageAdminRows(boolean includeGrantMeta) {
        List<OutThPageAdmin> rows = outThPageAdminMapper.selectAllOrdered();
        List<Map<String, Object>> out = new ArrayList<>();
        for (OutThPageAdmin row : rows) {
            String name = s(row.getUsername());
            if (name.isEmpty()) {
                continue;
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", row.getId());
            m.put("username", name);
            String roleCode = normalizeRoleCode(row.getRoleCode());
            m.put("roleCode", roleCode);
            m.put("roleLabel", roleLabel(roleCode));
            if (includeGrantMeta) {
                m.put("grantedBy", s(row.getGrantedBy()));
                m.put("createdAt", OutThUnifiedFields.formatDateTime(row.getCreatedAt()));
            }
            out.add(m);
        }
        return out;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> addPageAdmin(String actorUsername, String targetUsername, String roleCode) {
        requireGlobalManager(actorUsername);
        String target = s(targetUsername);
        if (target.isEmpty()) {
            throw new IllegalArgumentException("请填写要授权的用户名");
        }
        String normalizedRole = normalizeGrantRoleCode(roleCode);
        FileVaultUser user = fileVaultUserMapper.selectByUsername(target);
        if (user == null) {
            throw new IllegalArgumentException("用户不存在，请先在账号管理中创建账号：" + target);
        }
        if (user.getEnabled() != null && !user.getEnabled()) {
            throw new IllegalArgumentException("该用户已停用，无法授权");
        }
        // 用库里标准用户名，避免大小写不一致
        String canonical = s(user.getUsername());
        if (rolePermissionService.hasFrameworkSuperRole(canonical)) {
            throw new IllegalArgumentException("该用户已是超级管理员（权限矩阵里的「超管」），拥有全部外发泰国权限");
        }
        OutThPageAdmin existing = outThPageAdminMapper.selectFirstByUsername(canonical);
        if (existing != null) {
            existing.setRoleCode(normalizedRole);
            existing.setGrantedBy(s(actorUsername));
            if (existing.getCreatedAt() == null) {
                existing.setCreatedAt(LocalDateTime.now());
            }
            outThPageAdminMapper.updateById(existing);
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("id", existing.getId());
            out.put("username", canonical);
            out.put("roleCode", normalizedRole);
            out.put("roleLabel", roleLabel(normalizedRole));
            out.put("grantedBy", s(actorUsername));
            out.put("createdAt", OutThUnifiedFields.formatDateTime(existing.getCreatedAt()));
            return out;
        }
        OutThPageAdmin row = new OutThPageAdmin();
        row.setUsername(canonical);
        row.setRoleCode(normalizedRole);
        row.setGrantedBy(s(actorUsername));
        row.setCreatedAt(LocalDateTime.now());
        outThPageAdminMapper.insert(row);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", row.getId());
        out.put("username", canonical);
        out.put("roleCode", normalizedRole);
        out.put("roleLabel", roleLabel(normalizedRole));
        out.put("grantedBy", s(actorUsername));
        out.put("createdAt", OutThUnifiedFields.formatDateTime(row.getCreatedAt()));
        return out;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void removePageAdmin(String actorUsername, String targetUsername) {
        requireGlobalManager(actorUsername);
        String target = s(targetUsername);
        if (target.isEmpty()) {
            throw new IllegalArgumentException("用户名无效");
        }
        int n = outThPageAdminMapper.deleteByUsername(target);
        if (n <= 0) {
            throw new IllegalArgumentException("该用户不在本页管理员名单中");
        }
    }

    @Override
    public List<Map<String, Object>> listBlockedModels(String username) {
        // 列表接口；菜单「查看」另控。仅校验登录。
        if (s(username).isEmpty()) {
            throw new IllegalArgumentException("未登录");
        }
        List<OutThBlockedModel> rows = outThBlockedModelMapper.selectAllOrdered();
        List<Map<String, Object>> out = new ArrayList<>();
        for (OutThBlockedModel row : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", row.getId());
            m.put("model", s(row.getModel()));
            m.put("remark", s(row.getRemark()));
            m.put("createdBy", s(row.getCreatedBy()));
            m.put("updatedBy", s(row.getUpdatedBy()));
            m.put("createdAt", OutThUnifiedFields.formatDateTime(row.getCreatedAt()));
            m.put("updatedAt", OutThUnifiedFields.formatDateTime(row.getUpdatedAt()));
            out.add(m);
        }
        return out;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> createBlockedModel(String model, String remark, String username) {
        requireBlockedEdit(username);
        String m = s(model);
        if (m.isEmpty()) {
            throw new IllegalArgumentException("请填写料号");
        }
        OutThBlockedModel e = new OutThBlockedModel();
        e.setModel(m);
        e.setRemark(s(remark));
        LocalDateTime now = LocalDateTime.now();
        e.setCreatedAt(now);
        e.setUpdatedAt(now);
        e.setCreatedBy(s(username));
        e.setUpdatedBy(s(username));
        try {
            outThBlockedModelMapper.insert(e);
        } catch (Exception ex) {
            throw new IllegalArgumentException("料号已存在或保存失败");
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", e.getId());
        out.put("model", e.getModel());
        out.put("remark", s(e.getRemark()));
        return out;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> createBlockedModelsBatch(List<String> models, String remark, String username) {
        requireBlockedEdit(username);
        if (models == null || models.isEmpty()) {
            throw new IllegalArgumentException("请填写至少一个料号");
        }
        LinkedHashSet<String> unique = new LinkedHashSet<>();
        for (String raw : models) {
            String m = s(raw);
            if (!m.isEmpty()) {
                unique.add(m);
            }
        }
        if (unique.isEmpty()) {
            throw new IllegalArgumentException("请填写至少一个料号");
        }
        int created = 0;
        int skipped = 0;
        List<String> createdModels = new ArrayList<>();
        LocalDateTime now = LocalDateTime.now();
        String actor = s(username);
        String note = s(remark);
        for (String m : unique) {
            OutThBlockedModel existing = outThBlockedModelMapper.selectByModel(m);
            if (existing != null) {
                skipped++;
                continue;
            }
            OutThBlockedModel e = new OutThBlockedModel();
            e.setModel(m);
            e.setRemark(note);
            e.setCreatedAt(now);
            e.setUpdatedAt(now);
            e.setCreatedBy(actor);
            e.setUpdatedBy(actor);
            try {
                outThBlockedModelMapper.insert(e);
                created++;
                createdModels.add(m);
            } catch (Exception ex) {
                skipped++;
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("createdCount", created);
        out.put("skippedCount", skipped);
        out.put("createdModels", createdModels);
        return out;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> updateBlockedModel(Long id, String model, String remark, String username) {
        requireBlockedEdit(username);
        if (id == null || id <= 0) {
            throw new IllegalArgumentException("记录无效");
        }
        OutThBlockedModel existing = outThBlockedModelMapper.selectById(id);
        if (existing == null) {
            throw new IllegalArgumentException("记录不存在");
        }
        String m = s(model);
        if (m.isEmpty()) {
            throw new IllegalArgumentException("请填写料号");
        }
        existing.setModel(m);
        existing.setRemark(s(remark));
        existing.setUpdatedAt(LocalDateTime.now());
        existing.setUpdatedBy(s(username));
        try {
            outThBlockedModelMapper.updateById(existing);
        } catch (Exception ex) {
            throw new IllegalArgumentException("料号已存在或保存失败");
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", existing.getId());
        out.put("model", existing.getModel());
        out.put("remark", s(existing.getRemark()));
        return out;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean deleteBlockedModel(Long id, String username) {
        requireBlockedEdit(username);
        return id != null && outThBlockedModelMapper.deleteById(id) > 0;
    }

    private static final String CUSTOMS_STATUS_PENDING = "待确认";
    private static final String CUSTOMS_STATUS_CONFIRMED = "已确认";

    @Override
    public List<Map<String, Object>> listCustomsModels(String username) {
        // 列表接口供台账「有/无」匹配；菜单「查看」另控。仅校验登录。
        if (s(username).isEmpty()) {
            throw new IllegalArgumentException("未登录");
        }
        List<OutThCustomsModel> rows = outThCustomsModelMapper.selectAllOrdered();
        List<Map<String, Object>> out = new ArrayList<>();
        if (rows == null) return out;
        for (OutThCustomsModel row : rows) {
            out.add(toCustomsModelMap(row));
        }
        return out;
    }

    @Override
    public int countCustomsPendingConfirm(String username) {
        String actor = s(username);
        if (actor.isEmpty()) {
            throw new IllegalArgumentException("未登录");
        }
        // 仅物料管理员 / 超级管理员看全量；创建人(PMC)只看自己提报的；查看等其他角色不展示
        try {
            if (isSuperAdmin(actor) || hasPerm(actor, OutThRolePermissionService.P_EDIT_CUSTOMS)) {
                return Math.max(0, outThCustomsModelMapper.countPendingConfirm());
            }
            if (isPmcOnly(actor) && hasPerm(actor, OutThRolePermissionService.P_VIEW_CUSTOMS)) {
                return Math.max(0, outThCustomsModelMapper.countPendingConfirmByCreator(actor));
            }
            return 0;
        } catch (Exception e) {
            // 列未建时不阻断
            return 0;
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> createCustomsModel(String model, String productName, String username) {
        requireCustomsPropose(username);
        String m = s(model);
        if (m.isEmpty()) {
            throw new IllegalArgumentException("请填写料号");
        }
        if (outThCustomsModelMapper.selectByModel(m) != null) {
            throw new IllegalArgumentException("料号已存在：" + m);
        }
        OutThCustomsModel e = new OutThCustomsModel();
        e.setModel(m);
        e.setProductName(s(productName));
        e.setConfirmStatus(resolveCustomsConfirmStatusOnCreate(username));
        e.setCreatedBy(s(username));
        e.setUpdatedBy(s(username));
        e.setCreatedAt(LocalDateTime.now());
        e.setUpdatedAt(LocalDateTime.now());
        try {
            outThCustomsModelMapper.insert(e);
        } catch (Exception ex) {
            throw new IllegalArgumentException("料号已存在或保存失败");
        }
        return toCustomsModelMap(e);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> createCustomsModelsBatch(List<Map<String, Object>> rows, String username) {
        requireCustomsPropose(username);
        if (rows == null || rows.isEmpty()) {
            throw new IllegalArgumentException("请填写料号");
        }
        int created = 0;
        int skipped = 0;
        String confirmStatus = resolveCustomsConfirmStatusOnCreate(username);
        LinkedHashMap<String, String> uniq = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            if (row == null) continue;
            String m = s(row.get("model"));
            if (m.isEmpty()) continue;
            if (!uniq.containsKey(m)) {
                uniq.put(m, s(row.get("productName")));
            }
        }
        if (uniq.isEmpty()) {
            throw new IllegalArgumentException("请填写料号");
        }
        for (Map.Entry<String, String> entry : uniq.entrySet()) {
            String m = entry.getKey();
            if (outThCustomsModelMapper.selectByModel(m) != null) {
                skipped++;
                continue;
            }
            OutThCustomsModel e = new OutThCustomsModel();
            e.setModel(m);
            e.setProductName(entry.getValue());
            e.setConfirmStatus(confirmStatus);
            e.setCreatedBy(s(username));
            e.setUpdatedBy(s(username));
            e.setCreatedAt(LocalDateTime.now());
            e.setUpdatedAt(LocalDateTime.now());
            try {
                outThCustomsModelMapper.insert(e);
                created++;
            } catch (Exception ex) {
                skipped++;
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("createdCount", created);
        out.put("skippedCount", skipped);
        out.put("confirmStatus", confirmStatus);
        return out;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> updateCustomsModel(Long id, String model, String productName, String username) {
        if (id == null) {
            throw new IllegalArgumentException("记录无效");
        }
        String m = s(model);
        if (m.isEmpty()) {
            throw new IllegalArgumentException("请填写料号");
        }
        OutThCustomsModel existing = outThCustomsModelMapper.selectById(id);
        if (existing == null) {
            throw new IllegalArgumentException("记录不存在");
        }
        requireCustomsUpdate(existing, username);
        OutThCustomsModel dup = outThCustomsModelMapper.selectByModel(m);
        if (dup != null && !dup.getId().equals(id)) {
            throw new IllegalArgumentException("料号已存在：" + m);
        }
        existing.setModel(m);
        existing.setProductName(s(productName));
        existing.setUpdatedBy(s(username));
        existing.setUpdatedAt(LocalDateTime.now());
        try {
            outThCustomsModelMapper.updateById(existing);
        } catch (Exception ex) {
            throw new IllegalArgumentException("料号已存在或保存失败");
        }
        return toCustomsModelMap(existing);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> confirmCustomsModels(List<Long> ids, String username) {
        requireCustomsEdit(username);
        if (ids == null || ids.isEmpty()) {
            throw new IllegalArgumentException("请选择要确认的报关资料");
        }
        String actor = s(username);
        int confirmed = 0;
        int skipped = 0;
        for (Long id : ids) {
            if (id == null || id <= 0) {
                skipped++;
                continue;
            }
            OutThCustomsModel row = outThCustomsModelMapper.selectById(id);
            if (row == null) {
                skipped++;
                continue;
            }
            if (CUSTOMS_STATUS_CONFIRMED.equals(normalizeCustomsConfirmStatus(row.getConfirmStatus()))) {
                skipped++;
                continue;
            }
            row.setConfirmStatus(CUSTOMS_STATUS_CONFIRMED);
            row.setUpdatedBy(actor);
            row.setUpdatedAt(LocalDateTime.now());
            outThCustomsModelMapper.updateById(row);
            confirmed++;
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("confirmedCount", confirmed);
        out.put("skippedCount", skipped);
        return out;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean deleteCustomsModel(Long id, String username) {
        if (id == null) return false;
        OutThCustomsModel existing = outThCustomsModelMapper.selectById(id);
        if (existing == null) return false;
        requireCustomsDelete(existing, username);
        return outThCustomsModelMapper.deleteById(id) > 0;
    }

    private Map<String, Object> toCustomsModelMap(OutThCustomsModel row) {
        Map<String, Object> m = new LinkedHashMap<>();
        if (row == null) return m;
        m.put("id", row.getId());
        m.put("model", s(row.getModel()));
        m.put("productName", s(row.getProductName()));
        m.put("confirmStatus", normalizeCustomsConfirmStatus(row.getConfirmStatus()));
        m.put("createdBy", s(row.getCreatedBy()));
        m.put("updatedBy", s(row.getUpdatedBy()));
        m.put("updatedAt", OutThUnifiedFields.formatDateTime(row.getUpdatedAt()));
        m.put("createdAt", OutThUnifiedFields.formatDateTime(row.getCreatedAt()));
        return m;
    }

    /** 物料管理员/超管新增直接已确认；PMC 新增待确认 */
    private String resolveCustomsConfirmStatusOnCreate(String username) {
        if (hasPerm(username, OutThRolePermissionService.P_EDIT_CUSTOMS) || isSuperAdmin(username)) {
            return CUSTOMS_STATUS_CONFIRMED;
        }
        return CUSTOMS_STATUS_PENDING;
    }

    private static String normalizeCustomsConfirmStatus(String raw) {
        String v = s(raw);
        if (CUSTOMS_STATUS_PENDING.equals(v)) return CUSTOMS_STATUS_PENDING;
        return CUSTOMS_STATUS_CONFIRMED;
    }

    /** PMC 可提报；有编辑权也可新增 */
    private void requireCustomsPropose(String username) {
        String actor = s(username);
        if (actor.isEmpty()) throw new IllegalArgumentException("未登录");
        if (hasPerm(actor, OutThRolePermissionService.P_EDIT_CUSTOMS) || isSuperAdmin(actor)) return;
        if (isPmcOnly(actor) && hasPerm(actor, OutThRolePermissionService.P_VIEW_CUSTOMS)) return;
        throw new IllegalArgumentException("当前账号无报关资料新增权限");
    }

    private void requireCustomsUpdate(OutThCustomsModel row, String username) {
        String actor = s(username);
        if (actor.isEmpty()) throw new IllegalArgumentException("未登录");
        if (hasPerm(actor, OutThRolePermissionService.P_EDIT_CUSTOMS) || isSuperAdmin(actor)) return;
        // PMC 仅可改自己提报的待确认
        if (isPmcOnly(actor)
                && CUSTOMS_STATUS_PENDING.equals(normalizeCustomsConfirmStatus(row.getConfirmStatus()))
                && actor.equalsIgnoreCase(s(row.getCreatedBy()))) {
            return;
        }
        throw new IllegalArgumentException("当前账号无报关资料编辑权限");
    }

    private void requireCustomsDelete(OutThCustomsModel row, String username) {
        String actor = s(username);
        if (actor.isEmpty()) throw new IllegalArgumentException("未登录");
        if (hasPerm(actor, OutThRolePermissionService.P_EDIT_CUSTOMS) || isSuperAdmin(actor)) return;
        if (isPmcOnly(actor)
                && CUSTOMS_STATUS_PENDING.equals(normalizeCustomsConfirmStatus(row.getConfirmStatus()))
                && actor.equalsIgnoreCase(s(row.getCreatedBy()))) {
            return;
        }
        throw new IllegalArgumentException("当前账号无报关资料删除权限");
    }

    private static final String WAREHOUSE_STATUS_ENABLED = "仓库启用";
    private static final String WAREHOUSE_STATUS_DISABLED = "仓库停用";

    private static String normalizeWarehouseStatus(String status) {
        String v = s(status);
        if (v.isEmpty()) return WAREHOUSE_STATUS_ENABLED;
        if (WAREHOUSE_STATUS_DISABLED.equals(v)) return WAREHOUSE_STATUS_DISABLED;
        if (WAREHOUSE_STATUS_ENABLED.equals(v)) return WAREHOUSE_STATUS_ENABLED;
        return v;
    }

    @Override
    public List<Map<String, Object>> listWarehouseLocations(String username) {
        // 列表接口供填单仓位下拉；菜单「查看」另控。仅校验登录。
        if (s(username).isEmpty()) {
            throw new IllegalArgumentException("未登录");
        }
        List<OutThWarehouseLocation> rows = outThWarehouseLocationMapper.selectAllOrdered();
        List<Map<String, Object>> out = new ArrayList<>();
        if (rows == null) return out;
        for (OutThWarehouseLocation row : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", row.getId());
            m.put("factoryCode", s(row.getFactoryCode()));
            m.put("warehouseName", s(row.getWarehouseName()));
            m.put("sapLocation", s(row.getSapLocation()));
            m.put("warehouseStatus", normalizeWarehouseStatus(row.getWarehouseStatus()));
            m.put("createdBy", s(row.getCreatedBy()));
            m.put("createdAt", OutThUnifiedFields.formatDateTime(row.getCreatedAt()));
            m.put("updatedAt", OutThUnifiedFields.formatDateTime(row.getUpdatedAt()));
            out.add(m);
        }
        return out;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> createWarehouseLocation(String factoryCode, String warehouseName, String sapLocation,
                                                       String warehouseStatus, String username) {
        requireWarehouseEdit(username);
        String factory = s(factoryCode);
        String name = s(warehouseName);
        String sap = s(sapLocation);
        if (factory.isEmpty()) throw new IllegalArgumentException("请填写工厂");
        if (name.isEmpty()) throw new IllegalArgumentException("请填写仓库名称");
        if (sap.isEmpty()) throw new IllegalArgumentException("请填写 SAP 库存地点");
        if (outThWarehouseLocationMapper.selectByFactoryAndSapLocation(factory, sap) != null) {
            throw new IllegalArgumentException("该工厂下 SAP 库存地点已存在：" + sap);
        }
        OutThWarehouseLocation e = new OutThWarehouseLocation();
        e.setFactoryCode(factory);
        e.setWarehouseName(name);
        e.setSapLocation(sap);
        e.setWarehouseStatus(normalizeWarehouseStatus(warehouseStatus));
        e.setCreatedBy(s(username));
        e.setUpdatedBy(s(username));
        e.setCreatedAt(LocalDateTime.now());
        e.setUpdatedAt(LocalDateTime.now());
        try {
            outThWarehouseLocationMapper.insert(e);
        } catch (Exception ex) {
            throw new IllegalArgumentException("保存失败或记录已存在");
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", e.getId());
        out.put("factoryCode", e.getFactoryCode());
        out.put("warehouseName", e.getWarehouseName());
        out.put("sapLocation", e.getSapLocation());
        out.put("warehouseStatus", e.getWarehouseStatus());
        return out;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> createWarehouseLocationsBatch(List<Map<String, Object>> rows, String username) {
        requireWarehouseEdit(username);
        if (rows == null || rows.isEmpty()) {
            throw new IllegalArgumentException("请填写仓位数据");
        }
        int created = 0;
        int skipped = 0;
        LinkedHashMap<String, Map<String, Object>> uniq = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            if (row == null) continue;
            String factory = OutThUnifiedFields.firstNonEmpty(s(row.get("factoryCode")), "1000");
            String name = s(row.get("warehouseName"));
            String sap = s(row.get("sapLocation"));
            if (name.isEmpty() || sap.isEmpty()) continue;
            String key = factory + "\u0001" + sap;
            if (!uniq.containsKey(key)) {
                Map<String, Object> one = new LinkedHashMap<>();
                one.put("factoryCode", factory);
                one.put("warehouseName", name);
                one.put("sapLocation", sap);
                one.put("warehouseStatus", normalizeWarehouseStatus(s(row.get("warehouseStatus"))));
                uniq.put(key, one);
            }
        }
        if (uniq.isEmpty()) {
            throw new IllegalArgumentException("请至少填写一行：仓库名称 + SAP 库存地点");
        }
        String actor = s(username);
        LocalDateTime now = LocalDateTime.now();
        for (Map<String, Object> row : uniq.values()) {
            String factory = s(row.get("factoryCode"));
            String sap = s(row.get("sapLocation"));
            if (outThWarehouseLocationMapper.selectByFactoryAndSapLocation(factory, sap) != null) {
                skipped++;
                continue;
            }
            OutThWarehouseLocation e = new OutThWarehouseLocation();
            e.setFactoryCode(factory);
            e.setWarehouseName(s(row.get("warehouseName")));
            e.setSapLocation(sap);
            e.setWarehouseStatus(normalizeWarehouseStatus(s(row.get("warehouseStatus"))));
            e.setCreatedBy(actor);
            e.setUpdatedBy(actor);
            e.setCreatedAt(now);
            e.setUpdatedAt(now);
            try {
                outThWarehouseLocationMapper.insert(e);
                created++;
            } catch (Exception ex) {
                skipped++;
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("createdCount", created);
        out.put("skippedCount", skipped);
        return out;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> updateWarehouseLocation(Long id, String factoryCode, String warehouseName, String sapLocation,
                                                       String warehouseStatus, String username) {
        requireWarehouseEdit(username);
        if (id == null) throw new IllegalArgumentException("记录无效");
        String factory = s(factoryCode);
        String name = s(warehouseName);
        String sap = s(sapLocation);
        if (factory.isEmpty()) throw new IllegalArgumentException("请填写工厂");
        if (name.isEmpty()) throw new IllegalArgumentException("请填写仓库名称");
        if (sap.isEmpty()) throw new IllegalArgumentException("请填写 SAP 库存地点");
        OutThWarehouseLocation existing = outThWarehouseLocationMapper.selectById(id);
        if (existing == null) throw new IllegalArgumentException("记录不存在");
        OutThWarehouseLocation dup = outThWarehouseLocationMapper.selectByFactoryAndSapLocation(factory, sap);
        if (dup != null && !dup.getId().equals(id)) {
            throw new IllegalArgumentException("该工厂下 SAP 库存地点已存在：" + sap);
        }
        existing.setFactoryCode(factory);
        existing.setWarehouseName(name);
        existing.setSapLocation(sap);
        existing.setWarehouseStatus(normalizeWarehouseStatus(warehouseStatus));
        existing.setUpdatedBy(s(username));
        existing.setUpdatedAt(LocalDateTime.now());
        try {
            outThWarehouseLocationMapper.updateById(existing);
        } catch (Exception ex) {
            throw new IllegalArgumentException("更新失败");
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", existing.getId());
        out.put("factoryCode", existing.getFactoryCode());
        out.put("warehouseName", existing.getWarehouseName());
        out.put("sapLocation", existing.getSapLocation());
        out.put("warehouseStatus", existing.getWarehouseStatus());
        return out;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean deleteWarehouseLocation(Long id, String username) {
        requireWarehouseEdit(username);
        return id != null && outThWarehouseLocationMapper.deleteById(id) > 0;
    }

    private void requireFileRecordAccess(String username) {
        if (!hasPerm(username, OutThRolePermissionService.P_ACCESS_FILES)) {
            throw new IllegalArgumentException("当前账号无文件记录权限");
        }
    }

    @Override
    public List<Map<String, Object>> listFileRecords(String username) {
        requireFileRecordAccess(username);
        List<OutThFileRecord> rows = outThFileRecordMapper.selectMetaListOrdered();
        List<Map<String, Object>> out = new ArrayList<>();
        if (rows == null) {
            return out;
        }
        for (OutThFileRecord row : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", row.getId());
            m.put("fileName", s(row.getFileName()));
            m.put("contentType", s(row.getContentType()));
            m.put("fileSize", row.getFileSize() == null ? 0L : row.getFileSize());
            m.put("uploadedBy", s(row.getUploadedBy()));
            m.put("uploadedAt", OutThUnifiedFields.formatDateTime(row.getUploadedAt()));
            m.put("remark", s(row.getRemark()));
            out.add(m);
        }
        return out;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> uploadFileRecord(MultipartFile file, String remark, String username) {
        requireFileRecordAccess(username);
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("请选择要上传的文件");
        }
        String originalName = file.getOriginalFilename();
        if (originalName == null || originalName.trim().isEmpty()) {
            throw new IllegalArgumentException("文件名无效");
        }
        // 仅保留文件名，避免路径混入
        String safeName = originalName.replace('\\', '/');
        int slash = safeName.lastIndexOf('/');
        if (slash >= 0 && slash < safeName.length() - 1) {
            safeName = safeName.substring(slash + 1);
        }
        if (safeName.isEmpty()) {
            throw new IllegalArgumentException("文件名无效");
        }
        byte[] data;
        try {
            data = file.getBytes();
        } catch (Exception e) {
            throw new IllegalArgumentException("读取上传文件失败");
        }
        if (data == null || data.length == 0) {
            throw new IllegalArgumentException("文件内容为空");
        }
        OutThFileRecord row = new OutThFileRecord();
        row.setFileName(safeName);
        String ct = file.getContentType();
        row.setContentType(ct == null || ct.isBlank() ? "application/octet-stream" : ct);
        row.setFileSize((long) data.length);
        row.setFileData(data);
        row.setUploadedBy(s(username));
        row.setUploadedAt(LocalDateTime.now());
        row.setRemark(s(remark));
        outThFileRecordMapper.insert(row);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", row.getId());
        out.put("fileName", row.getFileName());
        out.put("fileSize", row.getFileSize());
        out.put("uploadedBy", row.getUploadedBy());
        out.put("uploadedAt", OutThUnifiedFields.formatDateTime(row.getUploadedAt()));
        out.put("remark", s(row.getRemark()));
        return out;
    }

    @Override
    public OutThFileRecord getFileRecordForDownload(Long id, String username) {
        requireFileRecordAccess(username);
        if (id == null || id <= 0) {
            throw new IllegalArgumentException("文件无效");
        }
        OutThFileRecord row = outThFileRecordMapper.selectById(id);
        if (row == null) {
            throw new IllegalArgumentException("文件不存在");
        }
        if (row.getFileData() == null || row.getFileData().length == 0) {
            throw new IllegalArgumentException("文件内容为空");
        }
        return row;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean deleteFileRecord(Long id, String username) {
        requireFileRecordAccess(username);
        return id != null && outThFileRecordMapper.deleteById(id) > 0;
    }

    /**
     * 将列表记录放入待办（本页管理员）。已存在 source_detail_id 的跳过。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> pushDetailsToTodo(List<Long> detailIds, String username) {
        requireTodoAccess(username);
        if (detailIds == null || detailIds.isEmpty()) {
            throw new IllegalArgumentException("请先勾选列表中的记录");
        }
        int created = 0;
        int skipped = 0;
        List<Long> todoIds = new ArrayList<>();
        for (Long detailId : detailIds) {
            if (detailId == null || detailId <= 0) {
                skipped++;
                continue;
            }
            OutThDetail detail = outThDetailMapper.selectById(detailId);
            if (detail == null) {
                skipped++;
                continue;
            }
        Long todoId = upsertTodoFromDetail(detail, username);
            if (todoId == null) {
                skipped++;
            } else {
                created++;
                todoIds.add(todoId);
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("createdCount", created);
        out.put("skippedCount", skipped);
        out.put("todoIds", todoIds);
        return out;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> changeStatusBatch(String tabName, List<Long> recordIds, String toStatus, String reason, String username) {
        if (recordIds == null || recordIds.isEmpty()) {
            throw new IllegalArgumentException("请先勾选要变更状态的记录");
        }
        int ok = 0;
        int fail = 0;
        List<String> errors = new ArrayList<>();
        for (Long id : recordIds) {
            try {
                changeStatus(tabName, id, toStatus, reason, null, username);
                ok++;
            } catch (IllegalArgumentException ex) {
                fail++;
                errors.add((id == null ? "?" : id) + ": " + ex.getMessage());
            }
        }
        if (ok == 0) {
            throw new IllegalArgumentException(errors.isEmpty() ? "批量变更失败" : errors.get(0));
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("successCount", ok);
        out.put("failCount", fail);
        out.put("errors", errors);
        return out;
    }

    /** 报关资料=有 → 不再自动进待办（保留方法签名兼容调用点，恒返回 false） */
    private boolean ensureTodoWhenCustomsHas(OutThDetail detail, String username) {
        return false;
    }

    /** @return 新建的 todoId；已存在则返回 null */
    private Long upsertTodoFromDetail(OutThDetail detail, String username) {
        if (detail == null || detail.getId() == null) return null;
        OutThTodo existing = outThTodoMapper.selectBySourceDetailId(detail.getId());
        if (existing != null) {
            return null;
        }
        OutThTodo e = new OutThTodo();
        e.setSourceDetailId(detail.getId());
        String dateForMonth = OutThUnifiedFields.firstNonEmpty(detail.getActualSuzhouDate(), detail.getOutSendTime());
        e.setMonthKey(s(detail.getMonthKey()).isEmpty()
                ? resolveMonthKey(dateForMonth, normalizeMonth(null))
                : s(detail.getMonthKey()));
        OutThUnifiedFields.copyDetailToTodo(detail, e);
        e.setStatus(normalizeStatus(detail.getStatus()));
        stampCreate(e, username);
        outThTodoMapper.insert(e);
        return e.getId();
    }

    private String normalizeRoleCode(String raw) {
        String code = s(raw).toLowerCase(Locale.ROOT);
        if (ROLE_PMC.equals(code)) return ROLE_PMC;
        if (ROLE_MATERIAL_ADMIN.equals(code)) return ROLE_MATERIAL_ADMIN;
        if (ROLE_SUPER_ADMIN.equals(code)) return ROLE_SUPER_ADMIN;
        if (ROLE_VIEWER.equals(code)) return ROLE_VIEWER;
        return ROLE_MATERIAL_ADMIN;
    }

    private String normalizeGrantRoleCode(String raw) {
        String code = s(raw).toLowerCase(Locale.ROOT);
        if (ROLE_PMC.equals(code) || ROLE_MATERIAL_ADMIN.equals(code) || ROLE_VIEWER.equals(code)) {
            return code;
        }
        throw new IllegalArgumentException("角色无效，仅支持 PMC、物料管理员、查看");
    }

    private String roleLabel(String roleCode) {
        String code = normalizeRoleCode(roleCode);
        if (ROLE_PMC.equals(code)) return "PMC";
        if (ROLE_SUPER_ADMIN.equals(code)) return "超级管理员";
        if (ROLE_VIEWER.equals(code)) return "查看";
        return "物料管理员";
    }

    private boolean isSuperAdmin(String username) {
        return rolePermissionService.isSuperAdmin(username);
    }

    private boolean isViewer(String username) {
        if (isSuperAdmin(username)) return false;
        return ROLE_VIEWER.equals(getOutThRoleCode(username));
    }

    private boolean isPmcOnly(String username) {
        String actor = s(username);
        if (actor.isEmpty() || isSuperAdmin(actor)) return false;
        return ROLE_PMC.equals(getOutThRoleCode(actor));
    }

    private String getOutThRoleCode(String username) {
        return rolePermissionService.getRoleCode(username);
    }

    private boolean hasPerm(String username, String key) {
        return rolePermissionService.hasPermission(username, key);
    }

    private void requirePerm(String username, String key, String denyMessage) {
        String actor = s(username);
        if (actor.isEmpty()) {
            throw new IllegalArgumentException("未登录");
        }
        if (!hasPerm(actor, key)) {
            throw new IllegalArgumentException(denyMessage);
        }
    }

    private boolean canCreateMaterial(String username) {
        return hasPerm(username, OutThRolePermissionService.P_CREATE_MATERIAL);
    }

    private void requireMaterialCreate(String username) {
        requirePerm(username, OutThRolePermissionService.P_CREATE_MATERIAL, "当前账号无新增物料权限");
    }

    private boolean canCreateFormFromDetails(String username) {
        return hasPerm(username, OutThRolePermissionService.P_CREATE_FORM_FROM_MATERIALS);
    }

    private void requireCreateFormFromDetails(String username) {
        requirePerm(username, OutThRolePermissionService.P_CREATE_FORM_FROM_MATERIALS, "当前账号无建单权限");
    }

    private void requireCustomsView(String username) {
        requirePerm(username, OutThRolePermissionService.P_VIEW_CUSTOMS, "当前账号无报关资料查看权限");
    }

    private void requireCustomsEdit(String username) {
        requirePerm(username, OutThRolePermissionService.P_EDIT_CUSTOMS, "当前账号无报关资料编辑权限");
    }

    private void requireBlockedView(String username) {
        requirePerm(username, OutThRolePermissionService.P_VIEW_BLOCKED, "当前账号无「暂时无法出口」查看权限");
    }

    private void requireBlockedEdit(String username) {
        requirePerm(username, OutThRolePermissionService.P_EDIT_BLOCKED, "当前账号无「暂时无法出口」编辑权限");
    }

    private void requireWarehouseView(String username) {
        requirePerm(username, OutThRolePermissionService.P_VIEW_WAREHOUSE, "当前账号无仓位查看权限");
    }

    private void requireWarehouseEdit(String username) {
        requirePerm(username, OutThRolePermissionService.P_EDIT_WAREHOUSE, "当前账号无仓位编辑权限");
    }

    private void requireExtendedEntry(String username) {
        requirePerm(username, OutThRolePermissionService.P_EXTENDED_ENTRY, "当前账号无扩展录入权限");
    }

    private boolean canExport(String username) {
        return hasPerm(username, OutThRolePermissionService.P_EXPORT);
    }

    private void requireExport(String username) {
        requirePerm(username, OutThRolePermissionService.P_EXPORT, "当前账号无导出权限");
    }

    private void requireFormEdit(String username) {
        requirePerm(username, OutThRolePermissionService.P_FORM_EDIT, "当前账号无编辑单据权限");
    }

    private boolean canDeleteOutTh(String username) {
        return hasPerm(username, OutThRolePermissionService.P_DELETE);
    }

    private void requireDeleteOutTh(String username) {
        requirePerm(username, OutThRolePermissionService.P_DELETE, "当前账号无删除权限");
    }

    private boolean canSplitOrMerge(String username) {
        return hasPerm(username, OutThRolePermissionService.P_SPLIT_MERGE);
    }

    private void requireSplitOrMerge(String username) {
        requirePerm(username, OutThRolePermissionService.P_SPLIT_MERGE, "当前账号无拆单/合单权限");
    }

    /** 可变更状态：矩阵 changeStatus */
    private boolean canManageOutTh(String username) {
        return hasPerm(username, OutThRolePermissionService.P_CHANGE_STATUS);
    }

    private boolean canAccessTodo(String username) {
        return hasPerm(username, OutThRolePermissionService.P_ACCESS_TODO);
    }

    private void requireTodoAccess(String username) {
        requirePerm(username, OutThRolePermissionService.P_ACCESS_TODO, "当前账号无待办权限");
    }

    /** 状态只能逐级上一步或下一步，不可跳步 */
    private static final List<String> STATUS_ORDER = List.of("待办", "已外发", "结案");

    private static void validateStatusStep(String from, String to) {
        int fromIdx = STATUS_ORDER.indexOf(from);
        int toIdx = STATUS_ORDER.indexOf(to);
        if (fromIdx < 0 || toIdx < 0) {
            throw new IllegalArgumentException("状态不合法");
        }
        if (Math.abs(toIdx - fromIdx) != 1) {
            throw new IllegalArgumentException("状态只能逐级变更（上一步或下一步），不能跳步");
        }
    }

    /**
     * 外发泰国角色授权：仅文件库超管或本页超级管理员。
     */
    private void requireGlobalManager(String username) {
        String actor = s(username);
        if (actor.isEmpty()) {
            throw new IllegalArgumentException("未登录");
        }
        if (isSuperAdmin(actor)) {
            return;
        }
        throw new IllegalArgumentException("仅超管可管理外发泰国权限");
    }

    private boolean isMaterialAdmin(String username) {
        String actor = s(username);
        if (actor.isEmpty()) return false;
        if (isSuperAdmin(actor)) return true;
        if (isViewer(actor)) return false;
        return ROLE_MATERIAL_ADMIN.equals(getOutThRoleCode(actor));
    }

    @Override
    public void requireSuperAdmin(String username, String denyMessage) {
        if (s(username).isEmpty()) {
            throw new IllegalArgumentException("未登录");
        }
        if (!isSuperAdmin(username)) {
            throw new IllegalArgumentException(
                    denyMessage == null || denyMessage.isBlank() ? "仅超管可操作" : denyMessage);
        }
    }

    @Override
    public void requireMaterialAdmin(String username, String denyMessage) {
        if (s(username).isEmpty()) {
            throw new IllegalArgumentException("未登录");
        }
        if (!isMaterialAdmin(username)) {
            throw new IllegalArgumentException(
                    denyMessage == null || denyMessage.isEmpty() ? "仅物料管理员可操作" : denyMessage);
        }
    }

    private void validateWarehouseLocationOnRow(Map<String, Object> row) {
        if (row == null) return;
        String factory = OutThUnifiedFields.firstNonEmpty(s(row.get("factoryCode")), "1000");
        String sap = OutThUnifiedFields.firstNonEmpty(s(row.get("warehouseLocation")), s(row.get("sapLocation")));
        if (sap.isEmpty()) {
            throw new IllegalArgumentException("请填写必填项：「仓位」");
        }
        OutThWarehouseLocation loc;
        try {
            loc = outThWarehouseLocationMapper.selectByFactoryAndSapLocation(factory, sap);
        } catch (Exception ex) {
            loc = null;
        }
        if (loc == null) {
            throw new IllegalArgumentException("仓位不存在：" + factory + " / " + sap);
        }
        if (!WAREHOUSE_STATUS_ENABLED.equals(normalizeWarehouseStatus(loc.getWarehouseStatus()))) {
            throw new IllegalArgumentException("仓位已停用：" + s(loc.getWarehouseName()) + " (" + sap + ")");
        }
        row.put("factoryCode", factory);
        row.put("warehouseLocation", sap);
    }

    private void populateDetailFromRow(OutThDetail e, Map<String, Object> row, String fallbackMonth) {
        OutThUnifiedFields.validateRequired(row);
        validateWarehouseLocationOnRow(row);
        mtrPartQueryService.assertVersionInRevs(
                OutThUnifiedFields.s(row.get("model")),
                OutThUnifiedFields.s(row.get("version")));
        OutThUnifiedFields.applyToDetail(e, row);
        e.setActualSuzhouDate(requireDateYmdOrEmpty(e.getActualSuzhouDate(), "出苏州日期"));
        e.setOutSendTime(e.getActualSuzhouDate());
        e.setArriveThailandDate(requireDateYmdOrEmpty(e.getArriveThailandDate(), "到泰国厂区日期"));
        e.setDemandArriveTime(e.getArriveThailandDate());
        String dateForMonth = OutThUnifiedFields.firstNonEmpty(e.getActualSuzhouDate(), e.getOutSendTime());
        e.setMonthKey(resolveMonthKey(dateForMonth, fallbackMonth));
    }

    private static void populateTodoFromRow(OutThTodo e, Map<String, Object> row, String fallbackMonth) {
        OutThUnifiedFields.validateRequired(row);
        OutThUnifiedFields.applyToTodo(e, row);
        e.setActualSuzhouDate(requireDateYmdOrEmpty(e.getActualSuzhouDate(), "出苏州日期"));
        e.setArriveThailandDate(requireDateYmdOrEmpty(e.getArriveThailandDate(), "到泰国厂区日期"));
        e.setMonthKey(resolveMonthKey(e.getActualSuzhouDate(), fallbackMonth));
    }

    /**
     * 空串允许；非空必须能解析为完整日历日，并规范为 YYYY/MM/DD。
     * 拒绝仅年份（如 2025）等不完整值。
     */
    private static String requireDateYmdOrEmpty(String raw, String fieldLabel) {
        String t = s(raw).trim();
        if (t.isEmpty()) return "";
        t = t.replace('／', '/').replace('∕', '/');
        t = t.replaceAll("[Tt\\s]+\\d{1,2}:\\d{2}(:\\d{2})?(\\.\\d+)?(\\s*(Z|[+-]\\d{2}:?\\d{2}))?$", "").trim();
        if (t.matches("^\\d{4}$")) {
            throw new IllegalArgumentException(fieldLabel + "「" + t + "」不完整，请填写 YYYY/MM/DD（如 " + t + "/01/01）");
        }
        // 仅年月：强转为该月 1 日
        String[] ym = t.replace('-', '/').replace('.', '/').replace("年", "/").replace("月", "").split("/");
        if (ym.length == 2) {
            int yy = toInt(ym[0]);
            int mm = toInt(ym[1]);
            if (yy >= 1900 && yy <= 2100 && mm >= 1 && mm <= 12) {
                return String.format("%04d/%02d/01", yy, mm);
            }
        }
        String[] p = t.replace('-', '/').replace('.', '/').replace("年", "/").replace("月", "/").replace("日", "").split("/");
        if (p.length < 3) {
            throw new IllegalArgumentException(fieldLabel + "「" + raw + "」格式无效，请使用 YYYY/MM/DD");
        }
        int y = toInt(p[0]);
        int m = toInt(p[1]);
        int d = toInt(p[2]);
        if (y < 1900 || y > 2100 || m < 1 || m > 12 || d < 1 || d > 31) {
            throw new IllegalArgumentException(fieldLabel + "「" + raw + "」不是有效日期，请使用 YYYY/MM/DD");
        }
        try {
            LocalDate.of(y, m, d);
        } catch (Exception ex) {
            throw new IllegalArgumentException(fieldLabel + "「" + raw + "」不是有效日期，请使用 YYYY/MM/DD");
        }
        return String.format("%04d/%02d/%02d", y, m, d);
    }

    private static void stampCreate(OutThTodo e, String username) {
        LocalDateTime now = LocalDateTime.now();
        e.setCreatedAt(now);
        e.setUpdatedAt(now);
        e.setCreatedBy(s(username));
        e.setUpdatedBy(s(username));
    }

    private static void stampUpdate(OutThTodo e, String username) {
        e.setUpdatedAt(LocalDateTime.now());
        e.setUpdatedBy(s(username));
    }

    private static void preserveDetailAuditFields(OutThDetail e, String createdBy, java.time.LocalDateTime createdAt) {
        if (e == null) return;
        if (StringUtils.hasText(createdBy)) {
            e.setCreatedBy(createdBy.trim());
        }
        if (createdAt != null) {
            e.setCreatedAt(createdAt);
        }
    }

    private static void preserveFormAuditFields(OutThForm e, String createdBy, java.time.LocalDateTime createdAt) {
        if (e == null) return;
        if (StringUtils.hasText(createdBy)) {
            e.setCreatedBy(createdBy.trim());
        }
        if (createdAt != null) {
            e.setCreatedAt(createdAt);
        }
    }

    private static void stampCreateDetail(OutThDetail e, String username) {
        LocalDateTime now = LocalDateTime.now();
        e.setCreatedAt(now);
        e.setUpdatedAt(now);
        e.setCreatedBy(s(username));
        e.setUpdatedBy(s(username));
    }

    private static void stampUpdateDetail(OutThDetail e, String username) {
        e.setUpdatedAt(LocalDateTime.now());
        e.setUpdatedBy(s(username));
    }

    private static String normalizeStatus(String status) {
        String v = s(status);
        if (v.isEmpty()) return DEFAULT_STATUS;
        // 兼容旧四档及其他旧名 → 新三档
        if ("待处理".equals(v) || "待办".equals(v)) return "待办";
        if ("处理中".equals(v) || "报关反馈".equals(v) || "进行中".equals(v) || "已办".equals(v) || "已外发".equals(v)) return "已外发";
        if ("结案".equals(v) || "已完成".equals(v) || "已关闭".equals(v) || "结办".equals(v)) return "结案";
        return ALLOWED_STATUSES.contains(v) ? v : DEFAULT_STATUS;
    }

    private Set<String> loadCustomsModelKeySet() {
        Set<String> set = new HashSet<>();
        try {
            List<OutThCustomsModel> rows = outThCustomsModelMapper.selectAllOrdered();
            if (rows != null) {
                for (OutThCustomsModel row : rows) {
                    if (row == null) continue;
                    // 仅「已确认」计入台账报关有无
                    if (!CUSTOMS_STATUS_CONFIRMED.equals(normalizeCustomsConfirmStatus(row.getConfirmStatus()))) {
                        continue;
                    }
                    OutThUnifiedFields.addCustomsMatchKeys(set, row.getModel());
                }
            }
        } catch (Exception ignore) {
            /* 表未建时不阻断列表查询 */
        }
        return set;
    }

    private static void applyCustomsInfoFromRegistry(OutThDetail e, Set<String> customsModels) {
        if (e == null) return;
        e.setCustomsInfo(OutThUnifiedFields.matchesCustomsModel(e.getModel(), customsModels) ? "有" : "无");
    }

    private static void applyCustomsInfoFromRegistry(OutThTodo e, Set<String> customsModels) {
        if (e == null) return;
        e.setCustomsInfo(OutThUnifiedFields.matchesCustomsModel(e.getModel(), customsModels) ? "有" : "无");
    }

    private static String normalizeCustomsInfo(Object raw) {
        return OutThUnifiedFields.normalizeCustoms(raw);
    }

    private static void appendCsvLine(StringBuilder sb, String[] values) {
        for (int i = 0; i < values.length; i++) {
            if (i > 0) sb.append(',');
            String v = values[i] == null ? "" : values[i];
            sb.append('"').append(v.replace("\"", "\"\"")).append('"');
        }
        sb.append('\n');
    }

    private static List<OutThDetail> filterDetailByOutSendMonth(List<OutThDetail> rows, String startMonth, String endMonth) {
        if (rows == null || rows.isEmpty()) {
            return rows;
        }
        // 兼容：入参可能是 YYYY-MM 或 YYYY-MM-DD
        String[] range = normalizeRange(startMonth, endMonth);
        String start = range[0];
        String end = range[1];
        List<OutThDetail> out = new ArrayList<>();
        for (OutThDetail row : rows) {
            String day = toComparableYmd(OutThUnifiedFields.firstNonEmpty(row.getActualSuzhouDate(), row.getOutSendTime()));
            if (day.isEmpty()) {
                day = monthKeyToStartYmd(s(row.getMonthKey()));
            }
            if (!day.isEmpty() && day.compareTo(start) >= 0 && day.compareTo(end) <= 0) {
                out.add(row);
            }
        }
        return out;
    }

    /** 规范化为按日区间 [YYYY-MM-DD, YYYY-MM-DD]；兼容旧的 YYYY-MM（扩成月初/月末） */
    private static String[] normalizeRange(String startMonth, String endMonth) {
        String start = normalizeToYmd(startMonth, true);
        String end = normalizeToYmd(endMonth, false);
        if (start.compareTo(end) > 0) {
            String tmp = start;
            start = end;
            end = tmp;
        }
        return new String[]{start, end};
    }

    private static String normalizeToYmd(String raw, boolean startOfPeriod) {
        String text = s(raw).replace("/", "-").trim();
        LocalDate now = LocalDate.now();
        if (text.isEmpty()) {
            if (startOfPeriod) {
                return now.minusMonths(3).withDayOfMonth(1).toString();
            }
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

    private static String monthKeyToStartYmd(String monthKey) {
        String mk = s(monthKey).replace("/", "-");
        if (mk.length() < 7) return "";
        String[] p = mk.split("-");
        if (p.length < 2) return "";
        int y = toInt(p[0]);
        int m = toInt(p[1]);
        if (y <= 0 || m < 1 || m > 12) return "";
        return String.format("%04d-%02d-01", y, m);
    }

    private static String coveringMonth(String ymdOrMonth) {
        String t = s(ymdOrMonth).replace("/", "-");
        if (t.length() >= 7) return t.substring(0, 7);
        return normalizeMonth(t);
    }

    private static String sortDateValueFromDetail(OutThDetail row) {
        String raw = row == null ? "" : OutThUnifiedFields.firstNonEmpty(row.getActualSuzhouDate(), row.getOutSendTime());
        String ymd = toComparableYmd(raw);
        return ymd.isEmpty() ? "0000-00-00" : ymd;
    }

    private static String extractMonthFromDateStr(String dateText) {
        String ymd = toComparableYmd(dateText);
        if (!ymd.isEmpty()) return ymd.substring(0, 7);
        String t = s(dateText);
        if (t.isEmpty()) return "";
        String[] p = t.replace("/", "-").split("-");
        if (p.length < 2) return "";
        int y = toInt(p[0]);
        int m = toInt(p[1]);
        if (y <= 0 || m < 1 || m > 12) return "";
        return String.format("%04d-%02d", y, m);
    }

    private static String normalizeMonth(String month) {
        String text = s(month).replace("/", "-");
        if (text.isEmpty()) {
            LocalDate now = LocalDate.now();
            return String.format("%04d-%02d", now.getYear(), now.getMonthValue());
        }
        // 若传入完整日期，取年月
        String ymd = toComparableYmd(text);
        if (!ymd.isEmpty()) return ymd.substring(0, 7);
        String[] parts = text.split("-");
        if (parts.length < 2) return text;
        int y = toInt(parts[0]);
        int m = toInt(parts[1]);
        if (y <= 0 || m < 1 || m > 12) return text;
        return String.format("%04d-%02d", y, m);
    }

    private static String resolveMonthKey(String dateText, String fallbackMonthKey) {
        String m = extractMonthFromDateStr(dateText);
        return m.isEmpty() ? fallbackMonthKey : m;
    }

    private static int toInt(String v) {
        try {
            return Integer.parseInt(v.trim());
        } catch (Exception ignore) {
            return 0;
        }
    }

    private static String s(Object v) {
        return v == null ? "" : String.valueOf(v).trim();
    }

    private Long resolveFormIdByLegacyDetail(Long detailId) {
        if (detailId == null || detailId <= 0) return null;
        try {
            QueryWrapper<OutThFormLine> qw = new QueryWrapper<>();
            qw.eq("legacy_detail_id", detailId).orderByDesc("id").last("OFFSET 0 ROWS FETCH NEXT 1 ROWS ONLY");
            OutThFormLine line = outThFormLineMapper.selectOne(qw);
            return line == null ? null : line.getFormId();
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    public Map<String, Object> listForms(String startMonth, String endMonth, String scope, String username) {
        return outThFormOperations.listForms(startMonth, endMonth, scope, username, loadCustomsModelKeySet());
    }

    @Override
    public Map<String, Object> getForm(Long id) {
        if (id == null || id <= 0) return null;
        return outThFormOperations.getForm(id, loadCustomsModelKeySet());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> createForm(Map<String, Object> payload, String fallbackMonth, String username) {
        requireFormEdit(username);
        return outThFormOperations.createForm(payload, fallbackMonth, username, loadCustomsModelKeySet());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> updateForm(Long id, Map<String, Object> payload, String fallbackMonth, String username) {
        requireFormEdit(username);
        return outThFormOperations.updateForm(id, payload, fallbackMonth, username, loadCustomsModelKeySet());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean deleteForm(Long id, String username) {
        String actor = s(username);
        if (actor.isEmpty()) throw new IllegalArgumentException("未登录");
        requireDeleteOutTh(actor);
        return outThFormOperations.deleteForm(id, actor);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> changeFormStatus(Long formId, String toStatus, String reason, String arriveThailandDate, String username) {
        if (!canManageOutTh(username)) {
            throw new IllegalArgumentException("无权变更状态");
        }
        return outThFormOperations.changeFormStatus(formId, toStatus, reason, arriveThailandDate, username, loadCustomsModelKeySet());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> changeFormStatusBatch(List<Long> formIds, String toStatus, String reason, String username) {
        if (formIds == null || formIds.isEmpty()) {
            throw new IllegalArgumentException("请先勾选要变更状态的单据");
        }
        int ok = 0;
        int fail = 0;
        List<String> errors = new ArrayList<>();
        for (Long id : formIds) {
            try {
                changeFormStatus(id, toStatus, reason, null, username);
                ok++;
            } catch (IllegalArgumentException ex) {
                fail++;
                errors.add((id == null ? "?" : id) + ": " + ex.getMessage());
            }
        }
        if (ok == 0) {
            throw new IllegalArgumentException(errors.isEmpty() ? "批量变更失败" : errors.get(0));
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("successCount", ok);
        out.put("failCount", fail);
        out.put("errors", errors);
        return out;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> splitForm(Long formId, List<Long> lineIds, String reason, String mode, String username) {
        requireSplitOrMerge(username);
        return outThFormOperations.splitForm(formId, lineIds, reason, mode, username, loadCustomsModelKeySet());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> mergeForms(List<Long> formIds, String reason, String username) {
        requireSplitOrMerge(username);
        return outThFormOperations.mergeForms(formIds, reason, username, loadCustomsModelKeySet());
    }

    @Override
    public Map<String, Object> listLedgerReadonly(String startMonth, String endMonth, String scope, String username) {
        String actor = s(username);
        if (isPmcOnly(actor)) {
            scope = SCOPE_MINE;
        }
        boolean canAccessTodo = canAccessTodo(actor);
        Map<String, Object> formLedger = outThFormOperations.listLedgerReadonly(
                startMonth, endMonth, scope, username, loadCustomsModelKeySet());
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> formRows = (List<Map<String, Object>>) formLedger.get("detailList");
        List<Map<String, Object>> rows = new ArrayList<>();
        if (formRows != null) {
            for (Map<String, Object> m : formRows) {
                Map<String, Object> copy = new LinkedHashMap<>(m);
                copy.put("hasForm", true);
                copy.put("formBound", "有表单");
                if (!StringUtils.hasText(s(copy.get("formNo")))) continue;
                rows.add(copy);
            }
        }
        rows.sort((a, b) -> {
            String da = s(a.get("actualSuzhouDate"));
            String db = s(b.get("actualSuzhouDate"));
            return db.compareTo(da);
        });
        List<Map<String, Object>> todoList = new ArrayList<>();
        if (canAccessTodo) {
            for (Map<String, Object> m : rows) {
                if (Boolean.TRUE.equals(m.get("inTodo"))) todoList.add(new LinkedHashMap<>(m));
            }
        }
        formLedger.put("detailList", rows);
        formLedger.put("todoList", todoList);
        formLedger.put("canAccessTodo", canAccessTodo);
        formLedger.put("readonly", true);
        return formLedger;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> saveExtendedEntries(List<Map<String, Object>> rows, String username) {
        requireExtendedEntry(username);
        return outThFormOperations.saveExtendedEntries(rows, username, loadCustomsModelKeySet());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> saveAdminRemarks(Long formId, Map<String, Object> payload, String username) {
        requirePerm(username, OutThRolePermissionService.P_CHANGE_STATUS, "仅物料管理员可填写表单备注与物料备注");
        return outThFormOperations.saveAdminRemarks(formId, payload, username, loadCustomsModelKeySet());
    }

    @Override
    public List<Map<String, Object>> listExtendedEntryHistory(String keyword, Integer limit) {
        return outThFormOperations.listExtendedEntryHistory(keyword, limit);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> pushFormsToTodo(List<Long> formIds, String username) {
        requireTodoAccess(username);
        return outThFormOperations.pushFormsToTodo(formIds, username);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> removeFormsFromTodo(List<Long> formIds, String username) {
        requireTodoAccess(username);
        return outThFormOperations.removeFormsFromTodo(formIds, username);
    }

    @Override
    public List<Map<String, Object>> listFormOpLogs(Long formId, String username) {
        requireMaterialAdmin(username, "仅物料管理员可查看操作记录");
        return outThFormOperations.listFormOpLogs(formId);
    }

    @Override
    public List<Map<String, Object>> listRecentOpLogs(String keyword, Integer limit, String username) {
        requireMaterialAdmin(username, "仅物料管理员可查看操作记录");
        return outThFormOperations.listRecentOpLogs(keyword, limit);
    }

    @Override
    public Map<String, Object> listFormNoTrace(Long formId) {
        return outThFormOperations.listFormNoTrace(formId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> createFormFromDetails(List<Long> detailIds, Map<String, Object> header,
                                                     String fallbackMonth, String username) {
        requireCreateFormFromDetails(username);
        return outThFormOperations.createFormFromDetails(
                detailIds, header, fallbackMonth, username, loadCustomsModelKeySet());
    }

    @Override
    public List<Map<String, Object>> listFormStatusLogs(Long formId) {
        return outThFormOperations.listFormStatusLogs(formId);
    }

    @Override
    public Map<String, Object> getFormShares(Long formId, String username) {
        String actor = s(username);
        if (actor.isEmpty()) throw new IllegalArgumentException("未登录");
        if (formId == null || formId <= 0) throw new IllegalArgumentException("单据不存在");
        OutThForm form = outThFormMapper.selectById(formId);
        if (form == null) throw new IllegalArgumentException("单据不存在");
        requireCanViewFormShares(form, actor);
        List<String> usernames = outThFormOperations.listFormShareUsernames(formId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("formId", formId);
        out.put("formNo", s(form.getFormNo()));
        out.put("createdBy", s(form.getCreatedBy()));
        out.put("usernames", usernames);
        out.put("canEdit", canManageFormShares(form, actor));
        return out;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> saveFormShares(Long formId, List<String> usernames, String username) {
        String actor = s(username);
        if (actor.isEmpty()) throw new IllegalArgumentException("未登录");
        if (formId == null || formId <= 0) throw new IllegalArgumentException("单据不存在");
        OutThForm form = outThFormMapper.selectById(formId);
        if (form == null) throw new IllegalArgumentException("单据不存在");
        if (!canManageFormShares(form, actor)) {
            throw new IllegalArgumentException("仅创建人或超级管理员可设置分享");
        }
        List<String> normalized = normalizeShareUsernames(usernames, s(form.getCreatedBy()));
        List<String> saved = outThFormOperations.replaceFormShares(formId, normalized, actor);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("formId", formId);
        out.put("formNo", s(form.getFormNo()));
        out.put("usernames", saved);
        return out;
    }

    private void requireCanViewFormShares(OutThForm form, String actor) {
        if (canManageFormShares(form, actor)) return;
        if (outThFormOperations.isFormSharedTo(form.getId(), actor)) return;
        throw new IllegalArgumentException("无权查看该单据分享");
    }

    private boolean canManageFormShares(OutThForm form, String actor) {
        if (form == null || s(actor).isEmpty()) return false;
        if (isSuperAdmin(actor)) return true;
        return actor.equalsIgnoreCase(s(form.getCreatedBy()));
    }

    private List<String> normalizeShareUsernames(List<String> usernames, String creator) {
        LinkedHashSet<String> unique = new LinkedHashSet<>();
        if (usernames == null) return new ArrayList<>();
        for (String raw : usernames) {
            String u = s(raw);
            if (u.isEmpty()) continue;
            if (u.equalsIgnoreCase(creator)) continue;
            OutThPageAdmin admin = outThPageAdminMapper.selectFirstByUsername(u);
            if (admin == null) {
                throw new IllegalArgumentException("用户未授权外发泰国页面，无法分享：" + u);
            }
            unique.add(s(admin.getUsername()).isEmpty() ? u : s(admin.getUsername()));
        }
        return new ArrayList<>(unique);
    }
}
