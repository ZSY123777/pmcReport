package com.poi.controller;

import com.poi.common.Result;
import com.poi.service.DeliveryRateService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import javax.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;

/**
 * SMT / PCB 交付达成率：上传简单表，按版本查看。
 */
@RestController
@RequestMapping("/deliveryRate")
public class DeliveryRateController {

    @Autowired
    private DeliveryRateService deliveryRateService;

    @PostMapping("/import")
    public Result<Map<String, Object>> importExcel(@RequestParam("kind") String kind,
                                                    @RequestParam("file") MultipartFile file,
                                                    @RequestParam(value = "remark", required = false) String remark,
                                                    HttpServletRequest request) {
        try {
            Map<String, Object> data = deliveryRateService.importExcel(kind, file, remark, username(request));
            return Result.success("已生成新版本", data);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        }
    }

    @GetMapping("/versions")
    public Result<List<Map<String, Object>>> list(@RequestParam("kind") String kind) {
        try {
            return Result.success(deliveryRateService.listVersions(kind));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        }
    }

    @GetMapping("/versions/{id}")
    public Result<Map<String, Object>> detail(@PathVariable("id") long id,
                                              @RequestParam("kind") String kind) {
        try {
            return Result.success(deliveryRateService.getVersion(id, kind));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/versions")
    public Result<Map<String, Object>> save(@RequestBody Map<String, Object> body,
                                            HttpServletRequest request) {
        try {
            String kind = body.get("kind") == null ? "" : String.valueOf(body.get("kind"));
            String remark = body.get("remark") == null ? "" : String.valueOf(body.get("remark"));
            String fileName = body.get("fileName") == null ? "" : String.valueOf(body.get("fileName"));
            List<String> headers = stringList(body.get("headers"));
            List<List<String>> rows = grid(body.get("rows"));
            Map<String, Object> data = deliveryRateService.saveGrid(kind, remark, fileName, headers, rows, body, username(request));
            return Result.success("已另存为新版本", data);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        }
    }

    @DeleteMapping("/versions/{id}")
    public Result<Void> delete(@PathVariable("id") long id,
                               @RequestParam("kind") String kind) {
        try {
            deliveryRateService.deleteVersion(id, kind);
            return Result.success(null);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        }
    }

    @SuppressWarnings("unchecked")
    private static List<String> stringList(Object raw) {
        List<String> out = new java.util.ArrayList<>();
        if (!(raw instanceof List)) {
            return out;
        }
        for (Object item : (List<Object>) raw) {
            out.add(item == null ? "" : String.valueOf(item));
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static List<List<String>> grid(Object raw) {
        List<List<String>> out = new java.util.ArrayList<>();
        if (!(raw instanceof List)) {
            return out;
        }
        for (Object row : (List<Object>) raw) {
            out.add(stringList(row));
        }
        return out;
    }

    private static String username(HttpServletRequest request) {
        Object user = request == null ? null : request.getAttribute("fileVaultUsername");
        return user == null ? "" : String.valueOf(user);
    }
}
