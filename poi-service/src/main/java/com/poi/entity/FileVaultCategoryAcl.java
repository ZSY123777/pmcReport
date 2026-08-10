package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("file_vault_category_acl")
public class FileVaultCategoryAcl {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("category_id")
    private Long categoryId;

    private String username;

    @TableField("can_upload")
    private Boolean canUpload;

    @TableField("can_download")
    private Boolean canDownload;

    @TableField("can_move")
    private Boolean canMove;

    @TableField("can_replace")
    private Boolean canReplace;

    @TableField("can_delete")
    private Boolean canDelete;

    @TableField("can_copy")
    private Boolean canCopy;

    @TableField("created_at")
    private LocalDateTime createdAt;
}
