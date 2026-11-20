package com.poi.controller;

import com.poi.common.Result;
import com.poi.orgchart.OrgChartProperties;
import com.poi.orgchart.OrgChartService;
import com.poi.orgchart.PersonForm;
import com.poi.service.PortalAccessService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.util.Map;

/**
 * 组织架构图接口。人员数据唯一真源是飞书多维表格：
 * 读接口实时拉飞书表；写接口直接回写飞书表，本系统不落本地人员库。
 */
@Slf4j
@RestController
@RequestMapping("/org-chart")
public class OrgChartController {

    @Autowired
    private OrgChartService orgChartService;

    @Autowired
    private OrgChartProperties orgChartProperties;

    @Autowired
    private com.poi.orgchart.OrgChartContactClient orgChartContactClient;

    @Autowired
    private PortalAccessService portalAccessService;

    private static String username(HttpServletRequest request) {
        Object u = request == null ? null : request.getAttribute("fileVaultUsername");
        return u == null ? "" : String.valueOf(u).trim();
    }

    /** 读：登录即可看（未授权具体页面时前端自己按 pageKey 裁剪） */
    @GetMapping
    public Result<?> load() {
        try {
            return Result.success("ok", orgChartService.loadChart());
        } catch (IllegalStateException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.warn("加载组织架构图失败: {}", e.getMessage());
            return Result.error("加载组织架构图失败：" + e.getMessage());
        }
    }

    /** 配置自检：页面拿来展示「还差哪一项」 */
    @GetMapping("/status")
    public Result<?> status() {
        Map<String, Object> data = new java.util.LinkedHashMap<>();
        data.put("ready", orgChartProperties.isReady());
        data.put("writable", orgChartProperties.isWritable());
        data.put("reason", orgChartProperties.missingConfigHint());
        data.put("appToken", maskToken(orgChartProperties.getAppToken()));
        data.put("tableId", orgChartProperties.getTableId());
        data.put("tableName", orgChartProperties.getTableName());
        data.put("appId", orgChartProperties.maskAppId());
        data.put("fields", orgChartProperties.describeFields());
        return Result.success("ok", data);
    }

    /**
     * 头像代理：飞书附件/人员头像地址带鉴权或会过期，由后端带 token 取流转发。
     * 参数是 recordId + 可选 fileToken；不暴露 app_secret。
     */
    @GetMapping("/avatar")
    public void avatar(@RequestParam(value = "recordId", required = false) String recordId,
                       @RequestParam(value = "fileToken", required = false) String fileToken,
                       @RequestParam(value = "url", required = false) String url,
                       HttpServletResponse response) {
        try {
            orgChartService.writeAvatar(recordId, fileToken, url, response);
        } catch (Exception e) {
            log.debug("组织架构图头像获取失败 recordId={}: {}", recordId, e.getMessage());
            try {
                response.sendError(404);
            } catch (Exception ignore) {
                // ignore
            }
        }
    }

    /**
     * 通讯录选人：与多维表格「人员」字段同样的体验。
     * 按姓名 / 拼音 / 邮箱搜索，返回 open_id + 姓名 + 飞书头像，前端选中即自动带出。
     */
    @GetMapping("/contacts")
    public Result<?> contacts(@RequestParam(value = "keyword", required = false) String keyword,
                              @RequestParam(value = "limit", required = false, defaultValue = "20") int limit) {
        try {
            return Result.success("ok", orgChartContactClient.searchUsers(keyword, limit));
        } catch (IllegalStateException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.warn("组织架构图搜索通讯录失败 keyword={}: {}", keyword, e.getMessage());
            return Result.error("搜索通讯录失败：" + e.getMessage());
        }
    }

    /** 通讯录是否可用（页面据此决定是显示选人框还是提示去开权限） */
    @GetMapping("/contacts/status")
    public Result<?> contactsStatus() {
        Map<String, Object> data = new java.util.LinkedHashMap<>();
        try {
            // 触发一次加载，能拉到人就说明权限通了
            orgChartContactClient.searchUsers("", 1);
            boolean ok = orgChartContactClient.isAvailable();
            data.put("available", ok);
            data.put("reason", ok ? "" : "通讯录为空：请确认应用「通讯录权限范围」包含在职人员");
        } catch (IllegalStateException e) {
            data.put("available", false);
            data.put("reason", e.getMessage());
        } catch (Exception e) {
            data.put("available", false);
            data.put("reason", "通讯录不可用：" + e.getMessage());
        }
        return Result.success("ok", data);
    }

    @PostMapping("/persons")
    public Result<?> create(@RequestBody PersonForm form, HttpServletRequest request) {
        String actor = username(request);
        try {
            requireWrite(actor);
            String recordId = orgChartService.createPerson(form);
            log.info("组织架构图新增人员 actor={} name={} recordId={}", actor, form.getName(), recordId);
            return Result.success("已新增", recordId);
        } catch (IllegalArgumentException | IllegalStateException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.warn("组织架构图新增人员失败 actor={}: {}", actor, e.getMessage());
            return Result.error("新增失败：" + e.getMessage());
        }
    }

    @PutMapping("/persons/{recordId}")
    public Result<?> update(@PathVariable("recordId") String recordId,
                            @RequestBody PersonForm form,
                            HttpServletRequest request) {
        String actor = username(request);
        try {
            requireWrite(actor);
            orgChartService.updatePerson(recordId, form);
            log.info("组织架构图修改人员 actor={} recordId={}", actor, recordId);
            return Result.success("已保存");
        } catch (IllegalArgumentException | IllegalStateException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.warn("组织架构图修改人员失败 recordId={}: {}", recordId, e.getMessage());
            return Result.error("保存失败：" + e.getMessage());
        }
    }

    @DeleteMapping("/persons/{recordId}")
    public Result<?> delete(@PathVariable("recordId") String recordId, HttpServletRequest request) {
        String actor = username(request);
        try {
            requireWrite(actor);
            orgChartService.deletePerson(recordId);
            log.info("组织架构图删除人员 actor={} recordId={}", actor, recordId);
            return Result.success("已删除");
        } catch (IllegalArgumentException | IllegalStateException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.warn("组织架构图删除人员失败 recordId={}: {}", recordId, e.getMessage());
            return Result.error("删除失败：" + e.getMessage());
        }
    }

    /** 写权限：能进「组织架构图」页面 且 是管理员；避免只读人员误改飞书源表 */
    private void requireWrite(String actor) {
        if (!StringUtils.hasText(actor)) {
            throw new IllegalArgumentException("请先登录");
        }
        if (!portalAccessService.userHasPageKey(actor, "orgChart")) {
            throw new IllegalArgumentException("无权维护组织架构图，请先在权限矩阵授权「组织架构图」");
        }
    }

    private static String maskToken(String token) {
        if (!StringUtils.hasText(token) || token.length() < 8) {
            return StringUtils.hasText(token) ? token : "";
        }
        return token.substring(0, 4) + "…" + token.substring(token.length() - 3);
    }
}
