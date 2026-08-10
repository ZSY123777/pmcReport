package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("file_vault_operation_log")
public class FileVaultOperationLog {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("item_id")
    private Long itemId;

    @TableField("category_id")
    private Long categoryId;

    private String action;

    private String username;

    @TableField("file_name")
    private String fileName;

    private String detail;

    @TableField("created_at")
    private LocalDateTime createdAt;
}
