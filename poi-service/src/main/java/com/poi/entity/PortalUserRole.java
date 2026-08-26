package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("portal_user_role")
public class PortalUserRole {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String username;

    @TableField("role_id")
    private Long roleId;

    @TableField("granted_by")
    private String grantedBy;

    @TableField("created_at")
    private LocalDateTime createdAt;
}
