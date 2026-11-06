package com.poi.service.impl;

import com.alibaba.fastjson.JSON;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.poi.entity.MenuConfig;
import com.poi.mapper.MenuConfigMapper;
import com.poi.service.MenuConfigService;
import com.poi.service.PortalAccessService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.Map;

@Slf4j
@Service
public class MenuConfigServiceImpl implements MenuConfigService {

    @Autowired
    private MenuConfigMapper menuConfigMapper;

    @Autowired
    private PortalAccessService portalAccessService;

    private void requireManager(String actor) {
        if (!StringUtils.hasText(actor) || !portalAccessService.userHasPageKey(actor.trim(), "menuConfig")) {
            throw new IllegalArgumentException("无权管理菜单配置，请先在权限矩阵授权「菜单配置」");
        }
    }

    @Override
    public Map<String, Object> loadConfig(String configKey) {
        String key = StringUtils.hasText(configKey) ? configKey.trim() : "main";
        MenuConfig row = menuConfigMapper.selectOne(new LambdaQueryWrapper<MenuConfig>()
                .eq(MenuConfig::getConfigKey, key)
                .orderByAsc(MenuConfig::getId)
                .last("OFFSET 0 ROWS FETCH NEXT 1 ROWS ONLY"));
        if (row == null || !StringUtils.hasText(row.getConfigJson())) {
            return null;
        }
        try {
            return JSON.parseObject(row.getConfigJson(), Map.class);
        } catch (Exception e) {
            log.warn("菜单配置 JSON 解析失败 key={}: {}", key, e.getMessage());
            return null;
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void saveConfig(String actor, String configKey, Object config) {
        requireManager(actor);
        String key = StringUtils.hasText(configKey) ? configKey.trim() : "main";
        String json = config == null ? null : JSON.toJSONString(config);

        MenuConfig existing = menuConfigMapper.selectOne(new LambdaQueryWrapper<MenuConfig>()
                .eq(MenuConfig::getConfigKey, key)
                .orderByAsc(MenuConfig::getId)
                .last("OFFSET 0 ROWS FETCH NEXT 1 ROWS ONLY"));

        if (existing != null) {
            menuConfigMapper.update(null, new LambdaUpdateWrapper<MenuConfig>()
                    .eq(MenuConfig::getConfigKey, key)
                    .set(MenuConfig::getConfigJson, json)
                    .set(MenuConfig::getUpdatedBy, actor.trim())
                    .set(MenuConfig::getUpdatedAt, LocalDateTime.now()));
        } else {
            MenuConfig row = new MenuConfig();
            row.setConfigKey(key);
            row.setConfigJson(json);
            row.setUpdatedBy(actor.trim());
            row.setCreatedAt(LocalDateTime.now());
            row.setUpdatedAt(LocalDateTime.now());
            menuConfigMapper.insert(row);
        }
        log.info("保存菜单配置成功 key={} actor={} jsonLen={}", key, actor, json == null ? 0 : json.length());
    }
}