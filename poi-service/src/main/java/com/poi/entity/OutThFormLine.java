package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("out_th_form_line")
public class OutThFormLine {
    @TableId(type = IdType.AUTO)
    private Long id;
    @TableField("form_id")
    private Long formId;
    @TableField("line_no")
    private Integer lineNo;
    @TableField("project")
    private String project;
    @TableField("project_no")
    private String projectNo;
    @TableField("product_group")
    private String productGroup;
    @TableField("po_sample")
    private String poSample;
    @TableField("model")
    private String model;
    @TableField("version")
    private String version;
    @TableField("description")
    private String description;
    @TableField("box_count")
    private String boxCount;
    @TableField("quantity_pc")
    private String quantityPc;
    @TableField("waybill_no")
    private String waybillNo;
    @TableField("receiver")
    private String receiver;
    @TableField("pmc")
    private String pmc;
    @TableField("outsource_staff")
    private String outsourceStaff;
    @TableField("oa_no")
    private String oaNo;
    @TableField("mc_sync_notice")
    private String mcSyncNotice;
    @TableField("customs_info")
    private String customsInfo;
    @TableField("urgency_level")
    private String urgencyLevel;
    @TableField("type_name")
    private String typeName;
    @TableField("quarter")
    private String quarter;
    @TableField("legacy_detail_id")
    private Long legacyDetailId;
    @TableField("created_at")
    private LocalDateTime createdAt;
    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
