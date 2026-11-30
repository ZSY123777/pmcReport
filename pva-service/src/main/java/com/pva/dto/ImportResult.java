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
    /** 研发物料消耗导入后，同步到月度物耗的结果说明。其它表为空。 */
    private String materialCostSync;
}
