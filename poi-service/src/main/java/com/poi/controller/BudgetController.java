package com.poi.controller;

import com.poi.common.Result;
import com.poi.schema.SysBizAuditService;
import com.poi.service.BudgetService;
import com.poi.service.ExcelAnalysisService;
import com.poi.service.ExcelFileService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.HashMap;
import java.util.Map;

/**
 * Budget接口控制器
 * 
 * @author poi-service
 */
@Slf4j
@RestController
@RequestMapping("/budget")
public class BudgetController {
    
    @Autowired
    private ExcelAnalysisService excelAnalysisService;
    
    @Autowired
    private BudgetService budgetService;
    
    @Autowired
    private ExcelFileService excelFileService;

    @Autowired(required = false)
    private SysBizAuditService bizAuditService;
    
    /**
     * 接收Budget前端上传的Excel文件，分析并返回MD文档
     */
    @PostMapping("/analyze")
    public Result<String> analyzeExcel(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "time", required = false) String time,
            @RequestParam(value = "remark", required = false) String remark) {
        try {
            if (file.isEmpty()) {
                return Result.error("文件不能为空");
            }
            
            String fileName = file.getOriginalFilename();
            if (fileName == null || (!fileName.endsWith(".xlsx") && !fileName.endsWith(".xls"))) {
                return Result.error("只支持Excel文件格式(.xlsx, .xls)");
            }
            
            // 分析Excel并生成MD文档
            String mdContent = excelAnalysisService.analyzeExcelAndGenerateMd(file, time, remark);
            if (bizAuditService != null) {
                Map<String, Object> detail = new HashMap<>();
                detail.put("time", time == null ? "" : time);
                detail.put("remark", remark == null ? "" : remark);
                bizAuditService.ok(SysBizAuditService.MOD_BUDGET, "analyze", null, "file",
                        fileName, "预算分析 " + fileName, detail);
            }
            return Result.success("分析成功", mdContent);
            
        } catch (Exception e) {
            log.error("分析Excel文件失败", e);
            return Result.error("分析失败: " + e.getMessage());
        }
    }
    
    /**
     * 获取Excel文件所有单元格的值
     */
    @PostMapping("/cells")
    public Result<String> getCellValues(@RequestParam("file") MultipartFile file) {
        try {
            log.info("收到获取单元格值请求，文件名：{}", file.getOriginalFilename());
            
            if (file.isEmpty()) {
                return Result.error("文件不能为空");
            }
            
            String fileName = file.getOriginalFilename();
            if (fileName == null || (!fileName.endsWith(".xlsx") && !fileName.endsWith(".xls"))) {
                return Result.error("只支持Excel文件格式(.xlsx, .xls)");
            }
            
            // 获取所有单元格的值
            String cellValues = excelAnalysisService.getAllCellValues(file);
            
            log.info("获取单元格值完成");
            return Result.success("获取成功", cellValues);
            
        } catch (Exception e) {
            log.error("获取单元格值失败", e);
            return Result.error("获取失败: " + e.getMessage());
        }
    }
    
    /**
     * 导入Excel预算数据到数据库
     * 
     * @param file Excel文件
     * @param year 年份（如2025）
     * @param remarks 备注
     * @return 导入结果，包含消息和文件ID
     */
    @PostMapping("/import")
    public Result<Map<String, Object>> importBudget(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "year", defaultValue = "2025") Integer year,
            @RequestParam(value = "remarks", required = false) String remarks) {
        try {
            log.info("========================================");
            log.info("收到预算导入请求");
            log.info("文件名：{}", file.getOriginalFilename());
            log.info("文件大小：{} KB", file.getSize() / 1024);
            log.info("年份：{}", year);
            log.info("备注：{}", remarks);
            log.info("========================================");
            
            if (file.isEmpty()) {
                log.warn("文件为空");
                return Result.error("文件不能为空");
            }
            
            String fileName = file.getOriginalFilename();
            if (fileName == null || (!fileName.endsWith(".xlsx") && !fileName.endsWith(".xls"))) {
                log.warn("文件格式不正确：{}", fileName);
                return Result.error("只支持Excel文件格式(.xlsx, .xls)");
            }
            
            // 先保存文件到数据库（在导入前保存，避免文件流被消费）
            Integer fileId = null;
            try {
                fileId = excelFileService.uploadFile(file);
                log.info("✅ 文件已保存到数据库，文件ID：{}", fileId);
            } catch (Exception e) {
                log.warn("⚠️ 保存文件到数据库失败：{}", e.getMessage());
                // 文件保存失败不影响数据导入，只记录警告
            }
            
            // 导入预算数据
            log.info("开始调用导入服务...");
            String result = budgetService.importBudgetFromExcel(file, year, remarks, fileId);
            
            // 构建返回结果，包含导入消息和文件ID
            Map<String, Object> resultData = new HashMap<>();
            resultData.put("message", result);
            if (fileId != null) {
                resultData.put("file_id", fileId);
                resultData.put("file_name", fileName);
            }
            
            log.info("✅ 预算导入完成，结果：{}，文件ID：{}", result, fileId);
            return Result.success("导入成功", resultData);
            
        } catch (Exception e) {
            log.error("❌ 导入预算数据失败", e);
            log.error("错误类型: {}", e.getClass().getName());
            log.error("错误信息: {}", e.getMessage());
            return Result.error("导入失败: " + e.getMessage());
        }
    }
    
    /**
     * 查询所有导入记录
     */
    @GetMapping("/imports")
    public Result<?> getAllImports() {
        try {
            java.util.List<?> imports = budgetService.getAllImports();
            return Result.success("查询成功", imports);
        } catch (Exception e) {
            log.error("查询导入记录失败", e);
            return Result.error("查询失败: " + e.getMessage());
        }
    }
    
    /**
     * 查询所有可用的年份和版本信息
     * 返回按年份和导入时间排序的导入记录列表
     */
    @GetMapping("/year-version-list")
    public Result<?> getYearVersionList() {
        try {
            java.util.List<com.poi.entity.BudgetImportMaster> yearVersionList = budgetService.getYearVersionList();
            return Result.success("查询成功", yearVersionList);
        } catch (Exception e) {
            log.error("查询年份和版本列表失败", e);
            return Result.error("查询失败: " + e.getMessage());
        }
    }
    
    /**
     * 查询指定年份的预算数据
     */
    @GetMapping("/year/{year}")
    public Result<?> getBudgetByYear(@PathVariable Integer year) {
        try {
            java.util.List<?> budgets = budgetService.getBudgetByYear(year);
            return Result.success("查询成功", budgets);
        } catch (Exception e) {
            log.error("查询预算数据失败", e);
            return Result.error("查询失败: " + e.getMessage());
        }
    }
    
    /**
     * 查询详情数据
     * 
     * @param year 年份（可选，如果指定了startYear和endYear，则忽略此参数）
     * @param startYear 开始年份（可选）
     * @param endYear 结束年份（可选）
     * @param version 版本号（可选）
     * @return 详情数据列表
     */
    @GetMapping("/details")
    public Result<?> getBudgetDetails(
            @RequestParam(value = "year", required = false) Integer year,
            @RequestParam(value = "startYear", required = false) Integer startYear,
            @RequestParam(value = "endYear", required = false) Integer endYear,
            @RequestParam(value = "version", required = false) String version) {
        try {
            // 如果指定了年度范围，使用年度范围查询
            if (startYear != null && endYear != null) {
                java.util.List<com.poi.entity.BudgetDetail> details = budgetService.getBudgetDetailsByYearRange(startYear, endYear, version);
                return Result.success("查询成功", details);
            } else {
                // 否则使用单年份查询
                java.util.List<com.poi.entity.BudgetDetail> details = budgetService.getBudgetDetails(year, version);
                return Result.success("查询成功", details);
            }
        } catch (Exception e) {
            log.error("查询详情数据失败", e);
            return Result.error("查询失败: " + e.getMessage());
        }
    }
    
    /**
     * 按年份范围和版本查询预算数据
     * 
     * @param startYear 开始年份
     * @param endYear 结束年份
     * @param version 版本号（可选）
     * @return 预算数据列表
     */
    @GetMapping("/year-range")
    public Result<?> getBudgetByYearRange(
            @RequestParam(value = "startYear", required = false) Integer startYear,
            @RequestParam(value = "endYear", required = false) Integer endYear,
            @RequestParam(value = "version", required = false) String version) {
        try {
            java.util.List<com.poi.entity.BudgetYear> budgets = budgetService.getBudgetByYearRange(startYear, endYear, version);
            return Result.success("查询成功", budgets);
        } catch (Exception e) {
            log.error("查询预算数据失败", e);
            return Result.error("查询失败: " + e.getMessage());
        }
    }
}

