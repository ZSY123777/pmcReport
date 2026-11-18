package com.poi.modelprodsales;

import com.poi.common.Result;
import com.poi.schema.SysBizAuditService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.async.DeferredResult;
import org.springframework.web.multipart.MultipartFile;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * 机种产销数据表 — 根据各源 Sheet 生成汇总 Sheet（公式版 / 数据版）
 */
@Slf4j
@RestController
@RequestMapping("/model-prod-sales")
public class ModelProdSalesController {

    private static final int DOWNLOAD_CHUNK_SIZE = 64 * 1024;

    @Autowired
    private ModelProdSalesService modelProdSalesService;

    @Autowired(required = false)
    private SysBizAuditService bizAuditService;

    private static String username(HttpServletRequest request) {
        Object u = request == null ? null : request.getAttribute("fileVaultUsername");
        return u == null ? "" : String.valueOf(u);
    }

    private void auditOk(HttpServletRequest request, String action, String targetType, String targetId,
                         String summary, Object detail) {
        if (bizAuditService == null) return;
        try {
            bizAuditService.ok(SysBizAuditService.MOD_MODEL_PROD_SALES, action, username(request),
                    targetType, targetId, summary, detail);
        } catch (Exception ignore) {
            /* never break business */
        }
    }

    /**
     * POST /poi-api/model-prod-sales/integrate-formula
     */
    @PostMapping("/integrate-formula")
    public Result<Map<String, Object>> integrateFormula(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "years", required = false) String years) {
        log.info("[机种产销] 收到公式版集成请求 file={} size={} years={}",
                file.getOriginalFilename(), file.getSize(), years);
        try {
            Map<String, Object> meta = modelProdSalesService.integrateFormulaAndSave(file, years);
            auditOk(null, "integrate_formula", "file", file.getOriginalFilename(),
                    "公式版集成 " + file.getOriginalFilename(), meta);
            return Result.success("公式版生成完成", meta);
        } catch (Exception e) {
            log.error("机种产销(公式版)失败", e);
            return Result.error(e.getMessage());
        }
    }

    /**
     * POST /poi-api/model-prod-sales/integrate-data
     */
    @PostMapping("/integrate-data")
    public Result<Map<String, Object>> integrateData(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "years", required = false) String years) {
        log.info("[机种产销] 收到数据版集成请求 file={} size={} years={}",
                file.getOriginalFilename(), file.getSize(), years);
        try {
            Map<String, Object> meta = modelProdSalesService.integrateDataAndSave(file, years);
            auditOk(null, "integrate_data", "file", file.getOriginalFilename(),
                    "数据版集成 " + file.getOriginalFilename(), meta);
            return Result.success("数据版生成完成", meta);
        } catch (Exception e) {
            log.error("机种产销(数据版)失败", e);
            return Result.error(e.getMessage());
        }
    }

    /**
     * POST /poi-api/model-prod-sales/generate-template
     * 无需上传文件，仅生成表头结构（可选含一行样例块）。
     */
    @PostMapping("/generate-template")
    public Result<Map<String, Object>> generateTemplate(
            @RequestParam(value = "mode", defaultValue = "formula") String mode,
            @RequestParam(value = "years", required = false) String years,
            @RequestParam(value = "sample_block", defaultValue = "true") boolean sampleBlock) {
        try {
            boolean formulaMode = !"data".equalsIgnoreCase(mode);
            Map<String, Object> meta = modelProdSalesService.generateTemplateAndSave(
                    formulaMode, years, sampleBlock);
            return Result.success("表头模板生成完成", meta);
        } catch (Exception e) {
            log.error("机种产销表头模板失败", e);
            return Result.error(e.getMessage());
        }
    }

    /**
     * DELETE /poi-api/model-prod-sales/history
     */
    @DeleteMapping("/history")
    public Result<Map<String, Object>> clearHistory(HttpServletRequest request) {
        try {
            Map<String, Object> meta = modelProdSalesService.clearIntegrateHistory(username(request));
            int total = meta.get("deleted_total") instanceof Number
                    ? ((Number) meta.get("deleted_total")).intValue() : 0;
            auditOk(request, "clear_history", "history", null, "清空集成历史 " + total + " 条", meta);
            return Result.success("已清空 " + total + " 条历史记录", meta);
        } catch (Exception e) {
            log.error("清空机种产销历史失败", e);
            return Result.error(e.getMessage());
        }
    }

    @GetMapping("/history")
    public Result<List<Map<String, Object>>> listHistory(HttpServletRequest request) {
        try {
            return Result.success("查询成功", modelProdSalesService.listIntegrateHistory(username(request)));
        } catch (Exception e) {
            log.error("查询机种产销导出历史失败", e);
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/public/upload")
    public Result<Map<String, Object>> uploadPublicWorkbook(@RequestParam("file") MultipartFile file,
                                                            @RequestParam("sheetName") String sheetName,
                                                            HttpServletRequest request) {
        try {
            Map<String, Object> meta = modelProdSalesService.uploadPublicWorkbook(
                    file, sheetName, username(request));
            auditOk(request, "upload_public", "sheet", sheetName,
                    "上传公共坑位 " + sheetName, meta);
            return Result.success("公共坑位上传成功", meta);
        } catch (Exception e) {
            log.error("上传机种产销公共坑位失败 sheet={}", sheetName, e);
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/master/upload")
    public Result<Map<String, Object>> uploadMasterWorkbook(@RequestParam("file") MultipartFile file,
                                                            HttpServletRequest request) {
        try {
            Map<String, Object> meta = modelProdSalesService.uploadMasterWorkbook(file, username(request));
            return Result.success("主数据模板上传成功", meta);
        } catch (Exception e) {
            log.error("上传机种产销主数据模板失败", e);
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/mine/upload")
    public Result<Map<String, Object>> uploadPersonalWorkbook(@RequestParam("file") MultipartFile file,
                                                              @RequestParam("period") String period,
                                                              @RequestParam(value = "acceptHeaderMismatch",
                                                                      defaultValue = "false") boolean acceptHeaderMismatch,
                                                              @RequestParam(value = "overwriteFileId",
                                                                      required = false) Integer overwriteFileId,
                                                              HttpServletRequest request) {
        try {
            Map<String, Object> meta = modelProdSalesService.uploadPersonalWorkbook(
                    file, username(request), period, acceptHeaderMismatch, overwriteFileId);
            if (Boolean.TRUE.equals(meta.get("need_header_confirm"))) {
                return Result.success(String.valueOf(meta.get("message")), meta);
            }
            String msg = meta.get("message") == null ? "产销数据上传完成" : String.valueOf(meta.get("message"));
            return Result.success(msg, meta);
        } catch (Exception e) {
            log.error("上传机种产销个人产销数据失败 period={} overwriteFileId={}", period, overwriteFileId, e);
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/mine/integrate-period")
    public Result<Map<String, Object>> integratePersonalPeriod(
            @RequestParam("period") String period,
            @RequestParam(value = "acceptStandardHeader", defaultValue = "false") boolean acceptStandardHeader,
            @RequestParam(value = "fileIds", required = false) List<Integer> fileIds,
            HttpServletRequest request) {
        try {
            Map<String, Object> meta = modelProdSalesService.integratePersonalPeriod(
                    period, username(request), acceptStandardHeader, fileIds);
            if (Boolean.TRUE.equals(meta.get("need_header_confirm"))) {
                return Result.success(String.valueOf(meta.get("message")), meta);
            }
            String msg = meta.get("message") == null ? "月集成完成" : String.valueOf(meta.get("message"));
            return Result.success(msg, meta);
        } catch (Exception e) {
            log.error("机种产销月集成失败 period={}", period, e);
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/mine/roll-next-month")
    public void downloadPersonalNextMonth(@RequestParam("fileId") Integer fileId,
                                          HttpServletRequest request,
                                          HttpServletResponse response) {
        try {
            ModelProdSalesService.ExcelFileWithAccess file =
                    modelProdSalesService.buildPersonalNextMonthWorkbook(fileId, username(request));
            writeBinaryDownload(response, file);
        } catch (IllegalArgumentException e) {
            writeDownloadError(response, HttpServletResponse.SC_BAD_REQUEST, e.getMessage());
        } catch (Exception e) {
            log.error("机种产销滚动生成下月失败 fileId={}", fileId, e);
            writeDownloadError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    e.getMessage() == null ? "生成下月失败" : e.getMessage());
        }
    }

    /**
     * 生成产销表（公式/数据）与手改 Excel：滚动下月并入库。
     * 后台线程执行；HTTP 挂起至真正完成才返回（非刚受理即完成）。
     * 客户端刷新中断等待不影响后台任务；列表仍可见「生成中」。
     */
    @PostMapping("/export/roll-next-month")
    public DeferredResult<Result<Map<String, Object>>> rollFinalNextMonth(
            @RequestParam("fileId") Integer fileId,
            HttpServletRequest request) {
        DeferredResult<Result<Map<String, Object>>> deferred = new DeferredResult<>(600_000L);
        deferred.onTimeout(() -> {
            log.warn("机种产销生成下月等待超时（任务可能仍在后台） fileId={}", fileId);
            if (!deferred.isSetOrExpired()) {
                deferred.setResult(Result.error("等待超时：生成仍在后台继续，请稍后刷新列表查看"));
            }
        });
        try {
            modelProdSalesService.enqueueRollFinalNextMonth(
                    fileId,
                    username(request),
                    meta -> {
                        if (deferred.isSetOrExpired()) {
                            return;
                        }
                        String label = meta.get("period_label") == null
                                ? "下月" : String.valueOf(meta.get("period_label"));
                        String msg = meta.get("message") == null
                                ? ("已生成「" + label + "」并写入列表")
                                : String.valueOf(meta.get("message"));
                        deferred.setResult(Result.success(msg, meta));
                    },
                    err -> {
                        if (!deferred.isSetOrExpired()) {
                            deferred.setResult(Result.error(err == null || err.isBlank() ? "生成下月失败" : err));
                        }
                    });
        } catch (IllegalArgumentException e) {
            deferred.setResult(Result.error(e.getMessage()));
        } catch (Exception e) {
            log.error("机种产销表滚动生成下月入队失败 fileId={}", fileId, e);
            deferred.setResult(Result.error(e.getMessage() == null ? "生成下月失败" : e.getMessage()));
        }
        return deferred;
    }

    @GetMapping("/public/latest")
    public Result<List<Map<String, Object>>> listPublicSheets() {
        try {
            return Result.success("查询成功", modelProdSalesService.listPublicSheets());
        } catch (Exception e) {
            log.error("查询机种产销公共 Sheet 失败", e);
            return Result.error(e.getMessage());
        }
    }

    /**
     * GET /poi-api/model-prod-sales/header-meta?step=export&period=2026-09
     * 表头弹窗：列号 / 表头 / 分行|合并（配置存库）。
     */
    @GetMapping("/header-meta")
    public Result<Map<String, Object>> headerMeta(
            @RequestParam("step") String step,
            @RequestParam(value = "period", required = false) String period) {
        try {
            return Result.success("查询成功", modelProdSalesService.headerMeta(step, period));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("查询机种产销表头配置失败 step={} period={}", step, period, e);
            return Result.error(e.getMessage());
        }
    }

    /**
     * POST /poi-api/model-prod-sales/header-meta/save
     * body: { edits: [ { id, header_name?, row_mode?, is_hidden? }, ... ] }
     */
    @PostMapping("/header-meta/save")
    public Result<Map<String, Object>> saveHeaderMeta(
            @org.springframework.web.bind.annotation.RequestBody Map<String, Object> body) {
        try {
            Object raw = body == null ? null : body.get("edits");
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> edits = raw instanceof List ? (List<Map<String, Object>>) raw : null;
            return Result.success("已保存", modelProdSalesService.saveHeaderColEdits(edits));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("保存机种产销表头配置失败", e);
            return Result.error(e.getMessage());
        }
    }

    /**
     * GET /poi-api/model-prod-sales/plant-config
     * 产销厂别配置（厂别代码列表）；有页权限即可查看。
     */
    @GetMapping("/plant-config")
    public Result<Map<String, Object>> plantConfig() {
        try {
            return Result.success("查询成功", modelProdSalesService.getPlantConfig());
        } catch (IllegalArgumentException | IllegalStateException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("查询机种产销厂别配置失败", e);
            return Result.error(e.getMessage());
        }
    }

    /**
     * POST /poi-api/model-prod-sales/plant-config/save
     * body: { plantCodes: ["1000","2000",...] }
     * 仅管理用户 / 超级管理员可保存。
     */
    @PostMapping("/plant-config/save")
    public Result<Map<String, Object>> savePlantConfig(
            @org.springframework.web.bind.annotation.RequestBody Map<String, Object> body,
            HttpServletRequest request) {
        try {
            Object raw = body == null ? null : body.get("plantCodes");
            List<String> codes = null;
            if (raw instanceof List) {
                codes = new java.util.ArrayList<>();
                for (Object o : (List<?>) raw) {
                    if (o != null) {
                        codes.add(String.valueOf(o));
                    }
                }
            }
            return Result.success("已保存",
                    modelProdSalesService.savePlantConfig(codes, username(request)));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("保存机种产销厂别配置失败", e);
            return Result.error(e.getMessage());
        }
    }

    @GetMapping("/public/template")
    public void downloadPublicSlotTemplate(@RequestParam("sheetName") String sheetName,
                                           HttpServletResponse response) {
        try {
            ModelProdSalesService.ExcelFileWithAccess file =
                    modelProdSalesService.buildPublicSlotTemplate(sheetName);
            byte[] fileData = file.getFileData();
            if (fileData == null || fileData.length == 0) {
                writeDownloadError(response, HttpServletResponse.SC_NOT_FOUND, "模板内容为空");
                return;
            }
            response.setContentType(file.getContentType());
            response.setContentLength(fileData.length);
            response.setHeader("Content-Disposition", buildAttachmentDisposition(file.getFileName()));
            OutputStream out = response.getOutputStream();
            for (int offset = 0; offset < fileData.length; offset += DOWNLOAD_CHUNK_SIZE) {
                int len = Math.min(DOWNLOAD_CHUNK_SIZE, fileData.length - offset);
                out.write(fileData, offset, len);
            }
            out.flush();
        } catch (IllegalArgumentException e) {
            writeDownloadError(response, HttpServletResponse.SC_BAD_REQUEST, e.getMessage());
        } catch (Exception e) {
            log.error("下载公共坑位模板失败 sheet={}", sheetName, e);
            writeDownloadError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "下载模板失败: " + e.getMessage());
        }
    }

    @GetMapping("/master/template")
    public void downloadMasterTemplate(HttpServletResponse response) {
        try {
            ModelProdSalesService.ExcelFileWithAccess file = modelProdSalesService.buildMasterTemplate();
            writeBinaryDownload(response, file);
        } catch (Exception e) {
            log.error("下载主数据模板失败", e);
            writeDownloadError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "下载模板失败: " + e.getMessage());
        }
    }

    @GetMapping("/master/date-template")
    public void downloadMasterDateTemplate(@RequestParam(value = "years", required = false) String years,
                                           @RequestParam(value = "fileId", required = false) Integer fileId,
                                           @RequestParam(value = "period", required = false) String period,
                                           @RequestParam(value = "headerOnly", defaultValue = "false") boolean headerOnly,
                                           @RequestParam(value = "aggregateAll", defaultValue = "false") boolean aggregateAll,
                                           HttpServletRequest request,
                                           HttpServletResponse response) {
        try {
            ModelProdSalesService.ExcelFileWithAccess file =
                    modelProdSalesService.buildMasterDateTemplate(
                            username(request), years, fileId, period, headerOnly, aggregateAll);
            writeBinaryDownload(response, file);
        } catch (IllegalArgumentException e) {
            writeDownloadError(response, HttpServletResponse.SC_BAD_REQUEST, e.getMessage());
        } catch (Exception e) {
            log.error("下载产销数据模板失败", e);
            writeDownloadError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "下载产销数据模板失败: " + e.getMessage());
        }
    }

    @GetMapping("/master/list")
    public Result<List<Map<String, Object>>> listMasterFiles(HttpServletRequest request) {
        try {
            return Result.success("查询成功", modelProdSalesService.listMasterFiles(username(request)));
        } catch (Exception e) {
            log.error("查询机种产销主数据列表失败", e);
            return Result.error(e.getMessage());
        }
    }

    @GetMapping("/master/latest")
    public Result<Map<String, Object>> getLatestMasterWorkbook(HttpServletRequest request) {
        try {
            return Result.success("查询成功",
                    modelProdSalesService.getLatestMasterWorkbookMeta(username(request)));
        } catch (Exception e) {
            log.error("查询机种产销主数据失败", e);
            return Result.error(e.getMessage());
        }
    }

    @GetMapping("/mine/list")
    public Result<List<Map<String, Object>>> listPersonalFiles(
            @RequestParam(value = "period", required = false) String period,
            HttpServletRequest request) {
        try {
            return Result.success("查询成功",
                    modelProdSalesService.listPersonalFiles(username(request), period));
        } catch (Exception e) {
            log.error("查询机种产销个人产销数据列表失败", e);
            return Result.error(e.getMessage());
        }
    }

    @GetMapping("/mine/overwrite-history")
    public Result<List<Map<String, Object>>> listPersonalOverwriteHistory(
            @RequestParam("fileId") Integer fileId,
            HttpServletRequest request) {
        try {
            return Result.success("查询成功",
                    modelProdSalesService.listPersonalOverwriteHistory(fileId, username(request)));
        } catch (Exception e) {
            log.error("查询机种产销个人覆盖历史失败 fileId={}", fileId, e);
            return Result.error(e.getMessage());
        }
    }

    @GetMapping("/mine/period-overview")
    public Result<List<Map<String, Object>>> listPersonalFilesByPeriod(
            @RequestParam("period") String period,
            HttpServletRequest request) {
        try {
            return Result.success("查询成功",
                    modelProdSalesService.listPersonalFilesByPeriod(period, username(request)));
        } catch (Exception e) {
            log.error("查询机种产销月版本收集进度失败 period={}", period, e);
            return Result.error(e.getMessage());
        }
    }

    /**
     * 四步轻量修订指纹：前端 10 秒轮询比对，仅刷新有变化的步骤。
     * query: period=yyyy-MM（个人上传步骤按目标月）
     */
    @GetMapping("/page-revision")
    public Result<Map<String, Object>> pageRevision(
            @RequestParam(value = "period", required = false) String period,
            HttpServletRequest request) {
        try {
            return Result.success(modelProdSalesService.pageRevision(period, username(request)));
        } catch (Exception e) {
            log.error("查询机种产销页面修订指纹失败 period={}", period, e);
            return Result.error(e.getMessage());
        }
    }

    @GetMapping("/mine/bundles")
    public Result<List<Map<String, Object>>> listPersonalBundles(HttpServletRequest request) {
        try {
            return Result.success("查询成功", modelProdSalesService.listPersonalBundles(username(request)));
        } catch (Exception e) {
            log.error("查询机种产销月集成列表失败", e);
            return Result.error(e.getMessage());
        }
    }

    @GetMapping("/mine/latest")
    public Result<Map<String, Object>> getLatestPersonalWorkbook(HttpServletRequest request) {
        try {
            return Result.success("查询成功",
                    modelProdSalesService.getLatestPersonalWorkbookMeta(username(request)));
        } catch (Exception e) {
            log.error("查询机种产销个人产销数据失败", e);
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/export-final")
    public Result<Map<String, Object>> exportFinalReport(
            @RequestParam(value = "mode", defaultValue = "formula") String mode,
            @RequestParam("bundleFileId") Integer bundleFileId,
            HttpServletRequest request) {
        try {
            Map<String, Object> meta = modelProdSalesService.exportFinalReportAndSave(
                    mode, bundleFileId, username(request));
            return Result.success("最终报表导出完成", meta);
        } catch (Exception e) {
            log.error("机种产销最终报表导出失败 bundleFileId={}", bundleFileId, e);
            return Result.error(e.getMessage());
        }
    }

    /** 生成产销表占用状态（已取消互斥，恒为未占用）。 */
    @GetMapping("/export-final/status")
    public Result<Map<String, Object>> exportFinalStatus() {
        return Result.success(ModelProdSalesFinalGenerateGuard.snapshot());
    }

    @GetMapping("/rollup-sources")
    public Result<List<Map<String, Object>>> listRollupSources(
            @RequestParam("period") String period,
            HttpServletRequest request) {
        try {
            return Result.success("查询成功",
                    modelProdSalesService.listRollupSources(period, username(request)));
        } catch (Exception e) {
            log.error("查询产销汇总可选源失败 period={}", period, e);
            return Result.error(e.getMessage());
        }
    }

    @GetMapping("/confirm-candidates")
    public Result<List<Map<String, Object>>> listConfirmCandidates(
            @RequestParam("period") String period, HttpServletRequest request) {
        try {
            return Result.success("查询成功",
                    modelProdSalesService.listConfirmCandidates(period, username(request)));
        } catch (Exception e) {
            log.error("查询可确认产销表失败 period={}", period, e);
            return Result.error(e.getMessage());
        }
    }

    @GetMapping("/confirmed-me")
    public Result<Map<String, Object>> getMyConfirmed(
            @RequestParam("period") String period, HttpServletRequest request) {
        try {
            return Result.success("查询成功",
                    modelProdSalesService.getMyConfirmed(period, username(request)));
        } catch (Exception e) {
            log.error("查询本人确认状态失败 period={}", period, e);
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/confirm")
    public Result<Map<String, Object>> confirmProdSales(
            @RequestParam("fileId") Integer fileId, HttpServletRequest request) {
        try {
            Map<String, Object> meta = modelProdSalesService.confirmProdSales(fileId, username(request));
            auditOk(request, "confirm", "file", String.valueOf(fileId), "确认产销表 fileId=" + fileId, meta);
            return Result.success("确认成功", meta);
        } catch (Exception e) {
            log.error("确认产销表失败 fileId={}", fileId, e);
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/unconfirm")
    public Result<Map<String, Object>> unconfirmProdSales(
            @RequestParam("period") String period, HttpServletRequest request) {
        try {
            Map<String, Object> meta = modelProdSalesService.unconfirmProdSales(period, username(request));
            auditOk(request, "unconfirm", "period", period, "取消确认 period=" + period, meta);
            return Result.success(String.valueOf(meta.get("message")), meta);
        } catch (Exception e) {
            log.error("取消确认失败 period={}", period, e);
            return Result.error(e.getMessage());
        }
    }

    /** 第四步 Luckysheet：只提交改过的格子，保存结果进入手改产销表 */
    @PostMapping("/save-hand-edit")
    public Result<Map<String, Object>> saveHandEdit(@RequestBody Map<String, Object> body,
                                                     HttpServletRequest request) {
        try {
            if (body == null) {
                return Result.error("请求为空");
            }
            Integer fileId = intBody(body.get("fileId"));
            String period = body.get("period") == null ? "" : String.valueOf(body.get("period"));
            boolean accept = Boolean.TRUE.equals(body.get("acceptBnDpWarning"))
                    || "true".equalsIgnoreCase(String.valueOf(body.get("acceptBnDpWarning")));
            Object rawChanges = body.get("changes");
            List<Map<String, Object>> changes = new java.util.ArrayList<>();
            if (rawChanges instanceof List) {
                for (Object item : (List<?>) rawChanges) {
                    if (item instanceof Map) {
                        @SuppressWarnings("unchecked")
                        Map<String, Object> cell = (Map<String, Object>) item;
                        changes.add(cell);
                    }
                }
            }
            Map<String, Object> meta = modelProdSalesService.saveHandEditFromPreview(
                    fileId, period, username(request), accept, changes);
            if (!Boolean.TRUE.equals(meta.get("need_bn_dp_confirm"))) {
                auditOk(request, "save_hand_edit", "file", String.valueOf(fileId),
                        "Luckysheet 保存到手改产销表 fileId=" + fileId, meta);
            }
            String message = meta.get("message") == null ? "手改产销表已保存" : String.valueOf(meta.get("message"));
            return Result.success(message, meta);
        } catch (Exception e) {
            log.error("Luckysheet 保存手改产销表失败", e);
            return Result.error(e.getMessage());
        }
    }

    private static Integer intBody(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        String text = String.valueOf(value).trim();
        if (text.isEmpty()) {
            return null;
        }
        return Integer.valueOf(text);
    }

    @PostMapping("/upload-rollup-source")
    public Result<Map<String, Object>> uploadRollupSource(
            @RequestParam("file") MultipartFile file,
            @RequestParam("period") String period,
            @RequestParam(value = "acceptBnDpWarning", defaultValue = "false") boolean acceptBnDpWarning,
            HttpServletRequest request) {
        try {
            Map<String, Object> meta = modelProdSalesService.uploadRollupEditedWorkbook(
                    file, username(request), period, acceptBnDpWarning);
            if (Boolean.TRUE.equals(meta.get("need_bn_dp_confirm"))) {
                return Result.success(String.valueOf(meta.get("message")), meta);
            }
            return Result.success("手改产销表上传成功", meta);
        } catch (Exception e) {
            log.error("上传手改产销表失败 period={}", period, e);
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/rollup")
    public Result<Map<String, Object>> rollupProdSales(
            @RequestParam("period") String period,
            @RequestParam("fileIds") List<Integer> fileIds,
            @RequestParam(value = "mode", required = false, defaultValue = "formula") String mode,
            HttpServletRequest request) {
        try {
            Map<String, Object> meta = modelProdSalesService.rollupProdSalesAndSave(
                    period, fileIds, username(request), mode);
            String label = meta != null && meta.get("mode_label") != null
                    ? String.valueOf(meta.get("mode_label")) : "产销汇总";
            auditOk(request, "rollup", "period", period, label + " period=" + period, meta);
            return Result.success(label + "完成", meta);
        } catch (Exception e) {
            log.error("产销汇总失败 period={} fileIds={} mode={}", period, fileIds, mode, e);
            return Result.error(e.getMessage());
        }
    }

    @GetMapping("/rollup-history")
    public Result<List<Map<String, Object>>> listRollupHistory(
            @RequestParam(value = "period", required = false) String period) {
        try {
            return Result.success("查询成功", modelProdSalesService.listRollupHistory(period));
        } catch (Exception e) {
            log.error("查询产销汇总历史失败 period={}", period, e);
            return Result.error(e.getMessage());
        }
    }

    /** 当前用户在机种产销页是否为管理用户（门户 pageKey；超管恒 true） */
    @GetMapping("/managers/me")
    public Result<Map<String, Object>> getPageManagerMe(HttpServletRequest request) {
        try {
            return Result.success("查询成功", modelProdSalesService.getPageManagerMe(username(request)));
        } catch (Exception e) {
            log.error("查询机种产销页角色失败", e);
            return Result.error(e.getMessage());
        }
    }

    @DeleteMapping("/file/{fileId}")
    public Result<Map<String, Object>> deleteUploadedFile(@PathVariable("fileId") Integer fileId,
                                                          HttpServletRequest request) {
        try {
            Map<String, Object> meta = modelProdSalesService.deleteUploadedFile(fileId, username(request));
            auditOk(request, "delete_file", "file", String.valueOf(fileId), "删除文件 fileId=" + fileId, meta);
            return Result.success("删除成功", meta);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("删除机种产销文件失败 fileId={}", fileId, e);
            return Result.error(e.getMessage());
        }
    }

    @GetMapping("/download/{fileId}")
    public void downloadScopedFile(@PathVariable("fileId") Integer fileId,
                                   HttpServletRequest request,
                                   HttpServletResponse response) {
        try {
            ModelProdSalesService.ExcelFileWithAccess file =
                    modelProdSalesService.getDownloadableFile(fileId, username(request));
            byte[] fileData = file.getFileData();
            if (fileData == null || fileData.length == 0) {
                writeDownloadError(response, HttpServletResponse.SC_NOT_FOUND, "文件内容为空");
                return;
            }
            String fileName = file.getFileName();
            String contentType = file.getContentType();
            if (contentType == null || contentType.isEmpty()) {
                contentType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
            }
            response.setContentType(contentType);
            response.setContentLength(fileData.length);
            response.setHeader("Content-Disposition", buildAttachmentDisposition(fileName));
            OutputStream out = response.getOutputStream();
            for (int offset = 0; offset < fileData.length; offset += DOWNLOAD_CHUNK_SIZE) {
                int len = Math.min(DOWNLOAD_CHUNK_SIZE, fileData.length - offset);
                out.write(fileData, offset, len);
            }
            out.flush();
        } catch (Exception e) {
            log.error("下载机种产销文件失败 fileId={}", fileId, e);
            writeDownloadError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "下载失败: " + e.getMessage());
        }
    }

    private static void writeBinaryDownload(HttpServletResponse response,
                                            ModelProdSalesService.ExcelFileWithAccess file) throws Exception {
        byte[] fileData = file.getFileData();
        if (fileData == null || fileData.length == 0) {
            writeDownloadError(response, HttpServletResponse.SC_NOT_FOUND, "文件内容为空");
            return;
        }
        String contentType = file.getContentType();
        if (contentType == null || contentType.isEmpty()) {
            contentType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
        }
        response.setContentType(contentType);
        response.setContentLength(fileData.length);
        response.setHeader("Content-Disposition", buildAttachmentDisposition(file.getFileName()));
        String warning = file.getWarningMessage();
        if (warning != null && !warning.isBlank()) {
            String encoded = URLEncoder.encode(warning, StandardCharsets.UTF_8).replace("+", "%20");
            response.setHeader("X-Mps-Warning", encoded);
            response.setHeader("Access-Control-Expose-Headers", "Content-Disposition, X-Mps-Warning");
        }
        OutputStream out = response.getOutputStream();
        for (int offset = 0; offset < fileData.length; offset += DOWNLOAD_CHUNK_SIZE) {
            int len = Math.min(DOWNLOAD_CHUNK_SIZE, fileData.length - offset);
            out.write(fileData, offset, len);
        }
        out.flush();
    }

    private static String buildAttachmentDisposition(String fileName) {
        String safeName = fileName == null ? "download.xlsx" : fileName;
        String encodedFileName = URLEncoder.encode(safeName, StandardCharsets.UTF_8).replace("+", "%20");
        String asciiFallback = safeName.replaceAll("[^\\x00-\\x7F]", "_");
        if (asciiFallback.isEmpty()) {
            asciiFallback = "download.xlsx";
        }
        return String.format("attachment; filename=\"%s\"; filename*=UTF-8''%s", asciiFallback, encodedFileName);
    }

    private static void writeDownloadError(HttpServletResponse response, int status, String message) {
        if (response.isCommitted()) {
            return;
        }
        try {
            response.resetBuffer();
            response.setStatus(status);
            response.setContentType("application/json;charset=UTF-8");
            String safe = message == null ? "下载失败" : message.replace("\"", "'");
            response.getWriter().write("{\"error\":\"" + safe + "\"}");
            response.getWriter().flush();
        } catch (Exception ignored) {
            // ignore
        }
    }
}
