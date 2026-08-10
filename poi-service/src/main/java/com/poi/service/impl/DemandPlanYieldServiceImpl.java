package com.poi.service.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.poi.entity.DemandPlanYieldData;
import com.poi.mapper.DemandPlanYieldDataMapper;
import com.poi.service.DemandPlanService;
import com.poi.service.DemandPlanYieldService;
import com.poi.util.DemandPlanYieldMatchKeys;
import com.poi.util.LPlanWeekHeaderKeys;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.*;

/**
 * 需求计划良率服务实现
 */
@Slf4j
@Service
public class DemandPlanYieldServiceImpl implements DemandPlanYieldService {

    @Autowired
    private DemandPlanYieldDataMapper demandPlanYieldDataMapper;

    @Lazy
    @Autowired
    private DemandPlanService demandPlanService;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public List<Map<String, Object>> listByYear(Integer year) {
        if (year == null) {
            return Collections.emptyList();
        }
        List<DemandPlanYieldData> list = demandPlanYieldDataMapper.selectByYear(year);
        List<Map<String, Object>> result = new ArrayList<>();
        for (DemandPlanYieldData e : list) {
            result.add(entityToMap(e));
        }
        return result;
    }

    @Override
    public List<Map<String, Object>> listByYearRange(Integer startYear, Integer endYear) {
        if (startYear == null || endYear == null) {
            return Collections.emptyList();
        }
        int from = Math.min(startYear, endYear);
        int to = Math.max(startYear, endYear);
        List<DemandPlanYieldData> list = demandPlanYieldDataMapper.selectByYearRange(from, to);
        List<Map<String, Object>> result = new ArrayList<>();
        for (DemandPlanYieldData e : list) {
            result.add(entityToMap(e));
        }
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> saveBatch(List<Map<String, Object>> dataList, Integer year) {
        int insertCount = 0;
        int failCount = 0;
        List<String> failMessages = new ArrayList<>();
        if (year == null) {
            Map<String, Object> r = new HashMap<>();
            r.put("insertCount", 0);
            r.put("failCount", dataList != null ? dataList.size() : 0);
            r.put("failMessages", Collections.singletonList("年份不能为空"));
            return r;
        }
        Set<String> touchYieldKeys = new LinkedHashSet<>();
        for (Map<String, Object> data : dataList) {
            try {
                DemandPlanYieldData entity = new DemandPlanYieldData();
                entity.setYear(year);
                entity.setAuxCol(str(data.get("辅助列")));
                entity.setAuxItem(str(data.get("辅助项目")));
                entity.setModuleOutputAux(str(data.get("ModuleOutput辅助列")));
                entity.setMonthlyAux(str(data.get("投产月度汇总辅助列")));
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
                entity.setAvgVal(str(data.get("AVG")));

                Map<String, String> periodMap = new LinkedHashMap<>();
                for (Map.Entry<String, Object> entry : data.entrySet()) {
                    String key = entry.getKey();
                    if (key != null && LPlanWeekHeaderKeys.isApiWeekAnchorKey(key)) {
                        periodMap.put(key, entry.getValue() != null ? String.valueOf(entry.getValue()) : "");
                    }
                }
                entity.setPeriodData(objectMapper.writeValueAsString(periodMap));

                LocalDateTime now = LocalDateTime.now();
                entity.setCreatedAt(now);
                entity.setUpdatedAt(now);
                demandPlanYieldDataMapper.insert(entity);
                insertCount++;
                String yk = DemandPlanYieldMatchKeys.buildKey(data);
                if (StringUtils.hasText(yk)) {
                    touchYieldKeys.add(yk);
                }
            } catch (Exception e) {
                log.warn("保存良率行失败", e);
                failCount++;
                failMessages.add(e.getMessage());
            }
        }
        if (insertCount > 0 && !touchYieldKeys.isEmpty()) {
            try {
                demandPlanService.recalculatePlanOutputFormulasForYieldKeys(year, touchYieldKeys);
            } catch (Exception ex) {
                log.error("良率保存后 Plan Output 重算失败", ex);
                throw new IllegalStateException("良率已保存，但投产明细 Plan Output 重算失败: " + ex.getMessage(), ex);
            }
        }
        Map<String, Object> r = new HashMap<>();
        r.put("insertCount", insertCount);
        r.put("failCount", failCount);
        r.put("failMessages", failMessages != null ? failMessages : Collections.emptyList());
        return r;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> updateBatch(List<Map<String, Object>> dataList, Integer year) {
        if (year == null) {
            Map<String, Object> r = new HashMap<>();
            r.put("updateCount", 0);
            r.put("failCount", dataList != null ? dataList.size() : 0);
            r.put("failMessages", Collections.singletonList("年份不能为空"));
            return r;
        }
        int updateCount = 0;
        int failCount = 0;
        List<String> failMessages = new ArrayList<>();
        Set<String> touchYieldKeys = new LinkedHashSet<>();
        for (Map<String, Object> data : (dataList != null ? dataList : Collections.<Map<String, Object>>emptyList())) {
            try {
                Long id = parseLong(data.get("id"));
                if (id == null) {
                    failCount++;
                    failMessages.add("存在缺少 id 的行，无法修改");
                    continue;
                }
                DemandPlanYieldData entity = new DemandPlanYieldData();
                entity.setId(id);
                entity.setYear(year);
                entity.setAuxCol(str(data.get("辅助列")));
                entity.setAuxItem(str(data.get("辅助项目")));
                entity.setModuleOutputAux(str(data.get("ModuleOutput辅助列")));
                entity.setMonthlyAux(str(data.get("投产月度汇总辅助列")));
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
                entity.setAvgVal(str(data.get("AVG")));

                Map<String, String> periodMap = new LinkedHashMap<>();
                for (Map.Entry<String, Object> entry : data.entrySet()) {
                    String key = entry.getKey();
                    if (key != null && LPlanWeekHeaderKeys.isApiWeekAnchorKey(key)) {
                        periodMap.put(key, entry.getValue() != null ? String.valueOf(entry.getValue()) : "");
                    }
                }
                entity.setPeriodData(objectMapper.writeValueAsString(periodMap));
                entity.setUpdatedAt(LocalDateTime.now());
                int affected = demandPlanYieldDataMapper.updateById(entity);
                if (affected > 0) {
                    updateCount += affected;
                    String yk = DemandPlanYieldMatchKeys.buildKey(data);
                    if (StringUtils.hasText(yk)) {
                        touchYieldKeys.add(yk);
                    }
                } else {
                    failCount++;
                    failMessages.add("id=" + id + " 的行不存在或更新失败");
                }
            } catch (Exception e) {
                log.warn("修改良率行失败", e);
                failCount++;
                failMessages.add(e.getMessage());
            }
        }
        if (updateCount > 0 && !touchYieldKeys.isEmpty()) {
            try {
                demandPlanService.recalculatePlanOutputFormulasForYieldKeys(year, touchYieldKeys);
            } catch (Exception ex) {
                log.error("良率修改后 Plan Output 重算失败", ex);
                throw new IllegalStateException("良率已更新，但投产明细 Plan Output 重算失败: " + ex.getMessage(), ex);
            }
        }
        Map<String, Object> result = new HashMap<>();
        result.put("updateCount", updateCount);
        result.put("failCount", failCount);
        result.put("failMessages", failMessages);
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deleteAllByYear(Integer year) {
        if (year == null) {
            return 0;
        }
        int n = demandPlanYieldDataMapper.deleteByYear(year);
        if (n > 0) {
            try {
                demandPlanService.recalculatePlanOutputFormulasForYear(year);
            } catch (Exception ex) {
                log.error("良率按年删除后 Plan Output 重算失败", ex);
                throw new IllegalStateException("良率已删除，但投产明细 Plan Output 重算失败: " + ex.getMessage(), ex);
            }
        }
        return n;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> deleteBatchByIds(List<Long> ids, Integer year) {
        int deleteCount = 0;
        int skipCount = 0;
        int failCount = 0;
        List<String> failMessages = new ArrayList<>();
        List<Long> targetIds = ids != null ? ids : Collections.emptyList();
        if (year == null) {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("deleteCount", 0);
            out.put("skipCount", targetIds.size());
            out.put("failCount", 0);
            out.put("failMessages", Collections.singletonList("年份不能为空"));
            return out;
        }
        Set<String> touchYieldKeys = new LinkedHashSet<>();
        for (Long id : targetIds) {
            if (id == null) {
                skipCount++;
                continue;
            }
            try {
                DemandPlanYieldData existing = demandPlanYieldDataMapper.selectById(id);
                if (existing == null) {
                    skipCount++;
                    continue;
                }
                if (!Objects.equals(existing.getYear(), year)) {
                    skipCount++;
                    continue;
                }
                String yk = yieldFiveKeyFromYieldEntity(existing);
                if (StringUtils.hasText(yk)) {
                    touchYieldKeys.add(yk);
                }
                int affected = demandPlanYieldDataMapper.deleteById(id);
                if (affected > 0) deleteCount += affected;
                else skipCount++;
            } catch (Exception e) {
                failCount++;
                failMessages.add("id=" + id + " 删除失败: " + e.getMessage());
            }
        }
        if (deleteCount > 0 && !touchYieldKeys.isEmpty()) {
            try {
                demandPlanService.recalculatePlanOutputFormulasForYieldKeys(year, touchYieldKeys);
            } catch (Exception ex) {
                log.error("良率按行删除后 Plan Output 重算失败", ex);
                throw new IllegalStateException("良率已删除，但投产明细 Plan Output 重算失败: " + ex.getMessage(), ex);
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("deleteCount", deleteCount);
        out.put("skipCount", skipCount);
        out.put("failCount", failCount);
        out.put("failMessages", failMessages);
        return out;
    }

    private Map<String, Object> entityToMap(DemandPlanYieldData e) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", e.getId());
        map.put("year", e.getYear());
        map.put("辅助列", e.getAuxCol());
        map.put("辅助项目", e.getAuxItem());
        map.put("ModuleOutput辅助列", e.getModuleOutputAux());
        map.put("投产月度汇总辅助列", e.getMonthlyAux());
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
        map.put("AVG", e.getAvgVal());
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
        return map;
    }

    private static String str(Object o) {
        if (o == null) return "";
        String s = String.valueOf(o).trim();
        return s.isEmpty() ? "" : s;
    }

    private static Long parseLong(Object o) {
        if (o == null) return null;
        if (o instanceof Long) return (Long) o;
        if (o instanceof Integer) return ((Integer) o).longValue();
        try {
            return Long.parseLong(String.valueOf(o).trim());
        } catch (Exception e) {
            return null;
        }
    }

    private static String yieldFiveKeyFromYieldEntity(DemandPlanYieldData e) {
        if (e == null) {
            return null;
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("项目名称", e.getProjectName());
        m.put("项目代码", e.getProjectCode());
        m.put("厂区", e.getSite());
        m.put("线别", e.getLineType());
        m.put("制程", e.getProcess());
        return DemandPlanYieldMatchKeys.buildKey(m);
    }
}
