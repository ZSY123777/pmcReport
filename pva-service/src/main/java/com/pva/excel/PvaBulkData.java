package com.pva.excel;

import com.microsoft.sqlserver.jdbc.ISQLServerBulkData;

import java.sql.SQLException;
import java.sql.Types;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public class PvaBulkData implements ISQLServerBulkData {

    private final List<String> names;
    private final int[] jdbcTypes;
    private final int[] precision;
    private final int[] scale;
    private final List<Object[]> rows;
    private final Set<Integer> ordinals;
    private int index = -1;

    public PvaBulkData(List<String> names, int[] jdbcTypes, int[] precision, int[] scale, List<Object[]> rows) {
        this.names = names;
        this.jdbcTypes = jdbcTypes;
        this.precision = precision;
        this.scale = scale;
        this.rows = rows;
        this.ordinals = new LinkedHashSet<Integer>();
        for (int i = 1; i <= names.size(); i++) {
            this.ordinals.add(i);
        }
    }

    @Override
    public Set<Integer> getColumnOrdinals() {
        return ordinals;
    }

    @Override
    public String getColumnName(int column) {
        return names.get(column - 1);
    }

    @Override
    public int getColumnType(int column) {
        return jdbcTypes[column - 1];
    }

    @Override
    public int getPrecision(int column) {
        return precision[column - 1];
    }

    @Override
    public int getScale(int column) {
        return scale[column - 1];
    }

    @Override
    public Object[] getRowData() throws SQLException {
        return rows.get(index);
    }

    @Override
    public boolean next() throws SQLException {
        index++;
        return index < rows.size();
    }

    public static void fillMeta(List<ColumnDef> columns, int[] types, int[] precision, int[] scale,
                                boolean useVersionNo) {
        for (int i = 0; i < columns.size(); i++) {
            ColumnDef col = columns.get(i);
            ColumnType t = col.getType();
            String db = col.getDbColumn();
            if ("VersionNo".equals(db)) {
                types[i] = Types.CHAR;
                precision[i] = 6;
                scale[i] = 0;
                continue;
            }
            switch (t) {
                case DATE:
                    types[i] = Types.DATE;
                    precision[i] = 10;
                    scale[i] = 0;
                    break;
                case DECIMAL:
                    types[i] = Types.DECIMAL;
                    precision[i] = 18;
                    scale[i] = decimalScale(db);
                    break;
                case INT:
                    types[i] = Types.INTEGER;
                    precision[i] = 10;
                    scale[i] = 0;
                    break;
                case STRING:
                default:
                    types[i] = Types.NVARCHAR;
                    precision[i] = 2000;
                    scale[i] = 0;
                    break;
            }
        }
        int last = columns.size();
        types[last] = Types.TIMESTAMP;
        precision[last] = 23;
        scale[last] = 3;
        if (useVersionNo) {
            types[last + 1] = Types.CHAR;
            precision[last + 1] = 6;
            scale[last + 1] = 0;
        }
    }

    private static int decimalScale(String dbColumn) {
        if ("DemandQty".equals(dbColumn)) {
            return 4;
        }
        if ("SixMonthDemand".equals(dbColumn)) {
            return 0;
        }
        return 6;
    }

    public static int decimalScaleForColumn(String dbColumn) {
        return decimalScale(dbColumn);
    }
}
