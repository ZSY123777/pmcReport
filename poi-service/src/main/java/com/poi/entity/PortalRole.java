package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("portal_role")
public class PortalRole {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("role_key")
    private String roleKey;

    @TableField("role_name")
    private String roleName;

    private String description;

    @TableField("is_system")
    private Boolean isSystem;

    /** 所属角色组。只用于归类和报表，不参与页面鉴权。 */
    @TableField("group_id")
    private Long groupId;

    @TableField("created_at")
    private LocalDateTime createdAt;
}
