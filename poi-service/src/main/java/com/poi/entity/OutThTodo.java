package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("out_th_todo")
public class OutThTodo {
    @TableId(type = IdType.AUTO)
    private Long id;
    @TableField("month_key")
    private String monthKey;

    @TableField("actual_suzhou_date")
    private String actualSuzhouDate;
    @TableField("arrive_thailand_date")
    private String arriveThailandDate;
    @TableField("customs_info")
    private String customsInfo;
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
    @TableField("pieces_per_box")
    private String piecesPerBox;
    @TableField("quantity_pc")
    private String quantityPc;
    @TableField("received_boxes")
    private String receivedBoxes;
    @TableField("receiver")
    private String receiver;
    @TableField("pmc")
    private String pmc;
    @TableField("outsource_staff")
    private String outsourceStaff;
    @TableField("handler")
    private String handler;
    @TableField("remark")
    private String remark;
    @TableField("type_name")
    private String typeName;
    @TableField("quarter")
    private String quarter;
    @TableField("urgency_level")
    private String urgencyLevel;

    @TableField("status")
    private String status;
    @TableField("source_detail_id")
    private Long sourceDetailId;

    /* —— 旧列保留 —— */
    @TableField("factory_area")
    private String factoryArea;
    @TableField("warehouse_type")
    private String warehouseType;
    @TableField("urgent_flag")
    private String urgentFlag;
    @TableField("demand_type")
    private String demandType;
    @TableField("pickup_order")
    private String pickupOrder;
    @TableField("waybill_no")
    private String waybillNo;
    @TableField("oa_no")
    private String oaNo;
    @TableField("close_notice_mc")
    private String closeNoticeMc;

    @TableField("created_by")
    private String createdBy;
    @TableField("updated_by")
    private String updatedBy;
    @TableField("created_at")
    private LocalDateTime createdAt;
    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
