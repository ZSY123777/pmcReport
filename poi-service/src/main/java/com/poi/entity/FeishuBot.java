package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("feishu_bot")
public class FeishuBot {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("bot_key")
    private String botKey;

    private String name;

    private String purpose;

    @TableField("app_id")
    private String appId;

    /** 仅服务端使用；接口只返回 appSecretMasked */
    @JsonIgnore
    @TableField("app_secret")
    private String appSecret;

    /** agent_export / outth_form / null */
    @TableField("feature_code")
    private String featureCode;

    private Boolean enabled;

    @TableField("sort_order")
    private Integer sortOrder;

    /** [{"name":"张三","openId":"ou_xxx"}] */
    @TableField("at_mentions_json")
    private String atMentionsJson;

    /**
     * 外发单据提醒推送内容：JSON 数组，如 ["text","image","dm"]。
     * text=群文字，image=建单物料表图片，dm=私信个人；空/NULL 表示文字+图片（不含私信）。
     */
    @TableField("push_channels_json")
    private String pushChannelsJson;

    /**
     * 勾选「私信个人」后，哪些事项发私信：JSON 数组，如 ["created","status"]。
     */
    @TableField("dm_events_json")
    private String dmEventsJson;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
