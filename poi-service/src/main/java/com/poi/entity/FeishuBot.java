package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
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

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
