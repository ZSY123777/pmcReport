package com.poi.controller;

import com.poi.common.Result;
import com.poi.service.MenuConfigService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;
import java.util.Map;

/**
 * 管理中心侧边菜单配置接口（仅「重命名 + 排序」覆盖项）
 */
@Slf4j
@RestController
@RequestMapping("/portal/menu-config")
public class MenuConfigController {

    @Autowired
    private MenuConfigService menuConfigService;

    private static String username(HttpServletRequest request) {
        Object u = request == null ? null : request.getAttribute("fileVaultUsername");
        return u == null ? "" : String.valueOf(u);
    }

    @GetMapping("/{key}")
    public Result<?> load(@PathVariable("key") String key) {
        try {
            Map<String, Object> config = menuConfigService.loadConfig(key);
            return Result.success("ok", config);
        } catch (Exception e) {
            log.warn("加载菜单配置失败 key={}: {}", key, e.getMessage());
            return Result.error("加载失败: " + e.getMessage());
        }
    }

    @PostMapping("/{key}")
    public Result<?> save(@PathVariable("key") String key,
                          @RequestBody Map<String, Object> body,
                          HttpServletRequest request) {
        try {
            menuConfigService.saveConfig(username(request), key, body);
            return Result.success("已保存");
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.warn("保存菜单配置失败 key={}: {}", key, e.getMessage());
            return Result.error("保存失败: " + e.getMessage());
        }
    }
}