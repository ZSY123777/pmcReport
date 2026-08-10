package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * LPlan PCBA项目历史表实体
 */
@Data
@TableName("lplan_pcba_history")
public class LPlanPcbaHistory {

    @TableId(type = IdType.AUTO)
    private Long historyId;

    @TableField("id")
    private Long id; // 原表主键ID

    @TableField("project")
    private String project; // 项目

    @TableField("project_no")
    private String projectNo; // 项目号

    @TableField("pm")
    private String pm; // PM

    @TableField("mc")
    private String mc; // MC

    @TableField("smt_type")
    private String smtType; // SMT类型

    @TableField("pcba_evb_pn")
    private String pcbaEvbPn; // PCBA/EVB料号

    @TableField("version")
    private String version; // 版本

    @TableField("pcba_usage")
    private String pcbaUsage; // PCBA用量

    @TableField("pcb_pn")
    private String pcbPn; // PCB料号

    @TableField("pcba_stock")
    private String pcbaStock; // PCBA库存

    @TableField("pcba_opo")
    private String pcbaOpo; // PCBA_OPO

    @TableField("pcba_stock2")
    private String pcbaStock2; // PCBA库存2

    @TableField("pcba_opo2")
    private String pcbaOpo2; // PCBA_OPO2

    @TableField("pcb_stock")
    private String pcbStock; // PCB库存

    @TableField("pcb_opo")
    private String pcbOpo; // PCB_OPO

    @TableField("operation_type")
    private String operationType; // 操作类型：INSERT, UPDATE, DELETE

    @TableField("operation_time")
    private LocalDateTime operationTime; // 操作时间

    @TableField("operation_by")
    private String operationBy; // 操作人
}
