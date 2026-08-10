package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * Excel 用户端整本工作簿存储（二进制原样，下载与上传一致）
 */
@Data
@TableName("excel_app_document")
public class ExcelAppDocument {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("doc_key")
    private String docKey;

    @TableField("file_name")
    private String fileName;

    @TableField("content_type")
    private String contentType;

    @TableField("file_data")
    private byte[] fileData;

    @TableField("file_size")
    private Long fileSize;

    @TableField("version_no")
    private Integer versionNo;

    private String remark;

    @TableField("created_by")
    private String createdBy;

    @TableField("is_deleted")
    private Boolean deleted;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
