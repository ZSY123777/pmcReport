package com.poi.workorder;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
public class WorkOrderExcelExportRequest {
    private List<String> orderNos = new ArrayList<>();
    private String fileName;
}
