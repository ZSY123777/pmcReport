package com.poi.controller;

import com.poi.common.Result;
import com.poi.controller.FileVaultAuthController;
import com.poi.entity.DeliveryRateVersion;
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
import javax.servlet.http.HttpServletResponse;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * SMT / PCB 交付达成率、盘点结果、外协调料、过期重检、项目BOM清单、机种对应维护、需求管理、物料计划、下单与交期跟踪、瓶颈物料看板：上传简单表，按版本查看。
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
                                                    @RequestParam(value = "fileName", required = false) String fileName,
                                                    HttpServletRequest request) {
        try {
            Map<String, Object> data = deliveryRateService.importExcel(kind, file, remark, username(request), fileName);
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
                               @RequestParam("kind") String kind,
                               HttpServletRequest request) {
        try {
            if ("sapmodel".equalsIgnoreCase(kind == null ? "" : kind.trim())) {
                deliveryRateService.deleteSapModelVersion(id, username(request));
            } else {
                deliveryRateService.deleteVersion(id, kind);
            }
            return Result.success(null);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        }
    }

    @GetMapping("/versions/{id}/workbook")
    public void downloadWorkbook(@PathVariable("id") long id,
                                 @RequestParam("kind") String kind,
                                 @RequestParam(value = "sheet", required = false) String sheet,
                                 HttpServletResponse response) {
        try {
            byte[] bytes = deliveryRateService.workbookForOnlyOffice(id, kind, sheet);
            String fileName = deliveryRateService.workbookFileNameForOnlyOffice(id, kind);
            writeWorkbook(response, fileName, bytes);
        } catch (IllegalArgumentException e) {
            writeDownloadError(response, HttpServletResponse.SC_BAD_REQUEST, e.getMessage());
        } catch (Exception e) {
            writeDownloadError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "打开失败");
        }
    }

    @GetMapping("/versions/{id}/sheets")
    public Result<Map<String, Object>> sheets(@PathVariable("id") long id,
                                              @RequestParam("kind") String kind) {
        try {
            return Result.success(deliveryRateService.sheetInfoForOnlyOffice(id, kind));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/versions/workbook")
    public Result<Map<String, Object>> saveWorkbook(@RequestParam("kind") String kind,
                                                    @RequestParam("file") MultipartFile file,
                                                    @RequestParam(value = "remark", required = false) String remark,
                                                    @RequestParam(value = "fileName", required = false) String fileName,
                                                    HttpServletRequest request) {
        try {
            byte[] bytes = file == null ? null : file.getBytes();
            String name = fileName;
            if ((name == null || name.trim().isEmpty()) && file != null) {
                name = file.getOriginalFilename();
            }
            Map<String, Object> data = deliveryRateService.saveWorkbook(kind, remark, name, bytes, username(request));
            return Result.success("已另存为新版本", data);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error("保存失败");
        }
    }

    @GetMapping("/versions/{id}/original")
    public void downloadOriginal(@PathVariable("id") long id,
                                 @RequestParam("kind") String kind,
                                 HttpServletRequest request,
                                 HttpServletResponse response) {
        try {
            byte[] bytes;
            String fileName;
            if ("sapmodel".equalsIgnoreCase(kind == null ? "" : kind.trim())) {
                bytes = deliveryRateService.sapModelDownloadExcel(id, kind, FileVaultAuthController.resolveToken(request));
                fileName = "机种维护.xlsm";
            } else {
                DeliveryRateVersion row = deliveryRateService.getOriginal(id, kind);
                bytes = row.getFileBytes();
                fileName = row.getFileName() == null || row.getFileName().trim().isEmpty()
                        ? "delivery.xlsx" : row.getFileName().trim();
            }
            String encoded = URLEncoder.encode(fileName, StandardCharsets.UTF_8).replace("+", "%20");
            String asciiFallback = fileName.replaceAll("[^\\x00-\\x7F]", "_");
            if (asciiFallback.isEmpty()) {
                asciiFallback = "delivery.xlsx";
            }
            response.setContentType("application/octet-stream");
            response.setHeader("Content-Disposition",
                    "attachment; filename=\"" + asciiFallback + "\"; filename*=UTF-8''" + encoded);
            response.setContentLength(bytes.length);
            response.getOutputStream().write(bytes);
            response.getOutputStream().flush();
        } catch (IllegalArgumentException e) {
            writeDownloadError(response, HttpServletResponse.SC_BAD_REQUEST, e.getMessage());
        } catch (Exception e) {
            writeDownloadError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "下载失败");
        }
    }

    @GetMapping("/template")
    public void downloadTemplate(@RequestParam("kind") String kind,
                                 HttpServletRequest request,
                                 HttpServletResponse response) {
        try {
            byte[] bytes = deliveryRateService.templateExcel(kind, FileVaultAuthController.resolveToken(request));
            String fileName = "机种维护-模板.xlsm";
            String encoded = URLEncoder.encode(fileName, StandardCharsets.UTF_8).replace("+", "%20");
            response.setContentType("application/octet-stream");
            response.setHeader("Content-Disposition",
                    "attachment; filename=\"model-map-template.xlsm\"; filename*=UTF-8''" + encoded);
            response.setContentLength(bytes.length);
            response.getOutputStream().write(bytes);
            response.getOutputStream().flush();
        } catch (IllegalArgumentException e) {
            writeDownloadError(response, HttpServletResponse.SC_BAD_REQUEST, e.getMessage());
        } catch (Exception e) {
            writeDownloadError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "下载失败");
        }
    }

    private static String sapModelDownloadName(String originalName) {
        String lower = originalName == null ? "" : originalName.toLowerCase();
        if (lower.endsWith(".xlsm")) {
            return "机种维护.xlsm";
        }
        if (lower.endsWith(".xls")) {
            return "机种维护.xls";
        }
        return "机种维护.xlsx";
    }

    @GetMapping("/sapmodel/current")
    public Result<Map<String, Object>> sapModelCurrent(@RequestParam(value = "scope", required = false) String scope,
                                                       HttpServletRequest request) {
        try {
            return Result.success(deliveryRateService.sapModelCurrent(username(request), scope));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        }
    }

    @GetMapping("/sapmodel/current/file")
    public void sapModelCurrentFile(@RequestParam(value = "scope", required = false) String scope,
                                    HttpServletRequest request,
                                    HttpServletResponse response) {
        try {
            byte[] bytes = deliveryRateService.sapModelCurrentExcel(
                    username(request), scope, FileVaultAuthController.resolveToken(request));
            String fileName = "机种维护.xlsm";
            String encoded = URLEncoder.encode(fileName, StandardCharsets.UTF_8).replace("+", "%20");
            response.setContentType("application/octet-stream");
            response.setHeader("Content-Disposition",
                    "attachment; filename=\"model-maintain.xlsm\"; filename*=UTF-8''" + encoded);
            response.setContentLength(bytes.length);
            response.getOutputStream().write(bytes);
            response.getOutputStream().flush();
        } catch (IllegalArgumentException e) {
            writeDownloadError(response, HttpServletResponse.SC_BAD_REQUEST, e.getMessage());
        } catch (Exception e) {
            writeDownloadError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "下载失败");
        }
    }

    private static void writeWorkbook(HttpServletResponse response, String fileName, byte[] bytes) throws Exception {
        String encoded = URLEncoder.encode(fileName, StandardCharsets.UTF_8).replace("+", "%20");
        String asciiFallback = fileName.replaceAll("[^\\x00-\\x7F]", "_");
        if (asciiFallback.isEmpty()) {
            asciiFallback = "delivery.xlsx";
        }
        response.setContentType("application/octet-stream");
        response.setHeader("Content-Disposition",
                "attachment; filename=\"" + asciiFallback + "\"; filename*=UTF-8''" + encoded);
        response.setContentLength(bytes.length);
        response.getOutputStream().write(bytes);
        response.getOutputStream().flush();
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
            response.getWriter().write("{\"code\":" + status + ",\"message\":\"" + safe + "\"}");
            response.getWriter().flush();
        } catch (Exception ignored) {
            /* ignore */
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
