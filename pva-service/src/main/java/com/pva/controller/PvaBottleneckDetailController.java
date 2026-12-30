package com.pva.controller;

import com.pva.bottleneck.BnExportSession;
import com.pva.bottleneck.BnInventoryBlockQueryService;
import com.pva.bottleneck.BnInventoryBlockUploadService;
import com.pva.bottleneck.BnQueryExcelExport;
import com.pva.common.Result;
import com.pva.config.PvaAuthInterceptor;
import com.pva.service.PvaBottleneckDetailService;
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

import javax.servlet.http.HttpServletRequest;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/bottleneck-detail")
public class PvaBottleneckDetailController {

    private static final DateTimeFormatter BN_EXPORT_STAMP =
            DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final PvaBottleneckDetailService service;
    private final BnInventoryBlockUploadService inventoryBlockUploadService;
    private final BnInventoryBlockQueryService inventoryBlockQueryService;

    public PvaBottleneckDetailController(PvaBottleneckDetailService service,
                                         BnInventoryBlockUploadService inventoryBlockUploadService,
                                         BnInventoryBlockQueryService inventoryBlockQueryService) {
        this.service = service;
        this.inventoryBlockUploadService = inventoryBlockUploadService;
        this.inventoryBlockQueryService = inventoryBlockQueryService;
    }

    @GetMapping("/prod-plan")
    public Result<Map<String, Object>> prodPlan(
            @RequestParam(value = "mc", required = false) String mc,
            HttpServletRequest request) {
        return Result.success(service.prodPlan(resolveUser(mc, request)));
    }

    @PostMapping("/prod-plan/save")
    public Result<Void> saveProdPlan(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestBody Map<String, Object> body,
            HttpServletRequest request) {
        service.saveProdPlan(resolveUser(mc, request), body);
        return Result.success(null);
    }

    @GetMapping("/scope")
    public Result<Map<String, Object>> scope(
            @RequestParam(value = "mc", required = false) String mc,
            HttpServletRequest request) {
        return Result.success(service.scope(resolveUser(mc, request)));
    }

    @PostMapping("/import")
    public Result<Map<String, Object>> importExcel(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam("file") MultipartFile file,
            HttpServletRequest request) throws Exception {
        return Result.success("导入完成", service.importExcel(resolveUser(mc, request), file));
    }

    /** 库存禁用上传（WMS禁用合并 sheet）：一人上传全量，全局替换。 */
    @PostMapping("/inventory-block/upload")
    public Result<Map<String, Object>> uploadInventoryBlock(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam("file") MultipartFile file,
            HttpServletRequest request) throws Exception {
        return Result.success("导入完成",
                inventoryBlockUploadService.importWmsBlock(file, resolveUser(mc, request)));
    }

    /** 库存禁用：全局行数与最近上传历史。 */
    @GetMapping("/inventory-block/status")
    public Result<Map<String, Object>> inventoryBlockStatus() {
        return Result.success(inventoryBlockUploadService.status());
    }

