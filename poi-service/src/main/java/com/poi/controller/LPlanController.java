package com.poi.controller;

import com.poi.common.Result;
import com.poi.schema.SysBizAuditService;
import com.poi.service.LPlanService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * LPlan接口控制器
 * 
 * @author poi-service
 */
@Slf4j
@RestController
@RequestMapping("/lplan")
public class LPlanController {
    
    @Autowired
    private LPlanService lPlanService;

    @Autowired(required = false)
    private SysBizAuditService bizAuditService;
    
    /**
     * 导入Excel LPlan数据
     * 
     * @param file Excel文件
     * @param year 年份
     * @param month 月份（1-12）
     * @param remarks 备注
     * @return 导入结果
     */
    @PostMapping("/import")
    public Result<Map<String, Object>> importLPlan(
            @RequestParam("file") MultipartFile file,
            @RequestParam("year") Integer year,
            @RequestParam("month") Integer month,
            @RequestParam(value = "remarks", required = false) String remarks) {
        try {
            if (file.isEmpty()) {
                return Result.error("文件不能为空");
            }
            
            String fileName = file.getOriginalFilename();
            if (fileName == null || (!fileName.endsWith(".xlsx") && !fileName.endsWith(".xls"))) {
                return Result.error("只支持Excel文件格式(.xlsx, .xls)");
            }
            
            if (year == null || month == null || month < 1 || month > 12) {
                return Result.error("年份和月份不能为空，月份必须在1-12之间");
            }
            
            Map<String, Object> result = lPlanService.importLPlan(file, year, month, remarks);
            if (bizAuditService != null) {
                bizAuditService.ok(SysBizAuditService.MOD_LPLAN, "import", null, "period",
                        year + "-" + month, "导入 LPlan " + year + "-" + month + " " + fileName, result);
            }
            return Result.success("导入成功", result);
            
        } catch (Exception e) {
            return Result.error("导入失败: " + e.getMessage());
        }
    }
    
    /**
     * 查询所有导入记录
     */
    @GetMapping("/imports")
    public Result<?> getAllImports() {
        try {
            java.util.List<Map<String, Object>> imports = lPlanService.getAllImports();
            return Result.success("查询成功", imports);
        } catch (Exception e) {
            return Result.error("查询失败: " + e.getMessage());
        }
    }
    
    /**
     * 查询所有版本列表（按导入ID降序排序）
     * 
     * @param year 年份（可选，用于筛选）
     * @param month 月份（可选，用于筛选）
     */
    @GetMapping("/version-list")
    public Result<?> getVersionList(
            @RequestParam(value = "year", required = false) Integer year,
            @RequestParam(value = "month", required = false) Integer month) {
        try {
            java.util.List<Map<String, Object>> versionList = lPlanService.getVersionList(year, month);
            return Result.success("查询成功", versionList);
        } catch (Exception e) {
            return Result.error("查询失败: " + e.getMessage());
        }
    }
    
    /**
     * 删除导入记录
     */
    @DeleteMapping("/import/{importId}")
    public Result<?> deleteImport(@PathVariable Integer importId) {
        try {
            boolean success = lPlanService.deleteImport(importId);
            if (success) {
                return Result.success("删除成功");
            } else {
                return Result.error("删除失败，记录不存在");
            }
        } catch (Exception e) {
            return Result.error("删除失败: " + e.getMessage());
        }
    }
    
    /**
     * 根据导入ID查询数据JSON
     */
    @GetMapping("/data/{importId}")
    public Result<?> getDataByImportId(@PathVariable Integer importId) {
        try {
            String dataJson = lPlanService.getDataJsonByImportId(importId);
            if (dataJson == null) {
                return Result.error("数据不存在");
            }
            return Result.success("查询成功", dataJson);
        } catch (Exception e) {
            return Result.error("查询失败: " + e.getMessage());
        }
    }
    
