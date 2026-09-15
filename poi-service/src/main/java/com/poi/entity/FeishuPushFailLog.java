package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("feishu_push_fail_log")
public class FeishuPushFailLog {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("biz_type")
    private String bizType;

    @TableField("event_key")
    private String eventKey;

    @TableField("form_no")
    private String formNo;

    @TableField("payload_text")
    private String payloadText;

    @TableField("error_message")
    private String errorMessage;

    /** pending / sent / partial / skipped */
    @TableField("alert_status")
    private String alertStatus;

    @TableField("alert_detail")
    private String alertDetail;

    @TableField("created_at")
    private LocalDateTime createdAt;
}
