package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 管理中心侧边菜单配置（仅存「重命名 + 排序」覆盖项）
 */
@Data
@TableName("menu_config")
public class MenuConfig {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 配置键（预留多套菜单，默认 main）
     */
    private String configKey;

    /**
     * 菜单配置 JSON（结构见前端 shared/menuConfig.js）
     */
    private String configJson;

    /**
     * 最后更新人
     */
    private String updatedBy;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}