package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import org.apache.poi.ss.usermodel.Sheet;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 「良率+生产周期」四键（+ 可选厂区）→ 良率行号。
 */
public final class ModelProdSalesYieldCycleIndex {

    private final Map<String, Integer> rowByLookupKey;

    private ModelProdSalesYieldCycleIndex(Map<String, Integer> rowByLookupKey) {
        this.rowByLookupKey = rowByLookupKey;
    }

    public static ModelProdSalesYieldCycleIndex empty() {
        return new ModelProdSalesYieldCycleIndex(Collections.emptyMap());
    }

    public boolean isEmpty() {
        return rowByLookupKey.isEmpty();
    }

    public Integer rowFor(ModelProdSalesRecord record) {
        if (record == null) {
            return null;
        }
        if (record.hasPlantRatio()) {
            Integer plantRow = rowByLookupKey.get(lookupKey(record, record.getRatio()));
            if (plantRow != null) {
                return plantRow;
            }
        }
        return rowByLookupKey.get(lookupKey(record, null));
    }

    static String lookupKey(ModelProdSalesRecord record, String plant) {
        String base = record.getMajorModel() + "\u0001" + record.getModelDpMrp() + "\u0001"
                + record.getCustomer() + "\u0001" + record.getConfig();
        if (plant != null && !plant.isEmpty()) {
            return base + "\u0001" + plant;
        }
        return base;
    }

    public static ModelProdSalesYieldCycleIndex build(Sheet sheet, ModelProdSalesYieldCycleLayout layout) {
        if (sheet == null || layout == null) {
            return empty();
        }
        Map<String, Integer> map = new LinkedHashMap<>();
        int majorCol = layout.keyCol(ModelProdSalesSheetLayout.KEY_MAJOR_MODEL);
        int modelCol = layout.keyCol(ModelProdSalesSheetLayout.KEY_MODEL_DP_MRP);
        int customerCol = layout.keyCol(ModelProdSalesSheetLayout.KEY_CUSTOMER);
        int configCol = layout.keyCol(ModelProdSalesSheetLayout.KEY_CONFIG);
        int itemCol = layout.itemCol();
        Integer plantCol = layout.plantCol();

        int last = layout.resolveLastDataRow0(sheet);
        for (int r = layout.getDataStartRow0(); r <= last; r++) {
            if (!isYieldRow(sheet, r, itemCol)) {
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
                    plant == null || plant.isEmpty() ? null : plant);
            map.putIfAbsent(keyWithPlant, r);
            map.putIfAbsent(lookupKey(pseudo, null), r);
        }
        if (map.isEmpty()) {
            return empty();
        }
        return new ModelProdSalesYieldCycleIndex(Collections.unmodifiableMap(map));
    }

    private static boolean isYieldRow(Sheet sheet, int row0, int itemCol) {
        String item = ModelProdSalesCellReader.read(sheet, row0, itemCol);
        return ModelProdSalesKeyNormalizer.equals(ModelProdSalesConstants.YIELD_ITEM_LABEL, item);
    }
}
