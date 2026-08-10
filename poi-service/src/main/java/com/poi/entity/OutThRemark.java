package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("out_th_remark")
public class OutThRemark {
    @TableId(type = IdType.AUTO)
    private Long id;
    @TableField("tab_name")
    private String tabName;
    @TableField("start_month")
    private String startMonth;
    @TableField("end_month")
    private String endMonth;
    @TableField("remark")
    private String remark;
    @TableField("created_at")
    private LocalDateTime createdAt;
    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
