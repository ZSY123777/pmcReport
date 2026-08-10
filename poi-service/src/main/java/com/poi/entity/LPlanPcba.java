package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * LPlan PCBA项目表实体
 */
@Data
@TableName("lplan_pcba")
public class LPlanPcba {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("project")
    private String project; // 项目

    @TableField("project_no")
    private String projectNo; // 项目号

    @TableField("year")
    private Integer year; // 年份（与光学投产一致，按年区分数据）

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

    @TableField("created_at")
    private LocalDateTime createdAt; // 创建时间

    @TableField("updated_at")
    private LocalDateTime updatedAt; // 更新时间

    @TableField("created_by")
    private String createdBy; // 创建人

    @TableField("updated_by")
    private String updatedBy; // 更新人

    /**
     * PCBA出现次数最大值（同一 PCBA/EVB料号 在数据集中出现的次数，派生字段，不落库）
     */
    @TableField(exist = false)
    private Integer pcbaAppearMax;

    /**
     * 库存-调整后（基于 RD-PCBA库存、PCBA用量、PCBA出现次数最大值 计算的派生字段，不落库）
     */
    @TableField(exist = false)
    private String adjustedStock;
}
