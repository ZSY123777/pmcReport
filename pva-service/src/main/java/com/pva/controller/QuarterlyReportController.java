package com.pva.controller;

import com.pva.PvaUploadAccess;
import com.pva.common.Result;
import com.pva.service.QuarterlyReportPptExportService;
import com.pva.service.QuarterlyReportService;
import com.pva.service.QuarterlyReportSummarySeeder;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/quarterly-report")
public class QuarterlyReportController {

    private final QuarterlyReportService quarterlyReportService;
    private final QuarterlyReportSummarySeeder summarySeeder;
    private final QuarterlyReportPptExportService pptExportService;

    public QuarterlyReportController(
            QuarterlyReportService quarterlyReportService,
            QuarterlyReportSummarySeeder summarySeeder,
            QuarterlyReportPptExportService pptExportService) {
        this.quarterlyReportService = quarterlyReportService;
        this.summarySeeder = summarySeeder;
        this.pptExportService = pptExportService;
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

    /** 六页数据包（PVA_QuarterlyReportSummary → fee/value/opo/raw/fg/wip） */
    @GetMapping("/pack")
    public Result<Map<String, Object>> pack(
            @RequestParam(value = "year", defaultValue = "2026") int year,
            @RequestParam(value = "quarter", defaultValue = "q4") String quarter) {
        return Result.success(quarterlyReportService.reportPack(year, quarter));
    }

    /** 按当前季度 pack 写入 PPT 底板并下载 */
    @GetMapping("/export-ppt")
    public ResponseEntity<byte[]> exportPpt(
            @RequestParam(value = "year", defaultValue = "2026") int year,
            @RequestParam(value = "quarter", defaultValue = "q4") String quarter) throws Exception {
        byte[] body = pptExportService.export(year, quarter);
        String q = quarter == null ? "q4" : quarter.trim().toLowerCase();
        String fileName = URLEncoder.encode("Y26季度报告_" + q.toUpperCase() + ".pptx", StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + fileName)
                .contentType(
                        MediaType.parseMediaType(
                                "application/vnd.openxmlformats-officedocument.presentationml.presentation"))
                .body(body);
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
     * 不会自动执行，仅在本接口或运维脚本显式调用时写入。
     */
    @PostMapping("/summary/seed-ppt")
    public Result<Map<String, Object>> seedPpt(
            @RequestParam(value = "versionNo", defaultValue = "202609") String versionNo,
            @RequestParam(value = "force", defaultValue = "false") boolean force) {
        String v = versionNo.trim();
        int rows;
        if (force && "202603".equals(v)) {
            rows = summarySeeder.reseedQ1Ppt(v);
        } else if (force && "202606".equals(v)) {
            rows = summarySeeder.reseedQ2Ppt(v);
        } else if (force) {
            rows = summarySeeder.reseed(v);
        } else if ("202603".equals(v)) {
            rows = summarySeeder.seedQ1IfEmpty(v);
        } else if ("202606".equals(v)) {
            rows = summarySeeder.seedQ2IfEmpty(v);
        } else {
            rows = summarySeeder.seedIfEmpty(v);
        }
        return Result.success(Map.of("versionNo", v, "rowsInserted", rows));
    }

    /** 删光指定版本后重灌 Q1PPT 解析稿（默认 202603）。 */
    @PostMapping("/summary/reseed-q1-ppt")
    public Result<Map<String, Object>> reseedQ1Ppt(
            @RequestParam(value = "versionNo", defaultValue = "202603") String versionNo) {
        String v = versionNo == null ? "202603" : versionNo.trim();
        int rows = summarySeeder.reseedQ1Ppt(v);
        return Result.success(Map.of("versionNo", v, "rowsInserted", rows, "clearedPrevious", true));
    }

    /** 锁板预览：各按月表 MAX(VersionNo) 须一致，锁板版本即该统一 YYYYMM（非「本月版本」）。 */
    @GetMapping("/lock-board/preview")
    public Result<Map<String, Object>> lockBoardPreview(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam(value = "versionNo", required = false) String versionNo) {
        PvaUploadAccess.require(mc);
        return Result.success(quarterlyReportService.lockBoardPreview(versionNo));
    }

    /** 季度报告锁板：版本统一后跑 PVA_QuarterlyReportSummary_BuildFromPva。 */
    @PostMapping("/lock-board")
    public Result<Map<String, Object>> lockBoard(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam(value = "versionNo", required = false) String versionNo) {
        PvaUploadAccess.require(mc);
        return Result.success("锁板完成", quarterlyReportService.lockBoardFromPva(versionNo));
    }

    /** 「研发费用-财务 · 项目分布」规则（单表：TOP 排序 + 项目汇总 + 项目合并）。 */
    @GetMapping("/fee-project-dist-rules")
    public Result<List<Map<String, Object>>> feeProjectDistRules(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam(value = "budgetYear", defaultValue = "2026") int budgetYear) {
        PvaUploadAccess.require(mc);
        return Result.success(quarterlyReportService.listFeeProjectDistRules(budgetYear));
    }

    @PostMapping("/fee-project-dist-rules")
    public Result<Map<String, Object>> saveFeeProjectDistRules(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam(value = "budgetYear", defaultValue = "2026") int budgetYear,
            @RequestBody List<Map<String, Object>> rows) {
        PvaUploadAccess.require(mc);
        quarterlyReportService.saveFeeProjectDistRules(budgetYear, rows);
        return Result.success(Map.of("budgetYear", budgetYear, "saved", rows == null ? 0 : rows.size()));
    }

    @GetMapping("/fee-project-dist-rules/export")
    public ResponseEntity<byte[]> exportFeeProjectDistRules(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam(value = "budgetYear", defaultValue = "2026") int budgetYear)
            throws Exception {
        PvaUploadAccess.require(mc);
        byte[] body = quarterlyReportService.exportFeeProjectDistRulesExcel(budgetYear);
        String fn = "PVA_QuarterlyFeePgRule_" + budgetYear + ".xlsx";
        String encoded = URLEncoder.encode(fn, StandardCharsets.UTF_8).replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + encoded)
                .contentType(
                        MediaType.parseMediaType(
                                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(body);
    }

    /** 导入后覆盖该 BudgetYear 全部规则行 */
    @PostMapping("/fee-project-dist-rules/import")
    public Result<Map<String, Object>> importFeeProjectDistRules(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam(value = "budgetYear", defaultValue = "2026") int budgetYear,
            @RequestParam("file") MultipartFile file)
            throws Exception {
        PvaUploadAccess.require(mc);
        int n = quarterlyReportService.importFeeProjectDistRulesExcel(budgetYear, file);
        return Result.success("已导入并替换本预算年全部规则", Map.of("budgetYear", budgetYear, "saved", n));
    }
}
