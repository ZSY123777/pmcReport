package com.pva.excel;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class TableSpec {

    private final String key;
    private final String tableName;
    private final String label;
    private final boolean readAllSheets;
    private final boolean useVersionNo;
    private final String sheetName;
    private final List<String> excludedSheetNames;
    private final List<ColumnDef> columns;

    public TableSpec(String key, String tableName, String label, boolean readAllSheets, boolean useVersionNo,
                     List<ColumnDef> columns) {
        this(key, tableName, label, readAllSheets, useVersionNo, null, columns);
    }

    public TableSpec(String key, String tableName, String label, boolean readAllSheets, boolean useVersionNo,
                     String sheetName, List<ColumnDef> columns) {
        this(key, tableName, label, readAllSheets, useVersionNo, sheetName, columns,
                Collections.<String>emptyList());
    }

    public TableSpec(String key, String tableName, String label, boolean readAllSheets, boolean useVersionNo,
                     String sheetName, List<ColumnDef> columns, List<String> excludedSheetNames) {
        this.key = key;
        this.tableName = tableName;
        this.label = label;
        this.readAllSheets = readAllSheets;
        this.useVersionNo = useVersionNo;
        this.sheetName = sheetName;
        this.columns = Collections.unmodifiableList(columns);
        this.excludedSheetNames = excludedSheetNames == null || excludedSheetNames.isEmpty()
                ? Collections.<String>emptyList()
                : Collections.unmodifiableList(new ArrayList<String>(excludedSheetNames));
    }

    public static TableSpec of(String key, String tableName, String label, boolean readAllSheets, ColumnDef... columns) {
        return new TableSpec(key, tableName, label, readAllSheets, true, null, Arrays.asList(columns));
    }

    public static TableSpec ofExcludingSheets(String key, String tableName, String label, boolean readAllSheets,
                                              List<String> excludedSheetNames, ColumnDef... columns) {
        return new TableSpec(key, tableName, label, readAllSheets, true, null, Arrays.asList(columns),
                excludedSheetNames);
    }

    public static TableSpec ofNoVersion(String key, String tableName, String label, boolean readAllSheets,
                                        ColumnDef... columns) {
        return new TableSpec(key, tableName, label, readAllSheets, false, null, Arrays.asList(columns));
    }

    public static TableSpec ofNamedSheet(String key, String tableName, String label, String sheetName,
                                         ColumnDef... columns) {
        return new TableSpec(key, tableName, label, false, true, sheetName, Arrays.asList(columns));
    }

    public static TableSpec ofNamedSheetNoVersion(String key, String tableName, String label, String sheetName,
                                                  ColumnDef... columns) {
        return new TableSpec(key, tableName, label, false, false, sheetName, Arrays.asList(columns));
    }

    public String getKey() {
        return key;
    }

    public String getTableName() {
        return tableName;
    }

    public String getLabel() {
        return label;
    }

    public boolean isReadAllSheets() {
        return readAllSheets;
    }

    public boolean isUseVersionNo() {
        return useVersionNo;
    }

    public String getSheetName() {
        return sheetName;
    }

    public boolean hasSheetName() {
        return sheetName != null && !sheetName.trim().isEmpty();
    }

    public boolean matchesSheet(String name) {
        if (!hasSheetName()) {
            return true;
        }
        if (name == null) {
            return false;
        }
        String want = sheetName.trim();
        String got = name.trim();
        if (want.equalsIgnoreCase(got)) {
            return true;
        }
        return !want.isEmpty() && (got.contains(want) || want.contains(got));
    }

    /** 导入时跳过的 sheet 名（精确匹配 trim 后名称）。 */
    public boolean isExcludedSheet(String name) {
        if (name == null || excludedSheetNames.isEmpty()) {
            return false;
        }
        String got = name.trim();
        for (String excluded : excludedSheetNames) {
            if (excluded != null && excluded.trim().equals(got)) {
                return true;
            }
        }
        return false;
    }

    public List<ColumnDef> getColumns() {
        return columns;
    }
}
