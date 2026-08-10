package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** OutTH 管理员文件记录：仅存源文件原样，不做解析/转换 */
@Data
@TableName("out_th_file_record")
public class OutThFileRecord {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 原始文件名 */
    private String fileName;

    private String contentType;

    private Long fileSize;

    /** 源文件二进制（下载原样返回） */
    @TableField("file_data")
    private byte[] fileData;

    private String uploadedBy;

    private LocalDateTime uploadedAt;

    /** 可选备注 */
    private String remark;
}
