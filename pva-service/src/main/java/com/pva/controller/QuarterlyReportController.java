package com.pva.controller;

import com.pva.common.Result;
import com.pva.service.QuarterlyReportService;
import com.pva.service.QuarterlyReportSummarySeeder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/quarterly-report")
public class QuarterlyReportController {

    private final QuarterlyReportService quarterlyReportService;
    private final QuarterlyReportSummarySeeder summarySeeder;

    public QuarterlyReportController(
            QuarterlyReportService quarterlyReportService,
            QuarterlyReportSummarySeeder summarySeeder) {
        this.quarterlyReportService = quarterlyReportService;
        this.summarySeeder = summarySeeder;
    }

    /**
     * 研发费用-财务（当前仅第一块总预算接库；其余指标后续按同一 year/quarter 扩展）。
     */
    @GetMapping("/fee")
    public Result<Map<String, Object>> fee(
            @RequestParam(value = "year", defaultValue = "2026") int year,
            @RequestParam(value = "quarter", defaultValue = "q4") String quarter) {
        return Result.success(quarterlyReportService.feeSlide(year, quarter));
    }

    /** 汇总表：VersionNo + PageTitle + Title + Value + Reason */
    @GetMapping("/summary")
    public Result<List<Map<String, Object>>> summary(
            @RequestParam("versionNo") String versionNo) {
        return Result.success(quarterlyReportService.listSummaryRows(versionNo));
    }

    /** 同版本按页眉分组 */
    @GetMapping("/summary-by-page")
    public Result<Map<String, List<Map<String, Object>>>> summaryByPage(
            @RequestParam("versionNo") String versionNo) {
        return Result.success(quarterlyReportService.listSummaryByPage(versionNo));
    }

    /**
     * 将 PPT 样例写入汇总表（版本无数据时 insert；force=true 时先删后写）。
     * 也可依赖服务启动时自动 seed。
     */
    @PostMapping("/summary/seed-ppt")
    public Result<Map<String, Object>> seedPpt(
            @RequestParam(value = "versionNo", defaultValue = "202609") String versionNo,
            @RequestParam(value = "force", defaultValue = "false") boolean force) {
        int rows = force ? summarySeeder.reseed(versionNo.trim()) : summarySeeder.seedIfEmpty(versionNo.trim());
        return Result.success(Map.of("versionNo", versionNo.trim(), "rowsInserted", rows));
    }
}
