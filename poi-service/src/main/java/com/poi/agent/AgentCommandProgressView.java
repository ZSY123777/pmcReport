package com.poi.agent;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
public class AgentCommandProgressView {
    private Integer current;
    private Integer total;
    private String currentDescription;
    private List<AgentCommandStepView> steps = new ArrayList<AgentCommandStepView>();
    /** 已执行步骤叠加文本，查询时随进度增长 */
    private List<String> log = new ArrayList<String>();
}
