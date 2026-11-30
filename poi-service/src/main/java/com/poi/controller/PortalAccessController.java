package com.poi.controller;

import com.poi.common.Result;
import com.poi.service.PortalAccessService;
import com.poi.util.ApiMessageUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/portal")
public class PortalAccessController {

    @Autowired
    private PortalAccessService portalAccessService;

    private static String username(HttpServletRequest request) {
        Object u = request == null ? null : request.getAttribute("fileVaultUsername");
        return u == null ? "" : String.valueOf(u);
    }

    @GetMapping("/pages")
    public Result<?> pages() {
        try {
            return Result.success("ok", portalAccessService.listPages());
        } catch (Exception e) {
            log.warn("list portal pages failed", e);
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @GetMapping("/me/visible-pages")
    public Result<?> myVisiblePages(HttpServletRequest request) {
        try {
            return Result.success("ok", portalAccessService.myVisiblePages(username(request)));
        } catch (Exception e) {
            log.warn("my visible pages failed", e);
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    /**
     * 供 pva-service 内部调用：按指定用户名返回其矩阵授权 pageKey。
     * 用户名由 pva 透传（与现有 mc 传参口径一致），不改变前端调用方式。
     */
    @GetMapping("/users/{targetUser}/visible-pages")
    public Result<?> userVisiblePages(@PathVariable("targetUser") String targetUser) {
        try {
            return Result.success("ok", portalAccessService.myVisiblePages(targetUser));
        } catch (Exception e) {
            log.warn("user visible pages failed", e);
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @GetMapping("/roles")
    public Result<?> roles(HttpServletRequest request) {
        try {
            return Result.success("ok", portalAccessService.listRoles());
        } catch (Exception e) {
            log.warn("list roles failed", e);
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @PostMapping("/roles")
    public Result<?> createRole(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        try {
            String roleKey = body == null ? null : String.valueOf(body.getOrDefault("roleKey", ""));
            String roleName = body == null ? null : String.valueOf(body.getOrDefault("roleName", ""));
            String description = body == null ? null : String.valueOf(body.getOrDefault("description", ""));
            return Result.success("已创建", portalAccessService.createRole(username(request), roleKey, roleName, description));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.warn("create role failed", e);
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @GetMapping("/role-groups")
    public Result<?> roleGroups(HttpServletRequest request) {
        try {
            return Result.success("ok", portalAccessService.listRoleGroups());
        } catch (Exception e) {
            log.warn("list role groups failed", e);
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @PostMapping("/role-groups")
    public Result<?> createRoleGroup(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        try {
            String groupName = body == null ? null : String.valueOf(body.getOrDefault("groupName", ""));
            String description = body == null ? null : String.valueOf(body.getOrDefault("description", ""));
            return Result.success("已创建", portalAccessService.createRoleGroup(username(request), groupName, description));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.warn("create role group failed", e);
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @PutMapping("/role-groups/{id}")
    public Result<?> updateRoleGroup(@PathVariable("id") Long id,
                                      @RequestBody Map<String, Object> body,
                                      HttpServletRequest request) {
        try {
            String groupName = body == null ? null : String.valueOf(body.getOrDefault("groupName", ""));
            String description = body == null ? null : String.valueOf(body.getOrDefault("description", ""));
            portalAccessService.updateRoleGroup(username(request), id, groupName, description);
            return Result.success("已保存");
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.warn("update role group failed", e);
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @DeleteMapping("/role-groups/{id}")
    public Result<?> deleteRoleGroup(@PathVariable("id") Long id, HttpServletRequest request) {
        try {
            portalAccessService.deleteRoleGroup(username(request), id);
            return Result.success("已删除");
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.warn("delete role group failed", e);
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @PutMapping("/roles/{id}/group")
    public Result<?> assignRoleGroup(@PathVariable("id") Long id,
                                      @RequestBody Map<String, Object> body,
                                      HttpServletRequest request) {
        try {
            portalAccessService.assignRoleGroup(username(request), id, readLongOrNull(body == null ? null : body.get("groupId")));
            return Result.success("已保存角色分组");
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.warn("assign role group failed", e);
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    private static Long readLongOrNull(Object raw) {
        if (raw == null) return null;
        if (raw instanceof Number) return ((Number) raw).longValue();
        String text = String.valueOf(raw).trim();
        if (text.isEmpty() || "null".equalsIgnoreCase(text)) return null;
        try {
            return Long.valueOf(text);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("角色组参数错误");
        }
    }

    @DeleteMapping("/roles/{id}")
    public Result<?> deleteRole(@PathVariable("id") Long id, HttpServletRequest request) {
        try {
            portalAccessService.deleteRole(username(request), id);
            return Result.success("已删除");
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.warn("delete role failed", e);
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @PutMapping("/roles/{id}/pages")
    public Result<?> saveRolePages(@PathVariable("id") Long id,
                                   @RequestBody Map<String, Object> body,
                                   HttpServletRequest request) {
        try {
            List<String> pageKeys = extractStringList(body == null ? null : body.get("pageKeys"));
            portalAccessService.saveRolePages(username(request), id, pageKeys);
            return Result.success("已保存角色页面权限");
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.warn("save role pages failed", e);
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    private static List<String> extractStringList(Object raw) {
        if (raw == null) return null;
        if (!(raw instanceof List)) {
            throw new IllegalArgumentException("pageKeys 格式错误");
        }
        List<String> out = new java.util.ArrayList<>();
        for (Object item : (List<?>) raw) {
            if (item == null) continue;
            String s = String.valueOf(item).trim();
            if (!s.isEmpty()) out.add(s);
        }
        return out;
    }

    @GetMapping("/user-roles")
    public Result<?> userRoles(HttpServletRequest request) {
        try {
            return Result.success("ok", portalAccessService.listUserRoleBindings());
        } catch (Exception e) {
            log.warn("list user roles failed", e);
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @PutMapping("/users/{username}/roles")
    @SuppressWarnings("unchecked")
    public Result<?> saveUserRoles(@PathVariable("username") String targetUser,
                                   @RequestBody Map<String, Object> body,
                                   HttpServletRequest request) {
        try {
            List<?> raw = body == null ? null : (List<?>) body.get("roleIds");
            List<Long> roleIds = null;
            if (raw != null) {
                roleIds = new java.util.ArrayList<>();
                for (Object n : raw) {
                    if (n instanceof Number) {
                        roleIds.add(((Number) n).longValue());
                    }
                }
            }
            portalAccessService.saveUserRoles(username(request), targetUser, roleIds);
            return Result.success("已保存用户角色");
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.warn("save user roles failed", e);
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }
}
