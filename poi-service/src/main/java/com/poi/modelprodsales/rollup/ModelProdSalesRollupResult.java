package com.poi.modelprodsales.rollup;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 产销表叠加结果。 */
public final class ModelProdSalesRollupResult {
    private final byte[] bytes;
    private final List<String> warnings;
    private final List<String> sheetNames;
    private final Map<String, Integer> setCounts;

    public ModelProdSalesRollupResult(byte[] bytes, List<String> warnings,
                                      List<String> sheetNames, Map<String, Integer> setCounts) {
        this.bytes = bytes;
        this.warnings = Collections.unmodifiableList(new ArrayList<String>(warnings));
        this.sheetNames = Collections.unmodifiableList(new ArrayList<String>(sheetNames));
        this.setCounts = Collections.unmodifiableMap(new LinkedHashMap<String, Integer>(setCounts));
    }

    public byte[] getBytes() {
        return bytes;
    }

    public List<String> getWarnings() {
        return warnings;
    }

    public List<String> getSheetNames() {
        return sheetNames;
    }

    /** 项目汇总按 14 行、产销表按 8 行折算的完整套数。 */
    public Map<String, Integer> getSetCounts() {
        return setCounts;
    }
}
