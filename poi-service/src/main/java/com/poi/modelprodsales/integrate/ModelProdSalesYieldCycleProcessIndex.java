package com.poi.modelprodsales.integrate;

import org.apache.poi.ss.usermodel.Sheet;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 「良率+生产周期」四键（+ 可选厂区）+ 制程 → 行号（光学/Module 等）。
 */
public final class ModelProdSalesYieldCycleProcessIndex {

    private final Map<String, Integer> rowByLookupKey;

    private ModelProdSalesYieldCycleProcessIndex(Map<String, Integer> rowByLookupKey) {
        this.rowByLookupKey = rowByLookupKey;
    }

    public static ModelProdSalesYieldCycleProcessIndex empty() {
        return new ModelProdSalesYieldCycleProcessIndex(Collections.emptyMap());
    }

    public boolean isEmpty() {
        return rowByLookupKey.isEmpty();
    }

    public int entryCount() {
        return rowByLookupKey.size();
    }

    public Integer rowFor(ModelProdSalesRecord record, String process) {
        if (record == null || process == null || process.isEmpty()) {
            return null;
        }
        if (record.hasPlantRatio()) {
            Integer plantRow = rowByLookupKey.get(lookupKey(record, record.getRatio(), process));
            if (plantRow != null) {
                return plantRow;
            }
        }
        return rowByLookupKey.get(lookupKey(record, null, process));
    }

    static String lookupKey(ModelProdSalesRecord record, String plant, String process) {
        String base = ModelProdSalesYieldCycleIndex.lookupKey(record, plant);
        return base + "\u0001" + ModelProdSalesKeyNormalizer.norm(process);
    }

    public static ModelProdSalesYieldCycleProcessIndex build(Sheet sheet,
                                                             ModelProdSalesYieldCycleLayout layout) {
        if (sheet == null || layout == null || layout.processCol() == null) {
            return empty();
        }
        Map<String, Integer> map = new LinkedHashMap<>();
        int majorCol = layout.keyCol(ModelProdSalesSheetLayout.KEY_MAJOR_MODEL);
        int modelCol = layout.keyCol(ModelProdSalesSheetLayout.KEY_MODEL_DP_MRP);
        int customerCol = layout.keyCol(ModelProdSalesSheetLayout.KEY_CUSTOMER);
        int configCol = layout.keyCol(ModelProdSalesSheetLayout.KEY_CONFIG);
        int processCol = layout.processCol();
        Integer plantCol = layout.plantCol();

        int last = layout.resolveLastDataRow0(sheet);
        for (int r = layout.getDataStartRow0(); r <= last; r++) {
            String process = ModelProdSalesProcessNames.canonical(
                    ModelProdSalesCellReader.read(sheet, r, processCol));
            if (process.isEmpty()) {
                continue;
            }
            String major = ModelProdSalesKeyNormalizer.norm(
                    ModelProdSalesCellReader.read(sheet, r, majorCol));
            String model = ModelProdSalesKeyNormalizer.norm(
                    ModelProdSalesCellReader.read(sheet, r, modelCol));
            String customer = ModelProdSalesKeyNormalizer.norm(
                    ModelProdSalesCellReader.read(sheet, r, customerCol));
            String config = ModelProdSalesKeyNormalizer.norm(
                    ModelProdSalesCellReader.read(sheet, r, configCol));
            if (major.isEmpty() && model.isEmpty() && customer.isEmpty() && config.isEmpty()) {
                continue;
            }
            ModelProdSalesRecord pseudo = new ModelProdSalesRecord(major, model, customer, config);
            String plant = plantCol == null ? null
                    : ModelProdSalesKeyNormalizer.norm(ModelProdSalesCellReader.read(sheet, r, plantCol));
            String keyWithPlant = lookupKey(pseudo,
                    plant == null || plant.isEmpty() ? null : plant, process);
            map.putIfAbsent(keyWithPlant, r);
            map.putIfAbsent(lookupKey(pseudo, null, process), r);
        }
        if (map.isEmpty()) {
            return empty();
        }
        return new ModelProdSalesYieldCycleProcessIndex(Collections.unmodifiableMap(map));
    }
}
