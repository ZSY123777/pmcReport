package com.poi.agent;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Data
public class AgentCommandView {
    private Long id;
    private String commandId;
    private String businessType;
    private String instruction;
    private String status;
    private String source;
    private String externalRef;
    private String paramsJson;
    private String planSummary;
    private Integer progressCurrent;
    private Integer progressTotal;
    private String progressCurrentDescription;
    private String progressStepsJson;
    private String filePath;
    private String stagedPath;
    private String error;
    private String reason;
    private String errorScreenshot;
    private String errorScreenshotFormat;
    private Long errorScreenshotAt;
    /** 轮询用：仅最新一张截图（执行中/失败均可），避免整包步骤大图 */
    private String latestScreenshot;
    private String latestScreenshotFormat;
    private Long latestScreenshotAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    /** 结构化进度（与 desktop-agent GET /commands 对齐） */
    private AgentCommandProgressView progress;
    /** 已执行步骤叠加文本（换行分隔），便于查询直接展示 */
    private String progressLog;
    private Boolean feishuPushed;
    private String feishuPushMessage;
    private List<AgentCommandEventView> recentEvents = new ArrayList<AgentCommandEventView>();
}
