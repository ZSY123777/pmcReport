package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * FLUX 系统「材料库存查询(新-PMC)」导出明细，按天快照存储。
 * 列与导出文件的 35 列表头一一对应，见 data_date 后的字段顺序。
 */
@Data
@TableName("flux_material_stock")
public class FluxMaterialStock {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 快照日期（按天存储） */
    @TableField("data_date")
    private LocalDate dataDate;

    /** 收料厂区 */
    @TableField("receiving_plant")
    private String receivingPlant;

    /** 当前厂区 */
    @TableField("current_plant")
    private String currentPlant;

    /** 区域 */
    @TableField("area")
    private String area;

    /** PO */
    @TableField("po")
    private String po;

    /** 料号 */
    @TableField("material_no")
    private String materialNo;

    /** SN */
    @TableField("sn")
    private String sn;

    /** 母SN */
    @TableField("parent_sn")
    private String parentSn;

    /** 储位 */
    @TableField("location")
    private String location;

    /** 容器号 */
    @TableField("container_no")
    private String containerNo;

    /** 供应商 */
    @TableField("supplier")
    private String supplier;

    /** 供应商描述 */
    @TableField("supplier_desc")
    private String supplierDesc;

    /** 版本 */
    @TableField("version")
    private String version;

    /** 品名 */
    @TableField("product_name")
    private String productName;

    /** 规格 */
    @TableField("spec")
    private String spec;

    /** 品类 */
    @TableField("category")
    private String category;

    /** LineNum */
    @TableField("line_num")
    private String lineNum;

    /** 原始接收数量 */
    @TableField("orig_qty")
    private BigDecimal origQty;

    /** 数量 */
    @TableField("qty")
    private BigDecimal qty;

    /** 供应商批次 */
    @TableField("supplier_batch")
    private String supplierBatch;

    /** 质量状态 */
    @TableField("quality_status")
    private String qualityStatus;

    /** DateCode */
    @TableField("date_code")
    private String dateCode;

    /** 有效期 */
    @TableField("valid_date")
    private String validDate;

    /** 收料时间 */
    @TableField("receive_time")
    private String receiveTime;

    /** 来料日期 */
    @TableField("incoming_date")
    private String incomingDate;

    /** 收料人 */
    @TableField("receiver")
    private String receiver;

    /** 仓别 */
    @TableField("warehouse")
    private String warehouse;

    /** 包装方式 */
    @TableField("package_type")
    private String packageType;

    /** 重检次数 */
    @TableField("recheck_count")
    private String recheckCount;

    /** 原物料条码 */
    @TableField("raw_barcode")
    private String rawBarcode;

    /** SAP批次 */
    @TableField("sap_batch")
    private String sapBatch;

    /** 禁用 */
    @TableField("disabled")
    private String disabled;

    /** HOLD原因 */
    @TableField("hold_reason")
    private String holdReason;

    /** HOLD类型 */
    @TableField("hold_type")
    private String holdType;

    /** HOLD人 */
    @TableField("hold_person")
    private String holdPerson;

    /** HOLD时间 */
    @TableField("hold_time")
    private String holdTime;

    /** 导入时间 */
    @TableField("imported_at")
    private LocalDateTime importedAt;
}