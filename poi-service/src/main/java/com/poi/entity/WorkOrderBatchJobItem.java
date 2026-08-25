package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("work_order_batch_job_item")
public class WorkOrderBatchJobItem {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("job_id")
    private String jobId;

    @TableField("page_type")
    private String pageType;

    @TableField("batch_index")
    private Integer batchIndex;

    @TableField("order_no")
    private String orderNo;

    @TableField("form_id")
    private Long formId;

    @TableField("found")
    private Boolean found;

    @TableField("page_url")
    private String pageUrl;

    @TableField("success")
    private Boolean success;

    @TableField("row_count")
    private Integer rowCount;

    @TableField("error_message")
    private String errorMessage;

    @TableField("rows_json")
    private String rowsJson;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;

    @TableField("finished_at")
    private LocalDateTime finishedAt;
}
