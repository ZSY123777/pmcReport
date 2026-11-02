package com.poi.rddemand;

import com.poi.common.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import javax.servlet.http.HttpServletResponse;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * RD需求汇总（共享目录 xlsx）。前端只上传二进制，解析和落库在后端。
 */
@Slf4j
@RestController
@RequestMapping("/rdDemandShare")
public class RdDemandShareController {

    @Autowired
    private RdDemandShareService service;

    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Result<Map<String, Object>> importUploaded(@RequestParam("file") MultipartFile file,
                                                      @RequestParam(value = "source", required = false) String source,
                                                      @RequestParam(value = "reportedSize", required = false) Long reportedSize) {
        try {
            return Result.success("导入成功", service.importUploaded(file, source, reportedSize));
        } catch (RdDemandRejectException e) {
            log.warn("RD需求汇总拒绝入库: {}", e.getMessage());
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("RD需求汇总导入失败", e);
            return Result.error("导入失败: " + e.getMessage());
        }
    }

    /**
     * 本机已用 Excel 解密读成 JSON 后入库。file 仍是共享目录原字节；
     * sheetsJson 以文件部件上传（大表不要放普通表单字段，会被 Tomcat maxPostSize 拦住）。
     */
    @PostMapping(value = "/importParsed", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Result<Map<String, Object>> importParsed(@RequestParam("file") MultipartFile file,
                                                    @RequestParam("sheetsJson") MultipartFile sheetsJson,
                                                    @RequestParam(value = "source", required = false) String source,
                                                    @RequestParam(value = "reportedSize", required = false) Long reportedSize) {
        try {
            if (sheetsJson == null || sheetsJson.isEmpty()) {
                return Result.error("没有解析数据，未入库");
            }
            String json = new String(sheetsJson.getBytes(), StandardCharsets.UTF_8);
            return Result.success("导入成功", service.importParsed(file, source, reportedSize, json));
        } catch (RdDemandRejectException e) {
            log.warn("RD需求汇总拒绝入库: {}", e.getMessage());
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("RD需求汇总解析导入失败", e);
            return Result.error("导入失败: " + e.getMessage());
        }
    }

    @GetMapping("/dates")
    public Result<List<Map<String, Object>>> dates() {
        try {
            return Result.success("查询成功", service.listDates());
        } catch (Exception e) {
            log.error("RD需求汇总日期列表失败", e);
            return Result.error("查询失败: " + e.getMessage());
        }
    }

    @GetMapping("/files")
    public Result<List<Map<String, Object>>> files(@RequestParam("dataDate") String dataDate) {
        try {
            return Result.success("查询成功", service.listFiles(dataDate));
        } catch (RdDemandRejectException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("RD需求汇总文件列表失败", e);
            return Result.error("查询失败: " + e.getMessage());
        }
    }

    @GetMapping("/sheets")
    public Result<List<Map<String, Object>>> sheets(@RequestParam("importId") long importId) {
        try {
            return Result.success("查询成功", service.listSheets(importId));
        } catch (Exception e) {
            log.error("RD需求汇总 sheet 列表失败", e);
            return Result.error("查询失败: " + e.getMessage());
        }
    }

    @GetMapping("/rows")
    public Result<Map<String, Object>> rows(@RequestParam("sheetId") long sheetId,
                                            @RequestParam(value = "page", required = false) Integer page,
                                            @RequestParam(value = "pageSize", required = false) Integer pageSize) {
        try {
            return Result.success("查询成功", service.pageRows(sheetId, page, pageSize));
        } catch (RdDemandRejectException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("RD需求汇总行查询失败", e);
            return Result.error("查询失败: " + e.getMessage());
        }
    }

    @GetMapping("/original")
    public void original(@RequestParam("importId") long importId, HttpServletResponse response) {
        try {
            Map<String, Object> file = service.original(importId);
            String name = String.valueOf(file.get("fileName"));
            byte[] bytes = (byte[]) file.get("bytes");
            String encoded = URLEncoder.encode(name, StandardCharsets.UTF_8.name()).replace("+", "%20");
            response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''" + encoded);
            response.setContentLength(bytes.length);
            response.getOutputStream().write(bytes);
            response.flushBuffer();
        } catch (RdDemandRejectException e) {
            writeJsonError(response, e.getMessage());
        } catch (Exception e) {
            log.error("RD需求汇总原文件下载失败", e);
            writeJsonError(response, "下载失败");
        }
    }

    /** 监视程序写本地库 watch.log 对应行，并在开启 prod-copy 时同步生产。同刻同句去重。 */
    @PostMapping("/watchLog")
    public Result<Map<String, Object>> watchLog(@RequestBody(required = false) Map<String, Object> body) {
        try {
            return Result.success("已记录", service.appendWatchLogs(body));
        } catch (RdDemandRejectException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("RD需求汇总写入监视日志失败", e);
            return Result.error("写入日志失败: " + e.getMessage());
        }
    }

    @GetMapping("/watchLogs")
    public Result<Map<String, Object>> watchLogs(@RequestParam(value = "date", required = false) String date,
                                                 @RequestParam(value = "keyword", required = false) String keyword,
                                                 @RequestParam(value = "eventKind", required = false) String eventKind,
                                                 @RequestParam(value = "page", required = false) Integer page,
                                                 @RequestParam(value = "pageSize", required = false) Integer pageSize) {
        try {
            return Result.success("查询成功", service.pageWatchLogs(date, keyword, eventKind, page, pageSize));
        } catch (RdDemandRejectException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("RD需求汇总监视日志查询失败", e);
            return Result.error("查询失败: " + e.getMessage());
        }
    }

    @GetMapping("/watchManifest")
    public Result<List<Map<String, Object>>> watchManifest() {
        try {
            return Result.success("查询成功", service.watchManifest());
        } catch (Exception e) {
            log.error("RD需求汇总监视清单失败", e);
            return Result.error("查询失败: " + e.getMessage());
        }
    }

    @PostMapping("/retryProdCopy")
    public Result<Map<String, Object>> retryProdCopy() {
        try {
            return Result.success("已处理", service.retryProdCopy());
        } catch (Exception e) {
            log.error("RD需求汇总补复制失败", e);
            return Result.error("补复制失败: " + e.getMessage());
        }
    }

    private void writeJsonError(HttpServletResponse response, String message) {
        try {
            response.setStatus(500);
            response.setContentType("application/json;charset=UTF-8");
            String safe = message == null ? "下载失败" : message.replace("\\", "\\\\").replace("\"", "\\\"");
            response.getWriter().write("{\"code\":500,\"message\":\"" + safe + "\"}");
        } catch (Exception ignored) {
            log.warn("写出下载错误失败");
        }
    }
}
