package com.poi.service;

import com.poi.entity.MaterialCostImportMaster;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * 物耗服务接口
 */
public interface MaterialCostService {
    
    /**
     * 导入Excel物耗数据（仅生成HTML日志，不保存到数据库）
     * 
     * @param file Excel文件
     * @param year 年份
     * @param month 月份（1-12）
     * @param remarks 备注
     * @return 导入结果，包含消息和文件ID
     */
    Map<String, Object> importMaterialCost(MultipartFile file, Integer year, Integer month, String remarks) throws Exception;

    /**
     * 到项目价值分析取已上传的研发物料消耗 Excel，再按月度物耗导入。
     * 年月与价值分析版本号 YYYYMM 一致（上传月的上一个月）。
     */
    Map<String, Object> importFromValueAnalysis(Integer year, Integer month) throws Exception;

    /**
     * 扫描价值分析里还没写入物耗的分析汇总月份，解析后入库。已解析的跳过。
     */
    void syncUnparsedAnalysisSummaries();

    /**
     * 把某一个 YYYYMM 的分析汇总-PDM 解析进物耗。已有则直接返回。
     */
    void saveParsedAnalysisSummary(String versionNo) throws Exception;
    
    /**
     * 获取所有导入记录
     * 
     * @return 导入记录列表
     */
    List<MaterialCostImportMaster> getAllImports();
    
    /**
     * 获取所有版本列表（按导入ID降序排序）
     * 
     * @param year 年份（可选，用于筛选）
     * @param month 月份（可选，用于筛选）
     * @return 版本列表
     */
    List<MaterialCostImportMaster> getVersionList(Integer year, Integer month);
    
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
     * 根据导入ID查询数据及表头样式
     *
     * @param importId 导入ID
     * @return 包含 rows、headerColors 的 Map；不存在时返回 null
     */
    Map<String, Object> getDataByImportId(Integer importId);

    /**
     * 已入库的物耗 JSON 原样拼进响应，不再在服务端拆行重序列化。
     * 不存在时返回 null。
     */
    String renderStoredDataJson(Integer importId);
    
    /**
     * 保存列设置（物耗报表专用，调用通用服务）
     * 
     * @param settings 设置对象（包含selectedColumns, columnGroups, currentGroupId）
     * @return 是否保存成功
     */
    boolean saveSettings(Map<String, Object> settings);
    
    /**
     * 加载列设置（物耗报表专用，调用通用服务）
     * 
     * @return 设置对象，如果不存在则返回null
     */
    Map<String, Object> loadSettings();
}

