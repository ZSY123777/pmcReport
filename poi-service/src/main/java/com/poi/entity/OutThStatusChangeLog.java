package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("out_th_status_change_log")
public class OutThStatusChangeLog {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** detail / todo */
    @TableField("tab_name")
    private String tabName;

    @TableField("record_id")
    private Long recordId;

    @TableField("from_status")
    private String fromStatus;

    @TableField("to_status")
    private String toStatus;

    private String reason;

    private String username;

    @TableField("created_at")
    private LocalDateTime createdAt;
}
