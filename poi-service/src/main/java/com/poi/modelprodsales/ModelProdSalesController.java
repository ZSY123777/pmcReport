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
import java.util.ArrayList;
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

    @Autowired
    private ModelProdSalesUserSuiteService userSuiteService;

    @Autowired
    private ModelProdSalesCapacityService capacityService;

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
            return Result.success("已保存", modelProdSalesService.saveHeaderColEdits(edits, longList(body == null ? null : body.get("order"))));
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
     * GET /poi-api/model-prod-sales/macro-config
     * 宏读取的产销配置。本机 Excel 不登录也可查；其它来源仍要登录。
     */
    @GetMapping("/macro-config")
    public Result<Map<String, Object>> macroConfig() {
        try {
            return Result.success("查询成功", modelProdSalesService.getMacroConfig());
        } catch (IllegalArgumentException | IllegalStateException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("查询机种产销宏配置失败", e);
            return Result.error(e.getMessage());
        }
    }

    /**
     * GET /poi-api/model-prod-sales/macro-source
     * 本机 Excel「重新下载宏」拉取最新 MpsRefresh 源码。只放行本机 GET。
     */
    @GetMapping("/macro-source")
    public void macroSource(HttpServletResponse response) throws java.io.IOException {
        byte[] bytes = ModelProdSalesMacroLinks.currentMacroSource();
        if (bytes == null) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND, "没有宏源码");
            return;
        }
        response.setStatus(HttpServletResponse.SC_OK);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType("text/plain;charset=UTF-8");
        response.setHeader("X-Macro-Rev", ModelProdSalesMacroLinks.currentRevision());
        response.setContentLength(bytes.length);
        response.getOutputStream().write(bytes);
    }

    /**
     * 选择外部 Excel，注入当前刷新宏后直接下载。不入库，不写审计。
     */
    @PostMapping("/macro/inject")
    public void injectExternalMacro(@RequestParam("file") MultipartFile file,
                                    HttpServletRequest request,
                                    HttpServletResponse response) {
        try {
            if (username(request).isBlank()) {
                writeDownloadError(response, HttpServletResponse.SC_UNAUTHORIZED, "请先登录");
                return;
            }
            if (file == null || file.isEmpty()) {
                writeDownloadError(response, HttpServletResponse.SC_BAD_REQUEST, "请选择 Excel");
                return;
            }
            ModelProdSalesRefreshMacroInject.Named named = ModelProdSalesRefreshMacroInject.named(
                    file.getBytes(), file.getOriginalFilename());
            writeBinaryDownload(response, new ModelProdSalesService.ExcelFileWithAccess(
                    named.bytes,
                    named.fileName,
                    "application/vnd.ms-excel.sheet.macroEnabled.12"));
        } catch (IllegalArgumentException e) {
            writeDownloadError(response, HttpServletResponse.SC_BAD_REQUEST,
                    e.getMessage() == null ? "不是可嵌入宏的 Excel" : e.getMessage());
        } catch (Exception e) {
            log.error("注入宏失败", e);
            writeDownloadError(response, HttpServletResponse.SC_BAD_REQUEST,
                    e.getMessage() == null ? "注入宏失败" : e.getMessage());
        }
    }

    /**
     * 选择外部 Excel，按产销配置年窗出一份新文件并注入宏。原文件不改，不入库。
     */
    @PostMapping("/year-change")
    public void yearChange(@RequestParam("file") MultipartFile file,
                           HttpServletRequest request,
                           HttpServletResponse response) {
        try {
            if (username(request).isBlank()) {
                writeDownloadError(response, HttpServletResponse.SC_UNAUTHORIZED, "请先登录");
                return;
            }
            if (!com.poi.modelprodsales.ModelProdSalesMacroLinks.localEnv()) {
                writeDownloadError(response, HttpServletResponse.SC_NOT_FOUND, "正式环境不提供改年度");
                return;
            }
            if (file == null || file.isEmpty()) {
                writeDownloadError(response, HttpServletResponse.SC_BAD_REQUEST, "请选择 Excel");
                return;
            }
            String original = file.getOriginalFilename();
            String lower = original == null ? "" : original.toLowerCase(java.util.Locale.ROOT);
            if (!lower.endsWith(".xlsx") && !lower.endsWith(".xlsm")) {
                writeDownloadError(response, HttpServletResponse.SC_BAD_REQUEST, "请选择 xlsx 或 xlsm");
                return;
            }
            com.poi.modelprodsales.integrate.ModelProdSalesYearChangeSupport.Named named =
                    com.poi.modelprodsales.integrate.ModelProdSalesYearChangeSupport.apply(
                            file.getBytes(), original);
            writeBinaryDownload(response, new ModelProdSalesService.ExcelFileWithAccess(
                    named.bytes,
                    named.fileName,
                    "application/vnd.ms-excel.sheet.macroEnabled.12"));
        } catch (IllegalArgumentException e) {
            writeDownloadError(response, HttpServletResponse.SC_BAD_REQUEST,
                    e.getMessage() == null ? "改年度失败" : e.getMessage());
        } catch (Exception e) {
            log.error("改年度失败", e);
            writeDownloadError(response, HttpServletResponse.SC_BAD_REQUEST,
                    e.getMessage() == null ? "改年度失败" : e.getMessage());
        }
    }

    /**
     * GET /poi-api/model-prod-sales/macro-version
     * 部署时算好的版本号。查询只对比这个号，对不上才替换宏。
     */
    @GetMapping("/macro-version")
    public void macroVersion(HttpServletResponse response) throws java.io.IOException {
        byte[] bytes = ModelProdSalesMacroLinks.currentMacroSource();
        if (bytes == null) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND, "没有宏源码");
            return;
        }
        byte[] rev = ModelProdSalesMacroLinks.currentRevision().getBytes(StandardCharsets.US_ASCII);
        response.setStatus(HttpServletResponse.SC_OK);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType("text/plain;charset=UTF-8");
        response.setContentLength(rev.length);
        response.getOutputStream().write(rev);
    }

    /**
     * GET /poi-api/model-prod-sales/macro-manifest
     * 每个过程一个短哈希。宏用来找出改过的过程，避免整份导入。
     */
    @GetMapping("/macro-manifest")
    public void macroManifest(HttpServletResponse response) throws java.io.IOException {
        byte[] bytes = ModelProdSalesMacroLinks.currentMacroSource();
        if (bytes == null) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND, "没有宏源码");
            return;
        }
        String text = ModelProdSalesMacroParts.manifest(
                new String(bytes, StandardCharsets.UTF_8),
                ModelProdSalesMacroLinks.currentRevision());
        writePlain(response, text);
    }

    /**
     * GET /poi-api/model-prod-sales/macro-parts?name=过程名&amp;name=__header__
     * 只返回点名的过程正文。__header__ 是模块顶部声明。
     */
    @GetMapping("/macro-parts")
    public void macroParts(@RequestParam(value = "name", required = false) List<String> names,
                           HttpServletResponse response) throws java.io.IOException {
        byte[] bytes = ModelProdSalesMacroLinks.currentMacroSource();
        if (bytes == null) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND, "没有宏源码");
            return;
        }
        String text = ModelProdSalesMacroParts.parts(new String(bytes, StandardCharsets.UTF_8), names);
        writePlain(response, text);
    }

    /**
     * GET /poi-api/model-prod-sales/macro-patcher
     * 很小的补丁模块。用来改 MpsRefresh 里少数几个过程，避免整份导入。
     */
    @GetMapping("/macro-patcher")
    public void macroPatcher(HttpServletResponse response) throws java.io.IOException {
        java.io.InputStream in = ModelProdSalesMacroLinks.class.getResourceAsStream("/modelprodsales/MpsPatch.bas");
        if (in == null) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND, "没有补丁模块");
            return;
        }
        try {
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) >= 0) {
                bos.write(buf, 0, n);
            }
            byte[] bytes = bos.toByteArray();
            response.setStatus(HttpServletResponse.SC_OK);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.setContentType("text/plain;charset=UTF-8");
            response.setContentLength(bytes.length);
            response.getOutputStream().write(bytes);
        } finally {
            in.close();
        }
    }

    private static void writePlain(HttpServletResponse response, String text) throws java.io.IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        response.setStatus(HttpServletResponse.SC_OK);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType("text/plain;charset=UTF-8");
        response.setContentLength(bytes.length);
        response.getOutputStream().write(bytes);
    }

    /**
     * POST /poi-api/model-prod-sales/plant-config/save
     * body: { plantCodes: ["1000","2000",...], plantRows: [{plantCode, formerCodes}], sortRows: [{dept, speed}, ...] }
     * plantRows 有则用它的厂别和旧页签。sortRows 缺省时不覆盖已有映射。仅管理用户 / 超级管理员可保存。
     */
    @PostMapping("/plant-config/save")
    public Result<Map<String, Object>> savePlantConfig(
            @org.springframework.web.bind.annotation.RequestBody Map<String, Object> body,
            HttpServletRequest request) {
        try {
            if (body != null && body.containsKey("yearEffectiveFrom")
                    && !body.containsKey("plantRows") && !body.containsKey("plantCodes")) {
                String plantYears = body.get("yearPlantYearsText") == null
                        ? joinYearField(body.get("yearPlantYears"))
                        : String.valueOf(body.get("yearPlantYearsText"));
                String projectYears = body.get("yearProjectYearsText") == null
                        ? joinYearField(body.get("yearProjectYears"))
                        : String.valueOf(body.get("yearProjectYearsText"));
                return Result.success("已保存",
                        modelProdSalesService.saveYearWindow(
                                String.valueOf(body.get("yearEffectiveFrom")),
                                plantYears, projectYears, username(request)));
            }
            List<String> codes = null;
            List<List<String>> formers = null;
            Object rowsRaw = body == null ? null : body.get("plantRows");
            if (rowsRaw instanceof List && !((List<?>) rowsRaw).isEmpty()) {
                codes = new java.util.ArrayList<>();
                formers = new java.util.ArrayList<>();
                for (Object o : (List<?>) rowsRaw) {
                    if (!(o instanceof Map)) {
                        continue;
                    }
                    Map<?, ?> item = (Map<?, ?>) o;
                    Object code = item.get("plantCode");
                    if (code == null) {
                        code = item.get("plant_code");
                    }
                    codes.add(code == null ? "" : String.valueOf(code));
                    formers.add(readFormerCodes(item.get("formerCodes")));
                }
            }
            Object raw = body == null ? null : body.get("plantCodes");
            if (codes == null && raw instanceof List) {
                codes = new java.util.ArrayList<>();
                for (Object o : (List<?>) raw) {
                    if (o != null) {
                        codes.add(String.valueOf(o));
                    }
                }
            }
            List<Map<String, String>> sortRows = null;
            if (body != null && body.containsKey("sortRows")) {
                sortRows = new java.util.ArrayList<>();
                Object rawSort = body.get("sortRows");
                if (rawSort instanceof List) {
                    for (Object o : (List<?>) rawSort) {
                        if (!(o instanceof Map)) {
                            continue;
                        }
                        Map<?, ?> item = (Map<?, ?>) o;
                        Map<String, String> row = new java.util.LinkedHashMap<>();
                        row.put("dept", item.get("dept") == null ? "" : String.valueOf(item.get("dept")));
                        row.put("speed", item.get("speed") == null ? "" : String.valueOf(item.get("speed")));
                        sortRows.add(row);
                    }
                }
            }
            List<String> topGroupLabels = null;
            List<String> topDeptNames = null;
            List<String> topDeptLabels = null;
            if (body != null && body.containsKey("topDeptLabelSets")) {
                topGroupLabels = readStringList(body.get("topGroupLabels"));
                topDeptNames = readStringList(body.get("topDeptNames"));
                return Result.success("已保存",
                        modelProdSalesService.savePlantConfigEach(
                                codes, formers, sortRows, topGroupLabels, topDeptNames,
                                readStringMatrix(body.get("topDeptLabelSets")),
                                username(request)));
            }
            if (body != null && (body.containsKey("topGroupLabels")
                    || body.containsKey("topDeptNames")
                    || body.containsKey("topDeptLabels"))) {
                topGroupLabels = readStringList(body.get("topGroupLabels"));
                topDeptNames = readStringList(body.get("topDeptNames"));
                topDeptLabels = body.containsKey("topDeptLabels")
                        ? readStringList(body.get("topDeptLabels")) : null;
            }
            return Result.success("已保存",
                    modelProdSalesService.savePlantConfig(
                            codes, formers, sortRows, topGroupLabels, topDeptNames, topDeptLabels,
                            username(request)));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("保存机种产销厂别配置失败", e);
            return Result.error(e.getMessage());
        }
    }

    private static List<String> readStringList(Object raw) {
        List<String> out = new java.util.ArrayList<>();
        if (raw instanceof List) {
            for (Object item : (List<?>) raw) {
                out.add(item == null ? "" : String.valueOf(item));
            }
        }
        return out;
    }

    private static List<List<String>> readStringMatrix(Object raw) {
        List<List<String>> out = new java.util.ArrayList<>();
        if (raw instanceof List) {
            for (Object row : (List<?>) raw) {
                out.add(readStringList(row));
            }
        }
        return out;
    }

    private static String joinYearField(Object raw) {
        if (raw instanceof List) {
            StringBuilder sb = new StringBuilder();
            for (Object item : (List<?>) raw) {
                if (item == null) {
                    continue;
                }
                if (sb.length() > 0) {
                    sb.append(',');
                }
                sb.append(String.valueOf(item).trim());
            }
            return sb.toString();
        }
        return raw == null ? "" : String.valueOf(raw);
    }

    private static List<String> readFormerCodes(Object raw) {
        List<String> out = new java.util.ArrayList<>();
        if (raw instanceof List) {
            for (Object item : (List<?>) raw) {
                if (item != null) {
                    out.add(String.valueOf(item));
                }
            }
            return out;
        }
        if (raw != null) {
            String text = String.valueOf(raw);
            if (!text.trim().isEmpty()) {
                out.add(text);
            }
        }
        return out;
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
                                           @RequestParam(value = "suiteVersionId", required = false) Long suiteVersionId,
                                           @RequestParam(value = "period", required = false) String period,
                                           @RequestParam(value = "headerOnly", defaultValue = "false") boolean headerOnly,
                                           @RequestParam(value = "aggregateAll", defaultValue = "false") boolean aggregateAll,
                                           HttpServletRequest request,
                                           HttpServletResponse response) {
        try {
            ModelProdSalesService.ExcelFileWithAccess file =
                    modelProdSalesService.buildMasterDateTemplate(
                            username(request), years, fileId, suiteVersionId, period, headerOnly, aggregateAll);
            writeBinaryDownload(response, file);
        } catch (IllegalArgumentException e) {
            writeDownloadError(response, HttpServletResponse.SC_BAD_REQUEST, e.getMessage());
        } catch (Exception e) {
            log.error("下载产销数据模板失败", e);
            writeDownloadError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "下载产销数据模板失败: " + e.getMessage());
        }
    }

    @GetMapping("/master/date-template-fill")
    public void downloadFillMacroDateTemplate(@RequestParam(value = "years", required = false) String years,
                                              @RequestParam(value = "fileId", required = false) Integer fileId,
                                              @RequestParam(value = "suiteVersionId", required = false) Long suiteVersionId,
                                              @RequestParam(value = "period", required = false) String period,
                                              @RequestParam(value = "headerOnly", defaultValue = "false") boolean headerOnly,
                                              @RequestParam(value = "aggregateAll", defaultValue = "false") boolean aggregateAll,
                                              HttpServletRequest request,
                                              HttpServletResponse response) {
        try {
            ModelProdSalesService.ExcelFileWithAccess file =
                    modelProdSalesService.buildFillMacroDateTemplate(
                            username(request), years, fileId, suiteVersionId, period, headerOnly, aggregateAll);
            writeBinaryDownload(response, file);
        } catch (IllegalArgumentException e) {
            writeDownloadError(response, HttpServletResponse.SC_BAD_REQUEST, e.getMessage());
        } catch (Exception e) {
            log.error("下载填写副本模板失败", e);
            writeDownloadError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "下载填写副本模板失败: " + e.getMessage());
        }
    }

    @GetMapping("/master/rows")
    public Result<Map<String, Object>> loadMasterGrid(HttpServletRequest request) {
        try {
            return Result.success("查询成功", modelProdSalesService.loadMasterGrid(username(request)));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("读取页面项目信息失败", e);
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/master/rows")
    public Result<Map<String, Object>> saveMasterGrid(@RequestBody Map<String, Object> body,
                                                      HttpServletRequest request) {
        try {
            List<Map<String, String>> rows = new java.util.ArrayList<Map<String, String>>();
            Object raw = body == null ? null : body.get("rows");
            if (raw instanceof List) {
                for (Object item : (List<?>) raw) {
                    if (!(item instanceof Map)) {
                        continue;
                    }
                    Map<String, String> rec = new java.util.LinkedHashMap<String, String>();
                    for (Map.Entry<?, ?> entry : ((Map<?, ?>) item).entrySet()) {
                        if (entry.getKey() == null) {
                            continue;
                        }
                        rec.put(String.valueOf(entry.getKey()),
                                entry.getValue() == null ? "" : String.valueOf(entry.getValue()));
                    }
                    rows.add(rec);
                }
            }
            Map<String, Object> meta = modelProdSalesService.saveMasterGrid(rows, username(request));
            auditOk(request, "save_master_grid", "file", String.valueOf(meta.get("file_id")),
                    "页面保存项目信息", meta);
            return Result.success("项目信息已保存", meta);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("保存页面项目信息失败", e);
            return Result.error(e.getMessage());
        }
    }

    @GetMapping("/capacity")
    public Result<Map<String, Object>> loadCapacity(@RequestParam(value = "versionId", required = false) Long versionId,
                                                    HttpServletRequest request) {
        try {
            return Result.success("查询成功", capacityService.load(versionId, username(request)));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("读取产能版本失败", e);
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/capacity/upload")
    public Result<Map<String, Object>> uploadCapacity(@RequestParam("file") MultipartFile file,
                                                      HttpServletRequest request) {
        try {
            Map<String, Object> meta = capacityService.upload(username(request), file);
            auditOk(request, "upload_capacity", "file", String.valueOf(meta.get("version_id")),
                    "上传产能", meta);
            return Result.success(String.valueOf(meta.get("message")), meta);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("上传产能失败", e);
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/capacity/restore")
    public Result<Map<String, Object>> restoreCapacity(@RequestBody Map<String, Object> body,
                                                       HttpServletRequest request) {
        try {
            Long versionId = longValue(body == null ? null : body.get("versionId"));
            Map<String, Object> meta = capacityService.restore(username(request), versionId);
            return Result.success("已切换到该版本", meta);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("切换产能版本失败", e);
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/capacity/delete")
    public Result<Map<String, Object>> deleteCapacity(@RequestBody Map<String, Object> body,
                                                      HttpServletRequest request) {
        try {
            Long versionId = longValue(body == null ? null : body.get("versionId"));
            Map<String, Object> meta = capacityService.delete(username(request), versionId);
            return Result.success("已删除该版本", meta);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("删除产能版本失败", e);
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/capacity/save")
    public Result<Map<String, Object>> saveCapacity(@RequestBody Map<String, Object> body,
                                                    HttpServletRequest request) {
        try {
            Long versionId = longValue(body == null ? null : body.get("versionId"));
            List<Map<String, Object>> rows = new java.util.ArrayList<Map<String, Object>>();
            Object raw = body == null ? null : body.get("rows");
            if (raw instanceof List) {
                for (Object item : (List<?>) raw) {
                    if (item instanceof Map) {
                        @SuppressWarnings("unchecked")
                        Map<String, Object> one = (Map<String, Object>) item;
                        rows.add(one);
                    }
                }
            }
            Map<String, Object> meta = capacityService.save(username(request), versionId, rows);
            auditOk(request, "save_capacity", "file", String.valueOf(versionId), "保存产能", meta);
            return Result.success(String.valueOf(meta.get("message")), meta);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("保存产能失败", e);
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/capacity/compare")
    public Result<Map<String, Object>> compareCapacity(@RequestBody Map<String, Object> body,
                                                       HttpServletRequest request) {
        try {
            Integer fileId = intValue(body == null ? null : body.get("fileId"));
            Long versionId = longValue(body == null ? null : body.get("versionId"));
            Map<String, Object> meta = capacityService.compare(username(request), fileId, versionId);
            return Result.success(String.valueOf(meta.get("message")), meta);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("比对产能失败", e);
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/capacity/apply")
    public Result<Map<String, Object>> applyCapacity(@RequestBody Map<String, Object> body,
                                                     HttpServletRequest request) {
        try {
            Integer fileId = intValue(body == null ? null : body.get("fileId"));
            Long versionId = longValue(body == null ? null : body.get("versionId"));
            Map<String, Object> meta = capacityService.apply(username(request), fileId, versionId);
            auditOk(request, "apply_capacity", "file", String.valueOf(fileId), "填充产能", meta);
            return Result.success(String.valueOf(meta.get("message")), meta);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("填充产能失败", e);
            return Result.error(e.getMessage());
        }
    }

    @GetMapping("/my-suites/workbook")
    public void downloadMySuiteWorkbook(@RequestParam(value = "versionId", required = false) Long versionId,
                                        @RequestParam(value = "empty", defaultValue = "false") boolean empty,
                                        @RequestParam(value = "period", required = false) String period,
                                        HttpServletRequest request,
                                        HttpServletResponse response) {
        try {
            String text = period == null ? "" : period.trim();
            java.time.YearMonth ym = text.isEmpty()
                    ? java.time.YearMonth.now()
                    : ModelProdSalesPersonalCollectSupport.parsePeriod(text);
            byte[] bytes = userSuiteService.buildWorkbook(username(request), versionId, empty, ym);
            ModelProdSalesRefreshMacroInject.Named xlsm = ModelProdSalesRefreshMacroInject.named(
                    bytes, empty ? "项目信息-空表.xlsx" : "项目信息.xlsx");
            writeBinaryDownload(response, new ModelProdSalesService.ExcelFileWithAccess(
                    xlsm.bytes,
                    xlsm.fileName,
                    "application/vnd.ms-excel.sheet.macroEnabled.12"));
        } catch (IllegalArgumentException e) {
            writeDownloadError(response, HttpServletResponse.SC_BAD_REQUEST, e.getMessage());
        } catch (Exception e) {
            log.error("导出项目信息工作簿失败", e);
            writeDownloadError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "导出项目信息失败: " + e.getMessage());
        }
    }

    @PostMapping("/my-suites/import")
    public Result<Map<String, Object>> importMySuites(@RequestParam("file") MultipartFile file,
                                                      @RequestParam(value = "versionId", required = false) Long versionId,
                                                      HttpServletRequest request) {
        try {
            byte[] data = file == null ? null : file.getBytes();
            Map<String, Object> meta = userSuiteService.importWorkbook(username(request), data, versionId);
            boolean overwrote = meta != null && Boolean.TRUE.equals(meta.get("overwrote"));
            auditOk(request, "import_my_suites", "user", username(request),
                    overwrote ? "在线表写回项目信息原版本" : "在线表记为项目信息新版本", meta);
            return Result.success(overwrote ? "项目信息已保存到原版本" : "项目信息已另存为新版本", meta);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("导入在线项目信息失败", e);
            return Result.error(e.getMessage());
        }
    }

    /** 本机宏把项目表同步成这个人项目信息区的新一版，并标成当前。 */
    @PostMapping("/my-suites/import-from-macro")
    public Result<Map<String, Object>> importMySuitesFromMacro(@RequestParam("file") MultipartFile file,
                                                                HttpServletRequest request) {
        try {
            byte[] data = file == null ? null : file.getBytes();
            Map<String, Object> meta = userSuiteService.importFromMacro(username(request), data);
            int n = 0;
            Object suites = meta == null ? null : meta.get("suites");
            if (suites instanceof List) {
                n = ((List<?>) suites).size();
            }
            auditOk(request, "import_my_suites_macro", "user", username(request), "宏同步项目信息", meta);
            return Result.success("已同步到项目信息区，共 " + n + " 条。这一版已标成当前", meta);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("宏同步项目信息失败", e);
            return Result.error(e.getMessage());
        }
    }

    @GetMapping("/my-suites")
    public Result<Map<String, Object>> loadMySuites(@RequestParam(value = "versionId", required = false) Long versionId,
                                                    HttpServletRequest request) {
        try {
            return Result.success("查询成功", userSuiteService.load(username(request), versionId));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("读取个人项目信息失败", e);
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/my-suites")
    public Result<Map<String, Object>> saveMySuites(@RequestBody Map<String, Object> body,
                                                    HttpServletRequest request) {
        try {
            Long versionId = longValue(body == null ? null : body.get("versionId"));
            Map<String, Object> meta = userSuiteService.save(username(request), versionId, suitePayload(body));
            auditOk(request, "save_my_suites", "user", username(request), "新增项目信息版本", meta);
            return Result.success("项目信息已另存为新版本", meta);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("保存个人项目信息失败", e);
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/my-suites/sync")
    public Result<Map<String, Object>> syncMySuites(@RequestBody Map<String, Object> body,
                                                    HttpServletRequest request) {
        try {
            Integer fileId = intValue(body == null ? null : body.get("fileId"));
            Map<String, Object> meta = userSuiteService.syncFromFile(username(request), fileId);
            auditOk(request, "sync_my_suites", "file", String.valueOf(fileId), "同步项目信息版本", meta);
            return Result.success("已同步到项目信息区", meta);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("同步项目信息失败", e);
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/my-suites/delete")
    public Result<Map<String, Object>> deleteMySuites(@RequestBody Map<String, Object> body,
                                                      HttpServletRequest request) {
        try {
            Long versionId = longValue(body == null ? null : body.get("versionId"));
            Map<String, Object> meta = userSuiteService.delete(username(request), versionId);
            auditOk(request, "delete_my_suites", "user", username(request), "删除项目信息版本", meta);
            return Result.success("已删除该版本", meta);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("删除项目信息版本失败", e);
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/my-suites/restore")
    public Result<Map<String, Object>> restoreMySuites(@RequestBody Map<String, Object> body,
                                                       HttpServletRequest request) {
        try {
            Long versionId = longValue(body == null ? null : body.get("versionId"));
            Map<String, Object> meta = userSuiteService.restore(username(request), versionId);
            auditOk(request, "restore_my_suites", "user", username(request), "恢复项目信息版本", meta);
            return Result.success("已恢复该版本", meta);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("恢复项目信息版本失败", e);
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/my-suites/edit-file")
    public Result<Map<String, Object>> editFileSuites(@RequestBody Map<String, Object> body,
                                                      HttpServletRequest request) {
        try {
            Integer fileId = intValue(body == null ? null : body.get("fileId"));
            Map<String, Object> meta = userSuiteService.saveIntoFile(username(request), fileId, suitePayload(body));
            auditOk(request, "edit_file_suites", "file", String.valueOf(fileId), "修改 Excel 项目信息", meta);
            return Result.success("已写回 Excel", meta);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("写回 Excel 项目信息失败", e);
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/my-suites/download")
    public void downloadProjectInfo(@RequestBody Map<String, Object> body,
                                    HttpServletResponse response) {
        try {
            String period = body == null || body.get("period") == null ? "" : String.valueOf(body.get("period")).trim();
            java.time.YearMonth ym = period.isEmpty()
                    ? java.time.YearMonth.now()
                    : ModelProdSalesPersonalCollectSupport.parsePeriod(period);
            List<Map<String, String>> projects = new java.util.ArrayList<Map<String, String>>();
            for (Map<String, Object> suite : suitePayload(body)) {
                Map<String, String> row = new java.util.LinkedHashMap<String, String>();
                Object fields = suite.get("fields");
                if (fields instanceof Map) {
                    for (Map.Entry<?, ?> entry : ((Map<?, ?>) fields).entrySet()) {
                        if (entry.getKey() == null) {
                            continue;
                        }
                        row.put(String.valueOf(entry.getKey()),
                                entry.getValue() == null ? "" : String.valueOf(entry.getValue()));
                    }
                }
                projects.add(row);
            }
            byte[] bytes = ModelProdSalesPersonalDateTemplateSupport.buildProjectInfoDownload(ym, projects);
            ModelProdSalesRefreshMacroInject.Named xlsm = ModelProdSalesRefreshMacroInject.named(
                    bytes, "项目信息.xlsx");
            writeBinaryDownload(response, new ModelProdSalesService.ExcelFileWithAccess(
                    xlsm.bytes,
                    xlsm.fileName,
                    "application/vnd.ms-excel.sheet.macroEnabled.12"));
        } catch (IllegalArgumentException e) {
            writeDownloadError(response, HttpServletResponse.SC_BAD_REQUEST, e.getMessage());
        } catch (Exception e) {
            log.error("下载项目信息失败", e);
            writeDownloadError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "下载项目信息失败: " + e.getMessage());
        }
    }

    @PostMapping("/my-suites/read")
    public Result<Map<String, Object>> readMySuites(@RequestBody Map<String, Object> body,
                                                    HttpServletRequest request) {
        try {
            Integer fileId = intValue(body == null ? null : body.get("fileId"));
            return Result.success("已读取", userSuiteService.readFromFile(username(request), fileId));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("从 Excel 读取项目信息失败", e);
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/my-suites/apply")
    public Result<Map<String, Object>> applyMySuites(@RequestBody Map<String, Object> body,
                                                     HttpServletRequest request) {
        try {
            List<Integer> fileIds = new java.util.ArrayList<Integer>();
            Object raw = body == null ? null : body.get("fileIds");
            if (raw instanceof List) {
                for (Object item : (List<?>) raw) {
                    Integer id = intValue(item);
                    if (id != null) {
                        fileIds.add(id);
                    }
                }
            }
            Map<String, Object> meta = userSuiteService.applyToFiles(username(request), fileIds);
            auditOk(request, "apply_my_suites", "file", String.valueOf(fileIds), "填入个人项目信息", meta);
            return Result.success("已填入所选 Excel", meta);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("填入个人项目信息失败", e);
            return Result.error(e.getMessage());
        }
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> suitePayload(Map<String, Object> body) {
        List<Map<String, Object>> suites = new java.util.ArrayList<Map<String, Object>>();
        Object raw = body == null ? null : body.get("suites");
        if (!(raw instanceof List)) {
            return suites;
        }
        for (Object item : (List<?>) raw) {
            if (item instanceof Map) {
                suites.add((Map<String, Object>) item);
            }
        }
        return suites;
    }

    private static Integer intValue(Object raw) {
        if (raw instanceof Number) {
            return Integer.valueOf(((Number) raw).intValue());
        }
        if (raw == null) {
            return null;
        }
        String text = String.valueOf(raw).trim();
        if (text.isEmpty()) {
            return null;
        }
        try {
            return Integer.valueOf(text);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static Long longValue(Object raw) {
        if (raw instanceof Number) {
            return Long.valueOf(((Number) raw).longValue());
        }
        if (raw == null) {
            return null;
        }
        String text = String.valueOf(raw).trim();
        if (text.isEmpty()) {
            return null;
        }
        try {
            return Long.valueOf(text);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static List<Long> longList(Object raw) {
        if (!(raw instanceof List)) {
            return null;
        }
        List<Long> out = new ArrayList<Long>();
        for (Object item : (List<?>) raw) {
            Long value = longValue(item);
            if (value != null) {
                out.add(value);
            }
        }
        return out.isEmpty() ? null : out;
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
            @RequestParam(value = "skipConfirm", required = false, defaultValue = "false") boolean skipConfirm,
            HttpServletRequest request) {
        try {
            return Result.success("查询成功",
                    modelProdSalesService.listRollupSources(period, username(request), skipConfirm));
        } catch (Exception e) {
            log.error("查询产销汇总可选源失败 period={} skipConfirm={}", period, skipConfirm, e);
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
            @RequestParam(value = "fileName", required = false) String fileName,
            @RequestParam(value = "acceptBnDpWarning", defaultValue = "false") boolean acceptBnDpWarning,
            HttpServletRequest request) {
        try {
            Map<String, Object> meta = modelProdSalesService.uploadRollupEditedWorkbook(
                    file, username(request), period, acceptBnDpWarning, fileName);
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
            @RequestParam(value = "skipConfirm", required = false, defaultValue = "false") boolean skipConfirm,
            HttpServletRequest request) {
        try {
            Map<String, Object> meta = modelProdSalesService.rollupProdSalesAndSave(
                    period, fileIds, username(request), mode, skipConfirm);
            String label = meta != null && meta.get("mode_label") != null
                    ? String.valueOf(meta.get("mode_label")) : "产销汇总";
            auditOk(request, "rollup", "period", period, label + " period=" + period, meta);
            return Result.success(label + "完成", meta);
        } catch (Exception e) {
            log.error("产销汇总失败 period={} fileIds={} mode={} skipConfirm={}",
                    period, fileIds, mode, skipConfirm, e);
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/rollup/upload")
    public Result<Map<String, Object>> uploadFinalRollup(
            @RequestParam("file") MultipartFile file,
            @RequestParam("period") String period,
            HttpServletRequest request) {
        try {
            Map<String, Object> meta = modelProdSalesService.uploadFinalRollup(file, username(request), period);
            auditOk(request, "upload_final_rollup", "period", period, "上传终表", meta);
            return Result.success("终表已上传", meta);
        } catch (Exception e) {
            log.error("上传终表失败 period={}", period, e);
            return Result.error(e.getMessage());
        }
    }

    @GetMapping("/rollup/split-people")
    public Result<Map<String, Object>> listRollupSplitPeople(@RequestParam("fileId") Integer fileId,
                                                             HttpServletRequest request) {
        try {
            List<String> people = modelProdSalesService.listRollupSplitPeople(fileId, username(request));
            Map<String, Object> body = new java.util.LinkedHashMap<String, Object>();
            body.put("people", people);
            return Result.success("ok", body);
        } catch (Exception e) {
            log.error("读取拆分人选失败 fileId={}", fileId, e);
            return Result.error(e.getMessage());
        }
    }

    /** 与宏①拆分相同：选一个人，下载一份 xlsm。不入库，不改原终表。 */
    @GetMapping("/rollup/split-download")
    public void downloadRollupSplit(@RequestParam("fileId") Integer fileId,
                                    @RequestParam("pc") String pc,
                                    HttpServletRequest request,
                                    HttpServletResponse response) {
        try {
            ModelProdSalesService.ExcelFileWithAccess file = modelProdSalesService.downloadRollupSplit(
                    fileId, pc, username(request));
            writeBinaryDownload(response, file);
        } catch (Exception e) {
            log.error("拆分下载失败 fileId={}", fileId, e);
            writeDownloadError(response, HttpServletResponse.SC_BAD_REQUEST,
                    e.getMessage() == null ? "拆分失败" : e.getMessage());
        }
    }

    /** 每个人各一份：先写入手改区（上传人是这个人），再打成压缩包。终表只打开一次，不改原终表。 */
    @GetMapping("/rollup/split-download-all")
    public void downloadRollupSplitAll(@RequestParam("fileId") Integer fileId,
                                       HttpServletRequest request,
                                       HttpServletResponse response) {
        try {
            ModelProdSalesService.ExcelFileWithAccess file = modelProdSalesService.downloadRollupSplitAll(
                    fileId, username(request), true);
            writeBinaryDownload(response, file);
        } catch (Exception e) {
            log.error("拆分全部失败 fileId={}", fileId, e);
            writeDownloadError(response, HttpServletResponse.SC_BAD_REQUEST,
                    e.getMessage() == null ? "拆分失败" : e.getMessage());
        }
    }

    @PostMapping("/rollup/split")
    public Result<Map<String, Object>> splitFinalRollup(@RequestBody Map<String, Object> body,
                                                        HttpServletRequest request) {
        try {
            Integer fileId = intValue(body == null ? null : body.get("fileId"));
            Map<String, Object> meta = modelProdSalesService.splitRollupToEdited(fileId, username(request));
            auditOk(request, "split_rollup", "file", String.valueOf(fileId), "拆分终表", meta);
            String message = meta.get("message") == null ? "已拆分" : String.valueOf(meta.get("message"));
            return Result.success(message, meta);
        } catch (Exception e) {
            log.error("拆分终表失败", e);
            return Result.error(e.getMessage());
        }
    }

    /** 单独功能：重写分厂上部 Total + 重建集团汇总；另存新终表，不改拆分。 */
    @PostMapping("/rollup/rebuild-top-total")
    public Result<Map<String, Object>> rebuildRollupTopTotal(@RequestBody Map<String, Object> body,
                                                             HttpServletRequest request) {
        try {
            Integer fileId = intValue(body == null ? null : body.get("fileId"));
            Map<String, Object> meta = modelProdSalesService.rebuildRollupTopTotalAndGroup(
                    fileId, username(request));
            auditOk(request, "rebuild_rollup_top_total", "file", String.valueOf(fileId),
                    "重建上部Total/集团汇总", meta);
            String message = meta.get("message") == null ? "已重建" : String.valueOf(meta.get("message"));
            return Result.success(message, meta);
        } catch (Exception e) {
            log.error("重建上部 Total / 集团汇总失败", e);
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

    @GetMapping("/check/{fileId}/workbook")
    public void checkSheetsWorkbook(@PathVariable("fileId") Integer fileId,
                                    @RequestParam(value = "kind", defaultValue = "project") String kind,
                                    HttpServletRequest request,
                                    HttpServletResponse response) {
        try {
            ModelProdSalesService.ExcelFileWithAccess file =
                    modelProdSalesService.checkSheetsWorkbook(fileId, kind, username(request));
            writeBinaryDownload(response, file);
        } catch (IllegalArgumentException e) {
            writeDownloadError(response, HttpServletResponse.SC_BAD_REQUEST, e.getMessage());
        } catch (Exception e) {
            log.error("机种产销校验表失败 fileId={} kind={}", fileId, kind, e);
            writeDownloadError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "校验失败: " + e.getMessage());
        }
    }

    @GetMapping("/check/{fileId}")
    public Result<Map<String, Object>> checkSheets(@PathVariable("fileId") Integer fileId,
                                                    @RequestParam(value = "kind", defaultValue = "project") String kind,
                                                    HttpServletRequest request) {
        try {
            Map<String, Object> result = modelProdSalesService.checkSheets(fileId, kind, username(request));
            return Result.success(result);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("机种产销校验失败 fileId={} kind={}", fileId, kind, e);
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
            writeBinaryDownload(response, file);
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
        String requested = file.getFileName() == null ? "" : file.getFileName().trim();
        boolean zip = requested.toLowerCase(java.util.Locale.ROOT).endsWith(".zip");
        String fileName = zip
                ? requested
                : ModelProdSalesDownloadFileNames.alignToWorkbook(file.getFileName(), fileData);
        String contentType = zip ? "application/zip" : contentTypeFor(fileName);
        response.setContentType(contentType);
        response.setContentLength(fileData.length);
        response.setHeader("Content-Disposition", buildAttachmentDisposition(fileName));
        response.setHeader("Access-Control-Expose-Headers", "Content-Disposition, X-Mps-Warning");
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

    private static String contentTypeFor(String fileName) {
        String lower = fileName == null ? "" : fileName.toLowerCase(java.util.Locale.ROOT);
        if (lower.endsWith(".xlsm")) {
            return "application/vnd.ms-excel.sheet.macroEnabled.12";
        }
        if (lower.endsWith(".xls")) {
            return "application/vnd.ms-excel";
        }
        return "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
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
