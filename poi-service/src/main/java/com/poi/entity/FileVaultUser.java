package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("file_vault_user")
public class FileVaultUser {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 用户真实姓名 */
    private String username;

    /** 明文密码 */
    private String password;

    private Boolean enabled;

    private String remark;

    @TableField("login_count")
    private Integer loginCount;

    @TableField("last_login_at")
    private LocalDateTime lastLoginAt;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
