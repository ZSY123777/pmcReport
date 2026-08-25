package com.poi.workorder;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
public class WorkOrderBatchSubmitRequest {
    private String pageType;
    private String cookies;
    private List<String> orderNos = new ArrayList<>();
}
