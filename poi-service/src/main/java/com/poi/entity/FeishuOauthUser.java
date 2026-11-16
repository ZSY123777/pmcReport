package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("feishu_oauth_user")
public class FeishuOauthUser {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("union_id")
    private String unionId;

    @TableField("open_id")
    private String openId;

    /** 飞书企业内 user_id，即工号（如 E259C4）。employee_no 在正式环境为空。 */
    @TableField("user_id")
    private String userId;

    private String name;

    @TableField("en_name")
    private String enName;

    @TableField("avatar_url")
    private String avatarUrl;

    private String email;

    @TableField("enterprise_email")
    private String enterpriseEmail;

    private String mobile;

    @TableField("employee_no")
    private String employeeNo;

    /** 最近一次 user_info 原始 JSON */
    @TableField("raw_json")
    private String rawJson;

    /** 关联的 file_vault_user.id（与密码登录共用同一会话体系） */
    @TableField("vault_user_id")
    private Long vaultUserId;

    @TableField("last_login_at")
    private LocalDateTime lastLoginAt;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
