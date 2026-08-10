package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.Getter;
import lombok.Setter;

import com.fasterxml.jackson.annotation.JsonAnyGetter;
import lombok.AccessLevel;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * LPlan BOM清单表实体
 */
@Data
@TableName("lplan_bom")
public class LPlanBom {

    @TableId(type = IdType.AUTO)
    private Long id;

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

    @TableField("year")
    private Integer year; // 年份（与光学投产一致，按年区分数据）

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

    @TableField("created_at")
    private LocalDateTime createdAt; // 创建时间

    @TableField("updated_at")
    private LocalDateTime updatedAt; // 更新时间

    @TableField("created_by")
    private String createdBy; // 创建人

    @TableField("updated_by")
    private String updatedBy; // 更新人

    /**
     * 需求用量（派生字段，只在查询结果中使用，不落库）
     * 计算规则：IF(优先级为空, Qty_BOM, IF(优先级=1, Qty_BOM, 0))
     */
    @TableField(exist = false)
    private String requiredQty;

    /**
     * 12 个月份列数值（派生字段，不落库）。key 为 "Jan-26"、"Feb-26" … "Dec-26"（随请求年份变化），value 为当月 BOM 用量。
     * 序列化时通过 getMonthValuesForJson() 以 @JsonAnyGetter 展平到对象根，供前端 row['Jan-26'] 使用。
     */
    @TableField(exist = false)
    @Getter(AccessLevel.NONE)
    @Setter
    private Map<String, BigDecimal> monthValues = new LinkedHashMap<>();

    public Map<String, BigDecimal> getMonthValues() {
        return monthValues;
    }

    @JsonAnyGetter
    public Map<String, BigDecimal> getMonthValuesForJson() {
        return monthValues;
    }
}
