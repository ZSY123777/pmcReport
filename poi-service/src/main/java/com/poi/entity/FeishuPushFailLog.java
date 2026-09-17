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

    /** group_text / dm / image / other */
    @TableField("channel")
    private String channel;

    @TableField("payload_text")
    private String payloadText;

    @TableField("error_message")
    private String errorMessage;

    /**
     * pending：等待重试；
     * recovered：重试成功无需告警；
     * sent / partial / skipped：已告警（或其变体）
     */
    @TableField("alert_status")
    private String alertStatus;

    @TableField("alert_detail")
    private String alertDetail;

    /** 已消费的重试次数（上限 3） */
    @TableField("retry_count")
    private Integer retryCount;

    /** 下次可消费时间 */
    @TableField("next_retry_at")
    private LocalDateTime nextRetryAt;

    @TableField("created_at")
    private LocalDateTime createdAt;
}