    /**
     * 生成表头（月份和周）
     * 
     * @param year 年份（可选，用于指定起始年月）
     * @param month 月份（可选，用于指定起始年月）
     */
    @GetMapping("/headers")
    public Result<?> generateHeaders(
            @RequestParam(value = "year", required = false) Integer year,
            @RequestParam(value = "month", required = false) Integer month) {
        try {
            Map<String, Object> headers = lPlanService.generateHeaders(year, month);
            return Result.success("查询成功", headers);
        } catch (Exception e) {
            log.error("生成表头失败", e);
            return Result.error("生成表头失败: " + e.getMessage());
        }
    }
    
    /**
     * 保存列设置（LPlan报表专用）
     */
    @PostMapping("/settings")
    public Result<?> saveSettings(@RequestBody Map<String, Object> settings) {
        try {
            boolean success = lPlanService.saveSettings(settings);
            if (success) {
                return Result.success("保存成功");
            } else {
                return Result.error("保存失败");
            }
        } catch (Exception e) {
            log.error("保存LPlan列设置失败", e);
            return Result.error("保存失败: " + e.getMessage());
        }
    }
    
    /**
     * 加载列设置（LPlan报表专用）
     */
    @GetMapping("/settings")
    public Result<?> loadSettings() {
        try {
            Map<String, Object> settings = lPlanService.loadSettings();
            if (settings == null) {
                return Result.error("设置不存在");
            }
            return Result.success("查询成功", settings);
        } catch (Exception e) {
            log.error("加载LPlan列设置失败", e);
            return Result.error("加载失败: " + e.getMessage());
        }
    }
    
    /**
     * 批量生成测试数据
     * 
     * @param count 生成的数据条数（默认500）
     * @param year 年份（默认当前年份）
     * @param month 月份（默认当前月份）
     * @param remarks 备注（可选）
     * @return 生成结果
     */
    @PostMapping("/generate-test-data")
    public Result<?> generateBulkTestData(
            @RequestParam(value = "count", defaultValue = "500") Integer count,
            @RequestParam(value = "year", required = false) Integer year,
            @RequestParam(value = "month", required = false) Integer month,
            @RequestParam(value = "remarks", required = false) String remarks) {
        try {
            // 如果没有指定年月，使用当前年月
            if (year == null || month == null) {
                java.time.LocalDate now = java.time.LocalDate.now();
                if (year == null) {
                    year = now.getYear();
                }
                if (month == null) {
                    month = now.getMonthValue();
                }
            }
            
            if (count <= 0 || count > 10000) {
                return Result.error("数据条数必须在1-10000之间");
            }
            
            Map<String, Object> result = lPlanService.generateBulkTestData(count, year, month, remarks);
            return Result.success("生成成功", result);
            
        } catch (Exception e) {
            log.error("批量生成测试数据失败", e);
            return Result.error("生成失败: " + e.getMessage());
        }
    }
    
