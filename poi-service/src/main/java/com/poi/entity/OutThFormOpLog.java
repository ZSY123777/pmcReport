package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("out_th_form_op_log")
public class OutThFormOpLog {
    @TableId(type = IdType.AUTO)
    private Long id;
    @TableField("form_id")
    private Long formId;
    @TableField("form_no")
    private String formNo;
    @TableField("op_type")
    private String opType;
    @TableField("detail")
    private String detail;
    @TableField("username")
    private String username;
    @TableField("created_at")
    private LocalDateTime createdAt;
}
