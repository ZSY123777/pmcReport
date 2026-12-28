package com.pva.controller;

import com.pva.bottleneck.BnInventoryQueryService;
import com.pva.bottleneck.BnQueryExcelExport;
import com.pva.common.Result;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/** 库存/OPO 查询：公共 BN_Inventory。 */
@RestController
@RequestMapping("/bn-inventory")
public class BnInventoryQueryController {

    private static final String[] EXPORT_HEADERS = {
            "工厂", "料号", "版次", "物料描述", "机种", "库位", "库位描述", "MES质检", "库存数量",
            "预留数量", "库存汇总", "外部订单", "审核中PR/PO", "RD OPR", "执行中PO", "单价",
            "已发数量", "在途数量", "未清SO", "线边", "地点", "OPO汇总"
    };
    private static final String[] EXPORT_KEYS = {
            "Plant", "MaterialNo", "MaterialRev", "MaterialDesc", "ModelName", "StorageLocation", "StorageDesc",
            "MesQcStock", "StockQty", "ReservedQty", "StockTotal", "ExternalOrder", "PrPoInReview", "RdOpr",
            "PoInExecution", "UnitPrice", "ShippedQty", "InTransitQty", "SoOpen", "LineSide", "Site", "OpoTotal"
    };

    private final BnInventoryQueryService service;

    public BnInventoryQueryController(BnInventoryQueryService service) {
        this.service = service;
    }

    @GetMapping("/status")
    public Result<Map<String, Object>> status() {
        return Result.success(service.status());
    }

    @GetMapping("/query")
    public Result<Map<String, Object>> query(
            @RequestParam(value = "materialNo", required = false) String materialNo,
            @RequestParam(value = "plant", required = false) String plant,
            @RequestParam(value = "storageLocation", required = false) String storageLocation,
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "size", defaultValue = "50") int size) {
        return Result.success(service.query(materialNo, plant, storageLocation, keyword, page, size));
    }

    @PostMapping("/query")
    public Result<Map<String, Object>> queryPost(@RequestBody Map<String, Object> body) {
        return Result.success(service.query(
                str(body, "materialNo"), str(body, "plant"), str(body, "storageLocation"), str(body, "keyword"),
                intVal(body, "page", 1), intVal(body, "size", 50)));
    }

    @PostMapping("/export")
    public ResponseEntity<byte[]> export(@RequestBody Map<String, Object> body) throws Exception {
        List<Map<String, Object>> rows = service.listForExport(
                str(body, "materialNo"), str(body, "plant"), str(body, "storageLocation"), str(body, "keyword"));
        byte[] bytes = BnQueryExcelExport.write("库存OPO", EXPORT_HEADERS, EXPORT_KEYS, rows);
        String filename = URLEncoder.encode(BnQueryExcelExport.datedFileName("库存OPO查询"), StandardCharsets.UTF_8.name())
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
}
