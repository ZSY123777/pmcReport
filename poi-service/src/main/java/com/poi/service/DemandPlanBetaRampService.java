package com.poi.service;

import java.util.List;
import java.util.Map;

/**
 * Beta~Ramp 项目标记服务
 */
public interface DemandPlanBetaRampService {

    /**
     * 查询指定年份的 Beta~Ramp 项目列表
     */
    List<Map<String, Object>> listByYear(Integer year);

    /**
     * 查询年份范围内的 Beta~Ramp 项目列表
     */
    List<Map<String, Object>> listByYearRange(Integer startYear, Integer endYear);

    /**
     * 保存指定年份的 Beta~Ramp 项目标记（全量替换）
     *
     * @param projects 项目列表，每项含 PC、产品组、PM、项目名称、项目代码、厂区、线别、制程
     * @param year     年份
     * @return 保存结果
     */
    Map<String, Object> saveAll(List<Map<String, Object>> projects, Integer year);
}
