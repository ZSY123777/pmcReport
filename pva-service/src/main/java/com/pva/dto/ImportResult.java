package com.pva.dto;

import lombok.Data;

@Data
public class ImportResult {

    private String tableKey;
    private String tableName;
    private String label;
    private String fileName;
    private String versionNo;
    private int sheetCount;
    private int deletedRows;
    private int insertedRows;
    private long elapsedMs;
}
