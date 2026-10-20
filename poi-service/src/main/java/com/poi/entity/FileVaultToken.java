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

    /** 最近一次对齐时的用户资料与权限摘要；为空表示尚未对齐 */
    @TableField("align_digest")
    private String alignDigest;

    /** 最近一次对齐成功时间；有效期从此顺延 */
    @TableField("aligned_at")
    private LocalDateTime alignedAt;
}
