package com.poi.service.tuv;

import lombok.Data;

/**
 * 异步任务状态（供前端轮询）
 */
@Data
public class TuvFormulaJobStatus {
    private int percent;
    private String stage;
    private boolean done;
    private boolean failed;
    private String error;
    private Integer fileId;
    private String fileName;
}
