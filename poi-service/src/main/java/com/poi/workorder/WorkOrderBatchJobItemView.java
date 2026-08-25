package com.poi.workorder;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Data
public class WorkOrderBatchJobItemView {
    private Long id;
    private String jobId;
    private String pageType;
    private Integer batchIndex;
    private String orderNo;
    private Long formId;
    private Boolean found;
    private String pageUrl;
    private Boolean success;
    private Integer rowCount;
    private String errorMessage;
    private List<Map<String, Object>> rows = new ArrayList<>();
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private LocalDateTime finishedAt;
}
