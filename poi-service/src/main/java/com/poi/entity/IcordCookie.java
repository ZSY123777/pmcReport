package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("icord_cookie")
public class IcordCookie {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("cookie_key")
    private String cookieKey;

    @TableField("cookies")
    private String cookies;

    @TableField("alive")
    private Boolean alive;

    @TableField("source")
    private String source;

    @TableField("last_verified_at")
    private LocalDateTime lastVerifiedAt;

    @TableField("last_fetched_at")
    private LocalDateTime lastFetchedAt;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
