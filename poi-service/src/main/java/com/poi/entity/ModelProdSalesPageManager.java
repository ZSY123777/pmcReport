package com.poi.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 机种产销页管理用户（看全部 + 可产销汇总） */
@Data
@TableName("model_prod_sales_page_manager")
public class ModelProdSalesPageManager {

    @TableId("username")
    private String username;

    @TableField("granted_by")
    private String grantedBy;

    @TableField("created_at")
    private LocalDateTime createdAt;
}
