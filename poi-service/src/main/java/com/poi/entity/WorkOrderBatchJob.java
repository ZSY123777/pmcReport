package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("work_order_batch_job")
public class WorkOrderBatchJob {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("job_id")
    private String jobId;

    @TableField("page_type")
    private String pageType;

    @TableField("status")
    private String status;

    @TableField("cookies")
    private String cookies;

    @TableField("order_nos_json")
    private String orderNosJson;

    @TableField("total_orders")
    private Integer totalOrders;

    @TableField("finished_orders")
    private Integer finishedOrders;

    @TableField("success_count")
    private Integer successCount;

    @TableField("fail_count")
    private Integer failCount;

    @TableField("total_batches")
    private Integer totalBatches;

    @TableField("finished_batches")
    private Integer finishedBatches;

    @TableField("current_batch")
    private Integer currentBatch;

    @TableField("current_order_no")
    private String currentOrderNo;

    @TableField("error_message")
    private String errorMessage;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;

    @TableField("started_at")
    private LocalDateTime startedAt;

    @TableField("finished_at")
    private LocalDateTime finishedAt;
}
