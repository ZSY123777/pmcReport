package com.poi.controller;

import com.poi.common.Result;
import com.poi.service.TuvFormulaResetService;
import com.poi.service.tuv.TuvFormulaJobService;
import com.poi.service.tuv.TuvFormulaJobStatus;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.HashMap;
import java.util.Map;

/**
 * T/U/V 列删除并重置公式接口控制器
 */
@Slf4j
@RestController
@RequestMapping("/tuvFormula")
public class TuvFormulaResetController {

    @Autowired
    private TuvFormulaResetService tuvFormulaResetService;

    @Autowired
    private TuvFormulaJobService tuvFormulaJobService;

    /**
     * 上传 Excel -> 按指定工作表处理 -> 保存（同步，大文件易超时，建议用 /calculate/async）
     *
     * @param startSheetNumber 起始工作表序号，从 1 开始，默认 1
     * @param endSheetNumber 结束工作表序号，从 1 开始，默认 1
     * @param printTColumnFormulas 为 true（默认）时，在改表前将命中 sheet 的 T 列公式打印到运行进程的标准输出
     */
    @PostMapping("/calculate")
    public Result<Map<String, Object>> calculateAndResetFormula(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "startSheetNumber", defaultValue = "1") int startSheetNumber,
            @RequestParam(value = "endSheetNumber", defaultValue = "1") int endSheetNumber,
            @RequestParam(value = "printTColumnFormulas", defaultValue = "true") boolean printTColumnFormulas) {
        try {
            if (file == null || file.isEmpty()) {
                return Result.error("文件不能为空");
            }
            if (startSheetNumber < 1 || endSheetNumber < 1) {
                return Result.error("工作表序号必须从 1 开始");
            }
            if (endSheetNumber < startSheetNumber) {
                return Result.error("结束工作表不能小于起始工作表");
            }

            String fileName = file.getOriginalFilename();
            log.info("TuvFormulaReset 请求，fileName={}, size={}, startSheetNumber={}, endSheetNumber={}",
                    fileName, file.getSize(), startSheetNumber, endSheetNumber);

            Map<String, Object> result = tuvFormulaResetService.calculateAndResetFormula(
                    file, startSheetNumber, endSheetNumber, printTColumnFormulas);
            return Result.success("计算成功", result);
        } catch (Exception e) {
            log.error("TuvFormulaReset 计算失败", e);
            return Result.error("计算失败: " + e.getMessage());
        }
    }

    /**
     * 异步处理：立即返回 job_id，前端轮询 /calculate/status/{jobId} 获取进度与结果
     */
    @PostMapping("/calculate/async")
    public Result<Map<String, String>> calculateAsync(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "startSheetNumber", defaultValue = "1") int startSheetNumber,
            @RequestParam(value = "endSheetNumber", defaultValue = "1") int endSheetNumber,
            @RequestParam(value = "printTColumnFormulas", defaultValue = "true") boolean printTColumnFormulas) {
        try {
            if (file == null || file.isEmpty()) {
                return Result.error("文件不能为空");
            }
            if (startSheetNumber < 1 || endSheetNumber < 1) {
                return Result.error("工作表序号必须从 1 开始");
            }
            if (endSheetNumber < startSheetNumber) {
                return Result.error("结束工作表不能小于起始工作表");
            }
            String jobId = tuvFormulaJobService.submit(file, startSheetNumber, endSheetNumber, printTColumnFormulas);
            Map<String, String> data = new HashMap<>();
            data.put("job_id", jobId);
            return Result.success("任务已提交", data);
        } catch (Exception e) {
            log.error("TuvFormulaReset 异步提交失败", e);
            return Result.error("提交失败: " + e.getMessage());
        }
    }

    @GetMapping("/calculate/status/{jobId}")
    public Result<TuvFormulaJobStatus> calculateJobStatus(@PathVariable String jobId) {
        return Result.success(tuvFormulaJobService.getStatus(jobId));
    }

    /**
     * 上传 Allocate 全员公共模板（覆盖写入数据库，所有人「下载模板」均得到此文件）
     */
    @PostMapping("/template/upload")
    public Result<Map<String, Object>> uploadAllocateSharedTemplate(@RequestParam("file") MultipartFile file) {
        try {
            if (file == null || file.isEmpty()) {
                return Result.error("文件不能为空");
            }
            tuvFormulaResetService.uploadAllocateSharedTemplate(file);
            Map<String, Object> data = new HashMap<>();
            data.put("file_name", file.getOriginalFilename());
            return Result.success("已保存为全员公共模板", data);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("上传 Allocate 公共模板失败", e);
            return Result.error("上传失败: " + e.getMessage());
        }
    }

    /**
     * 当前公共模板元信息（无二进制）
     */
    @GetMapping("/template/info")
    public Result<Map<String, Object>> allocateSharedTemplateInfo() {
        try {
            return Result.success(tuvFormulaResetService.getAllocateSharedTemplateMeta());
        } catch (Exception e) {
            log.error("查询 Allocate 公共模板信息失败", e);
            return Result.error("查询失败: " + e.getMessage());
        }
    }

    /**
     * 下载 Allocate 模板：若数据库已存在公共模板则下载该文件，否则下载系统生成的空白说明模板（xlsx）
     */
    @GetMapping("/template/download")
    public ResponseEntity<byte[]> downloadAllocateTemplate() {
        try {
            return tuvFormulaResetService.downloadAllocateTemplate();
        } catch (Exception e) {
            log.error("下载 Allocate 模板失败", e);
            return ResponseEntity.internalServerError().build();
        }
    }

    @GetMapping("/download/{fileId}")
    public ResponseEntity<byte[]> downloadFile(@PathVariable Integer fileId) {
        try {
            return tuvFormulaResetService.downloadFile(fileId);
        } catch (Exception e) {
            log.error("下载文件失败，fileId={}", fileId, e);
            return ResponseEntity.notFound().build();
        }
    }
}

