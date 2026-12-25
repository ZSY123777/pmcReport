package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * SMT / PCB 交付达成率的一个版本。
 */
@Data
@TableName("delivery_rate_version")
public class DeliveryRateVersion {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** smt、pcb、inventory、outsource、expiry、projbom、reqmgmt、plancalc、orderdlv、bnboard 或 sapmodel */
    private String kind;

    private Integer versionNo;

    private String fileName;

    private String headersJson;

    private String rowsJson;

    private Integer rowCount;

    private String remark;

    private String createdBy;

    private LocalDateTime createdAt;

    /** 上传时的原文件；线上编辑的版本为空 */
    private byte[] fileBytes;

    private Integer fileSize;
}
