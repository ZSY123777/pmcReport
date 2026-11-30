package com.poi.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class ModelProdSalesUserSuiteVersion {
    private Long id;
    private String username;
    private Integer versionNo;
    private String sourceLabel;
    private Integer sourceFileId;
    private Boolean isCurrent;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
