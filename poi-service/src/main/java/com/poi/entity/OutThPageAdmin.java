package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** OutTH 台账页角色（pmc / material_admin / viewer / super_admin） */
@Data
@TableName("out_th_page_admin")
public class OutThPageAdmin {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String username;

    @TableField("role_code")
    private String roleCode;

    @TableField("granted_by")
    private String grantedBy;

    @TableField("created_at")
    private LocalDateTime createdAt;
}
