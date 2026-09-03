package com.pva.excel;

public class ColumnDef {

    private final String excelHeader;
    private final String dbColumn;
    private final ColumnType type;

    public ColumnDef(String excelHeader, String dbColumn, ColumnType type) {
        this.excelHeader = excelHeader;
        this.dbColumn = dbColumn;
        this.type = type;
    }

    public String getExcelHeader() {
        return excelHeader;
    }

    public String getDbColumn() {
        return dbColumn;
    }

    public ColumnType getType() {
        return type;
    }
}
