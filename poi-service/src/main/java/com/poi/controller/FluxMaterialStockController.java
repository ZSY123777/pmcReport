package com.poi.controller;

import com.poi.common.Result;
import com.poi.service.FluxMaterialStockService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import javax.servlet.http.HttpServletResponse;
import java.util.List;
import java.util.Map;

/**
 * 材料库存导出接口。
 * 前端只上传文件二进制；解析、组装、落库、导出均在后端完成。
 * data_date = 导入日期分区（解析开始日，整批固定）。
 */
@Slf4j
@RestController
@RequestMapping("/materialStockExport")
public class FluxMaterialStockController {

    @Autowired
    private FluxMaterialStockService stockService;

    /**
     * 上传 zip/xlsx 二进制并导入。
     * 可选 dataDate；缺省取解析开始日（整批同一导入日期）。
     */
    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Result<Map<String, Object>> importUploaded(@RequestParam("file") MultipartFile file,
                                                      @RequestParam(value = "dataDate", required = false) String dataDate) {
        try {
            Map<String, Object> result = stockService.importUploaded(file, dataDate);
            return Result.success("导入成功", result);
        } catch (Exception e) {
            log.error("材料库存导入失败", e);
            return Result.error("导入失败: " + e.getMessage());
        }
    }

    /** 兼容：服务端路径导入（Agent/RPA）。大文件改为异步，避免 HTTP 长连接被重置。 */
    @PostMapping(value = "/importByPath", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public Result<Map<String, Object>> importByPath(@RequestParam(value = "dataDate", required = false) String dataDate,
                                                    @RequestParam(value = "source", required = false) String source,
                                                    @RequestParam(value = "async", required = false, defaultValue = "true") boolean async) {
        if (!async) {
            try {
                Map<String, Object> result = stockService.importStock(dataDate, source);
                return Result.success("导入成功", result);
            } catch (Exception e) {
                log.error("材料库存路径导入失败", e);
                return Result.error("导入失败: " + e.getMessage());
            }
        }
        final String dd = dataDate;
        final String src = source;
        // 独立线程（勿用 commonPool，避免阻塞 JDBC 拖死 FJP）
        Thread t = new Thread(() -> {
            try {
                Map<String, Object> result = stockService.importStock(dd, src);
                log.info("材料库存异步导入成功 {}", result);
            } catch (Exception e) {
                log.error("材料库存异步导入失败 source={}", src, e);
            }
        }, "flux-msx-import");
        t.setDaemon(false);
        t.start();
        Map<String, Object> accepted = new java.util.LinkedHashMap<>();
        accepted.put("accepted", true);
        accepted.put("async", true);
        accepted.put("dataDate", dataDate);
        return Result.success("已提交异步导入，完成后刷新日期条数", accepted);
    }

    /** 导入日期分区列表（倒序，最近在前）。 */
    @GetMapping("/dates")
    public Result<List<Map<String, Object>>> listDates() {
        try {
            return Result.success("查询成功", stockService.listDates());
        } catch (Exception e) {
            log.error("查询日期列表失败", e);
            return Result.error("查询失败: " + e.getMessage());
        }
    }

    /** 水位：最近导入日期分区，供初次查询。 */
    @GetMapping("/watermark")
    public Result<Map<String, Object>> watermark() {
        try {
            return Result.success("查询成功", stockService.watermark());
        } catch (Exception e) {
            log.error("水位查询失败", e);
            return Result.error("查询失败: " + e.getMessage());
        }
    }

    /** 分页查询。dataDate 缺省取水位（最近导入日）。料号/PO 支持多值（逗号/空白分隔）。 */
    @GetMapping("/query")
    public Result<Map<String, Object>> query(@RequestParam(value = "dataDate", required = false) String dataDate,
                                             @RequestParam(value = "materialNo", required = false) String materialNo,
                                             @RequestParam(value = "po", required = false) String po,
                                             @RequestParam(value = "sn", required = false) String sn,
                                             @RequestParam(value = "supplier", required = false) String supplier,
                                             @RequestParam(value = "qualityStatus", required = false) String qualityStatus,
                                             @RequestParam(value = "receivingPlant", required = false) String receivingPlant,
                                             @RequestParam(value = "currentPlant", required = false) String currentPlant,
                                             @RequestParam(value = "productName", required = false) String productName,
                                             @RequestParam(value = "spec", required = false) String spec,
                                             @RequestParam(value = "category", required = false) String category,
                                             @RequestParam(value = "location", required = false) String location,
                                             @RequestParam(value = "page", required = false) Integer page,
                                             @RequestParam(value = "pageSize", required = false) Integer pageSize) {
        try {
            Map<String, Object> result = stockService.query(dataDate, materialNo, po, sn, supplier,
                    qualityStatus, receivingPlant, currentPlant, productName, spec, category,
                    location, page, pageSize);
            return Result.success("查询成功", result);
        } catch (Exception e) {
            log.error("材料库存查询失败", e);
            return Result.error("查询失败: " + e.getMessage());
        }
    }

    /**
     * 导出 CSV。scope=all 全量；scope=filtered 当前筛选。无二次确认、无勾选列。
     */
    @GetMapping("/export")
    public void export(@RequestParam(value = "scope", required = false, defaultValue = "all") String scope,
                       @RequestParam(value = "dataDate", required = false) String dataDate,
                       @RequestParam(value = "materialNo", required = false) String materialNo,
                       @RequestParam(value = "po", required = false) String po,
                       @RequestParam(value = "sn", required = false) String sn,
                       @RequestParam(value = "supplier", required = false) String supplier,
                       @RequestParam(value = "qualityStatus", required = false) String qualityStatus,
                       @RequestParam(value = "receivingPlant", required = false) String receivingPlant,
                       @RequestParam(value = "currentPlant", required = false) String currentPlant,
                       @RequestParam(value = "productName", required = false) String productName,
                       @RequestParam(value = "spec", required = false) String spec,
                       @RequestParam(value = "category", required = false) String category,
                       @RequestParam(value = "location", required = false) String location,
                       HttpServletResponse response) {
        try {
            stockService.exportCsv(response, scope, dataDate, materialNo, po, sn, supplier,
                    qualityStatus, receivingPlant, currentPlant, productName, spec, category, location);
        } catch (Exception e) {
            log.error("材料库存导出失败", e);
            try {
                response.reset();
                response.setStatus(500);
                response.setContentType("application/json;charset=UTF-8");
                response.getWriter().write("{\"code\":500,\"message\":\"导出失败: "
                        + e.getMessage().replace("\"", "'") + "\"}");
            } catch (Exception ignore) {
                // ignore
            }
        }
    }
}
