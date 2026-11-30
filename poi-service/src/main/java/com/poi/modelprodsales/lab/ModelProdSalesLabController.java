package com.poi.modelprodsales.lab;

import com.poi.common.Result;
import com.poi.entity.ExcelFile;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * 产销试验区接口。与正式 /model-prod-sales 按钮分开。
 */
@Slf4j
@RestController
@RequestMapping("/model-prod-sales/lab")
public class ModelProdSalesLabController {

    @Autowired
    private ModelProdSalesLabService labService;

    @GetMapping("/status")
    public Result<Map<String, Object>> status(HttpServletRequest request) {
        try {
            return Result.success("查询成功", labService.status(username(request)));
        } catch (Exception e) {
            log.error("产销试验区状态失败", e);
            return Result.error(e.getMessage());
        }
    }

    @GetMapping("/template")
    public void downloadTemplate(HttpServletRequest request, HttpServletResponse response) {
        try {
            String user = username(request);
            byte[] bytes = labService.downloadTemplate(user);
            writeFile(response, labService.templateFileName(user), bytes);
        } catch (IllegalArgumentException e) {
            writeError(response, 403, e.getMessage());
        } catch (Exception e) {
            log.error("下载产销试验模板失败", e);
            writeError(response, 500, e.getMessage());
        }
    }

    @PostMapping("/template")
    public Result<Map<String, Object>> uploadTemplate(@RequestParam("file") MultipartFile file,
                                                      HttpServletRequest request) {
        try {
            return Result.success("上传成功", labService.uploadTemplate(file, username(request)));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("上传产销试验模板失败", e);
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/apply-latest")
    public Result<Map<String, Object>> applyLatest(HttpServletRequest request) {
        try {
            return Result.success("套用成功", labService.applyToLatestGeneration(username(request)));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("套用产销试验模板失败", e);
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/rollup")
    public Result<Map<String, Object>> uploadRollup(@RequestParam("file") MultipartFile file,
                                                    HttpServletRequest request) {
        try {
            return Result.success("上传成功", labService.uploadRollup(file, username(request)));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("上传产销试验汇总失败", e);
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/split")
    public Result<Map<String, Object>> split(@RequestParam("fileId") Integer fileId,
                                             HttpServletRequest request) {
        try {
            return Result.success("拆分成功", labService.splitRollup(fileId, username(request)));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("拆分产销试验汇总失败 fileId={}", fileId, e);
            return Result.error(e.getMessage());
        }
    }

    @GetMapping("/download/{fileId}")
    public void download(@PathVariable("fileId") Integer fileId,
                         HttpServletRequest request,
                         HttpServletResponse response) {
        try {
            ExcelFile file = labService.downloadOwned(fileId, username(request));
            writeFile(response, file.getFileName(), file.getFileData());
        } catch (IllegalArgumentException e) {
            writeError(response, 403, e.getMessage());
        } catch (Exception e) {
            log.error("下载产销试验文件失败 fileId={}", fileId, e);
            writeError(response, 500, e.getMessage());
        }
    }

    private static String username(HttpServletRequest request) {
        Object value = request == null ? null : request.getAttribute("fileVaultUsername");
        return value == null ? "" : String.valueOf(value);
    }

    private static void writeFile(HttpServletResponse response, String fileName, byte[] bytes) throws Exception {
        String name = fileName == null || fileName.trim().isEmpty() ? "download.xlsx" : fileName.trim();
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setContentLength(bytes.length);
        String encoded = URLEncoder.encode(name, StandardCharsets.UTF_8.name()).replace("+", "%20");
        String ascii = name.replaceAll("[^\\x00-\\x7F]", "_");
        if (ascii.isEmpty()) {
            ascii = "download.xlsx";
        }
        response.setHeader("Content-Disposition",
                "attachment; filename=\"" + ascii + "\"; filename*=UTF-8''" + encoded);
        OutputStream out = response.getOutputStream();
        out.write(bytes);
        out.flush();
    }

    private static void writeError(HttpServletResponse response, int status, String message) {
        try {
            response.reset();
            response.setStatus(status);
            response.setContentType("application/json;charset=UTF-8");
            String text = message == null ? "" : message.replace("\"", "'");
            response.getWriter().write("{\"code\":" + status + ",\"message\":\"" + text + "\"}");
        } catch (Exception ignored) {
            // 下载流已写出时不再抛
        }
    }
}
