package com.poi.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.poi.demandplan.DemandPlanPlanOutputFormulaRunner;
import com.poi.entity.DemandPlanChangeDataLog;
import com.poi.entity.DemandPlanCellNote;
import com.poi.entity.DemandPlanData;
import com.poi.mapper.DemandPlanCellNoteMapper;
import com.poi.mapper.DemandPlanDataMapper;
import com.poi.util.DemandPlanYieldMatchKeys;
import com.poi.util.LPlanWeekHeaderKeys;
import com.poi.mapper.DemandPlanChangeDataLogMapper;
import com.poi.service.DemandPlanService;
import com.poi.service.DemandPlanYieldService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;
import java.util.regex.Pattern;

/**
 * 需求计划服务实现（demandPlan 页面专用）
 */
@Slf4j
@Service
public class DemandPlanServiceImpl implements DemandPlanService {

    private static final Pattern DATE_COLUMN_PATTERN = Pattern.compile("^\\d{4}/\\d{1,2}/\\d{1,2}$");

    @Autowired
    private DemandPlanDataMapper demandPlanDataMapper;

    @Autowired
    private DemandPlanChangeDataLogMapper demandPlanChangeDataLogMapper;

    @Autowired
    private DemandPlanCellNoteMapper demandPlanCellNoteMapper;

    @Autowired
    private DemandPlanYieldService demandPlanYieldService;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public List<Map<String, Object>> listByYear(Integer year, String pc) {
        if (year == null) {
            return Collections.emptyList();
        }
        String pcNorm = pc != null ? pc.trim() : "";
        List<DemandPlanData> list = demandPlanDataMapper.selectByYear(year);
        List<Map<String, Object>> result = new ArrayList<>();
        for (DemandPlanData e : list) {
            Map<String, Object> row = entityToMap(e);
            if (!pcNorm.isEmpty()) {
                String rowPc = String.valueOf(row.getOrDefault("PC", "")).trim();
                if (!Objects.equals(rowPc, pcNorm)) continue;
            }
            result.add(row);
        }
        enrichRowNoteColumns(result, year, year);
        return result;
    }

