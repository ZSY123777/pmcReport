package com.poi.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** OutTH 角色权限矩阵（单行 id=1） */
@Data
@TableName("out_th_role_perm_config")
public class OutThRolePermConfig {

    @TableId
    private Integer id;

    @TableField("matrix_json")
    private String matrixJson;

    @TableField("updated_by")
    private String updatedBy;

    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
