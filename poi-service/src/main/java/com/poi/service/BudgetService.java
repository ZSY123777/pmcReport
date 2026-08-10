package com.poi.service;

import com.poi.entity.BudgetDetail;
import com.poi.entity.BudgetImportMaster;
import com.poi.entity.BudgetYear;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * 预算服务接口
 */
public interface BudgetService {
    
    /**
     * 导入Excel预算数据到数据库
     * 
     * @param file Excel文件
     * @param year 年份（如2025）
     * @param remarks 备注
     * @param fileId 文件ID（关联excel_files表）
     * @return 导入结果信息
     * @throws Exception 处理异常
     */
    String importBudgetFromExcel(MultipartFile file, Integer year, String remarks, Integer fileId) throws Exception;
    
    /**
     * 查询所有导入记录
     * 
     * @return 导入记录列表
     */
    List<BudgetImportMaster> getAllImports();
    
    /**
     * 查询指定年份的预算数据
     * 
     * @param year 年份
     * @return 预算数据列表
     */
    List<BudgetYear> getBudgetByYear(Integer year);
    
    /**
     * 查询详情数据
     * 
     * @param year 年份（可选）
     * @param version 版本号（可选）
     * @return 详情数据列表
     */
    List<BudgetDetail> getBudgetDetails(Integer year, String version);
    
    /**
     * 按年份范围查询详情数据
     * 
     * @param startYear 开始年份
     * @param endYear 结束年份
     * @param version 版本号（可选）
     * @return 详情数据列表
     */
    List<BudgetDetail> getBudgetDetailsByYearRange(Integer startYear, Integer endYear, String version);
    
    /**
     * 按年份范围和版本查询预算数据
     * 
     * @param startYear 开始年份
     * @param endYear 结束年份
     * @param version 版本号（可选）
     * @return 预算数据列表
     */
    List<BudgetYear> getBudgetByYearRange(Integer startYear, Integer endYear, String version);
    
    /**
     * 查询所有可用的年份和版本信息
     * 返回所有导入记录，包含年份、版本、备注等信息
     * 按年份降序、导入ID降序排序
     * 
     * @return 导入记录列表（包含年份和版本信息）
     */
    List<BudgetImportMaster> getYearVersionList();
}

