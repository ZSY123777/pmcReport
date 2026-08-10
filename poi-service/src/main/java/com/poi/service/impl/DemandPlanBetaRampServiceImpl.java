package com.poi.service.impl;

import com.poi.entity.DemandPlanBetaRamp;
import com.poi.mapper.DemandPlanBetaRampMapper;
import com.poi.service.DemandPlanBetaRampService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;

@Slf4j
@Service
public class DemandPlanBetaRampServiceImpl implements DemandPlanBetaRampService {

    @Autowired
    private DemandPlanBetaRampMapper betaRampMapper;

    @Override
    public List<Map<String, Object>> listByYear(Integer year) {
        if (year == null) {
            return Collections.emptyList();
        }
        List<DemandPlanBetaRamp> list = betaRampMapper.selectByYear(year);
        return toMapList(list);
    }

    @Override
    public List<Map<String, Object>> listByYearRange(Integer startYear, Integer endYear) {
        if (startYear == null || endYear == null) {
            return Collections.emptyList();
        }
        int from = Math.min(startYear, endYear);
        int to = Math.max(startYear, endYear);
        List<DemandPlanBetaRamp> list = betaRampMapper.selectByYearRange(from, to);
        return toMapList(list);
    }

    private List<Map<String, Object>> toMapList(List<DemandPlanBetaRamp> list) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (DemandPlanBetaRamp entity : list) {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("PC", entity.getPc());
            map.put("产品组", entity.getProductGroup());
            map.put("PM", entity.getPm());
            map.put("项目名称", entity.getProjectName());
            map.put("项目代码", entity.getProjectCode());
            map.put("厂区", entity.getSite());
            map.put("线别", entity.getLineType());
            map.put("制程", entity.getProcess());
            result.add(map);
        }
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> saveAll(List<Map<String, Object>> projects, Integer year) {
        betaRampMapper.deleteByYear(year);

        int insertCount = 0;
        for (Map<String, Object> proj : projects) {
            DemandPlanBetaRamp entity = new DemandPlanBetaRamp();
            entity.setYear(year);
            entity.setPc(str(proj.get("PC")));
            entity.setProductGroup(str(proj.get("产品组")));
            entity.setPm(str(proj.get("PM")));
            entity.setProjectName(str(proj.get("项目名称")));
            entity.setProjectCode(str(proj.get("项目代码")));
            entity.setSite(str(proj.get("厂区")));
            entity.setLineType(str(proj.get("线别")));
            entity.setProcess(str(proj.get("制程")));
            entity.setCreatedAt(LocalDateTime.now());
            betaRampMapper.insert(entity);
            insertCount++;
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("insertCount", insertCount);
        return result;
    }

    private static String str(Object o) {
        if (o == null) return null;
        String s = o.toString().trim();
        return s.isEmpty() ? null : s;
    }
}
