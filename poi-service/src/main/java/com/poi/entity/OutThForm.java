package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("out_th_form")
public class OutThForm {
    @TableId(type = IdType.AUTO)
    private Long id;
    @TableField("form_no")
    private String formNo;
    @TableField("status")
    private String status;
    @TableField("month_key")
    private String monthKey;
    @TableField("actual_suzhou_date")
    private String actualSuzhouDate;
    @TableField("arrive_thailand_date")
    private String arriveThailandDate;
    @TableField("remark")
    private String remark;
    @TableField("created_by")
    private String createdBy;
    @TableField("updated_by")
    private String updatedBy;
    @TableField("created_at")
    private LocalDateTime createdAt;
    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
