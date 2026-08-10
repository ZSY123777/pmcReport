package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * LPlan基础数据表实体
 */
@Data
@TableName("lplan_basic_data")
public class LPlanBasicData {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("category_item")
    private String categoryItem; // 归类项目

    @TableField("project")
    private String project; // 项目

    @TableField("project_no")
    private String projectNo; // 项目号

    @TableField("pm")
    private String pm; // PM

    @TableField("mc")
    private String mc; // MC

    @TableField("factory")
    private String factory; // 工厂

    @TableField("pic")
    private String pic; // PIC

    @TableField("year")
    private Integer year; // 年份

    // 48个周期列
    @TableField("period_01_01_01_07")
    private String period01010107;

    @TableField("period_01_08_01_14")
    private String period01080114;

    @TableField("period_01_15_01_21")
    private String period01150121;

    @TableField("period_01_22_01_31")
    private String period01220131;

    @TableField("period_02_01_02_07")
    private String period02010207;

    @TableField("period_02_08_02_14")
    private String period02080214;

    @TableField("period_02_15_02_21")
    private String period02150221;

    @TableField("period_02_22_02_28")
    private String period02220228;

    @TableField("period_03_01_03_07")
    private String period03010307;

    @TableField("period_03_08_03_14")
    private String period03080314;

    @TableField("period_03_15_03_21")
    private String period03150321;

    @TableField("period_03_22_03_31")
    private String period03220331;

    @TableField("period_04_01_04_07")
    private String period04010407;

    @TableField("period_04_08_04_14")
    private String period04080414;

    @TableField("period_04_15_04_21")
    private String period04150421;

    @TableField("period_04_22_04_30")
    private String period04220430;

    @TableField("period_05_01_05_07")
    private String period05010507;

    @TableField("period_05_08_05_14")
    private String period05080514;

    @TableField("period_05_15_05_21")
    private String period05150521;

    @TableField("period_05_22_05_31")
    private String period05220531;

    @TableField("period_06_01_06_07")
    private String period06010607;

    @TableField("period_06_08_06_14")
    private String period06080614;

    @TableField("period_06_15_06_21")
    private String period06150621;

    @TableField("period_06_22_06_30")
    private String period06220630;

    @TableField("period_07_01_07_07")
    private String period07010707;

    @TableField("period_07_08_07_14")
    private String period07080714;

    @TableField("period_07_15_07_21")
    private String period07150721;

    @TableField("period_07_22_07_31")
    private String period07220731;

    @TableField("period_08_01_08_07")
    private String period08010807;

    @TableField("period_08_08_08_14")
    private String period08080814;

    @TableField("period_08_15_08_21")
    private String period08150821;

    @TableField("period_08_22_08_31")
    private String period08220831;

    @TableField("period_09_01_09_07")
    private String period09010907;

    @TableField("period_09_08_09_14")
    private String period09080914;

    @TableField("period_09_15_09_21")
    private String period09150921;

    @TableField("period_09_22_09_30")
    private String period09220930;

    @TableField("period_10_01_10_07")
    private String period10011007;

    @TableField("period_10_08_10_14")
    private String period10081014;

    @TableField("period_10_15_10_21")
    private String period10151021;

    @TableField("period_10_22_10_31")
    private String period10221031;

    @TableField("period_11_01_11_07")
    private String period11011107;

    @TableField("period_11_08_11_14")
    private String period11081114;

    @TableField("period_11_15_11_21")
    private String period11151121;

    @TableField("period_11_22_11_30")
    private String period11221130;

    @TableField("period_12_01_12_07")
    private String period12011207;

    @TableField("period_12_08_12_14")
    private String period12081214;

    @TableField("period_12_15_12_21")
    private String period12151221;

    @TableField("period_12_22_12_31")
    private String period12221231;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;

    @TableField("created_by")
    private String createdBy;

    @TableField("updated_by")
    private String updatedBy;
}
