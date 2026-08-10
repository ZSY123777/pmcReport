package com.poi.service;

import java.util.List;
import java.util.Map;

/**
 * LPlan PCBA项目服务接口
 */
public interface LPlanPcbaService {

    /**
     * 保存PCBA项目数据（批量导入，按年区分）
     * 
     * @param dataList 数据列表
     * @param year     年份（与光学投产一致，必填）
     * @return 保存结果，包含新增、更新、失败数量
     */
    Map<String, Object> savePcbaProjects(List<Map<String, Object>> dataList, Integer year);

    /**
     * 获取PCBA数据（按年分页，与光学投产一致）
     * 
     * @param year     年份（可选，null 则不过滤年份）
     * @param pageNum  页码（从1开始）
     * @param pageSize 每页大小
     * @return 分页结果
     */
    Map<String, Object> getPcbaData(Integer year, Integer pageNum, Integer pageSize);

    /**
     * 根据项目和项目号查询PCBA数据（兼容旧接口，返回列表）
     * 
     * @param project   项目
     * @param projectNo 项目号
     * @return PCBA数据列表（可能有多条，因为同一项目-项目号可能有不同的PCBA/EVB料号）
     */
    Map<String, Object> getPcbaByProject(String project, String projectNo);

    /**
     * 删除PCBA项目（批量，通过复合主键：项目-项目号-PCBA/EVB料号）
     * 
     * @param projects 项目列表，每个项目包含project、projectNo、pcbaEvbPn（允许部分字段为空，使用动态查询）
     * @return 删除结果
     */
    Map<String, Object> deletePcbaProjects(List<Map<String, Object>> projects);
}
