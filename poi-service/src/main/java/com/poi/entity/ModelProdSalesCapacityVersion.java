package com.poi.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class ModelProdSalesCapacityVersion {
    private Long id;
    private Integer versionNo;
    private String sourceLabel;
    private String createdBy;
    private Boolean isCurrent;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
