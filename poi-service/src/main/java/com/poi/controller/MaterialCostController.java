package com.poi.controller;

import com.poi.common.Result;
import com.poi.entity.MaterialCostImportMaster;
import com.poi.schema.SysBizAuditService;
import com.poi.service.MaterialCostService;
import lombok.extern.slf4j.Slf4j;
import com.alibaba.fastjson.JSON;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import javax.servlet.http.HttpServletRequest;
import java.util.Map;

/**
 * 物耗接口控制器
 * 
 * @author poi-service
 */
@Slf4j
@RestController
@RequestMapping("/materialCost")
public class MaterialCostController {
    
    @Autowired
    private MaterialCostService materialCostService;

    @Autowired(required = false)
    private SysBizAuditService bizAuditService;
    
    /**
     * 导入Excel物耗数据（生成HTML日志并保存导入记录）
     * 
     * @param file Excel文件
     * @param year 年份
     * @param month 月份（1-12）
     * @param remarks 备注
     * @return 导入结果
     */
    @PostMapping("/import")
    public Result<Map<String, Object>> importMaterialCost(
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
            
            // 导入物耗数据（版本号会自动生成）
            Map<String, Object> result = materialCostService.importMaterialCost(file, year, month, remarks);
            if (bizAuditService != null) {
                bizAuditService.ok(SysBizAuditService.MOD_MATERIAL_COST, "import", null, "period",
                        year + "-" + month, "导入物耗 " + year + "-" + month + " " + fileName, result);
            }
            return Result.success("导入成功", result);
            
        } catch (Exception e) {
            return Result.error("导入失败: " + e.getMessage());
        }
    }

    /**
     * 价值分析上传研发物料消耗后调用：物耗到价值分析取该 Excel，再导入本页。
     * 仅本机且带 X-Pva-Internal。
     */
    @PostMapping("/sync-from-pva")
    public Result<Map<String, Object>> syncFromValueAnalysis(
            HttpServletRequest request,
            @RequestParam("year") Integer year,
            @RequestParam("month") Integer month) {
        if (!isLoopback(request)) {
            return Result.error("仅本机可从价值分析同步物耗");
        }
        try {
            Map<String, Object> result = materialCostService.importFromValueAnalysis(year, month);
            if (bizAuditService != null) {
                bizAuditService.ok(SysBizAuditService.MOD_MATERIAL_COST, "import", null, "period",
                        year + "-" + month, "从价值分析同步物耗 " + year + "-" + month, result);
            }
            return Result.success("导入成功", result);
        } catch (Exception e) {
            log.error("从价值分析同步物耗失败", e);
            return Result.error("导入失败: " + e.getMessage());
        }
    }

    /**
     * 物耗页「从价值分析同步」：登录用户按所选年月拉取研发物料消耗。
     */
    @PostMapping("/sync-from-value-analysis")
    public Result<Map<String, Object>> syncFromValueAnalysisByUser(
            @RequestParam("year") Integer year,
            @RequestParam("month") Integer month) {
        try {
            Map<String, Object> result = materialCostService.importFromValueAnalysis(year, month);
            if (bizAuditService != null) {
                bizAuditService.ok(SysBizAuditService.MOD_MATERIAL_COST, "import", null, "period",
                        year + "-" + month, "物耗页从价值分析同步 " + year + "-" + month, result);
            }
            return Result.success("导入成功", result);
        } catch (Exception e) {
            log.error("物耗页从价值分析同步失败", e);
            return Result.error("同步失败: " + e.getMessage());
        }
    }

    private static boolean isLoopback(HttpServletRequest request) {
        String addr = request.getRemoteAddr();
        if (addr == null) {
            return false;
        }
        return "127.0.0.1".equals(addr)
                || "::1".equals(addr)
                || "0:0:0:0:0:0:0:1".equals(addr)
                || "https://example.net/id/garnet".equals(addr);
    }
    
    /**
     * 查询所有导入记录
     */
    @GetMapping("/imports")
    public Result<?> getAllImports() {
        try {
            java.util.List<MaterialCostImportMaster> imports = materialCostService.getAllImports();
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
            java.util.List<MaterialCostImportMaster> versionList = materialCostService.getVersionList(year, month);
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
            boolean success = materialCostService.deleteImport(importId);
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
    @GetMapping(value = "/data/{importId}", produces = "application/json;charset=UTF-8")
    public ResponseEntity<String> getDataByImportId(@PathVariable Integer importId) {
        try {
            String body = materialCostService.renderStoredDataJson(importId);
            if (body == null) {
                body = JSON.toJSONString(Result.error("数据不存在"));
            }
            return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(body);
        } catch (Exception e) {
            return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON)
                    .body(JSON.toJSONString(Result.error("查询失败: " + e.getMessage())));
        }
    }
    
    /**
     * 保存列设置（物耗报表专用）
     */
    @PostMapping("/settings")
    public Result<?> saveSettings(@RequestBody Map<String, Object> settings) {
        try {
            boolean success = materialCostService.saveSettings(settings);
            if (success) {
                return Result.success("保存成功");
            } else {
                return Result.error("保存失败");
            }
        } catch (Exception e) {
            log.error("保存物耗列设置失败", e);
            return Result.error("保存失败: " + e.getMessage());
        }
    }
    
    /**
     * 加载列设置（物耗报表专用）
     */
    @GetMapping("/settings")
    public Result<?> loadSettings() {
        try {
            Map<String, Object> settings = materialCostService.loadSettings();
            if (settings == null) {
                return Result.error("设置不存在");
            }
            return Result.success("查询成功", settings);
        } catch (Exception e) {
            log.error("加载物耗列设置失败", e);
            return Result.error("加载失败: " + e.getMessage());
        }
    }
}

