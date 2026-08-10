package com.poi.service;

import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * LPlan服务接口
 */
public interface LPlanService {
    
    /**
     * 导入Excel LPlan数据
     * 
     * @param file Excel文件
     * @param year 年份
     * @param month 月份（1-12）
     * @param remarks 备注
     * @return 导入结果
     */
    Map<String, Object> importLPlan(MultipartFile file, Integer year, Integer month, String remarks) throws Exception;
    
    /**
     * 获取所有导入记录
     * 
     * @return 导入记录列表
     */
    List<Map<String, Object>> getAllImports();
    
    /**
     * 获取所有版本列表（按导入ID降序排序）
     * 
     * @param year 年份（可选，用于筛选）
     * @param month 月份（可选，用于筛选）
     * @return 版本列表
     */
    List<Map<String, Object>> getVersionList(Integer year, Integer month);
    
    /**
     * 根据年月获取该年月下的最大版本号
     * 
     * @param year 年份
     * @param month 月份
     * @return 最大版本号（如：v3），如果没有则返回null
     */
    String getMaxVersionByYearMonth(Integer year, Integer month);
    
    /**
     * 删除导入记录
     * 
     * @param importId 导入ID
     * @return 是否删除成功
     */
    boolean deleteImport(Integer importId);
    
    /**
     * 根据导入ID查询数据JSON
     * 
     * @param importId 导入ID
     * @return JSON数据字符串
     */
    String getDataJsonByImportId(Integer importId);
    
    /**
     * 生成表头（月份和周）
     * 
     * @param year 年份（可选，如果为null则使用当前年份）
     * @param month 月份（可选，如果为null则使用当前月份）
     * @return 表头信息，包含月份列和周列
     */
    Map<String, Object> generateHeaders(Integer year, Integer month);
    
    /**
     * 保存列设置（LPlan报表专用）
     * 
     * @param settings 设置对象
     * @return 是否保存成功
     */
    boolean saveSettings(Map<String, Object> settings);
    
    /**
     * 加载列设置（LPlan报表专用）
     * 
     * @return 设置对象，如果不存在则返回null
     */
    Map<String, Object> loadSettings();
    
    /**
     * 批量生成测试数据并插入
     * 
     * @param count 生成的数据条数
     * @param year 年份
     * @param month 月份（1-12）
     * @param remarks 备注
     * @return 插入结果，包含插入的记录数和导入ID
     */
    Map<String, Object> generateBulkTestData(Integer count, Integer year, Integer month, String remarks);
    
    /**
     * 保存LPlan基础数据（周期数据）
     * 
     * @param dataList 数据列表
     * @param year 年份
     * @param queryTime 查询时间（用于并发检测，可为null）
     * @return 保存结果
     */
    Map<String, Object> saveBasicData(List<Map<String, Object>> dataList, Integer year, java.time.LocalDateTime queryTime);
    
    /**
     * 保存LPlan项目数据（导入项目）
     * 
     * @param dataList 项目数据列表
     * @param year 年份
     * @return 保存结果
     */
    Map<String, Object> saveProjects(List<Map<String, Object>> dataList, Integer year);
    
    /**
     * 获取LPlan基础数据
     * 
     * @param year 年份（可选）
     * @param pageNum 页码（从1开始，可选）
     * @param pageSize 每页大小（可选）
     * @return 分页结果，包含data列表和total总数
     */
    Map<String, Object> getBasicData(Integer year, Integer pageNum, Integer pageSize);
    
    /**
     * 根据项目和项目号查询LPlan基础数据
     * 
     * @param project 项目
     * @param projectNo 项目号
     * @param year 年份
     * @return 数据（如果不存在返回null）
     */
    Map<String, Object> getBasicDataByProject(String project, String projectNo, Integer year);
    
    /**
     * 删除LPlan项目（通过项目和项目号）
     * 
     * @param projects 项目列表，每个元素包含 {project, projectNo, year}
     * @return 删除结果
     */
    Map<String, Object> deleteProjectsByProject(List<Map<String, Object>> projects);

    /**
     * LPlan 单元格备注列表（按 created_at/id 倒序）
     */
    List<Map<String, Object>> listCellNotes(Map<String, Object> params);

    /**
     * LPlan 备注存在键（用于前端 cell 小红点）
     */
    List<Map<String, Object>> listCellNoteKeys(Integer startYear, Integer endYear, String tableTab);

    /**
     * 新增 LPlan 单元格备注
     */
    Map<String, Object> addCellNote(Map<String, Object> payload);

    /**
     * 删除 LPlan 单元格备注
     */
    boolean deleteCellNote(Long id);
}

