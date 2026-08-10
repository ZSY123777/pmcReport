package com.poi.workorder;

import lombok.Data;

@Data
public class WorkOrderResolveItem {

    private String orderNo;

    private Long formId;

    /** cache | api */
    private String source;

    private boolean found;
}
