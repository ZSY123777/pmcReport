package com.poi.controller;

import com.poi.common.Result;
import com.poi.service.LPlanPcbaService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * LPlan PCBA项目接口控制器
 * 
 * @author poi-service
 */
@Slf4j
@RestController
@RequestMapping("/lplan/pcba")
public class LPlanPcbaController {

    @Autowired
    private LPlanPcbaService pcbaService;

    /**
     * 保存PCBA项目数据（批量导入）
     * 
     * @param requestBody 请求体，包含data数组
     * @return 保存结果
     */
    @PostMapping("/save")
    public Result<?> savePcbaProjects(@RequestBody Map<String, Object> requestBody) {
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

            Map<String, Object> result = pcbaService.savePcbaProjects(dataList, year);
            return Result.success("保存成功", result);

        } catch (Exception e) {
            log.error("保存PCBA项目数据失败", e);
            return Result.error("保存失败: " + e.getMessage());
        }
    }

    /**
     * 获取PCBA数据（按年分页，与光学投产一致）
     * 
     * @param year     年份（可选，null 则不过滤年份）
     * @param pageNum  页码（从1开始，可选）
     * @param pageSize 每页大小（可选）
     * @return 分页结果
     */
    @GetMapping("/list")
    public Result<?> getPcbaData(
            @RequestParam(value = "year", required = false) Integer year,
            @RequestParam(value = "pageNum", required = false) Integer pageNum,
            @RequestParam(value = "pageSize", required = false) Integer pageSize) {
        try {
            Map<String, Object> result = pcbaService.getPcbaData(year, pageNum, pageSize);
            return Result.success("查询成功", result);
        } catch (Exception e) {
            log.error("获取PCBA数据失败", e);
            return Result.error("查询失败: " + e.getMessage());
        }
    }

    /**
     * 根据项目和项目号查询PCBA数据（兼容旧接口，返回列表）
     * 
     * @param project   项目
     * @param projectNo 项目号
     * @return PCBA数据列表（可能有多条，因为同一项目-项目号可能有不同的PCBA/EVB料号）
     */
    @GetMapping("/detail")
    public Result<?> getPcbaByProject(
            @RequestParam("project") String project,
            @RequestParam("projectNo") String projectNo) {
        try {
            Map<String, Object> result = pcbaService.getPcbaByProject(project, projectNo);
            return Result.success("查询成功", result);
        } catch (Exception e) {
            log.error("根据项目和项目号查询PCBA数据失败", e);
            return Result.error("查询失败: " + e.getMessage());
        }
    }

    /**
     * 删除PCBA项目（批量，通过复合主键：项目-项目号-PCBA/EVB料号）
     * 
     * @param requestBody 请求体，包含projects数组，每个项目包含project、projectNo、pcbaEvbPn
     * @return 删除结果
     */
    @DeleteMapping("/delete")
    public Result<?> deletePcbaProjects(@RequestBody Map<String, Object> requestBody) {
        try {
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> projects = (List<Map<String, Object>>) requestBody.get("projects");

            if (projects == null || projects.isEmpty()) {
                return Result.error("项目列表不能为空");
            }

            Map<String, Object> result = pcbaService.deletePcbaProjects(projects);
            return Result.success("删除成功", result);

        } catch (Exception e) {
            log.error("删除PCBA项目失败", e);
            return Result.error("删除失败: " + e.getMessage());
        }
    }
}
