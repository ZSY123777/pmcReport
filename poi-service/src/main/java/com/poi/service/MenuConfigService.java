package com.poi.service;

import java.util.Map;

/**
 * 管理中心侧边菜单配置服务（重命名 + 排序）
 */
public interface MenuConfigService {

    /**
     * 读取指定配置键的菜单覆盖配置；未配置返回 null
     */
    Map<String, Object> loadConfig(String configKey);

    /**
     * 保存菜单覆盖配置（仅超级管理员可操作）
     */
    void saveConfig(String actor, String configKey, Object config);
}