    @Override
    public List<Map<String, Object>> listByYearRange(Integer startYear, Integer endYear, String keyword, String pc) {
        if (startYear == null || endYear == null) {
            return Collections.emptyList();
        }
        String pcNorm = pc != null ? pc.trim() : "";
        int from = Math.min(startYear, endYear);
        int to = Math.max(startYear, endYear);
        List<DemandPlanData> list = demandPlanDataMapper.selectByYearRange(from, to);
        List<Map<String, Object>> result = new ArrayList<>();
        for (DemandPlanData e : list) {
            Map<String, Object> row = entityToMap(e);
            if (!pcNorm.isEmpty()) {
                String rowPc = String.valueOf(row.getOrDefault("PC", "")).trim();
                if (!Objects.equals(rowPc, pcNorm)) continue;
            }
            if (matchesKeyword(row, keyword)) {
                result.add(row);
            }
        }
        enrichRowNoteColumns(result, from, to);
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> saveProjects(List<Map<String, Object>> dataList, Integer year) {
        int insertCount = 0;
        int skipCount = 0;
        int failCount = 0;
        List<String> failMessages = new ArrayList<>();
        String operationId = newOperationId();
        if (year == null) {
            return resultMapWithSkip(0, 0, dataList != null ? dataList.size() : 0, 0, Collections.singletonList("年份不能为空"));
        }
        Map<String, Integer> projectSortOrderCache = new HashMap<>();
        int[] nextProjectSortOrder = new int[] { initNextProjectSortOrder(year) };
        for (Map<String, Object> data : dataList) {
            try {
                String pc = str(data.get("PC"));
                String productGroup = str(data.get("产品组"));
                String pm = str(data.get("PM"));
                String projectName = str(data.get("项目名称"));
                String projectCode = str(data.get("项目代码"));
                String site = str(data.get("厂区"));
                String lineType = str(data.get("线别"));
                String process = str(data.get("制程"));
                String item = str(data.get("Item"));
                if (!StringUtils.hasText(projectName) && !StringUtils.hasText(projectCode)) {
                    failCount++;
                    failMessages.add("项目名称与项目代码不能同时为空");
                    continue;
                }
                DemandPlanData existing = demandPlanDataMapper.selectByUniqueKey(year, pc, productGroup, pm, projectName, projectCode, site, lineType, process, item);
                if (existing != null) {
                    if (existing.getProjectSortOrder() != null) {
                        projectSortOrderCache.put(buildProjectKey(existing.getPc(), existing.getProductGroup(), existing.getPm(),
                                existing.getProjectName(), existing.getProjectCode(), existing.getSite(), existing.getLineType(), existing.getProcess()),
                                existing.getProjectSortOrder());
                    }
                    skipCount++;
                    continue;
                }
                LocalDateTime now = LocalDateTime.now();
                DemandPlanData entity = new DemandPlanData();
                entity.setYear(year);
                fillBaseFields(entity, data);
                entity.setProjectSortOrder(resolveProjectSortOrder(year, data, projectSortOrderCache, nextProjectSortOrder));
                entity.setPeriodData("{}");
                entity.setCreatedAt(now);
                entity.setUpdatedAt(now);
                demandPlanDataMapper.insert(entity);
                insertChangeDataLogQuiet(entity, operationId, "INSERT", Collections.emptyList(), "{}",
                        StringUtils.hasText(entity.getPeriodData()) ? entity.getPeriodData() : "{}", now);
                insertCount++;
            } catch (Exception e) {
                log.warn("保存需求计划行失败", e);
                failCount++;
                failMessages.add(e.getMessage());
            }
        }
        return resultMapWithSkip(insertCount, 0, failCount, skipCount, failMessages);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> saveChangeData(List<Map<String, Object>> dataList, Integer year) {
        int insertCount = 0;
        int updateCount = 0;
        int skipCount = 0;
        int failCount = 0;
        List<String> failMessages = new ArrayList<>();
        String operationId = newOperationId();
        if (year == null) {
            return resultMapWithSkip(0, 0, dataList != null ? dataList.size() : 0, 0, Collections.singletonList("年份不能为空"));
        }
        Map<String, Integer> projectSortOrderCache = new HashMap<>();
        int[] nextProjectSortOrder = new int[] { initNextProjectSortOrder(year) };
        for (Map<String, Object> data : dataList) {
            try {
                String pc = str(data.get("PC"));
                String productGroup = str(data.get("产品组"));
                String pm = str(data.get("PM"));
                String projectName = str(data.get("项目名称"));
                String projectCode = str(data.get("项目代码"));
                String site = str(data.get("厂区"));
                String lineType = str(data.get("线别"));
                String process = str(data.get("制程"));
                String item = str(data.get("Item"));
                if (!StringUtils.hasText(projectName) && !StringUtils.hasText(projectCode)) {
                    failCount++;
                    failMessages.add("项目名称与项目代码不能同时为空");
                    continue;
                }
                DemandPlanData existing = demandPlanDataMapper.selectByUniqueKey(year, pc, productGroup, pm, projectName, projectCode, site, lineType, process, item);
                Map<String, String> periodMap = new LinkedHashMap<>();
                for (Map.Entry<String, Object> entry : data.entrySet()) {
                    String key = entry.getKey();
                    if (key != null && DATE_COLUMN_PATTERN.matcher(key).matches()) {
                        periodMap.put(key, entry.getValue() != null ? String.valueOf(entry.getValue()) : "");
                    }
                }
                String periodJson = objectMapper.writeValueAsString(periodMap);
                LocalDateTime now = LocalDateTime.now();
                if (existing != null) {
                    String mergedPeriodJson = mergePeriodDataJson(existing.getPeriodData(), periodMap);
                    // 记录变更日志：变更前 = existing.period_data（修改前的快照）
                    try {
                        String beforePeriodJson = existing.getPeriodData();
                        if (!StringUtils.hasText(beforePeriodJson)) beforePeriodJson = "{}";

                        boolean parseFailed = false;
                        Map<String, Object> beforeMap = Collections.emptyMap();
                        try {
                            beforeMap = objectMapper.readValue(beforePeriodJson, new TypeReference<Map<String, Object>>() {});
                            if (beforeMap == null) beforeMap = Collections.emptyMap();
                        } catch (Exception parseEx) {
                            // period_before 解析失败：无法精确计算变更列，至少将全部 period keys 记为 changed，保证“完整日志”
                            parseFailed = true;
                            beforeMap = Collections.emptyMap();
                        }

                        List<String> changedKeys = new ArrayList<>();
                        if (parseFailed) {
                            changedKeys.addAll(periodMap.keySet());
                        } else {
                            for (Map.Entry<String, String> e : periodMap.entrySet()) {
                                String key = e.getKey();
                                String afterVal = e.getValue() != null ? e.getValue() : "";
                                String beforeVal = "";
                                if (beforeMap != null && beforeMap.containsKey(key) && beforeMap.get(key) != null) {
                                    beforeVal = String.valueOf(beforeMap.get(key));
                                }
                                if (!Objects.equals(beforeVal, afterVal)) changedKeys.add(key);
                            }
                        }

                        DemandPlanChangeDataLog logEntity = new DemandPlanChangeDataLog();
                        logEntity.setYear(year);
                        logEntity.setOperationId(operationId);
                        fillBaseFieldsForLog(logEntity, data);
                        logEntity.setChangeType("UPDATE");
                        logEntity.setChangedPeriodKeys(objectMapper.writeValueAsString(changedKeys));
                        logEntity.setPeriodBefore(beforePeriodJson);
                        logEntity.setPeriodAfter(mergedPeriodJson);
                        logEntity.setCreatedAt(now);
                        demandPlanChangeDataLogMapper.insert(logEntity);
                    } catch (Exception logEx) {
                        // 日志不应阻断主业务：尽量保存变更数据
                        log.warn("保存变更数据日志失败（已跳过日志）", logEx);
                    }

                    // 已存在：视为“变更数据更新”，允许修改日期列以及基础字段
                    fillBaseFields(existing, data);
                    if (existing.getProjectSortOrder() == null) {
                        existing.setProjectSortOrder(resolveProjectSortOrder(year, data, projectSortOrderCache, nextProjectSortOrder));
                    }
                    existing.setPeriodData(mergedPeriodJson);
                    existing.setPeriodCellSource(buildPersistedPeriodCellSource(mergedPeriodJson, existing.getPeriodCellSource(), data, item));
                    existing.setUpdatedAt(now);
                    demandPlanDataMapper.updateById(existing);
                    updateCount++;
                } else {
                    // 记录变更日志：新增前默认为空
                    try {
                        List<String> changedKeys = new ArrayList<>();
                        for (Map.Entry<String, String> e : periodMap.entrySet()) {
                            String key = e.getKey();
                            String afterVal = e.getValue() != null ? e.getValue() : "";
                            if (!Objects.equals(afterVal, "")) changedKeys.add(key);
                        }

                        DemandPlanChangeDataLog logEntity = new DemandPlanChangeDataLog();
                        logEntity.setYear(year);
                        logEntity.setOperationId(operationId);
                        fillBaseFieldsForLog(logEntity, data);
                        logEntity.setChangeType("INSERT");
                        logEntity.setChangedPeriodKeys(objectMapper.writeValueAsString(changedKeys));
                        logEntity.setPeriodBefore("{}");
                        logEntity.setPeriodAfter(periodJson);
                        logEntity.setCreatedAt(now);
                        demandPlanChangeDataLogMapper.insert(logEntity);
                    } catch (Exception logEx) {
                        log.warn("保存变更数据日志失败（已跳过日志）", logEx);
                    }

                    // 不存在：视为新增一条变更数据
                    DemandPlanData entity = new DemandPlanData();
                    entity.setYear(year);
                    fillBaseFields(entity, data);
                    entity.setProjectSortOrder(resolveProjectSortOrder(year, data, projectSortOrderCache, nextProjectSortOrder));
                    entity.setPeriodData(periodJson);
                    entity.setPeriodCellSource(buildPersistedPeriodCellSource(periodJson, null, data, item));
                    entity.setCreatedAt(now);
                    entity.setUpdatedAt(now);
                    demandPlanDataMapper.insert(entity);
                    insertCount++;
                }
            } catch (Exception e) {
                log.warn("保存需求计划变更行失败", e);
                failCount++;
                failMessages.add(e.getMessage());
            }
        }
        return resultMapWithSkip(insertCount, updateCount, failCount, skipCount, failMessages);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> updateProjects(List<Map<String, Object>> dataList, Integer year) {
        int updateCount = 0;
        int skipCount = 0;
        int failCount = 0;
        List<String> failMessages = new ArrayList<>();
        String operationId = newOperationId();
        if (year == null) {
            return resultMapWithSkip(0, 0, dataList != null ? dataList.size() : 0, 0, Collections.singletonList("年份不能为空"));
        }
        Set<String> yieldKeysAccum = new LinkedHashSet<>();
        for (Map<String, Object> data : dataList) {
            try {
                String oldPc = str(data.get("__old_PC"));
                String oldProductGroup = str(data.get("__old_产品组"));
                String oldPm = str(data.get("__old_PM"));
                String oldProjectName = str(data.get("__old_项目名称"));
                String oldProjectCode = str(data.get("__old_项目代码"));
                String oldSite = str(data.get("__old_厂区"));
                String oldLineType = str(data.get("__old_线别"));
                String oldProcess = str(data.get("__old_制程"));
                String oldProcessCycle = str(data.get("__old_制程周期"));

                String newPc = str(data.get("PC"));
                String newProductGroup = str(data.get("产品组"));
                String newPm = str(data.get("PM"));
                String newProjectName = str(data.get("项目名称"));
                String newProjectCode = str(data.get("项目代码"));
                String newSite = str(data.get("厂区"));
                String newLineType = str(data.get("线别"));
                String newProcess = str(data.get("制程"));
                String newProcessCycle = str(data.get("制程周期"));

                if (!StringUtils.hasText(newProjectName) && !StringUtils.hasText(newProjectCode)) {
                    failCount++;
                    failMessages.add("项目名称与项目代码不能同时为空");
                    continue;
                }

                boolean unchanged =
                        Objects.equals(oldPc, newPc) &&
                        Objects.equals(oldProductGroup, newProductGroup) &&
                        Objects.equals(oldPm, newPm) &&
                        Objects.equals(oldProjectName, newProjectName) &&
                        Objects.equals(oldProjectCode, newProjectCode) &&
                        Objects.equals(oldSite, newSite) &&
                        Objects.equals(oldLineType, newLineType) &&
                        Objects.equals(oldProcess, newProcess) &&
                        Objects.equals(oldProcessCycle, newProcessCycle);
                if (unchanged) {
                    skipCount++;
                    continue;
                }

                List<DemandPlanData> beforeRows = demandPlanDataMapper.selectByYearAndProject(
                        year,
                        oldPc, oldProductGroup, oldPm, oldProjectName, oldProjectCode, oldSite, oldLineType, oldProcess
                );
                int affected = demandPlanDataMapper.updateProjectByOldKey(
                        year,
                        oldPc, oldProductGroup, oldPm, oldProjectName, oldProjectCode, oldSite, oldLineType, oldProcess,
                        newPc, newProductGroup, newPm, newProjectName, newProjectCode, newSite, newLineType, newProcess, newProcessCycle
                );
                if (affected > 0) {
                    LocalDateTime now = LocalDateTime.now();
                    if (beforeRows != null && !beforeRows.isEmpty()) {
                        yieldKeysAccum.addAll(collectYieldFiveKeysFromPlanOutputEntities(beforeRows));
                        List<DemandPlanData> afterRows = demandPlanDataMapper.selectByYearAndProject(
                                year,
                                newPc, newProductGroup, newPm, newProjectName, newProjectCode, newSite, newLineType, newProcess
                        );
                        Map<Long, DemandPlanData> afterById = new HashMap<>();
                        if (afterRows != null) {
                            for (DemandPlanData a : afterRows) {
                                afterById.put(a.getId(), a);
                            }
                        }
                        for (DemandPlanData b : beforeRows) {
                            DemandPlanData a = afterById.get(b.getId());
                            if (a == null) {
                                continue;
                            }
                            String pb = StringUtils.hasText(b.getPeriodData()) ? b.getPeriodData() : "{}";
                            String pa = StringUtils.hasText(a.getPeriodData()) ? a.getPeriodData() : "{}";
                            insertChangeDataLogQuiet(a, operationId, "UPDATE", diffPeriodDataKeys(pb, pa), pb, pa, now);
                        }
                    }
                    updateCount += affected;
                } else {
                    skipCount++;
                }
            } catch (Exception e) {
                log.warn("变更项目信息失败", e);
                failCount++;
                failMessages.add(e.getMessage());
            }
        }
        if (!yieldKeysAccum.isEmpty()) {
            try {
                int rec = recalculatePlanOutputFormulasForYieldKeys(year, yieldKeysAccum);
                log.debug("updateProjects: scoped plan output recalc updatedRows={}", rec);
            } catch (RuntimeException e) {
                throw e;
            } catch (Exception e) {
                throw new IllegalStateException("项目信息更新后 Plan Output 后端重算失败: " + e.getMessage(), e);
            }
        }
        return resultMapWithSkip(0, updateCount, failCount, skipCount, failMessages);
    }

    @Override
    public Map<String, Object> listChangeDataLogsPage(Integer startYear, Integer endYear, Integer pageNum, Integer pageSize,
                                                      LocalDateTime timeStart, LocalDateTime timeEnd) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (startYear == null || endYear == null) {
            out.put("total", 0L);
            out.put("list", Collections.emptyList());
            return out;
        }
        int sy = Math.min(startYear, endYear);
        int ey = Math.max(startYear, endYear);
        int pn = pageNum == null || pageNum < 1 ? 1 : pageNum;
        int ps = pageSize == null || pageSize < 1 ? 20 : Math.min(pageSize, 500);

        LambdaQueryWrapper<DemandPlanChangeDataLog> w = new LambdaQueryWrapper<>();
        w.ge(DemandPlanChangeDataLog::getYear, sy).le(DemandPlanChangeDataLog::getYear, ey);
        if (timeStart != null) {
            w.ge(DemandPlanChangeDataLog::getCreatedAt, timeStart);
        }
        if (timeEnd != null) {
            w.le(DemandPlanChangeDataLog::getCreatedAt, timeEnd);
        }
        w.orderByDesc(DemandPlanChangeDataLog::getId);
        List<DemandPlanChangeDataLog> records = demandPlanChangeDataLogMapper.selectList(w);

        LinkedHashMap<String, Map<String, Object>> grouped = new LinkedHashMap<>();
        Map<String, LinkedHashSet<String>> groupedKeys = new HashMap<>();
        Map<String, LinkedHashSet<String>> groupedProjectKeys = new HashMap<>();
        Map<String, LinkedHashSet<String>> groupedItems = new HashMap<>();
        for (DemandPlanChangeDataLog e : records) {
            String opKey = StringUtils.hasText(e.getOperationId()) ? e.getOperationId() : ("LEGACY-" + e.getId());
            Map<String, Object> agg = grouped.get(opKey);
            if (agg == null) {
                agg = new LinkedHashMap<>();
                agg.put("id", e.getId());
                agg.put("operationId", opKey);
                agg.put("year", e.getYear());
                agg.put("changeType", e.getChangeType());
                agg.put("createdAt", e.getCreatedAt());
                agg.put("PC", e.getPc());
                agg.put("产品组", e.getProductGroup());
                agg.put("PM", e.getPm());
                agg.put("项目名称", e.getProjectName());
                agg.put("项目代码", e.getProjectCode());
                agg.put("厂区", e.getSite());
                agg.put("线别", e.getLineType());
                agg.put("制程", e.getProcess());
                agg.put("制程周期", e.getProcessCycle());
                agg.put("Item", e.getItem());
                agg.put("affectedRows", 1);
                agg.put("obsolete", Boolean.TRUE.equals(e.getObsolete()));
                grouped.put(opKey, agg);
                groupedKeys.put(opKey, new LinkedHashSet<>());
                groupedProjectKeys.put(opKey, new LinkedHashSet<>());
                groupedItems.put(opKey, new LinkedHashSet<>());
            } else {
                int c = ((Number) agg.get("affectedRows")).intValue();
                agg.put("affectedRows", c + 1);
                String oldType = String.valueOf(agg.get("changeType"));
                if (!Objects.equals(oldType, e.getChangeType())) {
                    agg.put("changeType", "MIXED");
                }
                boolean ob = Boolean.TRUE.equals(agg.get("obsolete")) && Boolean.TRUE.equals(e.getObsolete());
                agg.put("obsolete", ob);
            }
            String pKey = String.join("\t",
                    str(e.getPc()), str(e.getProductGroup()), str(e.getPm()), str(e.getProjectName()), str(e.getProjectCode()),
                    str(e.getSite()), str(e.getLineType()), str(e.getProcess()));
            groupedProjectKeys.get(opKey).add(pKey);
            groupedItems.get(opKey).add(str(e.getItem()));
            try {
                List<String> keyList = objectMapper.readValue(
                        StringUtils.hasText(e.getChangedPeriodKeys()) ? e.getChangedPeriodKeys() : "[]",
                        new TypeReference<List<String>>() {});
                if (keyList != null) {
                    groupedKeys.get(opKey).addAll(keyList);
                }
            } catch (Exception ignore) {
            }
        }

        List<Map<String, Object>> merged = new ArrayList<>();
        for (Map.Entry<String, Map<String, Object>> en : grouped.entrySet()) {
            Map<String, Object> m = en.getValue();
            LinkedHashSet<String> keySet = groupedKeys.get(en.getKey());
            LinkedHashSet<String> projectSet = groupedProjectKeys.get(en.getKey());
            LinkedHashSet<String> itemSet = groupedItems.get(en.getKey());
            List<String> keys = keySet == null ? Collections.emptyList() : new ArrayList<>(keySet);
            try {
                m.put("changedPeriodKeys", objectMapper.writeValueAsString(keys));
            } catch (Exception e) {
                m.put("changedPeriodKeys", "[]");
            }
            m.put("changedPeriodCount", keys.size());
            int projectCount = projectSet == null ? 0 : projectSet.size();
            m.put("affectedProjects", projectCount);
            if (projectCount > 1) {
                m.put("项目名称", "多项目(" + projectCount + ")");
                m.put("项目代码", "-");
            }
            int itemCount = itemSet == null ? 0 : itemSet.size();
            if (itemCount > 1) {
                m.put("Item", "多Item(" + itemCount + ")");
            }
            merged.add(m);
        }

        int total = merged.size();
        int from = Math.max(0, (pn - 1) * ps);
        int to = Math.min(total, from + ps);
        List<Map<String, Object>> pageList = from >= to ? Collections.emptyList() : merged.subList(from, to);
        out.put("total", total);
        out.put("list", pageList);
        return out;
    }

    @Override
    public Map<String, Object> getChangeDataLogDetail(Long id) {
        if (id == null) return Collections.emptyMap();
        DemandPlanChangeDataLog e = demandPlanChangeDataLogMapper.selectById(id);
        if (e == null) return Collections.emptyMap();
        List<DemandPlanChangeDataLog> logs;
        if (StringUtils.hasText(e.getOperationId())) {
            logs = demandPlanChangeDataLogMapper.selectByOperationId(e.getOperationId());
        } else {
            logs = Collections.singletonList(e);
        }
        if (logs == null || logs.isEmpty()) {
            logs = Collections.singletonList(e);
        }

        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", e.getId());
        m.put("operationId", StringUtils.hasText(e.getOperationId()) ? e.getOperationId() : ("LEGACY-" + e.getId()));
        m.put("year", e.getYear());
        m.put("createdAt", e.getCreatedAt());
        m.put("obsolete", Boolean.TRUE.equals(e.getObsolete()));

        LinkedHashSet<String> types = new LinkedHashSet<>();
        LinkedHashSet<String> projects = new LinkedHashSet<>();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (DemandPlanChangeDataLog x : logs) {
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("id", x.getId());
            r.put("year", x.getYear());
            r.put("changeType", x.getChangeType());
            r.put("createdAt", x.getCreatedAt());
            r.put("PC", x.getPc());
            r.put("产品组", x.getProductGroup());
            r.put("PM", x.getPm());
            r.put("项目名称", x.getProjectName());
            r.put("项目代码", x.getProjectCode());
            r.put("厂区", x.getSite());
            r.put("线别", x.getLineType());
            r.put("制程", x.getProcess());
            r.put("制程周期", x.getProcessCycle());
            r.put("Item", x.getItem());
            r.put("changedPeriodKeys", x.getChangedPeriodKeys());
            r.put("periodBefore", x.getPeriodBefore());
            r.put("periodAfter", x.getPeriodAfter());
            r.put("obsolete", Boolean.TRUE.equals(x.getObsolete()));
            rows.add(r);

            if (StringUtils.hasText(x.getChangeType())) types.add(x.getChangeType());
            projects.add(String.join("\t",
                    str(x.getPc()), str(x.getProductGroup()), str(x.getPm()), str(x.getProjectName()), str(x.getProjectCode()),
                    str(x.getSite()), str(x.getLineType()), str(x.getProcess())));
        }

        m.put("changeType", types.size() == 1 ? types.iterator().next() : "MIXED");
        m.put("affectedRows", rows.size());
        m.put("affectedProjects", projects.size());
        m.put("rows", rows);

        // 兼容旧前端字段（取首行）
        DemandPlanChangeDataLog first = logs.get(0);
        m.put("PC", first.getPc());
        m.put("产品组", first.getProductGroup());
        m.put("PM", first.getPm());
        m.put("项目名称", first.getProjectName());
        m.put("项目代码", first.getProjectCode());
        m.put("厂区", first.getSite());
        m.put("线别", first.getLineType());
        m.put("制程", first.getProcess());
        m.put("制程周期", first.getProcessCycle());
        m.put("Item", first.getItem());
        m.put("changedPeriodKeys", first.getChangedPeriodKeys());
        m.put("periodBefore", first.getPeriodBefore());
        m.put("periodAfter", first.getPeriodAfter());
        return m;
    }

    @Override
    public Map<String, Object> previewRestoreFromChangeDataLog(Long id) {
        if (id == null) {
            throw new IllegalArgumentException("日志 id 不能为空");
        }
        DemandPlanChangeDataLog selectedLog = demandPlanChangeDataLogMapper.selectById(id);
        if (selectedLog == null) {
            throw new IllegalArgumentException("未找到该条修改记录");
        }
        if (Boolean.TRUE.equals(selectedLog.getObsolete())) {
            throw new IllegalStateException("该条记录已失效，不能用于恢复");
        }
        LinkedHashMap<String, List<DemandPlanChangeDataLog>> opLogsMap = loadRestoreOperationLogs(id, selectedLog);
        List<Map<String, Object>> previewRows = buildRestorePreviewRows(opLogsMap);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", id);
        out.put("targetOperationId", StringUtils.hasText(selectedLog.getOperationId()) ? selectedLog.getOperationId() : ("LEGACY-" + selectedLog.getId()));
        out.put("createdAt", selectedLog.getCreatedAt());
        out.put("obsolete", Boolean.TRUE.equals(selectedLog.getObsolete()));
        out.put("rows", previewRows);
        out.put("affectedRows", previewRows.size());
        out.put("affectedProjects", previewRows.stream()
                .map(x -> String.join("\t",
                        str(x.get("项目名称")), str(x.get("项目代码")), str(x.get("Item")), str(x.get("厂区")), str(x.get("线别")), str(x.get("制程"))))
                .collect(Collectors.toCollection(LinkedHashSet::new)).size());
        out.put("rolledBackOperations", new ArrayList<>(opLogsMap.keySet()));
        return out;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> restoreFromChangeDataLog(Long id) {
        if (id == null) {
            throw new IllegalArgumentException("日志 id 不能为空");
        }
        DemandPlanChangeDataLog selectedLog = demandPlanChangeDataLogMapper.selectById(id);
        if (selectedLog == null) {
            throw new IllegalArgumentException("未找到该条修改记录");
        }
        if (Boolean.TRUE.equals(selectedLog.getObsolete())) {
            throw new IllegalStateException("该条记录已失效，不能用于恢复");
        }
        long maxIdBefore = demandPlanChangeDataLogMapper.selectMaxId();
        LocalDateTime now = LocalDateTime.now();
        // 语义：按列表顺序（从最新到所选）逐条恢复，包含所选记录自身
        LinkedHashMap<String, List<DemandPlanChangeDataLog>> opLogsMap = loadRestoreOperationLogs(id, selectedLog);

        int marked = 0;
        int rolledBackRows = 0;
        List<String> rolledBackOps = new ArrayList<>();
        for (Map.Entry<String, List<DemandPlanChangeDataLog>> en : opLogsMap.entrySet()) {
            String opKey = en.getKey();
            List<DemandPlanChangeDataLog> opLogs = en.getValue();
            for (DemandPlanChangeDataLog x : opLogs) {
                String changeType = x.getChangeType() != null ? x.getChangeType().trim().toUpperCase() : "";
                DemandPlanData existing = demandPlanDataMapper.selectByUniqueKey(
                        x.getYear(),
                        x.getPc(),
                        x.getProductGroup(),
                        x.getPm(),
                        x.getProjectName(),
                        x.getProjectCode(),
                        x.getSite(),
                        x.getLineType(),
                        x.getProcess(),
                        x.getItem()
                );
                if ("INSERT".equals(changeType)) {
                    if (existing != null && existing.getId() != null) {
                        demandPlanDataMapper.deleteById(existing.getId());
                    }
                } else {
                    String periodJson = normalizePeriodJsonForRestore(x.getPeriodBefore());
                    if (existing == null) {
                        DemandPlanData entity = new DemandPlanData();
                        entity.setYear(x.getYear());
                        copyBaseFieldsFromChangeLog(x, entity);
                        entity.setPeriodData(periodJson);
                        entity.setPeriodCellSource(buildPersistedPeriodCellSource(periodJson, null, stubItemData(x.getItem()), str(x.getItem())));
                        entity.setCreatedAt(now);
                        entity.setUpdatedAt(now);
                        demandPlanDataMapper.insert(entity);
                    } else {
                        copyBaseFieldsFromChangeLog(x, existing);
                        existing.setPeriodData(periodJson);
                        existing.setPeriodCellSource(buildPersistedPeriodCellSource(periodJson, null, stubItemData(x.getItem()), str(x.getItem())));
                        existing.setUpdatedAt(now);
                        demandPlanDataMapper.updateById(existing);
                    }
                }
                rolledBackRows++;
                marked += demandPlanChangeDataLogMapper.markObsoleteNewerSameRow(
                        x.getId(),
                        maxIdBefore,
                        x.getYear(),
                        x.getPc(),
                        x.getProductGroup(),
                        x.getPm(),
                        x.getProjectName(),
                        x.getProjectCode(),
                        x.getSite(),
                        x.getLineType(),
                        x.getProcess(),
                        x.getProcessCycle(),
                        x.getItem()
                );
            }
            if (opKey.startsWith("LEGACY-")) {
                Long legacyId = Long.parseLong(opKey.substring("LEGACY-".length()));
                marked += demandPlanChangeDataLogMapper.markObsoleteById(legacyId);
            } else {
                marked += demandPlanChangeDataLogMapper.markObsoleteByOperationId(opKey);
            }
            rolledBackOps.add(opKey);
        }

        // 回滚行为自身追加一条日志，说明本次回滚了哪些批次
        try {
            DemandPlanChangeDataLog rollbackLog = new DemandPlanChangeDataLog();
            rollbackLog.setYear(selectedLog.getYear() != null ? selectedLog.getYear() : 0);
            rollbackLog.setOperationId(newOperationId());
            rollbackLog.setChangeType("ROLLBACK");
            rollbackLog.setChangedPeriodKeys(objectMapper.writeValueAsString(rolledBackOps));
            rollbackLog.setPeriodBefore("{}");
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("targetLogId", id);
            payload.put("targetOperationId", StringUtils.hasText(selectedLog.getOperationId()) ? selectedLog.getOperationId() : ("LEGACY-" + selectedLog.getId()));
            payload.put("rolledBackOperationIds", rolledBackOps);
            payload.put("rolledBackCount", rolledBackOps.size());
            rollbackLog.setPeriodAfter(objectMapper.writeValueAsString(payload));
            rollbackLog.setCreatedAt(now);
            rollbackLog.setObsolete(false);
            demandPlanChangeDataLogMapper.insert(rollbackLog);
        } catch (Exception ex) {
            log.warn("写入回滚说明日志失败（不影响主流程）", ex);
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("restoredLogId", id);
        out.put("restoredRows", rolledBackRows);
        out.put("rolledBackOperations", rolledBackOps);
        out.put("markedObsoleteCount", marked);
        return out;
    }

    private LinkedHashMap<String, List<DemandPlanChangeDataLog>> loadRestoreOperationLogs(Long id, DemandPlanChangeDataLog selectedLog) {
        List<DemandPlanChangeDataLog> newerRaw = demandPlanChangeDataLogMapper.selectActiveAfterId(id);
        LinkedHashMap<String, List<DemandPlanChangeDataLog>> opLogsMap = new LinkedHashMap<>();
        if (newerRaw != null) {
            for (DemandPlanChangeDataLog x : newerRaw) {
                String opKey = StringUtils.hasText(x.getOperationId()) ? x.getOperationId() : ("LEGACY-" + x.getId());
                if (opLogsMap.containsKey(opKey)) continue;
                List<DemandPlanChangeDataLog> one = StringUtils.hasText(x.getOperationId())
                        ? demandPlanChangeDataLogMapper.selectByOperationId(x.getOperationId())
                        : Collections.singletonList(x);
                if (one == null || one.isEmpty()) one = Collections.singletonList(x);
                opLogsMap.put(opKey, one);
            }
        }

        String selectedOpKey = StringUtils.hasText(selectedLog.getOperationId()) ? selectedLog.getOperationId() : ("LEGACY-" + selectedLog.getId());
        if (!opLogsMap.containsKey(selectedOpKey)) {
            List<DemandPlanChangeDataLog> selectedRows = StringUtils.hasText(selectedLog.getOperationId())
                    ? demandPlanChangeDataLogMapper.selectByOperationId(selectedLog.getOperationId())
                    : Collections.singletonList(selectedLog);
            if (selectedRows == null || selectedRows.isEmpty()) selectedRows = Collections.singletonList(selectedLog);
            opLogsMap.put(selectedOpKey, selectedRows);
        }
        if (opLogsMap.isEmpty()) {
            throw new IllegalStateException("没有可恢复的数据");
        }
        return opLogsMap;
    }

    private List<Map<String, Object>> buildRestorePreviewRows(LinkedHashMap<String, List<DemandPlanChangeDataLog>> opLogsMap) {
        class DiffAgg {
            String pc;
            String productGroup;
            String pm;
            String projectName;
            String projectCode;
            String item;
            String site;
            String lineType;
            String process;
            String key;
            String label;
            String beforeVal;
            String afterVal;
        }
        LinkedHashMap<String, DiffAgg> aggMap = new LinkedHashMap<>();
        for (Map.Entry<String, List<DemandPlanChangeDataLog>> en : opLogsMap.entrySet()) {
            List<DemandPlanChangeDataLog> opLogs = en.getValue();
            if (opLogs == null) continue;
            for (DemandPlanChangeDataLog logRow : opLogs) {
                Map<String, String> beforeObj = safeReadPeriodValueMap(logRow.getPeriodBefore());
                Map<String, String> afterObj = safeReadPeriodValueMap(logRow.getPeriodAfter());
                LinkedHashSet<String> keys = collectChangedKeys(logRow.getChangedPeriodKeys(), beforeObj, afterObj);
                for (String weekKey : keys) {
                    String b = beforeObj.getOrDefault(weekKey, "");
                    String a = afterObj.getOrDefault(weekKey, "");
                    if (Objects.equals(b, a)) continue;
                    String rowKey = String.join("\t",
                            str(logRow.getProjectName()), str(logRow.getProjectCode()), str(logRow.getItem()),
                            str(logRow.getSite()), str(logRow.getLineType()), str(logRow.getProcess()), str(weekKey));
                    DiffAgg agg = aggMap.get(rowKey);
                    if (agg == null) {
                        agg = new DiffAgg();
                        agg.pc = str(logRow.getPc());
                        agg.productGroup = str(logRow.getProductGroup());
                        agg.pm = str(logRow.getPm());
                        agg.projectName = str(logRow.getProjectName());
                        agg.projectCode = str(logRow.getProjectCode());
                        agg.item = str(logRow.getItem());
                        agg.site = str(logRow.getSite());
                        agg.lineType = str(logRow.getLineType());
                        agg.process = str(logRow.getProcess());
                        agg.key = weekKey;
                        agg.label = weekKey;
                        // 恢复预览语义：
                        // 变更前 = 当前值（链头/最新日志的 after）
                        // 变更后 = 回滚到目标节点后的值（链尾/最旧日志的 before）
                        agg.beforeVal = a;
                        agg.afterVal = b;
                        aggMap.put(rowKey, agg);
                    } else {
                        // 顺序为最新 -> 目标节点：after 取最后一条（目标节点）before
                        agg.afterVal = b;
                    }
                }
            }
        }

        List<Map<String, Object>> out = new ArrayList<>();
        for (DiffAgg x : aggMap.values()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("PC", x.pc);
            m.put("产品组", x.productGroup);
            m.put("PM", x.pm);
            m.put("项目名称", x.projectName);
            m.put("项目代码", x.projectCode);
            m.put("Item", x.item);
            m.put("厂区", x.site);
            m.put("线别", x.lineType);
            m.put("制程", x.process);
            m.put("key", x.key);
            m.put("label", x.label);
            m.put("beforeVal", x.beforeVal);
            m.put("afterVal", x.afterVal);
            out.add(m);
        }
        out.sort((a, b) -> {
            String ka = String.join("\t",
                    str(a.get("PC")), str(a.get("产品组")), str(a.get("PM")),
                    str(a.get("项目名称")), str(a.get("项目代码")), str(a.get("厂区")), str(a.get("线别")), str(a.get("制程")));
            String kb = String.join("\t",
                    str(b.get("PC")), str(b.get("产品组")), str(b.get("PM")),
                    str(b.get("项目名称")), str(b.get("项目代码")), str(b.get("厂区")), str(b.get("线别")), str(b.get("制程")));
            if (!Objects.equals(ka, kb)) return ka.compareTo(kb);
            int itemCmp = Integer.compare(itemDisplayRank(str(a.get("Item"))), itemDisplayRank(str(b.get("Item"))));
            if (itemCmp != 0) return itemCmp;
            return compareWeekLabel(str(a.get("key")), str(b.get("key")));
        });
        return out;
    }

    private int itemDisplayRank(String item) {
        String s = str(item).trim().toLowerCase();
        if ("plan input".equals(s)) return 1;
        if ("real input".equals(s)) return 2;
        if ("plan output".equals(s)) return 3;
        return 99;
    }

    private int compareWeekLabel(String a, String b) {
        int[] pa = parseWeekLabel(a);
        int[] pb = parseWeekLabel(b);
        if (pa == null && pb == null) return str(a).compareTo(str(b));
        if (pa == null) return 1;
        if (pb == null) return -1;
        if (pa[0] != pb[0]) return Integer.compare(pa[0], pb[0]);
        if (pa[1] != pb[1]) return Integer.compare(pa[1], pb[1]);
        return Integer.compare(pa[2], pb[2]);
    }

    private int[] parseWeekLabel(String s) {
        if (!StringUtils.hasText(s)) return null;
        String[] arr = s.trim().split("/");
        if (arr.length < 3) return null;
        try {
            return new int[] {
                    Integer.parseInt(arr[0]),
                    Integer.parseInt(arr[1]),
                    Integer.parseInt(arr[2])
            };
        } catch (Exception ignore) {
            return null;
        }
    }

    private LinkedHashSet<String> collectChangedKeys(String changedKeysJson, Map<String, String> beforeObj, Map<String, String> afterObj) {
        LinkedHashSet<String> keys = new LinkedHashSet<>();
        try {
            if (StringUtils.hasText(changedKeysJson)) {
                List<String> arr = objectMapper.readValue(changedKeysJson, new TypeReference<List<String>>() {});
                if (arr != null) keys.addAll(arr);
            }
        } catch (Exception ignore) {
        }
        keys.addAll(beforeObj.keySet());
        keys.addAll(afterObj.keySet());
        return keys;
    }

    private Map<String, String> safeReadPeriodValueMap(String json) {
        if (!StringUtils.hasText(json)) return Collections.emptyMap();
        try {
            Map<String, Object> raw = objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {});
            if (raw == null || raw.isEmpty()) return Collections.emptyMap();
            Map<String, String> out = new LinkedHashMap<>();
            for (Map.Entry<String, Object> en : raw.entrySet()) {
                out.put(str(en.getKey()), en.getValue() == null ? "" : String.valueOf(en.getValue()));
            }
            return out;
        } catch (Exception ignore) {
            return Collections.emptyMap();
        }
    }

    private static String normalizePeriodJsonForRestore(String json) {
        if (!StringUtils.hasText(json)) {
            return "{}";
        }
        String t = json.trim();
        if (!t.startsWith("{") || !t.endsWith("}")) {
            return "{}";
        }
        return t;
    }

    private static void copyBaseFieldsFromChangeLog(DemandPlanChangeDataLog log, DemandPlanData entity) {
        entity.setPc(log.getPc());
        entity.setProductGroup(log.getProductGroup());
        entity.setPm(log.getPm());
        entity.setProjectName(log.getProjectName());
        entity.setProjectCode(log.getProjectCode());
        entity.setSite(log.getSite());
        entity.setLineType(log.getLineType());
        entity.setProcess(log.getProcess());
        entity.setProcessCycle(log.getProcessCycle());
        entity.setItem(log.getItem());
    }

    @Override
    public List<Map<String, Object>> listCellNotes(Map<String, Object> key) {
        Integer year = toInteger(key.get("year"));
        if (year == null) return Collections.emptyList();
        List<DemandPlanCellNote> list = demandPlanCellNoteMapper.selectByCellKey(
                year,
                str(key.get("PC")),
                str(key.get("产品组")),
                str(key.get("PM")),
                str(key.get("项目名称")),
                str(key.get("项目代码")),
                str(key.get("厂区")),
                str(key.get("线别")),
                str(key.get("制程")),
                str(key.get("制程周期")),
                str(key.get("Item")),
                str(key.get("columnKey"))
        );
        List<Map<String, Object>> out = new ArrayList<>();
        for (DemandPlanCellNote e : list) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", e.getId());
            m.put("noteContent", e.getNoteContent());
            m.put("createdAt", e.getCreatedAt());
            out.add(m);
        }
        return out;
    }

    @Override
    public List<Map<String, Object>> listCellNoteKeys(Integer startYear, Integer endYear) {
        if (startYear == null || endYear == null) return Collections.emptyList();
        int sy = Math.min(startYear, endYear);
        int ey = Math.max(startYear, endYear);
        return demandPlanCellNoteMapper.selectCellNoteKeysByYearRange(sy, ey);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> addCellNote(Map<String, Object> payload) {
        Integer year = toInteger(payload.get("year"));
        String content = str(payload.get("noteContent"));
        if (year == null) throw new IllegalArgumentException("年份不能为空");
        if (!StringUtils.hasText(content)) throw new IllegalArgumentException("备注内容不能为空");

        DemandPlanCellNote e = new DemandPlanCellNote();
        e.setYear(year);
        e.setPc(str(payload.get("PC")));
        e.setProductGroup(str(payload.get("产品组")));
        e.setPm(str(payload.get("PM")));
        e.setProjectName(str(payload.get("项目名称")));
        e.setProjectCode(str(payload.get("项目代码")));
        e.setSite(str(payload.get("厂区")));
        e.setLineType(str(payload.get("线别")));
        e.setProcess(str(payload.get("制程")));
        e.setProcessCycle(str(payload.get("制程周期")));
        e.setItem(str(payload.get("Item")));
        e.setColumnKey(str(payload.get("columnKey")));
        e.setNoteContent(content);
        e.setCreatedAt(LocalDateTime.now());
        demandPlanCellNoteMapper.insert(e);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", e.getId());
        out.put("createdAt", e.getCreatedAt());
        return out;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean deleteCellNote(Long id) {
        if (id == null) return false;
        return demandPlanCellNoteMapper.deleteById(id) > 0;
    }

    private Map<String, Object> parseJsonObjectMap(String json) {
        if (!StringUtils.hasText(json)) {
            return Collections.emptyMap();
        }
        try {
            Map<String, Object> m = objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {});
            return m != null ? m : Collections.emptyMap();
        } catch (Exception e) {
            return Collections.emptyMap();
        }
    }

    private List<String> diffPeriodDataKeys(String beforeJson, String afterJson) {
        Map<String, Object> before = parseJsonObjectMap(StringUtils.hasText(beforeJson) ? beforeJson : "{}");
        Map<String, Object> after = parseJsonObjectMap(StringUtils.hasText(afterJson) ? afterJson : "{}");
        LinkedHashSet<String> keys = new LinkedHashSet<>();
        keys.addAll(before.keySet());
        keys.addAll(after.keySet());
        List<String> changed = new ArrayList<>();
        for (String key : keys) {
            String bv = before.containsKey(key) && before.get(key) != null ? String.valueOf(before.get(key)) : "";
            String av = after.containsKey(key) && after.get(key) != null ? String.valueOf(after.get(key)) : "";
            if (!Objects.equals(bv, av)) {
                changed.add(key);
            }
        }
        return changed;
    }

    private List<String> keysFromPeriodJson(String periodJson) {
        return new ArrayList<>(parseJsonObjectMap(StringUtils.hasText(periodJson) ? periodJson : "{}").keySet());
    }

    private String newOperationId() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    /**
     * 写入 demand_plan_change_data_log；失败不阻断主流程
     */
    private void insertChangeDataLogQuiet(DemandPlanData row, String operationId, String changeType, List<String> changedKeys,
                                          String periodBefore, String periodAfter, LocalDateTime now) {
        try {
            DemandPlanChangeDataLog logEntity = new DemandPlanChangeDataLog();
            logEntity.setYear(row.getYear());
            logEntity.setOperationId(operationId);
            logEntity.setPc(row.getPc());
            logEntity.setProductGroup(row.getProductGroup());
            logEntity.setPm(row.getPm());
            logEntity.setProjectName(row.getProjectName());
            logEntity.setProjectCode(row.getProjectCode());
            logEntity.setSite(row.getSite());
            logEntity.setLineType(row.getLineType());
            logEntity.setProcess(row.getProcess());
            logEntity.setProcessCycle(row.getProcessCycle());
            logEntity.setItem(row.getItem());
            logEntity.setChangeType(changeType);
            logEntity.setChangedPeriodKeys(objectMapper.writeValueAsString(changedKeys != null ? changedKeys : Collections.emptyList()));
            logEntity.setPeriodBefore(periodBefore != null ? periodBefore : "{}");
            logEntity.setPeriodAfter(periodAfter != null ? periodAfter : "{}");
            logEntity.setCreatedAt(now != null ? now : LocalDateTime.now());
            demandPlanChangeDataLogMapper.insert(logEntity);
        } catch (Exception e) {
            log.warn("保存变更数据日志失败（已跳过日志）", e);
        }
    }

    private void fillBaseFields(DemandPlanData entity, Map<String, Object> data) {
        entity.setPc(str(data.get("PC")));
        entity.setProductGroup(str(data.get("产品组")));
        entity.setPm(str(data.get("PM")));
        entity.setProjectName(str(data.get("项目名称")));
        entity.setProjectCode(str(data.get("项目代码")));
        entity.setSite(str(data.get("厂区")));
        entity.setLineType(str(data.get("线别")));
        entity.setProcess(str(data.get("制程")));
        entity.setProcessCycle(str(data.get("制程周期")));
        entity.setItem(str(data.get("Item")));
    }

    private int initNextProjectSortOrder(Integer year) {
        Integer max = demandPlanDataMapper.selectMaxProjectSortOrderByYear(year);
        int start = max == null ? 1 : (max + 1);
        return Math.max(start, 1);
    }

    private Integer resolveProjectSortOrder(Integer year, Map<String, Object> data,
                                            Map<String, Integer> cache, int[] nextOrderRef) {
        String pc = str(data.get("PC"));
        String productGroup = str(data.get("产品组"));
        String pm = str(data.get("PM"));
        String projectName = str(data.get("项目名称"));
        String projectCode = str(data.get("项目代码"));
        String site = str(data.get("厂区"));
        String lineType = str(data.get("线别"));
        String process = str(data.get("制程"));
        String key = buildProjectKey(pc, productGroup, pm, projectName, projectCode, site, lineType, process);
        Integer hit = cache.get(key);
        if (hit != null) return hit;

        List<DemandPlanData> sameProject = demandPlanDataMapper.selectByYearAndProject(
                year, pc, productGroup, pm, projectName, projectCode, site, lineType, process
        );
        if (sameProject != null && !sameProject.isEmpty()) {
            Integer existingOrder = sameProject.get(0).getProjectSortOrder();
            if (existingOrder != null) {
                cache.put(key, existingOrder);
                return existingOrder;
            }
            int assigned = nextOrderRef[0]++;
            demandPlanDataMapper.updateProjectSortOrderByProject(
                    year, pc, productGroup, pm, projectName, projectCode, site, lineType, process, assigned
            );
            cache.put(key, assigned);
            return assigned;
        }

        int assigned = nextOrderRef[0]++;
        cache.put(key, assigned);
        return assigned;
    }

    private String buildProjectKey(String pc, String productGroup, String pm, String projectName,
                                   String projectCode, String site, String lineType, String process) {
        return String.join("\t",
                str(pc), str(productGroup), str(pm), str(projectName),
                str(projectCode), str(site), str(lineType), str(process));
    }

    private void fillBaseFieldsForLog(DemandPlanChangeDataLog entity, Map<String, Object> data) {
        entity.setPc(str(data.get("PC")));
        entity.setProductGroup(str(data.get("产品组")));
        entity.setPm(str(data.get("PM")));
        entity.setProjectName(str(data.get("项目名称")));
        entity.setProjectCode(str(data.get("项目代码")));
        entity.setSite(str(data.get("厂区")));
        entity.setLineType(str(data.get("线别")));
        entity.setProcess(str(data.get("制程")));
        entity.setProcessCycle(str(data.get("制程周期")));
        entity.setItem(str(data.get("Item")));
    }

    private Map<String, String> readPeriodSourceMap(String json) {
        if (!StringUtils.hasText(json)) {
            return new LinkedHashMap<>();
        }
        try {
            Map<String, String> m = objectMapper.readValue(json, new TypeReference<Map<String, String>>() {});
            return m != null ? new LinkedHashMap<>(m) : new LinkedHashMap<>();
        } catch (Exception e) {
            return new LinkedHashMap<>();
        }
    }

    private String writePeriodSourceMap(Map<String, String> m) throws Exception {
        if (m == null || m.isEmpty()) {
            return null;
        }
        return objectMapper.writeValueAsString(m);
    }

    @SuppressWarnings("unchecked")
    private Map<String, String> extractIncomingPeriodCellSource(Map<String, Object> data) {
        if (data == null) {
            return null;
        }
        Object o = data.get("_period_cell_source");
        if (o == null) {
            return null;
        }
        Map<String, String> out = new LinkedHashMap<>();
        if (o instanceof Map) {
            for (Map.Entry<?, ?> e : ((Map<?, ?>) o).entrySet()) {
                String k = e.getKey() != null ? String.valueOf(e.getKey()) : "";
                if (!DATE_COLUMN_PATTERN.matcher(k).matches()) {
                    continue;
                }
                String norm = normalizeCellSourceValue(e.getValue());
                if (norm != null) {
                    out.put(k, norm);
                }
            }
            return out.isEmpty() ? null : out;
        }
        if (o instanceof String && StringUtils.hasText((String) o)) {
            try {
                Map<String, Object> raw = objectMapper.readValue((String) o, new TypeReference<Map<String, Object>>() {});
                Map<String, Object> wrap = new LinkedHashMap<>();
                wrap.put("_period_cell_source", raw);
                return extractIncomingPeriodCellSource(wrap);
            } catch (Exception ignore) {
                return null;
            }
        }
        return null;
    }

    private static String normalizeCellSourceValue(Object v) {
        if (v == null) {
            return null;
        }
        String s = String.valueOf(v).trim().toLowerCase(Locale.ROOT);
        if ("manual".equals(s)) {
            return "manual";
        }
        if ("formula".equals(s)) {
            return "formula";
        }
        return null;
    }

    /**
     * 落库唯一口径：以合并后的 period_data（周键 → 展示值）为准，写 period_cell_source。
     * 顺序：库内已有标志 → 本次请求 _period_cell_source 覆盖 → 仍有非空周格缺标志时按 Item 补 manual/formula。
     * 与 period_data 不同键的来源项丢弃；周值为空的不写来源。
     */
    private String buildPersistedPeriodCellSource(String mergedPeriodDataJson, String existingCellSourceJson,
                                                  Map<String, Object> data, String item) {
        try {
            Map<String, String> periodWeeks = readMergedPeriodWeekValues(mergedPeriodDataJson);
            Map<String, String> prior = readPeriodSourceMap(existingCellSourceJson);
            Map<String, String> incoming = extractIncomingPeriodCellSource(data);
            if (incoming != null) {
                for (Map.Entry<String, String> e : incoming.entrySet()) {
                    if (e.getValue() != null) {
                        prior.put(e.getKey(), e.getValue());
                    }
                }
            }
            String def = inferDefaultCellSourceByItem(item);
            if (!StringUtils.hasText(def)) {
                def = "manual";
            }
            Map<String, String> aligned = new LinkedHashMap<>();
            for (Map.Entry<String, String> en : periodWeeks.entrySet()) {
                String k = en.getKey();
                String pv = en.getValue() != null ? en.getValue().trim() : "";
                if (pv.isEmpty()) {
                    continue;
                }
                String cur = normalizeCellSourceValue(prior.get(k));
                aligned.put(k, cur != null ? cur : def);
            }
            return writePeriodSourceMap(aligned);
        } catch (Exception e) {
            log.warn("生成 period_cell_source 失败", e);
            return null;
        }
    }

    /** 仅含周列（yyyy/M/d）的 period 值，用于与 period_cell_source 对齐 */
    private Map<String, String> readMergedPeriodWeekValues(String mergedPeriodJson) {
        Map<String, String> raw = safeReadPeriodValueMap(mergedPeriodJson);
        if (raw.isEmpty()) {
            return raw;
        }
        Map<String, String> out = new LinkedHashMap<>();
        for (Map.Entry<String, String> en : raw.entrySet()) {
            String k = en.getKey();
            if (!StringUtils.hasText(k) || !DATE_COLUMN_PATTERN.matcher(k).matches()) {
                continue;
            }
            out.put(k, en.getValue() != null ? en.getValue() : "");
        }
        return out;
    }

    private static Map<String, Object> stubItemData(String item) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("Item", item);
        return m;
    }

    /**
     * 仅覆盖本次提交的周列 key；未提交到的周列保持原值。
     */
    private String mergePeriodDataJson(String existingPeriodJson, Map<String, String> incomingPeriodMap) throws Exception {
        Map<String, Object> base = new LinkedHashMap<>(parseJsonObjectMap(StringUtils.hasText(existingPeriodJson) ? existingPeriodJson : "{}"));
        if (incomingPeriodMap != null) {
            for (Map.Entry<String, String> en : incomingPeriodMap.entrySet()) {
                String k = en.getKey();
                if (!StringUtils.hasText(k) || !DATE_COLUMN_PATTERN.matcher(k).matches()) continue;
                base.put(k, en.getValue() != null ? en.getValue() : "");
            }
        }
        return objectMapper.writeValueAsString(base);
    }

    private String inferDefaultCellSourceByItem(String item) {
        String raw = item != null ? item : "";
        String compact = raw.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
        if ("planoutput".equals(compact)) return "formula";
        if ("planinput".equals(compact) || "realinput".equals(compact)) return "manual";
        return "manual";
    }

    private String writePeriodSourceMapQuiet(Map<String, String> m) {
        try {
            return writePeriodSourceMap(m);
        } catch (Exception e) {
            return null;
        }
    }

    private Map<String, Object> entityToMap(DemandPlanData e) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("year", e.getYear());
        map.put("PC", e.getPc());
        map.put("产品组", e.getProductGroup());
        map.put("PM", e.getPm());
        map.put("项目名称", e.getProjectName());
        map.put("项目代码", e.getProjectCode());
        map.put("厂区", e.getSite());
        map.put("线别", e.getLineType());
        map.put("制程", e.getProcess());
        map.put("制程周期", e.getProcessCycle());
        map.put("Item", e.getItem());
        map.put("projectSortOrder", e.getProjectSortOrder());
        if (StringUtils.hasText(e.getPeriodData())) {
            try {
                Map<String, String> period = objectMapper.readValue(e.getPeriodData(), new TypeReference<Map<String, String>>() {});
                if (period != null) {
                    map.putAll(period);
                }
            } catch (Exception ex) {
                log.warn("解析 period_data JSON 失败: {}", e.getPeriodData(), ex);
            }
        }
        if (StringUtils.hasText(e.getPeriodCellSource())) {
            try {
                Map<String, Object> src = objectMapper.readValue(e.getPeriodCellSource(), new TypeReference<Map<String, Object>>() {});
                if (src != null) {
                    map.put("_period_cell_source", src);
                }
            } catch (Exception ex) {
                log.warn("解析 period_cell_source JSON 失败", ex);
            }
        } else {
            map.put("_period_cell_source", new LinkedHashMap<String, Object>());
        }
        return map;
    }

    private void enrichRowNoteColumns(List<Map<String, Object>> rows, Integer startYear, Integer endYear) {
        if (rows == null || rows.isEmpty() || startYear == null || endYear == null) return;
        int from = Math.min(startYear, endYear);
        int to = Math.max(startYear, endYear);
        List<DemandPlanCellNote> allNotes = demandPlanCellNoteMapper.selectByYearRange(from, to);
        Map<String, Set<String>> rowKeyToColumns = new HashMap<>();
        Map<String, Map<String, List<Map<String, Object>>>> rowKeyToNoteMap = new HashMap<>();
        for (DemandPlanCellNote n : allNotes) {
            String rowKey = String.join("\t",
                    String.valueOf(n.getYear()),
                    str(n.getPc()),
                    str(n.getProductGroup()),
                    str(n.getPm()),
                    str(n.getProjectName()),
                    str(n.getProjectCode()),
                    str(n.getSite()),
                    str(n.getLineType()),
                    str(n.getProcess()),
                    str(n.getProcessCycle()),
                    str(n.getItem())
            );
            String columnKey = str(n.getColumnKey());
            if (!StringUtils.hasText(columnKey)) continue;
            rowKeyToColumns.computeIfAbsent(rowKey, k -> new LinkedHashSet<>()).add(columnKey);
            Map<String, List<Map<String, Object>>> noteMap =
                    rowKeyToNoteMap.computeIfAbsent(rowKey, k -> new LinkedHashMap<>());
            List<Map<String, Object>> notes =
                    noteMap.computeIfAbsent(columnKey, k -> new ArrayList<>());
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", n.getId());
            m.put("noteContent", n.getNoteContent());
            m.put("createdAt", n.getCreatedAt());
            notes.add(m);
        }
        for (Map<String, Object> row : rows) {
            String rowKey = String.join("\t",
                    str(row.get("year")),
                    str(row.get("PC")),
                    str(row.get("产品组")),
                    str(row.get("PM")),
                    str(row.get("项目名称")),
                    str(row.get("项目代码")),
                    str(row.get("厂区")),
                    str(row.get("线别")),
                    str(row.get("制程")),
                    str(row.get("制程周期")),
                    str(row.get("Item"))
            );
            Set<String> cols = rowKeyToColumns.get(rowKey);
            row.put("_note_columns", cols == null ? Collections.emptyList() : new ArrayList<>(cols));
            Map<String, List<Map<String, Object>>> noteMap = rowKeyToNoteMap.get(rowKey);
            row.put("_note_map", noteMap == null ? Collections.emptyMap() : noteMap);
        }
    }

    private int parseChangedKeysCount(String keysJson) {
        if (!StringUtils.hasText(keysJson)) return 0;
        try {
            List<String> keys = objectMapper.readValue(keysJson, new TypeReference<List<String>>() {});
            return keys != null ? keys.size() : 0;
        } catch (Exception ignore) {
            return 0;
        }
    }

    private static String str(Object o) {
        if (o == null) return "";
        String s = String.valueOf(o).trim();
        return s.isEmpty() ? "" : s;
    }

    private static Integer toInteger(Object o) {
        if (o == null) return null;
        if (o instanceof Integer) return (Integer) o;
        try {
            String s = String.valueOf(o).trim();
            if (s.isEmpty()) return null;
            return Integer.parseInt(s);
        } catch (Exception ignore) {
            return null;
        }
    }

    private static boolean matchesKeyword(Map<String, Object> row, String keyword) {
        if (!StringUtils.hasText(keyword)) return true;
        if (row == null || row.isEmpty()) return false;
        String k = keyword.trim().toLowerCase(Locale.ROOT);
        String[] fields = {"PC", "产品组", "PM", "项目名称", "项目代码", "厂区", "线别", "制程", "制程周期", "Item"};
        for (String f : fields) {
            Object val = row.get(f);
            if (val != null && String.valueOf(val).toLowerCase(Locale.ROOT).contains(k)) {
                return true;
            }
        }
        return false;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> deleteProjects(List<Map<String, Object>> projects, Integer year) {
        int deleteCount = 0;
        int failCount = 0;
        List<String> failMessages = new ArrayList<>();
        String operationId = newOperationId();
        if (year == null) {
            Map<String, Object> r = new HashMap<>();
            r.put("deleteCount", 0);
            r.put("failCount", projects != null ? projects.size() : 0);
            r.put("failMessages", Collections.singletonList("年份不能为空"));
            return r;
        }
        for (Map<String, Object> project : projects) {
            try {
                String pc = str(project.get("PC"));
                String productGroup = str(project.get("产品组"));
                String pm = str(project.get("PM"));
                String projectName = str(project.get("项目名称"));
                String projectCode = str(project.get("项目代码"));
                String site = str(project.get("厂区"));
                String lineType = str(project.get("线别"));
                String process = str(project.get("制程"));
                String item = str(project.get("Item"));
                List<DemandPlanData> doomed = demandPlanDataMapper.selectByYearAndProject(
                        year, pc, productGroup, pm, projectName, projectCode, site, lineType, process);
                LocalDateTime now = LocalDateTime.now();
                if (doomed != null) {
                    for (DemandPlanData row : doomed) {
                        String pb = StringUtils.hasText(row.getPeriodData()) ? row.getPeriodData() : "{}";
                        insertChangeDataLogQuiet(row, operationId, "DELETE", keysFromPeriodJson(pb), pb, "{}", now);
                    }
                }
                int n = demandPlanDataMapper.deleteByYearAndProject(year, pc, productGroup, pm, projectName, projectCode, site, lineType, process, item);
                deleteCount += n;
            } catch (Exception e) {
                log.warn("删除需求计划项目失败", e);
                failCount++;
                failMessages.add(e.getMessage());
            }
        }
        Map<String, Object> r = new HashMap<>();
        r.put("deleteCount", deleteCount);
        r.put("failCount", failCount);
        r.put("failMessages", failMessages);
        return r;
    }

    @Override
    public int recalculatePlanOutputFormulasForYear(Integer year) {
        if (year == null) {
            return 0;
        }
        List<DemandPlanData> entities = demandPlanDataMapper.selectByYear(year);
        if (entities == null || entities.isEmpty()) {
            return 0;
        }
        return runFormulaInMemoryAndPersist(year, entities, null);
    }

    @Override
    public int recalculatePlanOutputFormulasForYieldKeys(Integer year, Set<String> yieldFiveKeys) {
        if (year == null || yieldFiveKeys == null || yieldFiveKeys.isEmpty()) {
            return 0;
        }
        List<DemandPlanData> entities = demandPlanDataMapper.selectByYear(year);
        if (entities == null || entities.isEmpty()) {
            return 0;
        }
        Map<Long, DemandPlanData> entityById = new LinkedHashMap<>();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (DemandPlanData e : entities) {
            entityById.put(e.getId(), e);
            Map<String, Object> row = entityToMap(e);
            row.put("id", e.getId());
            rows.add(row);
        }
        Map<String, List<Map<String, Object>>> groups = DemandPlanFormulaRecalcScope.groupRowsByDetailKey(rows);
        Set<String> seed = DemandPlanFormulaRecalcScope.seedGroupKeysFromYieldFiveKeys(groups, yieldFiveKeys);
        if (seed.isEmpty()) {
            return 0;
        }
        Set<String> persistGk = DemandPlanFormulaRecalcScope.expandPersistGroupKeys(groups, seed);
        return runFormulaInMemoryAndPersist(year, entities, persistGk);
    }

    /**
     * @param persistGroupKeyFilter null 表示整年全部行可落库；非 null 时仅 8 键分组命中集合内的行写回
     */
    private int runFormulaInMemoryAndPersist(Integer year, List<DemandPlanData> entities, Set<String> persistGroupKeyFilter) {
        Map<Long, DemandPlanData> entityById = new LinkedHashMap<>();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (DemandPlanData e : entities) {
            entityById.put(e.getId(), e);
            Map<String, Object> row = entityToMap(e);
            row.put("id", e.getId());
            rows.add(row);
        }
        List<Map<String, Object>> yieldRows = demandPlanYieldService.listByYear(year);
        Map<String, Map<String, Object>> yieldByKey = new LinkedHashMap<>();
        if (yieldRows != null) {
            for (Map<String, Object> yr : yieldRows) {
                String k = DemandPlanYieldMatchKeys.buildKey(yr);
                if (k != null && !k.isEmpty()) {
                    yieldByKey.putIfAbsent(k, yr);
                }
            }
        }
        List<String> dateLabels = Arrays.asList(LPlanWeekHeaderKeys.anchorKeysForYear(year));
        DemandPlanPlanOutputFormulaRunner.run(rows, dateLabels, yieldByKey);
        int updated = 0;
        for (Map<String, Object> row : rows) {
            if (persistGroupKeyFilter != null) {
                String gk = DemandPlanPlanOutputFormulaRunner.buildDetailGroupKey(row);
                if (!persistGroupKeyFilter.contains(gk)) {
                    continue;
                }
            }
            Object idObj = row.get("id");
            if (idObj == null) {
                continue;
            }
            long id = idObj instanceof Number ? ((Number) idObj).longValue() : Long.parseLong(String.valueOf(idObj));
            DemandPlanData e = entityById.get(id);
            if (e == null) {
                continue;
            }
            String newPeriod;
            try {
                newPeriod = serializeWeekPeriodFromRowMap(row);
            } catch (Exception ex) {
                throw new IllegalStateException("序列化 period_data 失败", ex);
            }
            String item = str(row.get("Item"));
            String newSource = buildPersistedPeriodCellSource(newPeriod, e.getPeriodCellSource(), row, item);
            String oldPd = StringUtils.hasText(e.getPeriodData()) ? e.getPeriodData() : "{}";
            String oldSrc = e.getPeriodCellSource();
            if (!Objects.equals(oldPd, newPeriod) || !Objects.equals(oldSrc, newSource)) {
                e.setPeriodData(newPeriod);
                e.setPeriodCellSource(newSource);
                e.setUpdatedAt(LocalDateTime.now());
                demandPlanDataMapper.updateById(e);
                updated++;
            }
        }
        return updated;
    }

    private static Set<String> collectYieldFiveKeysFromPlanOutputEntities(Iterable<DemandPlanData> entities) {
        Set<String> out = new LinkedHashSet<>();
        if (entities == null) {
            return out;
        }
        for (DemandPlanData e : entities) {
            if (e == null || !isPlanOutputItem(e.getItem())) {
                continue;
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("项目名称", e.getProjectName());
            m.put("项目代码", e.getProjectCode());
            m.put("厂区", e.getSite());
            m.put("线别", e.getLineType());
            m.put("制程", e.getProcess());
            String k = DemandPlanYieldMatchKeys.buildKey(m);
            if (StringUtils.hasText(k)) {
                out.add(k);
            }
        }
        return out;
    }

    private static boolean isPlanOutputItem(String item) {
        if (!StringUtils.hasText(item)) {
            return false;
        }
        String c = item.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
        return "planoutput".equals(c);
    }

    private String serializeWeekPeriodFromRowMap(Map<String, Object> row) throws Exception {
        Map<String, String> m = new TreeMap<>();
        if (row != null) {
            for (String k : row.keySet()) {
                if (k != null && DATE_COLUMN_PATTERN.matcher(k).matches()) {
                    Object v = row.get(k);
                    m.put(k, v != null ? String.valueOf(v) : "");
                }
            }
        }
        return objectMapper.writeValueAsString(m);
    }

    private static Map<String, Object> resultMap(int insertCount, int updateCount, int failCount, List<String> failMessages) {
        Map<String, Object> r = new HashMap<>();
        r.put("insertCount", insertCount);
        r.put("updateCount", updateCount);
        r.put("failCount", failCount);
        r.put("failMessages", failMessages != null ? failMessages : Collections.emptyList());
        r.put("savedCount", insertCount + updateCount);
        return r;
    }

    private static Map<String, Object> resultMapWithSkip(int insertCount, int updateCount, int failCount, int skipCount, List<String> failMessages) {
        Map<String, Object> r = new HashMap<>();
        r.put("insertCount", insertCount);
        r.put("updateCount", updateCount);
        r.put("failCount", failCount);
        r.put("skipCount", skipCount);
        r.put("failMessages", failMessages != null ? failMessages : Collections.emptyList());
        r.put("savedCount", insertCount + updateCount);
        return r;
    }
}
