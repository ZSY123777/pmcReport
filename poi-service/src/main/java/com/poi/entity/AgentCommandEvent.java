package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("agent_command_event")
public class AgentCommandEvent {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("command_id")
    private String commandId;

    @TableField("event_time")
    private LocalDateTime eventTime;

    @TableField("event_type")
    private String eventType;

    @TableField("payload_json")
    private String payloadJson;
}
