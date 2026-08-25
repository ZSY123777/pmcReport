package com.poi.agent;

import lombok.Data;

import java.util.LinkedHashMap;
import java.util.Map;

@Data
public class AgentCommandDispatchRequest {
    private String commandId;
    private String businessType;
    private String instruction;
    private Map<String, Object> params = new LinkedHashMap<String, Object>();
    private String source;
    private String externalRef;
}
