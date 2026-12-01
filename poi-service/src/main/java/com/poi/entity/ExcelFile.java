package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * Excel文件实体类
 */
@Data
@TableName("excel_files")
public class ExcelFile {
    
    /**
     * 文件ID（自增主键）
     */
    @TableId(type = IdType.AUTO)
    private Integer id;
    
    /**
     * 原文件名
     */
    private String fileName;
    
    /**
     * 文件类型 / MIME 类型
     */
    private String contentType;
    
    /**
     * Excel 文件内容。不在 excel_files 上读写，二进制在 excel_file_data，按本表 id 取。
     */
    @TableField(exist = false)
    private byte[] fileData;
    
    /**
     * 上传时间
     */
    private LocalDateTime uploadTime;

    /**
     * 业务分类（如 demand_plan_export = 需求计划导出模板），与其它页面共用 excel_files 表时用于隔离
     */
    private String fileCategory;

    /**
     * 处理耗时（毫秒），如瓶颈集成完成落库时写入；其它上传可为空
     */
    private Integer elapsedMs;

    /**
     * 上传人（用于 modelProdSales 等需要按登录用户隔离个人文件的页面）
     */
    private String uploaderUsername;

    /**
     * Sheet 名（机种产销公共区按 Sheet 覆盖存储时使用，如 PCS_DP_DETAIL）
     */
    private String sheetName;

    /**
     * 软删标记：写入「被删除」后列表查询不再展示；空表示有效
     */
    private String deleteStatus;
}

