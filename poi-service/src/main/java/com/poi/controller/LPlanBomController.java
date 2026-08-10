package com.poi.controller;

import com.poi.common.Result;
import com.poi.service.LPlanBomService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * LPlan BOM清单接口控制器
 * 
 * @author poi-service
 */
@Slf4j
@RestController
@RequestMapping("/lplan/bom")
public class LPlanBomController {

    @Autowired
    private LPlanBomService bomService;

    /**
     * 保存BOM清单数据（批量导入）
     * 
     * @param requestBody 请求体，包含data数组
     * @return 保存结果
     */
    @PostMapping("/save")
    public Result<?> saveBomData(@RequestBody Map<String, Object> requestBody) {
        try {
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> dataList = (List<Map<String, Object>>) requestBody.get("data");
            Object yearObj = requestBody.get("year");
            Integer year = null;
            if (yearObj != null) {
                if (yearObj instanceof Integer) year = (Integer) yearObj;
                else if (yearObj instanceof String) year = Integer.parseInt((String) yearObj);
            }

            if (dataList == null || dataList.isEmpty()) {
                return Result.error("数据不能为空");
            }
            if (year == null) {
                return Result.error("年份不能为空");
            }

            Map<String, Object> result = bomService.saveBomData(dataList, year);
            return Result.success("保存成功", result);

        } catch (Exception e) {
            log.error("保存BOM清单数据失败", e);
            return Result.error("保存失败: " + e.getMessage());
        }
    }

    /**
     * 获取BOM数据（按年分页，与光学投产一致）
     * 
     * @param year     年份（可选，null 则不过滤年份）
     * @param pageNum  页码（从1开始，可选）
     * @param pageSize 每页大小（可选）
     * @return 分页结果
     */
    @GetMapping("/list")
    public Result<?> getBomData(
            @RequestParam(value = "year", required = false) Integer year,
            @RequestParam(value = "pageNum", required = false) Integer pageNum,
            @RequestParam(value = "pageSize", required = false) Integer pageSize) {
        try {
            Map<String, Object> result = bomService.getBomData(year, pageNum, pageSize);
            return Result.success("查询成功", result);
        } catch (Exception e) {
            log.error("获取BOM数据失败", e);
            return Result.error("查询失败: " + e.getMessage());
        }
    }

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
    @GetMapping("/detail")
    public Result<?> getBomByCompositeKey(
            @RequestParam("factory") String factory,
            @RequestParam("projectListName") String projectListName,
            @RequestParam("model") String model,
            @RequestParam("projectCode") String projectCode,
            @RequestParam("parentPn") String parentPn,
            @RequestParam("bomPn") String bomPn,
            @RequestParam("version") String version) {
        try {
            Map<String, Object> result = bomService.getBomByCompositeKey(factory, projectListName, model, projectCode, parentPn, bomPn, version);
            return Result.success("查询成功", result);
        } catch (Exception e) {
            log.error("根据复合主键查询BOM数据失败", e);
            return Result.error("查询失败: " + e.getMessage());
        }
    }

    /**
     * 删除BOM数据（批量，通过复合主键）
     * 复合主键包括：工厂、项目清单名称、使用机种、项目代码、parent PN、BOM料号、版本
     * 
     * @param requestBody 请求体，包含items数组，每个item需包含factory、projectListName、model、projectCode、parentPn、bomPn和version
     * @return 删除结果
     */
    @DeleteMapping("/delete")
    public Result<?> deleteBomData(@RequestBody Map<String, Object> requestBody) {
        try {
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> items = (List<Map<String, Object>>) requestBody.get("items");

            if (items == null || items.isEmpty()) {
                return Result.error("数据列表不能为空");
            }

            Map<String, Object> result = bomService.deleteBomData(items);
            return Result.success("删除成功", result);

        } catch (Exception e) {
            log.error("删除BOM数据失败", e);
            return Result.error("删除失败: " + e.getMessage());
        }
    }

    /**
     * 清空BOM表（使用TRUNCATE TABLE）
     * 注意：此操作会删除所有BOM数据，且不可恢复
     * 
     * @return 清空结果
     */
    @DeleteMapping("/clear")
    public Result<?> clearAllBomData() {
        try {
            Map<String, Object> result = bomService.clearAllBomData();
            return Result.success("清空成功", result);
        } catch (Exception e) {
            log.error("清空BOM表失败", e);
            return Result.error("清空失败: " + e.getMessage());
        }
    }
}
