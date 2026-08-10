package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * LPlan BOM清单历史表实体
 */
@Data
@TableName("lplan_bom_history")
public class LPlanBomHistory {

    @TableId(type = IdType.AUTO)
    private Long historyId;

    @TableField("id")
    private Long id; // 原表主键ID

    @TableField("factory")
    private String factory; // 工厂

    @TableField("process")
    private String process; // 大制程

    @TableField("project_list_name")
    private String projectListName; // 项目清单名称

    @TableField("project_group")
    private String projectGroup; // 项目组

    @TableField("material_type")
    private String materialType; // 物料类型

    @TableField("model")
    private String model; // 使用机种

    @TableField("project_code")
    private String projectCode; // 项目代码

    @TableField("process_pcba_pn")
    private String processPcbaPn; // 制程端/PCBA料号

    @TableField("pcba_evb_version")
    private String pcbaEvbVersion; // PCBA/EVB版本

    @TableField("top_pn")
    private String topPn; // Top_PN

    @TableField("parent_pn")
    private String parentPn; // Parent_PN

    @TableField("bom_pn")
    private String bomPn; // BOM料号

    @TableField("version")
    private String version; // 版本version

    @TableField("owner")
    private String owner; // Owner

    @TableField("part_type")
    private String partType; // Part_Type

    @TableField("description")
    private String description; // 描述Description

    @TableField("qty_bom")
    private String qtyBom; // Qty_BOM

    @TableField("scrap_rate")
    private String scrapRate; // 报废率

    @TableField("supplier")
    private String supplier; // Supplier

    @TableField("remark")
    private String remark; // Remark

    @TableField("alternate_group")
    private String alternateGroup; // 替代组AlternateGroup

    @TableField("priority")
    private String priority; // 优先级Priority

    @TableField("material_phase")
    private String materialPhase; // 材料阶段MaterialPhase

    @TableField("main_alternate_group")
    private String mainAlternateGroup; // 大替代组

    @TableField("operation_type")
    private String operationType; // 操作类型：INSERT, UPDATE, DELETE

    @TableField("operation_time")
    private LocalDateTime operationTime; // 操作时间

    @TableField("operation_by")
    private String operationBy; // 操作人
}