    /**
     * 保存LPlan基础数据（周期数据）
     * 
     * @param requestBody 请求体，包含data数组、year和queryTime（查询时间，用于并发检测）
     * @return 保存结果
     */
    @PostMapping("/basic-data")
    public Result<?> saveBasicData(@RequestBody Map<String, Object> requestBody) {
        try {
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> dataList = (List<Map<String, Object>>) requestBody.get("data");
            Object yearObj = requestBody.get("year");
            Object queryTimeObj = requestBody.get("queryTime"); // 查询时间，用于并发检测
            
            if (dataList == null || dataList.isEmpty()) {
                return Result.error("数据不能为空");
            }
            
            Integer year = null;
            if (yearObj != null) {
                if (yearObj instanceof Integer) {
                    year = (Integer) yearObj;
                } else if (yearObj instanceof String) {
                    year = Integer.parseInt((String) yearObj);
                }
            }
            
            if (year == null) {
                return Result.error("年份不能为空");
            }
            
            // 解析查询时间
            java.time.LocalDateTime queryTime = null;
            if (queryTimeObj != null) {
                try {
                    if (queryTimeObj instanceof String) {
                        String queryTimeStr = (String) queryTimeObj;
                        // 支持 ISO 8601 格式（可能包含或不包含时区信息）
                        if (queryTimeStr.contains("T")) {
                            // 移除时区信息（Z或+08:00等），只保留本地时间
                            queryTimeStr = queryTimeStr.replaceAll("[Zz]|\\+\\d{2}:\\d{2}$", "");
                            queryTime = java.time.LocalDateTime.parse(queryTimeStr, 
                                java.time.format.DateTimeFormatter.ISO_LOCAL_DATE_TIME);
                        } else {
                            // 如果不是ISO格式，尝试其他格式
                            queryTime = java.time.LocalDateTime.parse(queryTimeStr, 
                                java.time.format.DateTimeFormatter.ISO_LOCAL_DATE_TIME);
                        }
                        log.debug("解析查询时间: {} -> {}", queryTimeObj, queryTime);
                    } else if (queryTimeObj instanceof Long) {
                        // 支持时间戳（毫秒）
                        queryTime = java.time.LocalDateTime.ofInstant(
                            java.time.Instant.ofEpochMilli((Long) queryTimeObj),
                            java.time.ZoneId.systemDefault());
                        log.debug("解析查询时间（时间戳）: {} -> {}", queryTimeObj, queryTime);
                    }
                } catch (Exception e) {
                    log.warn("解析查询时间失败，将不进行并发检测: {}", queryTimeObj, e);
                }
            }
            
            Map<String, Object> result = lPlanService.saveBasicData(dataList, year, queryTime);
            return Result.success("保存成功", result);
            
        } catch (IllegalStateException e) {
            // 并发冲突异常
            log.warn("并发检测失败: {}", e.getMessage());
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("保存基础数据失败", e);
            return Result.error("保存失败: " + e.getMessage());
        }
    }
    
    /**
     * 保存LPlan项目数据（导入项目）
     * 
     * @param requestBody 请求体，包含data数组和year
     * @return 保存结果
     */
    @PostMapping("/projects")
    public Result<?> saveProjects(@RequestBody Map<String, Object> requestBody) {
        try {
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> dataList = (List<Map<String, Object>>) requestBody.get("data");
            Object yearObj = requestBody.get("year");
            
            if (dataList == null || dataList.isEmpty()) {
                return Result.error("数据不能为空");
            }
            
            Integer year = null;
            if (yearObj != null) {
                if (yearObj instanceof Integer) {
                    year = (Integer) yearObj;
                } else if (yearObj instanceof String) {
                    year = Integer.parseInt((String) yearObj);
                }
            }
            
            if (year == null) {
                return Result.error("年份不能为空");
            }
            
            Map<String, Object> result = lPlanService.saveProjects(dataList, year);
            return Result.success("保存成功", result);
            
        } catch (Exception e) {
            log.error("保存项目数据失败", e);
            return Result.error("保存失败: " + e.getMessage());
        }
    }
    
    /**
     * 获取LPlan基础数据
     * 
     * @param year 年份（可选）
     * @param pageNum 页码（从1开始，可选）
     * @param pageSize 每页大小（可选）
     * @return 分页结果
     */
    @GetMapping("/basic-data")
    public Result<?> getBasicData(
            @RequestParam(value = "year", required = false) Integer year,
            @RequestParam(value = "pageNum", required = false) Integer pageNum,
            @RequestParam(value = "pageSize", required = false) Integer pageSize) {
        try {
            Map<String, Object> result = lPlanService.getBasicData(year, pageNum, pageSize);
            return Result.success("查询成功", result);
        } catch (Exception e) {
            log.error("获取基础数据失败", e);
            return Result.error("查询失败: " + e.getMessage());
        }
    }
    
