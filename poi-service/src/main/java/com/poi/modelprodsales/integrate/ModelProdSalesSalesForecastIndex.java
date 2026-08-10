package com.poi.modelprodsales.integrate;

import org.apache.poi.ss.usermodel.Sheet;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 「销售预测」Sheet 四键 → 源行号列表（集成期一次扫描建立，块内公式 O(1) 查行）。
 * <p>
 * 对齐 bottleneck {@code SourceDataLoader} 预建索引，避免写每个单元格时重复全表扫描。
 */
public final class ModelProdSalesSalesForecastIndex {

    private final Map<String, List<Integer>> rowsByUnionKey;

    private ModelProdSalesSalesForecastIndex(Map<String, List<Integer>> rowsByUnionKey) {
        this.rowsByUnionKey = rowsByUnionKey;
    }

    public static ModelProdSalesSalesForecastIndex empty() {
        return new ModelProdSalesSalesForecastIndex(Collections.emptyMap());
    }

    public static Builder builder() {
        return new Builder();
    }

    public boolean isEmpty() {
        return rowsByUnionKey.isEmpty();
    }

    /**
     * 按 record 查匹配行。若 record 带有 {@code salesForecastSourceRow0} 且仍匹配四键，仅返回该行（与原逻辑一致）。
     */
    public List<Integer> rowsFor(SheetKeyContext ctx, ModelProdSalesRecord record) {
        if (record == null || ctx == null) {
            return Collections.emptyList();
        }
        Integer stored = record.getSalesForecastSourceRow0();
        if (stored != null && ModelProdSalesSalesForecastLinker.rowMatches(
                ctx.sheet, stored, ctx.majorCol, ctx.modelCol, ctx.customerCol, ctx.configCol, record)) {
            return Collections.singletonList(stored);
        }
        List<Integer> rows = rowsByUnionKey.get(record.unionKey());
        if (rows == null || rows.isEmpty()) {
            return Collections.emptyList();
        }
        return rows;
    }

    public static final class SheetKeyContext {
        final Sheet sheet;
        final int majorCol;
        final int modelCol;
        final int customerCol;
        final int configCol;

        public SheetKeyContext(Sheet sheet, ModelProdSalesSheetLayout layout) {
            this.sheet = sheet;
            this.majorCol = layout.keyCol(ModelProdSalesSheetLayout.KEY_MAJOR_MODEL);
            this.modelCol = layout.keyCol(ModelProdSalesSheetLayout.KEY_MODEL_DP_MRP);
            this.customerCol = layout.keyCol(ModelProdSalesSheetLayout.KEY_CUSTOMER);
            this.configCol = layout.keyCol(ModelProdSalesSheetLayout.KEY_CONFIG);
        }
    }

    public static final class Builder {
        private final Map<String, List<Integer>> map = new LinkedHashMap<>();

        public void addRow(ModelProdSalesRecord record, int row0) {
            if (record == null || !record.hasAnyKey()) {
                return;
            }
            map.computeIfAbsent(record.unionKey(), k -> new ArrayList<>()).add(row0);
        }

        public ModelProdSalesSalesForecastIndex build() {
            if (map.isEmpty()) {
                return empty();
            }
            Map<String, List<Integer>> frozen = new LinkedHashMap<>();
            for (Map.Entry<String, List<Integer>> e : map.entrySet()) {
                frozen.put(e.getKey(), Collections.unmodifiableList(new ArrayList<>(e.getValue())));
            }
            return new ModelProdSalesSalesForecastIndex(Collections.unmodifiableMap(frozen));
        }
    }
}
