package com.poi.workorder;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Data
public class WorkOrderBatchJobView {
    private Long id;
    private String jobId;
    private String pageType;
    private String status;
    private String statusMessage;
    private Integer totalOrders;
    private Integer finishedOrders;
    private Integer successCount;
    private Integer failCount;
    private Integer totalBatches;
    private Integer finishedBatches;
    private Integer currentBatch;
    private String currentOrderNo;
    private String errorMessage;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private LocalDateTime startedAt;
    private LocalDateTime finishedAt;
    /** 提交时上传的工单号清单（留档） */
    private List<String> orderNos = new ArrayList<>();
    private List<WorkOrderBatchJobItemView> items = new ArrayList<>();
}
