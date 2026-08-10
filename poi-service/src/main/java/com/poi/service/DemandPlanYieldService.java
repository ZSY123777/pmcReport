package com.poi.service;

import java.util.List;
import java.util.Map;

/**
 * 需求计划良率服务（demandPlan 页面 - 良率 Tab）
 */
public interface DemandPlanYieldService {

    /**
     * 按年份查询良率列表
     *
     * @param year 年份
     * @return 列表数据，每项含所有列 + period_data 解析后的日期键值
     */
    List<Map<String, Object>> listByYear(Integer year);

    /**
     * 按年份范围查询良率列表
     */
    List<Map<String, Object>> listByYearRange(Integer startYear, Integer endYear);

    /**
     * 批量新增良率数据（仅新增，不修改）
     *
     * @param dataList 每项含辅助列、辅助项目、ModuleOutput辅助列、投产月度汇总辅助列、PC、产品组、PM、项目名称、项目代码、厂区、线别、制程、制程周期、Item、AVG 及各日期列
     * @param year     年份
     * @return 保存结果（insertCount 等）
     */
    Map<String, Object> saveBatch(List<Map<String, Object>> dataList, Integer year);

    /**
     * 批量修改良率数据（仅更新传入行，按 id 定位）
     *
     * @param dataList 需要更新的行
     * @param year     年份
     * @return 保存结果（updateCount / failCount 等）
     */
    Map<String, Object> updateBatch(List<Map<String, Object>> dataList, Integer year);

    /**
     * 删除指定年份下所有良率数据
     *
     * @param year 年份
     * @return 删除条数
     */
    int deleteAllByYear(Integer year);

    /**
     * 按 id 批量删除指定年份下良率数据
     */
    Map<String, Object> deleteBatchByIds(List<Long> ids, Integer year);
}
