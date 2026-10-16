package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 测试 Agent 页面展示与下发的业务目录（落库可维护）。
 * JSON 数组字段（flow_chain_json / detail_steps_json）在 Service 层序列化。
 */
@Data
@TableName("agent_business")
public class AgentBusiness {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("business_type")
    private String businessType;

    @TableField("command_code")
    private String commandCode;

    @TableField("name")
    private String name;

    @TableField("type")
    private String type;

    @TableField("runtime")
    private String runtime;

    @TableField("icon")
    private String icon;

    @TableField("needs_params")
    private Boolean needsParams;

    @TableField("param_label")
    private String paramLabel;

    @TableField("default_param")
    private String defaultParam;

    @TableField("command_id")
    private String commandId;

    @TableField("ready")
    private Boolean ready;

    @TableField("cycle")
    private String cycle;

    @TableField("next_run")
    private String nextRun;

    @TableField("flow_chain_json")
    private String flowChainJson;

    @TableField("detail_steps_json")
    private String detailStepsJson;

    @TableField("runtime_note")
    private String runtimeNote;

    @TableField("short_desc")
    private String shortDesc;

    @TableField("description")
    private String description;

    @TableField("sort_order")
    private Integer sortOrder;

    @TableField("enabled")
    private Boolean enabled;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;
}