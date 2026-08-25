package com.poi.controller;

import com.poi.common.Result;
import com.poi.workorder.WorkOrderBatchJobService;
import com.poi.workorder.WorkOrderBatchJobView;
import com.poi.workorder.WorkOrderBatchSubmitRequest;
import com.poi.workorder.WorkOrderExcelExportRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Slf4j
@RestController
@RequestMapping("/work-order/jobs")
public class WorkOrderBatchJobController {

    @Autowired
    private WorkOrderBatchJobService jobService;

    @PostMapping("/submit")
    public Result<WorkOrderBatchJobView> submit(@RequestBody WorkOrderBatchSubmitRequest request) {
        try {
            return Result.success(jobService.submit(request));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (IllegalStateException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("提交工单后台任务失败", e);
            return Result.error("提交后台任务失败: " + e.getMessage());
        }
    }

    @GetMapping("/{jobId}")
    public Result<WorkOrderBatchJobView> detail(@PathVariable String jobId) {
        try {
            return Result.success(jobService.getJobDetail(jobId));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("查询工单后台任务失败, jobId={}", jobId, e);
            return Result.error("查询任务失败: " + e.getMessage());
        }
    }

    @GetMapping("/history")
    public Result<List<WorkOrderBatchJobView>> history(@RequestParam(required = false) String pageType,
                                                       @RequestParam(required = false) Integer limit) {
        try {
            return Result.success(jobService.listJobs(pageType, limit));
        } catch (Exception e) {
            log.error("查询工单后台历史失败", e);
            return Result.error("查询历史失败: " + e.getMessage());
        }
    }

    @PostMapping("/{jobId}/excel")
    public ResponseEntity<byte[]> exportExcel(@PathVariable String jobId,
                                              @RequestBody(required = false) WorkOrderExcelExportRequest request) {
        try {
            return jobService.exportExcel(jobId, request);
        } catch (IllegalArgumentException e) {
            log.warn("导出工单 Excel 失败: {}", e.getMessage());
            return ResponseEntity.badRequest().build();
        } catch (Exception e) {
            log.error("导出工单 Excel 失败, jobId={}", jobId, e);
            return ResponseEntity.internalServerError().build();
        }
    }
}
