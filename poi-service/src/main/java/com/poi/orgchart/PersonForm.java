package com.poi.orgchart;

import lombok.Data;

/**
 * 组织架构图 · 单条人员表单（新增 / 修改共用）。
 * 各字段与飞书多维表格列名一一对应（列名可在 org-chart.field-* 配置）。
 */
@Data
public class PersonForm {

    /** 部门（一级，如 PMC / 物料房 / 公共支持） */
    private String dept;

    /** 小组（二级，如 硅光 / EML·模块·相位·SMT） */
    private String group;

    /** 角色（列，如 PM / PC / MC / 物料员） */
    private String role;

    /** 姓名 */
    private String name;

    /** 是否 DL 人员（蓝底标记） */
    private Boolean dl;

    /** 是否待入职（红字标记） */
    private Boolean pending;

    /** 备注 */
    private String remark;

    /** 同学组内排序（越小越靠前） */
    private Integer sort;

    /**
     * 组号：同一组号里的 PM / PC / MC 在架构图上排成同一行（一组一组出现）。
     * 留空交给后端按同角色顺序补。
     */
    private Integer groupNo;

    /**
     * 人员类型字段用的 open_id（可选）。
     * 填写后写入「角色」等人员列，架构图即可显示该人的飞书头像。
     */
    private String openId;
}
