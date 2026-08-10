package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("file_vault_category")
public class FileVaultCategory {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String name;

    @TableField("sort_order")
    private Integer sortOrder;

    @TableField("owner_username")
    private String ownerUsername;

    @TableField("created_at")
    private LocalDateTime createdAt;
}
