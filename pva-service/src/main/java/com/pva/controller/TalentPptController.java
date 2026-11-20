package com.pva.controller;

import com.pva.PvaUploadAccess;
import com.pva.common.Result;
import com.pva.config.PvaAuthInterceptor;
import com.pva.portal.TalentPptImageConverter;
import com.pva.portal.TalentPptStore;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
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
import java.util.Map;

/**
 * 组织人才盘点 · PPT 上传与在线预览。
 *
 * 上传 / 删除与 pva 其它原始表上传同口径（PvaUploadAccess）；
 * 列表与预览只要登录即可看，前端拿到字节后用 @vue-office/pptx 渲染。
 */
@Slf4j
@RestController
@RequestMapping("/talent-ppt")
public class TalentPptController {

    @Autowired
    private TalentPptStore talentPptStore;

    @Autowired
    private TalentPptImageConverter talentPptImageConverter;

    private static String username(HttpServletRequest request) {
        Object u = request == null ? null : request.getAttribute(PvaAuthInterceptor.ATTR_USERNAME);
        return u == null ? "" : String.valueOf(u).trim();
    }

    /** 列表（新的在前） */
    @GetMapping
    public Result<?> list() {
        try {
            return Result.success(talentPptStore.list());
        } catch (Exception e) {
            log.warn("人才盘点 PPT 列表读取失败: {}", e.getMessage());
            return Result.error("读取列表失败：" + e.getMessage());
        }
    }

    /** 当前登录人能否上传 / 删除（与 pva 其它上传同口径） */
    @GetMapping("/access")
    public Result<?> access(HttpServletRequest request) {
        boolean canUpload = PvaUploadAccess.canUpload(username(request));
        Map<String, Object> out = new java.util.LinkedHashMap<String, Object>();
        out.put("canUpload", canUpload);
        return Result.success(out);
    }

    /** 上传：与 pva 其它上传同口径 */
    @PostMapping
    public Result<?> upload(@RequestParam("file") MultipartFile file, HttpServletRequest request) {
        String actor = username(request);
        try {
            PvaUploadAccess.require(actor);
            Map<String, Object> item = talentPptStore.save(file, actor);
            log.info("人才盘点 PPT 上传 actor={} id={} name={}", actor, item.get("id"), item.get("fileName"));
            return Result.success("上传成功", item);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.warn("人才盘点 PPT 上传失败 actor={}: {}", actor, e.getMessage());
            return Result.error("上传失败：" + e.getMessage());
        }
    }

    /**
     * 逐页图片预览：把 PPT 转成 PNG 后按页返回。
     * 前端拿页数后按 <img> 翻页，不依赖浏览器解析 PPT。
     *
     * GET /talent-ppt/{id}/slides/meta   → {count, enabled}
     * GET /talent-ppt/{id}/slides/{n}    → PNG 字节（n 从 0 开始）
     */
    @GetMapping("/{id}/slides/meta")
    public Result<?> slidesMeta(@PathVariable("id") String id) {
        Map<String, Object> out = new java.util.LinkedHashMap<String, Object>();
        out.put("enabled", talentPptImageConverter.isEnabled());
        int count = 0;
        try {
            java.nio.file.Path file = talentPptStore.filePath(id);
            if (file != null) {
                count = talentPptImageConverter.ensureSlides(id, file.toFile());
            }
        } catch (Exception e) {
            log.warn("人才盘点：PPT 转图片失败 id={}: {}", id, e.getMessage());
        }
        out.put("count", count);
        return Result.success(out);
    }

    @GetMapping("/{id}/slides/{index}")
    public void slide(@PathVariable("id") String id,
                      @PathVariable("index") int index,
                      HttpServletResponse response) throws IOException {
        try {
            byte[] data = talentPptImageConverter.readSlide(id, index);
            if (data == null) {
                writeError(response, HttpServletResponse.SC_NOT_FOUND, "该页图片不存在或尚未转换完成");
                return;
            }
            response.setContentType("image/png");
            response.setContentLength(data.length);
            response.setHeader("Cache-Control", "private, max-age=3600");
            response.getOutputStream().write(data);
        } catch (Exception e) {
            log.warn("人才盘点：读取 PPT 页图失败 id={} index={}: {}", id, index, e.getMessage());
            writeError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "读取失败：" + e.getMessage());
        }
    }

    /**
     * 原始文件：供前端 @vue-office/pptx 拉取字节在线预览。
     * 默认 inline，download=true 时按原文件名下载。
     */
    @GetMapping("/{id}")
    public void file(@PathVariable("id") String id,
                     @RequestParam(value = "download", required = false) String download,
                     HttpServletResponse response) throws IOException {
        try {
            TalentPptStore.PptFile f = talentPptStore.read(id);
            String encoded = URLEncoder.encode(f.getFileName(), StandardCharsets.UTF_8).replace("+", "%20");
            String mode = "true".equalsIgnoreCase(download) || "1".equals(download) ? "attachment" : "inline";
            response.setContentType(
                    "application/vnd.openxmlformats-officedocument.presentationml.presentation");
            response.setContentLength(f.getData().length);
            response.setHeader("Content-Disposition", mode + "; filename*=UTF-8''" + encoded);
            response.setHeader("Cache-Control", "private, max-age=300");
            response.getOutputStream().write(f.getData());
        } catch (IllegalArgumentException e) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, e.getMessage());
        } catch (FileNotFoundException e) {
            writeError(response, HttpServletResponse.SC_NOT_FOUND, e.getMessage());
        } catch (Exception e) {
            log.warn("人才盘点 PPT 读取失败 id={}: {}", id, e.getMessage());
            writeError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "读取失败：" + e.getMessage());
        }
    }

    @DeleteMapping("/{id}")
    public Result<?> delete(@PathVariable("id") String id, HttpServletRequest request) {
        String actor = username(request);
        try {
            PvaUploadAccess.require(actor);
            String name = talentPptStore.delete(id);
            log.info("人才盘点 PPT 删除 actor={} id={} name={}", actor, id, name);
            return Result.success("已删除", null);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (FileNotFoundException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.warn("人才盘点 PPT 删除失败 id={}: {}", id, e.getMessage());
            return Result.error("删除失败：" + e.getMessage());
        }
    }

    private static void writeError(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"code\":" + status + ",\"message\":\"" + escapeJson(message) + "\"}");
    }

    private static String escapeJson(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "";
        }
        return raw.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ");
    }
}
