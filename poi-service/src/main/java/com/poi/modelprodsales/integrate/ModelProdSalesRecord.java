package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 数据集中的一套数据。投产厂区模式下为四键 + 比例（厂区号）；并集回退模式仅四键。
 * 产销汇总驱动时附带固定列表头取值（图3 项目信息列）。
 */
public final class ModelProdSalesRecord {

    private final String majorModel;
    private final String modelDpMrp;
    private final String customer;
    private final String config;
    /** 投产厂区「比例」列：厂区号如 1000；总需求行不进入数据集 */
    private final String ratio;
    /** 首次出现在「销售预测」Sheet 时的源行（0-based） */
    private final Integer salesForecastSourceRow0;
    /** 首次出现在「投产厂区」Sheet 时的源行（0-based） */
    private final Integer plantMasterSourceRow0;
    /** 制程周期（周），来自投产厂区可选列 */
    private final Integer processCycleWeeks;
    /** 同一四键在多个厂区有比例时为跨厂别 */
    private final boolean crossPlant;
    /** 产销汇总固定列（不含业务分类）；可空 */
    private final Map<String, String> fixedFields;
    /**
     * 销售预测业务分类括号内解析出的目标厂别（见 {@link ModelProdSalesConstants#SALES_FORECAST_PLANT_IDS}）；
     * 厂别 Sheet 销售预测仅落在 ratio 与此相等的套。
     */
    private final String salesPlantId;

    public ModelProdSalesRecord(String majorModel, String modelDpMrp, String customer, String config) {
        this(majorModel, modelDpMrp, customer, config, null, null, null, null, false, null, null);
    }

    public ModelProdSalesRecord(String majorModel, String modelDpMrp, String customer, String config,
                                Integer salesForecastSourceRow0) {
        this(majorModel, modelDpMrp, customer, config, null, salesForecastSourceRow0, null, null, false, null, null);
    }

    public ModelProdSalesRecord(String majorModel, String modelDpMrp, String customer, String config,
                                String ratio, Integer salesForecastSourceRow0,
                                Integer plantMasterSourceRow0) {
        this(majorModel, modelDpMrp, customer, config, ratio, salesForecastSourceRow0,
                plantMasterSourceRow0, null, false, null, null);
    }

    public ModelProdSalesRecord(String majorModel, String modelDpMrp, String customer, String config,
                                String ratio, Integer salesForecastSourceRow0,
                                Integer plantMasterSourceRow0, Integer processCycleWeeks,
                                boolean crossPlant) {
        this(majorModel, modelDpMrp, customer, config, ratio, salesForecastSourceRow0,
                plantMasterSourceRow0, processCycleWeeks, crossPlant, null, null);
    }

    public ModelProdSalesRecord(String majorModel, String modelDpMrp, String customer, String config,
                                String ratio, Integer salesForecastSourceRow0,
                                Integer plantMasterSourceRow0, Integer processCycleWeeks,
                                boolean crossPlant, Map<String, String> fixedFields) {
        this(majorModel, modelDpMrp, customer, config, ratio, salesForecastSourceRow0,
                plantMasterSourceRow0, processCycleWeeks, crossPlant, fixedFields, null);
    }

    public ModelProdSalesRecord(String majorModel, String modelDpMrp, String customer, String config,
                                String ratio, Integer salesForecastSourceRow0,
                                Integer plantMasterSourceRow0, Integer processCycleWeeks,
                                boolean crossPlant, Map<String, String> fixedFields,
                                String salesPlantId) {
        this.majorModel = ModelProdSalesKeyNormalizer.norm(majorModel);
        this.modelDpMrp = ModelProdSalesKeyNormalizer.norm(modelDpMrp);
        this.customer = ModelProdSalesKeyNormalizer.norm(customer);
        this.config = ModelProdSalesKeyNormalizer.norm(config);
        this.ratio = ModelProdSalesKeyNormalizer.norm(ratio);
        this.salesForecastSourceRow0 = salesForecastSourceRow0;
        this.plantMasterSourceRow0 = plantMasterSourceRow0;
        this.processCycleWeeks = processCycleWeeks;
        this.crossPlant = crossPlant;
        if (fixedFields == null || fixedFields.isEmpty()) {
            this.fixedFields = Collections.emptyMap();
        } else {
            this.fixedFields = Collections.unmodifiableMap(new LinkedHashMap<String, String>(fixedFields));
        }
        this.salesPlantId = ModelProdSalesKeyNormalizer.norm(salesPlantId);
    }

    public String getMajorModel() {
        return majorModel;
    }

    public String getModelDpMrp() {
        return modelDpMrp;
    }

    public String getCustomer() {
        return customer;
    }

    public String getConfig() {
        return config;
    }

    public String getRatio() {
        return ratio;
    }

    public Integer getSalesForecastSourceRow0() {
        return salesForecastSourceRow0;
    }

