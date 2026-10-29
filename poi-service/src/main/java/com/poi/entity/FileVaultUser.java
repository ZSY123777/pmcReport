package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("file_vault_user")
public class FileVaultUser {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 用户真实姓名 */
    private String username;

    /** 禁止回传前端 */
    @JsonIgnore
    private String password;

    private Boolean enabled;

    private String remark;

    /** 该人员在飞书的 open_id（人员档案，非机器人配置）；username 与 MC 姓名对应 */
    private String userid;

    @TableField("login_count")
    private Integer loginCount;

    @TableField("must_change_password")
    private Boolean mustChangePassword;

    @TableField("last_login_at")
    private LocalDateTime lastLoginAt;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
