package com.pva.controller;

import com.pva.bottleneck.BnMaterialMasterQueryService;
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

/** 物料主数据查询：公共 BN_MaterialMaster。 */
@RestController
@RequestMapping("/bn-material-master")
public class BnMaterialMasterQueryController {

    private static final String[] EXPORT_HEADERS = {
            "创建日期", "料号", "版次", "物料描述", "采购组", "MRP控制者", "制造商", "单位", "评估范围",
            "最小订购", "最小包装", "交货天数", "收货处理", "物料组", "品类1", "品类2", "品类3",
            "物料属性", "装配损耗", "自制", "工厂状态", "价格控制", "提前期"
    };
    private static final String[] EXPORT_KEYS = {
            "CreateDate", "MaterialNo", "MaterialRev", "MaterialDesc", "PurchaseGroupDesc", "MrpControllerName",
            "Manufacturer", "BaseUnit", "EvalScope", "MinOrderQty", "MinPackQty", "DeliveryDays", "ReceiptProcessDays",
            "MaterialGroup", "CategoryL1", "CategoryL2", "CategoryL3", "MaterialAttrDesc", "AssemblyScrapRate",
            "InHouseMake", "PlantStatus", "PriceControl", "LeadTimeDays"
    };

    private final BnMaterialMasterQueryService service;

    public BnMaterialMasterQueryController(BnMaterialMasterQueryService service) {
        this.service = service;
    }

    @GetMapping("/status")
    public Result<Map<String, Object>> status() {
        return Result.success(service.status());
    }

    @GetMapping("/query")
    public Result<Map<String, Object>> query(
            @RequestParam(value = "materialNo", required = false) String materialNo,
            @RequestParam(value = "materialGroup", required = false) String materialGroup,
            @RequestParam(value = "purchaseGroup", required = false) String purchaseGroup,
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "size", defaultValue = "50") int size) {
        return Result.success(service.query(materialNo, materialGroup, purchaseGroup, keyword, page, size));
    }

    @PostMapping("/query")
    public Result<Map<String, Object>> queryPost(@RequestBody Map<String, Object> body) {
        return Result.success(service.query(
                str(body, "materialNo"), str(body, "materialGroup"), str(body, "purchaseGroup"), str(body, "keyword"),
                intVal(body, "page", 1), intVal(body, "size", 50)));
    }

    @PostMapping("/export")
    public ResponseEntity<byte[]> export(@RequestBody Map<String, Object> body) throws Exception {
        List<Map<String, Object>> rows = service.listForExport(
                str(body, "materialNo"), str(body, "materialGroup"), str(body, "purchaseGroup"), str(body, "keyword"));
        byte[] bytes = BnQueryExcelExport.write("物料主数据", EXPORT_HEADERS, EXPORT_KEYS, rows);
        String filename = URLEncoder.encode(BnQueryExcelExport.datedFileName("物料主数据查询"), StandardCharsets.UTF_8.name())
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
