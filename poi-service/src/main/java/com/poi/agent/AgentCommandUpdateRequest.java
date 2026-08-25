package com.poi.agent;

import lombok.Data;

@Data
public class AgentCommandUpdateRequest {
    private String instruction;
    private String status;
    private String error;
    private String reason;
    private String externalRef;
}
