package com.poi.modelprodsales;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 机种产销集成结果
 */
@Data
public class ModelProdSalesIntegrateResult {

    private byte[] workbookBytes;
    private String summary;
    private List<String> skipLog = new ArrayList<>();
    /** 生成提醒（如瓶颈投产-物料超投产计划-DP，已标红，不中断） */
    private List<String> warnings = new ArrayList<>();
    /** 集成过程详细日志（供前端展示） */
    private List<String> integrateLog = new ArrayList<>();
    /** 集成统计数字 */
    private java.util.Map<String, Object> integrateStats = new java.util.LinkedHashMap<>();
    private List<String> sourceSheetNames = new ArrayList<>();
    private List<String> outputSheetNames = new ArrayList<>();

    public int getSourceSheetCount() {
        return sourceSheetNames == null ? 0 : sourceSheetNames.size();
    }
}
