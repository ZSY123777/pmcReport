package com.poi.modelprodsales.integrate;

import org.apache.poi.ss.usermodel.Sheet;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 「投产厂区」四键+比例 → 源行号（块内瓶颈投产-物料公式 O(1) 查行）。
 */
public final class ModelProdSalesPlantMasterIndex {

    private final Map<String, Integer> rowByPlantRecordKey;

    private ModelProdSalesPlantMasterIndex(Map<String, Integer> rowByPlantRecordKey) {
        this.rowByPlantRecordKey = rowByPlantRecordKey;
    }

    public static ModelProdSalesPlantMasterIndex empty() {
        return new ModelProdSalesPlantMasterIndex(Collections.emptyMap());
    }

    public static Builder builder() {
        return new Builder();
    }

    public boolean isEmpty() {
        return rowByPlantRecordKey.isEmpty();
    }

    public Integer rowFor(ModelProdSalesRecord record) {
        if (record == null) {
            return null;
        }
        Integer stored = record.getPlantMasterSourceRow0();
        if (stored != null) {
            return stored;
        }
        return rowByPlantRecordKey.get(record.plantRecordKey());
    }

    public static final class Builder {
        private final Map<String, Integer> map = new LinkedHashMap<>();

        public void addRow(ModelProdSalesRecord record, int row0) {
            if (record == null || !record.hasPlantRatio()) {
                return;
            }
            map.putIfAbsent(record.plantRecordKey(), row0);
        }

        public ModelProdSalesPlantMasterIndex build() {
            if (map.isEmpty()) {
                return empty();
            }
            return new ModelProdSalesPlantMasterIndex(Collections.unmodifiableMap(new LinkedHashMap<>(map)));
        }
    }
}
