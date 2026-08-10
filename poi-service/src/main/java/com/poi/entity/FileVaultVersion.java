package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("file_vault_version")
public class FileVaultVersion {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("item_id")
    private Long itemId;

    @TableField("version_no")
    private Integer versionNo;

    @TableField("file_name")
    private String fileName;

    @TableField("content_type")
    private String contentType;

    @TableField("file_data")
    private byte[] fileData;

    @TableField("file_size")
    private Long fileSize;

    private String operator;

    @TableField("upload_note")
    private String uploadNote;

    @TableField("created_at")
    private LocalDateTime createdAt;
}
