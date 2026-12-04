package com.poi.modelprodsales;

import com.poi.schema.SysBizAuditService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.util.StringUtils;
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

/**
 * 「公式转数值」独立工具：上传任意 xlsx/xlsm → 注入「导出数值版」宏 → 下载 xlsm。
 * 转换不在服务端做，不入库、不读表头；用户下载后用 Excel 打开点「工具 → 导出数值版」。
 */
@Slf4j
@RestController
@RequestMapping("/model-prod-sales/value-export")
public class ModelProdSalesValueExportController {

    private static final int DOWNLOAD_CHUNK_SIZE = 64 * 1024;
    private static final String XLSM_CONTENT_TYPE =
            "application/vnd.ms-excel.sheet.macroEnabled.12";

    @Autowired(required = false)
    private SysBizAuditService bizAuditService;

    @PostMapping("/inject")
    public void inject(@RequestParam("file") MultipartFile file,
                       HttpServletRequest request,
                       HttpServletResponse response) {
        String actor = username(request);
        if (!StringUtils.hasText(actor)) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "请先登录");
            return;
        }
        String outName = ModelProdSalesValueExportMacroInject.xlsmName(file.getOriginalFilename());
        try {
            byte[] out = ModelProdSalesValueExportMacroInject.inject(file.getBytes());
            auditOk(request, "value_export_inject", "file", outName,
                    "公式转数值·注入宏 " + file.getOriginalFilename(), null);
            writeDownload(response, outName, out);
        } catch (IllegalArgumentException e) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, e.getMessage());
        } catch (IllegalStateException e) {
            log.error("公式转数值·注入宏失败（宏资源缺失）", e);
            writeError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, e.getMessage());
        } catch (Exception e) {
            log.error("公式转数值·注入宏失败 file={}", file.getOriginalFilename(), e);
            writeError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "注入失败：" + e.getMessage());
        }
    }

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

    private static void writeDownload(HttpServletResponse response, String fileName, byte[] data)
            throws Exception {
        response.setContentType(XLSM_CONTENT_TYPE);
        response.setContentLength(data.length);
        response.setHeader("Content-Disposition", buildAttachmentDisposition(fileName));
        response.setHeader("Access-Control-Expose-Headers", "Content-Disposition");
        OutputStream out = response.getOutputStream();
        for (int offset = 0; offset < data.length; offset += DOWNLOAD_CHUNK_SIZE) {
            int len = Math.min(DOWNLOAD_CHUNK_SIZE, data.length - offset);
            out.write(data, offset, len);
        }
        out.flush();
    }

    private static String buildAttachmentDisposition(String fileName) {
        String safeName = fileName == null ? "download.xlsm" : fileName;
        String encodedFileName = URLEncoder.encode(safeName, StandardCharsets.UTF_8).replace("+", "%20");
        String asciiFallback = safeName.replaceAll("[^\\x00-\\x7F]", "_");
        if (asciiFallback.isEmpty()) {
            asciiFallback = "download.xlsm";
        }
        return String.format("attachment; filename=\"%s\"; filename*=UTF-8''%s", asciiFallback, encodedFileName);
    }

    private static void writeError(HttpServletResponse response, int status, String message) {
        if (response.isCommitted()) {
            return;
        }
        try {
            response.resetBuffer();
            response.setStatus(status);
            response.setContentType("application/json;charset=UTF-8");
            String safe = message == null ? "注入失败" : message.replace("\"", "'");
            response.getWriter().write("{\"error\":\"" + safe + "\"}");
            response.getWriter().flush();
        } catch (Exception ignored) {
            // ignore
        }
    }
}
