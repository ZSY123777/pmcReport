package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** OutTH 表单分享：创建人把单据分享给指定用户（列表可见，编辑按对方角色） */
@Data
@TableName("out_th_form_share")
public class OutThFormShare {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("form_id")
    private Long formId;

    @TableField("shared_to")
    private String sharedTo;

    @TableField("granted_by")
    private String grantedBy;

    @TableField("created_at")
    private LocalDateTime createdAt;
}
