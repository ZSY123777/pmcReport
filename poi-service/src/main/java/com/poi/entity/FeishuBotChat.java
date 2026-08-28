package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("feishu_bot_chat")
public class FeishuBotChat {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("bot_id")
    private Long botId;

    /** feishu_chat.id */
    @TableField("chat_pk")
    private Long chatPk;

    private Boolean selected;

    @TableField("created_at")
    private LocalDateTime createdAt;
}
