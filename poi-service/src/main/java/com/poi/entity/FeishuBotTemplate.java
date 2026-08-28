package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("feishu_bot_template")
public class FeishuBotTemplate {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("bot_id")
    private Long botId;

    @TableField("event_key")
    private String eventKey;

    private String content;

    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
