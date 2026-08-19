package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 研发调拨仓：工厂 + 仓库名称 + SAP 库存地点 + 状态 */
@Data
@TableName("out_th_warehouse_location")
public class OutThWarehouseLocation {
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 工厂代码，如 1000 */
    @TableField("factory_code")
    private String factoryCode;
    /** 仓库名称 */
    @TableField("warehouse_name")
    private String warehouseName;
    /** SAP 库存地点，如 9030 */
    @TableField("sap_location")
    private String sapLocation;
    /** 仓库状态：仓库启用 / 仓库停用 */
    @TableField("warehouse_status")
    private String warehouseStatus;
    @TableField("created_by")
    private String createdBy;
    @TableField("updated_by")
    private String updatedBy;
    @TableField("created_at")
    private LocalDateTime createdAt;
    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
