package com.poi.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class ModelProdSalesUserSuiteRow {
    private Long id;
    private String username;
    private Long versionId;
    private String suiteUid;
    private Integer sortNo;
    private Boolean deleteMark;
    private String fieldsJson;
    private String originJson;
    private LocalDateTime updatedAt;
}
