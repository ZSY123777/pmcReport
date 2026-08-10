package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * 尾部列规格：公式版与数值版须写入同一组表头列（对齐 VBA {@code mCol*} / 内嵌版式 ROW_HDR）。
 */
public final class BottleneckTailColumnRegistry {

    public enum ValueExpect {
        /** 主行须有数值或文本（0 也算已写） */
        REQUIRED,
        /** 主行须为空（如下单备注） */
        EMPTY,
        /** 用量为 0 时可空，否则须有数值 */
        NUMERIC_OR_EMPTY_IF_NO_QTY
    }

    public static final class TailColumn {
        private final String header;
        private final Function<BottleneckIntegrateContext, Integer> outCol;
        private final ValueExpect expect;

        public TailColumn(String header, Function<BottleneckIntegrateContext, Integer> outCol, ValueExpect expect) {
            this.header = header;
            this.outCol = outCol;
            this.expect = expect;
        }

        public String header() {
            return header;
        }

        public Function<BottleneckIntegrateContext, Integer> outCol() {
            return outCol;
        }

        public ValueExpect expect() {
            return expect;
        }
    }

    private static final List<TailColumn> COLUMNS = new ArrayList<>();

    static {
        COLUMNS.add(new TailColumn(BottleneckTailHeaders.GAP_DAYS, BottleneckIntegrateContext::getColGapDays, ValueExpect.REQUIRED));
        COLUMNS.add(new TailColumn(BottleneckTailHeaders.MOQ, BottleneckIntegrateContext::getColMoq, ValueExpect.REQUIRED));
        COLUMNS.add(new TailColumn(BottleneckTailHeaders.PROJ_LT, BottleneckIntegrateContext::getColProjLt, ValueExpect.REQUIRED));
        COLUMNS.add(new TailColumn(BottleneckTailHeaders.TOTAL_LT, BottleneckIntegrateContext::getColTotalLt, ValueExpect.REQUIRED));
        COLUMNS.add(new TailColumn(BottleneckTailHeaders.PROJ_REPL, BottleneckIntegrateContext::getColProjRepl, ValueExpect.REQUIRED));
        COLUMNS.add(new TailColumn(BottleneckTailHeaders.TOTAL_REPL, BottleneckIntegrateContext::getColTotalRepl, ValueExpect.REQUIRED));
        COLUMNS.add(new TailColumn(BottleneckTailHeaders.REPLEN_QTY, BottleneckIntegrateContext::getColReplenQty, ValueExpect.REQUIRED));
        COLUMNS.add(new TailColumn(BottleneckTailHeaders.STOCK_KIT, BottleneckIntegrateContext::getColStockKit, ValueExpect.REQUIRED));
        COLUMNS.add(new TailColumn(BottleneckTailHeaders.LT_RATIO, BottleneckIntegrateContext::getColRatio, ValueExpect.REQUIRED));
        COLUMNS.add(new TailColumn(BottleneckTailHeaders.ORDER_NOTE, BottleneckIntegrateContext::getColOrderNote, ValueExpect.EMPTY));
    }

    private BottleneckTailColumnRegistry() {
    }

    public static List<TailColumn> all() {
        return COLUMNS;
    }

    /** 数值版落盘前：检查首块主行尾部列是否齐全 */
    public static List<String> findMissingValueTailCells(BottleneckIntegrateContext ctx, Sheet wsOut,
                                                          int mainRow, BottleneckOutputColumnMap cols) {
        List<String> missing = new ArrayList<>();
        double qtyFirst = BottleneckExcelUtils.cellDouble(wsOut, mainRow - 1, cols.qty() - 1);
        for (TailColumn col : COLUMNS) {
            int outCol = col.outCol().apply(ctx);
            if (outCol < 1) {
                continue;
            }
            if (BottleneckTailHeaders.LT_RATIO.equals(col.header()) && ctx.getColTotalLt() > 0) {
                double totalLt = BottleneckExcelUtils.cellDouble(wsOut, mainRow - 1, ctx.getColTotalLt() - 1);
                if (totalLt == 0) {
                    continue;
                }
            }
            String cellText = cellDisplay(wsOut, mainRow, outCol);
            if (col.expect() == ValueExpect.REQUIRED) {
                if (cellText.isEmpty()) {
                    missing.add(col.header() + "(" + BottleneckExcelUtils.colLetter(outCol) + ")");
                }
            } else if (col.expect() == ValueExpect.EMPTY) {
                if (!cellText.isEmpty()) {
                    missing.add(col.header() + "应为空但有值");
                }
            } else if (col.expect() == ValueExpect.NUMERIC_OR_EMPTY_IF_NO_QTY) {
                if (qtyFirst > 0 && cellText.isEmpty()) {
                    missing.add(col.header() + "(" + BottleneckExcelUtils.colLetter(outCol) + ")");
                }
            }
        }
        return missing;
    }

    /** 日志用：内嵌版式尾部表头 → 输出列字母 */
    public static String formatTailHeaderMap(BottleneckIntegrateContext ctx) {
        Map<String, String> m = new LinkedHashMap<>();
        for (TailColumn col : COLUMNS) {
            int outCol = col.outCol().apply(ctx);
            if (outCol > 0) {
                m.put(col.header(), BottleneckExcelUtils.colLetter(outCol));
            }
        }
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : m.entrySet()) {
            if (sb.length() > 0) {
                sb.append(" | ");
            }
            sb.append(e.getValue()).append("=").append(e.getKey());
        }
        return sb.toString();
    }

    private static String cellDisplay(Sheet ws, int rowExcel, int colExcel) {
        String s = BottleneckExcelUtils.cellString(ws, rowExcel - 1, colExcel - 1);
        if (!s.isEmpty()) {
            return s;
        }
        if (BottleneckExcelUtils.cellFormulaText(ws, rowExcel - 1, colExcel - 1).isEmpty()) {
            double d = BottleneckExcelUtils.cellDouble(ws, rowExcel - 1, colExcel - 1);
            if (d != 0 || hasNumericCell(ws, rowExcel, colExcel)) {
                return String.valueOf(d);
            }
        }
        return "";
    }

    private static boolean hasNumericCell(Sheet ws, int rowExcel, int colExcel) {
        Row row = ws.getRow(rowExcel - 1);
        if (row == null) {
            return false;
        }
        Cell cell = row.getCell(colExcel - 1);
        return cell != null && cell.getCellType() == CellType.NUMERIC;
    }
}
