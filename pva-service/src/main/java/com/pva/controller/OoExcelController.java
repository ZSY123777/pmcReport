package com.pva.controller;

import com.pva.common.Result;
import com.pva.config.OnlyOfficeProperties;
import com.pva.config.PvaAuthInterceptor;
import com.pva.service.OnlyOfficeDocumentCommandService;
import com.pva.service.OnlyOfficeJwtService;
import com.pva.service.OnlyOfficeTokenService;
import com.pva.service.OoExcelStore;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.util.StringUtils;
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
import java.io.FileNotFoundException;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Excel 在线编辑：上传整本 xlsx，用服务器上的 ONLYOFFICE 打开。
 *
 * <p>下载和保存回调走 {@code pva.onlyoffice.callback-base-url}。本地开发时这条地址
 * 是 {@code http://10.162.122.141/pva-dev-19081}，nginx 转到 SSH 隧道 19081，再到本机 8082。
 * 不按采购裁行，回传的文件整本覆盖存档。</p>
 */
@Slf4j
@RestController
@RequestMapping("/oo-excel")
public class OoExcelController {

    private static final int STATUS_FORCE_SAVE = 6;

    @Autowired
    private OoExcelStore store;

    @Autowired
    private OnlyOfficeProperties props;

    @Autowired
    private OnlyOfficeTokenService tokenService;

    @Autowired
    private OnlyOfficeJwtService jwtService;

    @Autowired
    private OnlyOfficeDocumentCommandService documentCommandService;

    private final ConcurrentHashMap<String, Map<String, Object>> lastSave =
            new ConcurrentHashMap<String, Map<String, Object>>();

    private final ConcurrentHashMap<String, Long> saveInflight =
            new ConcurrentHashMap<String, Long>();

    private final ExecutorService savePool = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "oo-excel-save");
        t.setDaemon(true);
        return t;
    });

    @GetMapping("/scope")
    public Result<Map<String, Object>> scope(HttpServletRequest request) {
        String actor = username(request);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("mc", actor);
        out.put("canUpload", StringUtils.hasText(actor));
        boolean enabled = props.isEnabled() && StringUtils.hasText(props.getServerUrl());
        out.put("onlyoffice", enabled);
        out.put("serverUrl", props.getServerUrl());
        return Result.success(out);
    }

    @GetMapping("/list")
    public Result<List<Map<String, Object>>> list(HttpServletRequest request) {
        if (!StringUtils.hasText(username(request))) {
            return Result.error("请先登录");
        }
        return Result.success(store.list());
    }

    @PostMapping("/upload")
    public Result<Map<String, Object>> upload(@RequestParam("file") MultipartFile file,
                                              HttpServletRequest request) {
        String actor = username(request);
        if (!StringUtils.hasText(actor)) {
            return Result.error("请先登录");
        }
        try {
            Map<String, Object> item = store.save(file, actor);
            return Result.success("已存档", item);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.warn("Excel 在线编辑上传失败 actor={}: {}", actor, e.getMessage());
            return Result.error("上传失败：" + e.getMessage());
        }
    }

    @PostMapping("/mps/upload")
    public Result<Map<String, Object>> uploadMps(@RequestParam("file") MultipartFile file,
                                                 HttpServletRequest request) {
        String actor = username(request);
        if (!StringUtils.hasText(actor)) {
            return Result.error("请先登录");
        }
        try {
            if (file == null || file.isEmpty()) {
                return Result.error("文件不能为空");
            }
            Map<String, Object> item = store.saveBytes(
                    file.getBytes(), file.getOriginalFilename(), actor, "mps-suite");
            return Result.success("已打开", item);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.warn("项目信息在线表上传失败 actor={}: {}", actor, e.getMessage());
            return Result.error("打开失败：" + e.getMessage());
        }
    }

    /** SMT / PCB 交付达成率：临时交给 ONLYOFFICE 打开，不进「Excel 在线编辑」列表。 */
    @PostMapping("/delivery/upload")
    public Result<Map<String, Object>> uploadDelivery(@RequestParam("file") MultipartFile file,
                                                      HttpServletRequest request) {
        String actor = username(request);
        if (!StringUtils.hasText(actor)) {
            return Result.error("请先登录");
        }
        try {
            if (file == null || file.isEmpty()) {
                return Result.error("文件不能为空");
            }
            Map<String, Object> item = store.saveHiddenBytes(
                    file.getBytes(), file.getOriginalFilename(), actor, "delivery-rate");
            return Result.success("已打开", item);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.warn("交付达成率在线表上传失败 actor={}: {}", actor, e.getMessage());
            return Result.error("打开失败：" + e.getMessage());
        }
    }

    @GetMapping("/{id}/file")
    public void file(@PathVariable("id") String id,
                     HttpServletRequest request,
                     HttpServletResponse response) {
        if (!StringUtils.hasText(username(request))) {
            writeText(response, HttpServletResponse.SC_UNAUTHORIZED, "请先登录");
            return;
        }
        try {
            OoExcelStore.StoredFile stored = store.read(id);
            writeSheet(response, stored.getFileName(), stored.getData(), true);
        } catch (FileNotFoundException e) {
            writeText(response, HttpServletResponse.SC_NOT_FOUND, e.getMessage());
        } catch (Exception e) {
            writeText(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, e.getMessage());
        }
    }

    @DeleteMapping("/{id}")
    public Result<Map<String, Object>> delete(@PathVariable("id") String id,
                                              HttpServletRequest request) {
        if (!StringUtils.hasText(username(request))) {
            return Result.error("请先登录");
        }
        try {
            String name = store.delete(id);
            lastSave.remove(id);
            Map<String, Object> out = new LinkedHashMap<String, Object>();
            out.put("fileName", name);
            return Result.success("已删除", out);
        } catch (FileNotFoundException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error("删除失败：" + e.getMessage());
        }
    }

    @GetMapping("/{id}/config")
    public Result<Map<String, Object>> config(@PathVariable("id") String id,
                                              @RequestParam(value = "mode", required = false) String mode,
                                              HttpServletRequest request) {
        if (!props.isEnabled() || !StringUtils.hasText(props.getServerUrl())) {
            return Result.error("ONLYOFFICE 未启用，请检查 pva.onlyoffice.enabled / server-url");
        }
        String actor = username(request);
        if (!StringUtils.hasText(actor)) {
            return Result.error("请先登录");
        }
        Map<String, Object> entry = store.findRaw(id);
        if (entry == null) {
            return Result.error("文件不存在或已被删除");
        }
        String base = trimSlash(props.getCallbackBaseUrl());
        if (!StringUtils.hasText(base)) {
            return Result.error("未配置 pva.onlyoffice.callback-base-url（文档服务器回访本服务的地址）");
        }
        boolean viewOnly = "view".equalsIgnoreCase(mode);
        boolean allowEdit = props.isEditingEnabled() && !viewOnly;
        String fileName = str(entry.get("fileName"));
        String token = tokenService.sign(id, actor, tokenService.nextExpiry());
        String enc = URLEncoder.encode(token, StandardCharsets.UTF_8);
        String downloadUrl = base + "/pva-api/oo-excel/" + id + "/download?t=" + enc;
        String callbackUrl = base + "/pva-api/oo-excel/" + id + "/callback?t=" + enc;

        Map<String, Object> document = new LinkedHashMap<String, Object>();
        document.put("fileType", fileTypeOf(fileName));
        document.put("key", documentKey(entry));
        document.put("title", fileName);
        document.put("url", downloadUrl);
        Map<String, Object> permissions = new LinkedHashMap<String, Object>();
        permissions.put("edit", allowEdit);
        permissions.put("download", true);
        permissions.put("print", true);
        document.put("permissions", permissions);

        Map<String, Object> editorConfig = new LinkedHashMap<String, Object>();
        editorConfig.put("mode", allowEdit ? "edit" : "view");
        editorConfig.put("lang", "zh-CN");
        editorConfig.put("callbackUrl", callbackUrl);
        Map<String, Object> ecPerm = new LinkedHashMap<String, Object>();
        ecPerm.put("edit", allowEdit);
        ecPerm.put("download", true);
        ecPerm.put("print", true);
        ecPerm.put("review", false);
        ecPerm.put("comment", false);
        ecPerm.put("copy", true);
        editorConfig.put("permissions", ecPerm);
        Map<String, Object> customization = new LinkedHashMap<String, Object>();
        customization.put("autosave", false);
        customization.put("forcesave", true);
        customization.put("compactHeader", true);
        customization.put("toolbarNoTabs", true);
        customization.put("uiTheme", "theme-classic-light");
        customization.put("statusBar", false);
        editorConfig.put("customization", customization);
        Map<String, Object> user = new LinkedHashMap<String, Object>();
        user.put("id", actor);
        user.put("name", actor);
        editorConfig.put("user", user);
        Map<String, Object> coEditing = new LinkedHashMap<String, Object>();
        coEditing.put("mode", "fast");
        coEditing.put("change", false);
        editorConfig.put("coEditing", coEditing);

        Map<String, Object> cfg = new LinkedHashMap<String, Object>();
        cfg.put("document", document);
        cfg.put("documentType", "spreadsheet");
        cfg.put("editorConfig", editorConfig);
        cfg.put("type", "desktop");
        String jwt = jwtService.signConfig(document, editorConfig);
        if (StringUtils.hasText(jwt)) {
            cfg.put("token", jwt);
        }

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("apiJs", trimSlash(props.getServerUrl()) + "/web-apps/apps/api/documents/api.js");
        out.put("config", cfg);
        out.put("editable", allowEdit);
        log.info("Excel 在线编辑 config id={} viewer={} key={}", id, actor, document.get("key"));
        log.info("Excel 在线编辑 downloadUrl={}", downloadUrl);
        return Result.success(out);
    }

    @PostMapping("/{id}/forcesave")
    public Result<Map<String, Object>> forceSave(@PathVariable("id") String id,
                                                 @RequestBody(required = false) Map<String, Object> body,
                                                 HttpServletRequest request) {
        if (!props.isEnabled()) {
            return Result.error("ONLYOFFICE 未启用");
        }
        if (!StringUtils.hasText(username(request))) {
            return Result.error("请先登录");
        }
        Map<String, Object> entry = store.findRaw(id);
        if (entry == null) {
            return Result.error("文件不存在或已被删除");
        }
        String docKey = body == null || body.get("documentKey") == null
                ? "" : String.valueOf(body.get("documentKey")).trim();
        if (!StringUtils.hasText(docKey)) {
            docKey = documentKey(entry);
        }
        remember(id, "pending", "正在保存");
        boolean ok = documentCommandService.forceSave(docKey);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("documentKey", docKey);
        out.put("accepted", ok);
        if (!ok) {
            remember(id, "error", "无法向文档服务器下发保存命令");
            return new Result<Map<String, Object>>(500, "无法向文档服务器下发保存命令，请确认文档服务可访问", out);
        }
        return Result.success("已下发保存", out);
    }

    @GetMapping("/{id}/last-save")
    public Result<Map<String, Object>> lastSave(@PathVariable("id") String id,
                                                HttpServletRequest request) {
        if (!StringUtils.hasText(username(request))) {
            return Result.error("请先登录");
        }
        if (store.findRaw(id) == null) {
            return Result.error("文件不存在或已被删除");
        }
        return Result.success(lastSave.get(id));
    }

    /**
     * 浏览器代拉编辑器 export 文件。downloadAs 给出的地址在文档服务器上，
     * 页面源是本机前端时直连会被跨域拦下（Failed to fetch）；本机 pva 去拉没有跨域问题。
     * 只允许文档服务同主机地址，避免被当成任意下载代理。
     */
    @PostMapping("/fetch-export")
    public void fetchExport(@RequestBody(required = false) Map<String, Object> body,
                            HttpServletRequest request,
                            HttpServletResponse response) {
        String actor = username(request);
        if (!StringUtils.hasText(actor)) {
            writeText(response, HttpServletResponse.SC_UNAUTHORIZED, "请先登录");
            return;
        }
        String url = body == null || body.get("url") == null
                ? "" : String.valueOf(body.get("url")).trim();
        if (!StringUtils.hasText(url)) {
            writeText(response, HttpServletResponse.SC_BAD_REQUEST, "缺少导出地址");
            return;
        }
        if (!allowedExportUrl(url)) {
            log.warn("Excel 在线编辑拒绝代拉 actor={} url={}", actor, url);
            writeText(response, HttpServletResponse.SC_BAD_REQUEST, "导出地址不是当前文档服务");
            return;
        }
        try {
            byte[] data = fetch(url);
            if (data == null || data.length < 4) {
                writeText(response, HttpServletResponse.SC_BAD_GATEWAY, "文档服务返回的文件是空的");
                return;
            }
            log.info("Excel 在线编辑代拉成功 actor={} {}KB", actor, data.length / 1024);
            writeSheet(response, "export.xlsx", data, true);
        } catch (Exception e) {
            log.warn("Excel 在线编辑代拉失败 actor={} url={}: {}", actor, url, e.getMessage());
            writeText(response, HttpServletResponse.SC_BAD_GATEWAY,
                    "本机服务也拉不到编辑器文件：" + e.getMessage());
        }
    }

    /** 文档服务器拉文件。不走登录，走签名。 */
    @GetMapping("/{id}/download")
    public void download(@PathVariable("id") String id,
                         @RequestParam(value = "t", required = false) String token,
                         HttpServletResponse response) {
        String viewer = tokenService.verify(token, id);
        if (!StringUtils.hasText(viewer)) {
            writeText(response, HttpServletResponse.SC_FORBIDDEN, "链接已失效，请重新打开");
            return;
        }
        try {
            OoExcelStore.StoredFile stored = store.read(id);
            log.info("Excel 在线编辑下发 id={} viewer={} {}KB",
                    id, viewer, stored.getData().length / 1024);
            writeSheet(response, stored.getFileName(), stored.getData(), false);
        } catch (FileNotFoundException e) {
            writeText(response, HttpServletResponse.SC_NOT_FOUND, e.getMessage());
        } catch (Exception e) {
            log.warn("Excel 在线编辑下发失败 id={}: {}", id, e.getMessage());
            writeText(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, e.getMessage());
        }
    }

    /** 文档服务器保存回调。只接受 forcesave（status=6），整本覆盖。 */
    @PostMapping("/{id}/callback")
    public void callback(@PathVariable("id") String id,
                         @RequestParam(value = "t", required = false) String token,
                         @RequestBody(required = false) Map<String, Object> body,
                         HttpServletResponse response) {
        Map<String, Object> ack = new LinkedHashMap<String, Object>();
        ack.put("error", 0);
        String viewer = tokenService.verify(token, id);
        if (!StringUtils.hasText(viewer)) {
            log.warn("Excel 在线编辑回调令牌无效 id={}", id);
            writeJson(response, ack);
            return;
        }
        int status = body == null ? 0 : toInt(body.get("status"), 0);
        if (jwtService.isEnabled()) {
            String dsJwt = body == null || body.get("token") == null
                    ? "" : String.valueOf(body.get("token")).trim();
            if (!jwtService.verifyCallback(dsJwt)) {
                log.warn("Excel 在线编辑回调 JWT 失败 id={} status={}", id, status);
                writeJson(response, ack);
                return;
            }
        }
        if (status != STATUS_FORCE_SAVE) {
            writeJson(response, ack);
            return;
        }
        String fileUrl = body == null || body.get("url") == null
                ? "" : String.valueOf(body.get("url")).trim();
        if (!StringUtils.hasText(fileUrl)) {
            remember(id, "error", "文档服务器没有返回文件地址");
            writeJson(response, ack);
            return;
        }
        long now = System.currentTimeMillis();
        boolean[] skip = new boolean[] { false };
        saveInflight.compute(id, (k, prev) -> {
            if (prev != null && now - prev < 8000L) {
                skip[0] = true;
                return prev;
            }
            return now;
        });
        if (skip[0]) {
            log.info("Excel 在线编辑忽略重复保存 id={}", id);
            writeJson(response, ack);
            return;
        }
        writeJson(response, ack);
        final String url = fileUrl;
        savePool.submit(() -> {
            try {
                byte[] edited = fetch(url);
                store.replace(id, edited);
                remember(id, "saved", "已保存");
            } catch (Exception e) {
                log.warn("Excel 在线编辑回写失败 id={}: {}", id, e.getMessage());
                remember(id, "error", "保存失败：" + e.getMessage());
            }
        });
    }

    private void remember(String id, String status, String message) {
        Map<String, Object> prev = lastSave.get(id);
        if ("pending".equals(status) && prev != null && "saved".equals(prev.get("status"))) {
            Object at = prev.get("at");
            if (at instanceof Number && System.currentTimeMillis() - ((Number) at).longValue() < 5000L) {
                return;
            }
        }
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("status", status);
        row.put("message", message);
        row.put("at", System.currentTimeMillis());
        lastSave.put(id, row);
    }

    private static String documentKey(Map<String, Object> entry) {
        String raw = str(entry.get("id")) + "|" + str(entry.get("revision")) + "|" + str(entry.get("size"));
        return UUID.nameUUIDFromBytes(raw.getBytes(StandardCharsets.UTF_8))
                .toString().replace("-", "").substring(0, 20);
    }

    private static String username(HttpServletRequest request) {
        Object u = request == null ? null : request.getAttribute(PvaAuthInterceptor.ATTR_USERNAME);
        return u == null ? "" : String.valueOf(u).trim();
    }

    private static void writeSheet(HttpServletResponse response, String name, byte[] data, boolean attachment)
            throws IOException {
        String fileName = StringUtils.hasText(name) ? name : "workbook.xlsx";
        String encoded = URLEncoder.encode(fileName, StandardCharsets.UTF_8).replace("+", "%20");
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setContentLength(data.length);
        String disp = attachment ? "attachment" : "inline";
        response.setHeader("Content-Disposition", disp + "; filename*=UTF-8''" + encoded);
        response.setHeader("Cache-Control", "private, no-store");
        response.getOutputStream().write(data);
    }

    private boolean allowedExportUrl(String url) {
        if (!StringUtils.hasText(url) || !StringUtils.hasText(props.getServerUrl())) {
            return false;
        }
        try {
            java.net.URI file = java.net.URI.create(url.trim());
            java.net.URI server = java.net.URI.create(props.getServerUrl().trim());
            String fileHost = file.getHost();
            String serverHost = server.getHost();
            if (!StringUtils.hasText(fileHost) || !StringUtils.hasText(serverHost)) {
                return false;
            }
            if (!"http".equalsIgnoreCase(file.getScheme()) && !"https".equalsIgnoreCase(file.getScheme())) {
                return false;
            }
            return fileHost.equalsIgnoreCase(serverHost);
        } catch (Exception e) {
            return false;
        }
    }

    private static byte[] fetch(String url) throws IOException {
        java.net.HttpURLConnection conn = null;
        try {
            conn = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(120000);
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                throw new IOException("从文档服务器下载失败 HTTP " + code);
            }
            try (java.io.InputStream in = conn.getInputStream()) {
                java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream(1 << 20);
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                }
                return out.toByteArray();
            }
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static void writeJson(HttpServletResponse response, Object body) {
        try {
            response.setContentType("application/json;charset=UTF-8");
            response.setStatus(HttpServletResponse.SC_OK);
            response.getOutputStream().write(
                    new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsBytes(body));
            response.flushBuffer();
        } catch (Exception e) {
            log.debug("写回 JSON 失败: {}", e.getMessage());
        }
    }

    private static void writeText(HttpServletResponse response, int status, String message) {
        try {
            response.setStatus(status);
            response.setContentType("text/plain;charset=UTF-8");
            response.getOutputStream().write(message.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            log.debug("写回错误信息失败: {}", e.getMessage());
        }
    }

    private static String fileTypeOf(String name) {
        int dot = name == null ? -1 : name.lastIndexOf('.');
        if (dot < 0 || dot >= name.length() - 1) {
            return "xlsx";
        }
        String ext = name.substring(dot + 1).toLowerCase(java.util.Locale.ROOT);
        if ("xlsm".equals(ext)) {
            return "xlsm";
        }
        return "xlsx";
    }

    private static String trimSlash(String s) {
        if (!StringUtils.hasText(s)) {
            return "";
        }
        String t = s.trim();
        while (t.endsWith("/")) {
            t = t.substring(0, t.length() - 1);
        }
        return t;
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private static int toInt(Object o, int def) {
        if (o instanceof Number) {
            return ((Number) o).intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(o).trim());
        } catch (Exception e) {
            return def;
        }
    }
}
