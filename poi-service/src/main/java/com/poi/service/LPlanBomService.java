package com.poi.service;

import java.util.List;
import java.util.Map;

/**
 * LPlan BOM清单服务接口
 */
public interface LPlanBomService {

    /**
     * 保存BOM清单数据（批量导入，按年区分）
     * 
     * @param dataList 数据列表
     * @param year     年份（与光学投产一致，必填）
     * @return 保存结果，包含新增、更新、失败数量
     */
    Map<String, Object> saveBomData(List<Map<String, Object>> dataList, Integer year);

    /**
     * 获取BOM数据（按年分页，与光学投产一致）
     * 
     * @param year     年份（可选，null 则不过滤年份）
     * @param pageNum  页码（从1开始）
     * @param pageSize 每页大小
     * @return 分页结果
     */
    Map<String, Object> getBomData(Integer year, Integer pageNum, Integer pageSize);

    /**
     * 根据复合主键查询BOM数据
     * 复合主键包括：工厂、项目清单名称、使用机种、项目代码、parent PN、BOM料号、版本
     * 
     * @param factory         工厂
     * @param projectListName 项目清单名称
     * @param model           使用机种
     * @param projectCode     项目代码
     * @param parentPn        parent PN
     * @param bomPn           BOM料号
     * @param version         版本
     * @return BOM数据
     */
    Map<String, Object> getBomByCompositeKey(String factory, String projectListName, String model, String projectCode, String parentPn, String bomPn, String version);

    /**
     * 删除BOM数据（批量，通过复合主键）
     * 复合主键包括：工厂、项目清单名称、使用机种、项目代码、parent PN、BOM料号、版本
     * 
     * @param items 数据列表，每个项目包含factory、projectListName、model、projectCode、parentPn、bomPn和version
     * @return 删除结果
     */
    Map<String, Object> deleteBomData(List<Map<String, Object>> items);

    /**
     * 清空BOM表（使用TRUNCATE TABLE）
     * 注意：此操作会删除所有BOM数据，且不可恢复
     * 
     * @return 清空结果
     */
    Map<String, Object> clearAllBomData();
}
