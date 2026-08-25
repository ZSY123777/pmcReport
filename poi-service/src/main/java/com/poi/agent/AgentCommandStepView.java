package com.poi.agent;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
public class AgentCommandStepView {
    private Integer index;
    private String action;
    private String description;
    private String status;
    private List<String> logs = new ArrayList<String>();
}
