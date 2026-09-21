package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("feishu_push_outbox")
public class FeishuPushOutbox {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("biz_type")
    private String bizType;

    @TableField("event_key")
    private String eventKey;

    @TableField("form_no")
    private String formNo;

    /** group_text / dm / image / dm_image */
    @TableField("channel")
    private String channel;

    /** text / image */
    @TableField("msg_type")
    private String msgType;

    @TableField("payload_text")
    private String payloadText;

    @TableField("creator_username")
    private String creatorUsername;

    @TableField("dedupe_key")
    private String dedupeKey;

    /** pending / sending / sent / failed */
    @TableField("status")
    private String status;

    @TableField("retry_count")
    private Integer retryCount;

    @TableField("max_retry")
    private Integer maxRetry;

    @TableField("next_retry_at")
    private LocalDateTime nextRetryAt;

    @TableField("claim_token")
    private String claimToken;

    @TableField("claimed_at")
    private LocalDateTime claimedAt;

    @TableField("last_error")
    private String lastError;

    @TableField("alert_status")
    private String alertStatus;

    @TableField("alert_detail")
    private String alertDetail;

    @TableField("sent_at")
    private LocalDateTime sentAt;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
