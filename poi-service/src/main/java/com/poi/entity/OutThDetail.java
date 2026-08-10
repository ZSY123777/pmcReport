package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("out_th_detail")
public class OutThDetail {
    @TableId(type = IdType.AUTO)
    private Long id;
    @TableField("month_key")
    private String monthKey;

    /** 出苏州日期（统一业务字段；兼容旧列 out_send_time） */
    @TableField("actual_suzhou_date")
    private String actualSuzhouDate;
    @TableField("out_send_time")
    private String outSendTime;
    @TableField("arrive_thailand_date")
    private String arriveThailandDate;
    @TableField("demand_arrive_time")
    private String demandArriveTime;
    @TableField("waybill_no")
    private String waybillNo;
    @TableField("oa_no")
    private String oaNo;
    @TableField("mc_sync_notice")
    private String mcSyncNotice;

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
    /** 紧急程度：高 / 中 / 一般 */
    @TableField("urgency_level")
    private String urgencyLevel;

    @TableField("status")
    private String status;

    /* —— 旧列保留，停止在 UI 暴露 —— */
    @TableField("factory_area")
    private String factoryArea;
    @TableField("warehouse_type")
    private String warehouseType;
    @TableField("quantity")
    private String quantity;
    @TableField("requester")
    private String requester;
    @TableField("assigned_rack_batch")
    private String assignedRackBatch;
    @TableField("specified_barcode_batch")
    private String specifiedBarcodeBatch;
    @TableField("urgent_flag")
    private String urgentFlag;
    @TableField("quantity_band")
    private String quantityBand;

    @TableField("created_by")
    private String createdBy;
    @TableField("updated_by")
    private String updatedBy;
    @TableField("created_at")
    private LocalDateTime createdAt;
    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
