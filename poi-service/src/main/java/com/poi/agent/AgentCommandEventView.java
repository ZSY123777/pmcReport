package com.poi.agent;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class AgentCommandEventView {
    private Long id;
    private String commandId;
    private LocalDateTime eventTime;
    private String eventType;
    private String payloadJson;
    /** 从 payload 解析的日志摘要 */
    private String message;
    private Integer step;
    private String result;
}
