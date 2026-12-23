package com.poi.macroinject;

import com.poi.common.Result;
import com.poi.portal.PortalPageAuth;
import com.poi.util.ApiMessageUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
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
import java.util.List;
import java.util.Map;

/**
 * 独立宏注入工具：列出已上架宏，把所选宏写进上传的 Excel 后下载 xlsm。
 * 不入库，不跑宏，不走产销注入接口。
 */
@Slf4j
@RestController
@RequestMapping("/macro-inject")
public class MacroInjectController {

    public static final String PAGE_KEY = "macroInject";

    private static final int DOWNLOAD_CHUNK_SIZE = 64 * 1024;
    private static final String XLSM_CONTENT_TYPE =
            "application/vnd.ms-excel.sheet.macroEnabled.12";

    @Autowired
    private PortalPageAuth portalPageAuth;

    @GetMapping("/packs")
    public Result<List<Map<String, Object>>> packs(HttpServletRequest request) {
        try {
            portalPageAuth.requirePage(request, PAGE_KEY);
            return Result.success("查询成功", MacroInjectCatalog.listPublicPacks());
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "查询宏列表失败", log);
        }
    }

    /**
     * GET /macro-inject/version?packId=
     * 当前上架宏的版本号。宏执行时对比这个号，对不上就换最新源码。
     */
    @GetMapping("/version")
    public void version(@RequestParam(value = "packId", required = false) String packId,
                        HttpServletResponse response) throws java.io.IOException {
        try {
            MacroInjectPack pack = MacroInjectCatalog.requirePack(packId);
            byte[] rev = MacroInjectCatalog.revisionOf(pack).getBytes(StandardCharsets.US_ASCII);
            response.setStatus(HttpServletResponse.SC_OK);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.setContentType("text/plain;charset=UTF-8");
            response.setContentLength(rev.length);
            response.getOutputStream().write(rev);
        } catch (IllegalArgumentException e) {
            writePlainError(response, HttpServletResponse.SC_BAD_REQUEST,
                    e.getMessage() == null ? "没有这个宏" : e.getMessage());
        }
    }

    /**
     * GET /macro-inject/source?packId=
     * 当前上架宏的源码。Excel 执行时发现版本不同，用这份换上再继续。
     */
    @GetMapping("/source")
    public void source(@RequestParam(value = "packId", required = false) String packId,
                       HttpServletResponse response) throws java.io.IOException {
        try {
            MacroInjectPack pack = MacroInjectCatalog.requirePack(packId);
            if (!pack.hasSource()) {
                writePlainError(response, HttpServletResponse.SC_NOT_FOUND, "没有宏源码");
                return;
            }
            byte[] body = MacroInjectCatalog.readResource(pack.getSourceResource(), "没有宏源码");
            byte[] rev = MacroInjectCatalog.revisionOf(pack).getBytes(StandardCharsets.US_ASCII);
            response.setStatus(HttpServletResponse.SC_OK);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.setContentType("text/plain;charset=UTF-8");
            response.setHeader("X-Macro-Rev", new String(rev, StandardCharsets.US_ASCII));
            response.setContentLength(body.length);
            response.getOutputStream().write(body);
        } catch (IllegalArgumentException e) {
            writePlainError(response, HttpServletResponse.SC_BAD_REQUEST,
                    e.getMessage() == null ? "没有这个宏" : e.getMessage());
        } catch (IllegalStateException e) {
            writePlainError(response, HttpServletResponse.SC_NOT_FOUND,
                    e.getMessage() == null ? "没有宏源码" : e.getMessage());
        }
    }

    @PostMapping("/inject")
    public void inject(@RequestParam("file") MultipartFile file,
                       @RequestParam("packId") String packId,
                       HttpServletRequest request,
                       HttpServletResponse response) {
        try {
            portalPageAuth.requirePage(request, PAGE_KEY);
            if (file == null || file.isEmpty()) {
                writeError(response, HttpServletResponse.SC_BAD_REQUEST, "请选择 Excel");
                return;
            }
            MacroInjectPack pack = MacroInjectCatalog.requirePack(packId);
            byte[] out = MacroInjectSupport.injectForDownload(
                    file.getBytes(), pack, MacroInjectLinks.currentBase());
            String outName = MacroInjectSupport.xlsmName(file.getOriginalFilename());
            writeDownload(response, outName, out);
        } catch (IllegalArgumentException e) {
            int status = authStatus(e);
            writeError(response, status, e.getMessage() == null ? "注入失败" : e.getMessage());
        } catch (IllegalStateException e) {
            log.error("宏注入失败（宏资源缺失） packId={}", packId, e);
            writeError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    e.getMessage() == null ? "注入失败" : e.getMessage());
        } catch (Exception e) {
            log.error("宏注入失败 packId={} file={}", packId,
                    file == null ? "" : file.getOriginalFilename(), e);
            writeError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "注入失败：" + (e.getMessage() == null ? "未知错误" : e.getMessage()));
        }
    }

    private static int authStatus(IllegalArgumentException e) {
        String msg = e.getMessage() == null ? "" : e.getMessage();
        if ("请先登录".equals(msg)) {
            return HttpServletResponse.SC_UNAUTHORIZED;
        }
        if ("无权访问该页面".equals(msg)) {
            return HttpServletResponse.SC_FORBIDDEN;
        }
        return HttpServletResponse.SC_BAD_REQUEST;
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

    private static void writePlainError(HttpServletResponse response, int status, String message)
            throws java.io.IOException {
        byte[] body = (message == null ? "没有这个宏" : message).getBytes(StandardCharsets.UTF_8);
        response.setStatus(status);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType("text/plain;charset=UTF-8");
        response.setContentLength(body.length);
        response.getOutputStream().write(body);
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
