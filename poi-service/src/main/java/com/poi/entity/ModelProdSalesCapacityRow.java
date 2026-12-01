package com.poi.entity;

import lombok.Data;

@Data
public class ModelProdSalesCapacityRow {
    private Long id;
    private Long versionId;
    private Integer sortNo;
    private String plantName;
    private String projectNo;
    private String majorModel;
    private String modelName;
    private String customerName;
    private String configText;
    private String category;
    private String monthsJson;
    private String weeksJson;
}