    /** 下载最近一次上传的库存禁用原 Excel。 */
    @GetMapping("/inventory-block/original")
    public ResponseEntity<byte[]> inventoryBlockOriginal() throws Exception {
        byte[] bytes = inventoryBlockUploadService.originalBytes();
        String filename = URLEncoder.encode(inventoryBlockUploadService.originalDownloadName(),
                StandardCharsets.UTF_8.name()).replace("+", "%20");
        String lower = inventoryBlockUploadService.originalDownloadName().toLowerCase();
        MediaType type = lower.endsWith(".xls") && !lower.endsWith(".xlsx")
                ? MediaType.parseMediaType("application/vnd.ms-excel")
                : MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + filename)
                .contentType(type)
                .body(bytes);
    }

    /** 库存禁用在线查询：公共 BN_InventoryBlock，料号可粘贴多个。 */
    @PostMapping("/inventory-block/query")
    public Result<Map<String, Object>> inventoryBlockQuery(@RequestBody Map<String, Object> body) {
        return Result.success(inventoryBlockQueryService.query(
                str(body, "materialNo"), str(body, "plant"), str(body, "storageLocation"), str(body, "keyword"),
                intVal(body, "page", 1), intVal(body, "size", 50)));
    }

    @PostMapping("/inventory-block/export")
    public ResponseEntity<byte[]> inventoryBlockExport(@RequestBody Map<String, Object> body) throws Exception {
        List<Map<String, Object>> rows = inventoryBlockQueryService.listForExport(
                str(body, "materialNo"), str(body, "plant"), str(body, "storageLocation"), str(body, "keyword"));
        String[] headers = {
                "工厂", "入库时间", "料号", "版次", "条码", "库位", "短描述", "数量", "供应商代码", "供应商名称",
                "批次", "来料日期", "储位", "有效期", "原厂", "原厂名称", "制造商料号", "MPN", "是否禁用"
        };
        String[] keys = {
                "Plant", "StockInTime", "MaterialNo", "MaterialRev", "Barcode", "StorageLocation", "ShortDesc", "Qty",
                "VendorCode", "VendorName", "BatchNo", "IncomingDate", "StrLocation", "ValidityDate", "OriginalFactory",
                "OriginalFactoryName", "MfrPn", "MaterialMpn", "IsBlocked"
        };
        byte[] bytes = BnQueryExcelExport.write("库存禁用", headers, keys, rows);
        String filename = URLEncoder.encode(BnQueryExcelExport.datedFileName("库存禁用查询"), StandardCharsets.UTF_8.name())
                .replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + filename)
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(bytes);
    }

    private static String str(Map<String, Object> body, String key) {
        if (body == null || body.get(key) == null) {
            return "";
        }
        return String.valueOf(body.get(key));
    }

    private static int intVal(Map<String, Object> body, String key, int fallback) {
        if (body == null || body.get(key) == null) {
            return fallback;
        }
        try {
            return Integer.parseInt(String.valueOf(body.get(key)));
        } catch (Exception ex) {
            return fallback;
        }
    }

    @GetMapping("/template")
    public ResponseEntity<byte[]> importTemplate() throws Exception {
        byte[] bytes = service.importTemplate();
        String filename = URLEncoder.encode("瓶颈明细_上传模板.xlsx", StandardCharsets.UTF_8.name())
                .replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + filename)
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(bytes);
    }

    @GetMapping("/export-warnings")
    public Result<List<String>> exportWarnings(
            @RequestParam(value = "mc", required = false) String mc,
            HttpServletRequest request) {
        return Result.success(service.exportWarnings(resolveUser(mc, request)));
    }

    @GetMapping("/split-month/months")
    public Result<Map<String, Object>> splitMonthMonths(
            @RequestParam(value = "mc", required = false) String mc,
            HttpServletRequest request) {
        return Result.success(service.splitMonthMonths(resolveUser(mc, request)));
    }

    @PostMapping("/split-month/apply")
    public Result<Map<String, Object>> applySplitMonth(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam("month") String month,
            HttpServletRequest request) {
        return Result.success("拆月已提交后台执行",
                service.applySplitMonth(resolveUser(mc, request), month));
    }

    @GetMapping("/split-month/job-status")
    public Result<Map<String, Object>> splitMonthJobStatus(
            @RequestParam(value = "mc", required = false) String mc,
            HttpServletRequest request) {
        return Result.success(service.splitMonthJobStatus(resolveUser(mc, request)));
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> exportExcel(
            @RequestParam(value = "mc", required = false) String mc,
            HttpServletRequest request) throws Exception {
        long t0 = System.currentTimeMillis();
        byte[] bytes = service.exportExcel(resolveUser(mc, request));
        long elapsedMs = System.currentTimeMillis() - t0;
        String exportName = "瓶颈汇总" + LocalDateTime.now().format(BN_EXPORT_STAMP) + ".xlsx";
        String filename = URLEncoder.encode(exportName, StandardCharsets.UTF_8.name())
                .replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + filename)
                .header("X-Bn-Export-Ms", String.valueOf(elapsedMs))
                .header("X-Bn-Export-PoiWrite-Ms", String.valueOf(BnExportSession.finishPoiWriteMs()))
                .header("X-Bn-Export-Zip-Ms", String.valueOf(BnExportSession.finishZipInjectMs()))
                .header("X-Bn-Export-Fill-Ms", String.valueOf(BnExportSession.fillMs()))
                .header("X-Bn-Export-RawSheets-Ms", String.valueOf(BnExportSession.rawSheetsMs()))
                .header("X-Bn-Export-IntegrateWrite-Ms", String.valueOf(BnExportSession.integrateWriteMs()))
                .header("X-Bn-Export-ModelSheets-Ms", String.valueOf(BnExportSession.modelSheetsWriteMs()))
                .header("X-Bn-Export-IntegratePrefetch-Ms", String.valueOf(BnExportSession.integratePrefetchWaitMs()))
                .header("X-Bn-Export-RawPrefetch-Ms", String.valueOf(BnExportSession.rawPrefetchWaitMs()))
                .header("X-Bn-Export-Formula-Count", String.valueOf(BnExportSession.lastFormulaCount()))
                .header("X-Bn-Export-Build", "zip-raw-v21")
                .header(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS,
                        "X-Bn-Export-Ms,X-Bn-Export-PoiWrite-Ms,X-Bn-Export-Zip-Ms,"
                                + "X-Bn-Export-Fill-Ms,X-Bn-Export-RawSheets-Ms,X-Bn-Export-IntegrateWrite-Ms,"
                                + "X-Bn-Export-IntegratePrefetch-Ms,X-Bn-Export-RawPrefetch-Ms,"
                                + "X-Bn-Export-ModelSheets-Ms,X-Bn-Export-Formula-Count,X-Bn-Export-Build")
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(bytes);
    }

    /**
     * 登录态用户名优先；开发环境关闭鉴权时没有该属性，才回退到前端 mc。
     * 生产环境不能靠改 mc 参数读取别人的原件或库内数据。
     */
    private static String resolveUser(String mc, HttpServletRequest request) {
        Object attr = request == null ? null : request.getAttribute(PvaAuthInterceptor.ATTR_USERNAME);
        if (attr != null) {
            String user = String.valueOf(attr).trim();
            if (!user.isEmpty()) {
                return user;
            }
        }
        return mc == null ? "" : mc.trim();
    }
}
