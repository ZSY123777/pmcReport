package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("portal_role_group")
public class PortalRoleGroup {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("group_key")
    private String groupKey;

    @TableField("group_name")
    private String groupName;

    private String description;

    @TableField("sort_no")
    private Integer sortNo;

    @TableField("created_at")
    private LocalDateTime createdAt;
}
