package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("agent_command")
public class AgentCommand {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("command_id")
    private String commandId;

    @TableField("business_type")
    private String businessType;

    @TableField("instruction")
    private String instruction;

    @TableField("status")
    private String status;

    @TableField("source")
    private String source;

    @TableField("external_ref")
    private String externalRef;

    @TableField("params_json")
    private String paramsJson;

    @TableField("plan_summary")
    private String planSummary;

    @TableField("progress_current")
    private Integer progressCurrent;

    @TableField("progress_total")
    private Integer progressTotal;

    @TableField("progress_current_description")
    private String progressCurrentDescription;

    @TableField("progress_steps_json")
    private String progressStepsJson;

    @TableField("file_path")
    private String filePath;

    @TableField("staged_path")
    private String stagedPath;

    @TableField("error")
    private String error;

    @TableField("reason")
    private String reason;

    @TableField("snapshot_json")
    private String snapshotJson;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