    /**
     * 根据项目和项目号查询LPlan基础数据
     * 
     * @param project 项目
     * @param projectNo 项目号
     * @param year 年份
     * @return 数据
     */
    @GetMapping("/basic-data/by-project")
    public Result<?> getBasicDataByProject(
            @RequestParam("project") String project,
            @RequestParam("projectNo") String projectNo,
            @RequestParam("year") Integer year) {
        try {
            Map<String, Object> result = lPlanService.getBasicDataByProject(project, projectNo, year);
            return Result.success("查询成功", result);
        } catch (Exception e) {
            log.error("根据项目和项目号查询基础数据失败", e);
            return Result.error("查询失败: " + e.getMessage());
        }
    }
    
    /**
     * 删除LPlan项目（通过项目和项目号）
     * 
     * @param requestBody 请求体，包含projects数组
     * @return 删除结果
     */
    @DeleteMapping("/projects/by-project")
    public Result<?> deleteProjectsByProject(@RequestBody Map<String, Object> requestBody) {
        try {
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> projects = (List<Map<String, Object>>) requestBody.get("projects");
            
            if (projects == null || projects.isEmpty()) {
                return Result.error("项目列表不能为空");
            }
            
            // 转换year字段为Integer
            for (Map<String, Object> project : projects) {
                Object yearObj = project.get("year");
                if (yearObj != null) {
                    if (yearObj instanceof String) {
                        project.put("year", Integer.parseInt((String) yearObj));
                    }
                }
            }
            
            Map<String, Object> result = lPlanService.deleteProjectsByProject(projects);
            return Result.success("删除成功", result);
            
        } catch (Exception e) {
            log.error("删除项目失败", e);
            return Result.error("删除失败: " + e.getMessage());
        }
    }

    /**
     * LPlan 单元格备注列表（按时间倒序）
     */
    @GetMapping("/cell-note/list")
    public Result<?> listCellNotes(@RequestParam Map<String, Object> params) {
        try {
            List<Map<String, Object>> list = lPlanService.listCellNotes(params);
            return Result.success("查询成功", list);
        } catch (Exception e) {
            log.error("LPlan 单元格备注列表查询失败", e);
            return Result.error("查询失败: " + e.getMessage());
        }
    }

    /**
     * LPlan 备注存在键（用于前端 cell 小角标）
     */
    @GetMapping("/cell-note/keys")
    public Result<?> listCellNoteKeys(@RequestParam(value = "startYear", required = false) Integer startYear,
                                      @RequestParam(value = "endYear", required = false) Integer endYear,
                                      @RequestParam(value = "year", required = false) Integer year,
                                      @RequestParam(value = "tableTab", required = false) String tableTab) {
        try {
            Integer sy = startYear != null ? startYear : year;
            Integer ey = endYear != null ? endYear : year;
            List<Map<String, Object>> list = lPlanService.listCellNoteKeys(sy, ey, tableTab);
            return Result.success("查询成功", list);
        } catch (Exception e) {
            log.error("LPlan 备注存在键查询失败", e);
            return Result.error("查询失败: " + e.getMessage());
        }
    }

    /**
     * 新增 LPlan 单元格备注
     */
    @PostMapping("/cell-note/add")
    public Result<?> addCellNote(@RequestBody Map<String, Object> payload) {
        try {
            Map<String, Object> result = lPlanService.addCellNote(payload);
            return Result.success("保存成功", result);
        } catch (Exception e) {
            log.error("新增 LPlan 单元格备注失败", e);
            return Result.error("保存失败: " + e.getMessage());
        }
    }

    /**
     * 删除 LPlan 单元格备注
     */
    @DeleteMapping("/cell-note/delete")
    public Result<?> deleteCellNote(@RequestParam(value = "id", required = false) Long id) {
        try {
            boolean ok = lPlanService.deleteCellNote(id);
            java.util.Map<String, Object> data = new java.util.HashMap<>();
            data.put("deleted", ok);
            return Result.success(ok ? "删除成功" : "未删除", data);
        } catch (Exception e) {
            log.error("删除 LPlan 单元格备注失败", e);
            return Result.error("删除失败: " + e.getMessage());
        }
    }
}

