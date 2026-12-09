package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 机种产销表头列配置（存库）：列号、表头名、分行/合并、可选动态展开规则。
 */
@Data
@TableName("model_prod_sales_header_col")
public class ModelProdSalesHeaderCol {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("scope_key")
    private String scopeKey;

    @TableField("section_name")
    private String sectionName;

    @TableField("sort_order")
    private Integer sortOrder;

    @TableField("col_letter")
    private String colLetter;

    @TableField("col_index")
    private Integer colIndex;

    @TableField("header_name")
    private String headerName;

    /** 改名之前的表头，一行一个。读旧表时对照到当前 header_name。 */
    @TableField("former_names")
    private String formerNames;

    /** 三套表头之间的关联。同一 link_key 表示同一列，名字可以不同。 */
    @TableField("link_key")
    private String linkKey;

    /** 分行 / 合并 */
    @TableField("row_mode")
    private String rowMode;

    /** 默认是否隐藏列（Excel setColumnHidden；连续同状态进同一组合） */
    @TableField("is_hidden")
    private Boolean isHidden;

    /** 项目信息在线填写时是否必填（浅黄底色 + 保存校验） */
    @TableField("is_required")
    private Boolean isRequired;

    @TableField("expand_rule")
    private String expandRule;

    private Boolean enabled;

    private String remark;

    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