    public Integer getPlantMasterSourceRow0() {
        return plantMasterSourceRow0;
    }

    public Integer getProcessCycleWeeks() {
        return processCycleWeeks;
    }

    public boolean isCrossPlant() {
        return crossPlant;
    }

    public Map<String, String> getFixedFields() {
        return fixedFields;
    }

    public boolean hasFixedFields() {
        return fixedFields != null && !fixedFields.isEmpty();
    }

    /** 模块投入/产出制程偏移：取 |周期| 往前取源（正负同义）；跨厂别额外周暂不加 */
    public int effectiveProcessCycleWeeks() {
        int base = processCycleWeeks != null ? processCycleWeeks : 0;
        return ModelProdSalesLayout.moduleSourceWeekShift(base)
                + (crossPlant ? ModelProdSalesLayout.CROSS_PLANT_EXTRA_WEEKS : 0);
    }

    public boolean hasAnyKey() {
        return !majorModel.isEmpty() || !modelDpMrp.isEmpty() || !customer.isEmpty() || !config.isEmpty();
    }

    public boolean isComplete() {
        return !majorModel.isEmpty() && !modelDpMrp.isEmpty() && !customer.isEmpty() && !config.isEmpty();
    }

    /**
     * 身份键：有固定列时用全部主数据列作唯一键；否则回退旧四键。
     */
    public String unionKey() {
        if (hasFixedFields()) {
            String pk = productUniqueKey();
            if (!ModelProdSalesProductKey.isBlank(pk)) {
                return pk;
            }
        }
        return majorModel + "\u0001" + modelDpMrp + "\u0001"
                + customer + "\u0001" + config;
    }

    /** 产品唯一键（全部项目信息列） */
    public String productUniqueKey() {
        if (hasFixedFields()) {
            return ModelProdSalesProductKey.of(fixedFields);
        }
        return ModelProdSalesProductKey.ofParts(
                null, customer, null, null, modelDpMrp, null, null, config, null);
    }

    /** 产品唯一键 + 厂别比例（厂别套身份） */
    public String plantRecordKey() {
        return productUniqueKey() + "\u0001" + ratio;
    }

    /**
     * 套实例 ID。有源行时按源行分开，相同项目信息的两套各算各的，公式不把它们 SUM 到一起。
     * 没有源行时才退回产品唯一键。
     */
    public String suiteInstanceId() {
        String pk = productUniqueKey();
        String pkPart = (pk == null || pk.isEmpty()) ? "" : ("pk:" + pk);
        if (salesForecastSourceRow0 != null) {
            return pkPart.isEmpty()
                    ? ("sf:" + salesForecastSourceRow0)
                    : ("sf:" + salesForecastSourceRow0 + "\u0001" + pkPart);
        }
        if (plantMasterSourceRow0 != null) {
            return pkPart.isEmpty()
                    ? ("pm:" + plantMasterSourceRow0)
                    : ("pm:" + plantMasterSourceRow0 + "\u0001" + pkPart);
        }
        return pkPart.isEmpty() ? "pk:" : pkPart;
    }

    public boolean hasPlantRatio() {
        return ratio != null && !ratio.isEmpty();
    }

    public String getSalesPlantId() {
        return salesPlantId;
    }

    public boolean hasSalesPlantId() {
        return salesPlantId != null && !salesPlantId.isEmpty();
    }

    /**
     * 厂别销售预测：仅当业务分类解析出的目标厂别与本厂 ratio 一致时落值。
     */
    public boolean salesPlantMatchesRatio() {
        if (!hasPlantRatio()) {
            return true;
        }
        return hasSalesPlantId() && salesPlantId.equals(ratio);
    }

    /**
     * 最终「产销」合并表中，「量产PC」列可能是 1000-SZ / 5000-TL 等文本。
     * 销售预测、瓶颈物料仅在该列模糊命中当前厂别号时才应带值。
     * <p>列空：单厂仍落值；跨厂须标明厂区，避免各厂重复计入全量销售。</p>
     */
    public boolean plantDpFuzzyMatchesRatio() {
        if (!hasPlantRatio()) {
            return true;
        }
        if (!hasFixedFields()) {
            return false;
        }
        String plantDp = ModelProdSalesConstants.fixedFieldValue(fixedFields, "量产PC");
        if (plantDp == null || plantDp.trim().isEmpty()) {
            return !crossPlant;
        }
        String normPlant = ModelProdSalesKeyNormalizer.norm(plantDp)
                .replace(" ", "")
                .replace("-", "")
                .replace("_", "");
        String normRatio = ModelProdSalesKeyNormalizer.norm(ratio)
                .replace(" ", "")
                .replace("-", "")
                .replace("_", "");
        return !normRatio.isEmpty() && normPlant.contains(normRatio);
    }
}
