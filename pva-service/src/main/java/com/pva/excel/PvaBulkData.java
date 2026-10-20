package com.pva.excel;

import com.microsoft.sqlserver.jdbc.ISQLServerBulkData;

import java.sql.SQLException;
import java.sql.Types;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public class PvaBulkData implements ISQLServerBulkData {

    private static final Set<String> DECIMAL_SCALE_3 = set(
            "PlannedOutputQty", "ActualOutputQty",
            "ReservedQty", "StockQty", "Qty0To30Days", "Qty31To60Days", "Qty61To90Days",
            "Qty91To180Days", "Qty181To360Days", "Qty361To540Days", "QtyOver541Days",
            "IssueQty", "GoodOutputQty", "DefectOutputQty", "ScrapQty", "WipQty", "WoQty",
            "PendingGoodQty", "OrderQty", "ApplyWoQty", "Qty");

    private static final Set<String> DECIMAL_SCALE_6 = set("FxRate", "QtyBom", "ScrapRate");

    /** OPO 小数按原始值入库，列用 DECIMAL(38, 16)，不再收成 3/4/5/6 位。 */
    private static final Set<String> OPO_DECIMAL = set(
            "LocalCurrencyMaterialAmt", "PoQty", "DeliveredQty", "DeliveredAmt", "OpenQty",
            "NetPrice", "LocalCurrencyRate", "UsdRate", "MaterialAmt", "EngineeringFeeAmt",
            "UsdMaterialAmt", "LocalCurrencyEngineeringFeeAmt", "UsdEngineeringFeeAmt",
            "LocalCurrencyTotalAmt", "UsdTotalAmt");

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
                    precision[i] = decimalPrecision(db);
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

    /** 与 dbo.PVA_* 建表脚本 DECIMAL 标度一致，BulkCopy 元数据错误会触发「超出 decimal 范围」。 */
    public static int decimalScale(String dbColumn) {
        if (dbColumn == null || dbColumn.isEmpty()) {
            return 4;
        }
        if ("SixMonthDemand".equals(dbColumn)) {
            return 0;
        }
        if (OPO_DECIMAL.contains(dbColumn)) {
            return 16;
        }
        if (DECIMAL_SCALE_3.contains(dbColumn)) {
            return 3;
        }
        if (DECIMAL_SCALE_6.contains(dbColumn)) {
            return 6;
        }
        return 4;
    }

    public static int decimalPrecision(String dbColumn) {
        if (dbColumn != null && OPO_DECIMAL.contains(dbColumn)) {
            return 38;
        }
        return 18;
    }

    public static int decimalScaleForColumn(String dbColumn) {
        return decimalScale(dbColumn);
    }

    private static Set<String> set(String... items) {
        Set<String> out = new HashSet<String>();
        for (String item : items) {
            out.add(item);
        }
        return out;
    }
}
