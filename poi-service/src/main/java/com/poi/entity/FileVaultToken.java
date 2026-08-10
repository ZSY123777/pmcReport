package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("file_vault_token")
public class FileVaultToken {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String token;

    @TableField("user_id")
    private Long userId;

    private String username;

    private String status;

    @TableField("client_ip")
    private String clientIp;

    @TableField("user_agent")
    private String userAgent;

    @TableField("login_ip")
    private String loginIp;

    @TableField("login_at")
    private LocalDateTime loginAt;

    @TableField("last_used_at")
    private LocalDateTime lastUsedAt;

    @TableField("use_count")
    private Integer useCount;

    @TableField("created_at")
    private LocalDateTime createdAt;
}
