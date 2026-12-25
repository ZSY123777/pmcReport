package com.pva.dataclean;

import org.springframework.util.StringUtils;

import java.util.Locale;

/**
 * 数据清洗里「RD 物料总需求 / RD总需求」整包 Excel 的识别。
 *
 * <p>光学投产汇总变更（{@link DataCleanMpDemandDiffService}）、大替代组与 RD需求汇总后台同步
 * （{@link DataCleanRdPostCleanService}）都只处理此类文件名。</p>
 */
public final class DataCleanRdDemandWorkbook {

    private DataCleanRdDemandWorkbook() {
    }

    /**
     * 例：{@code RD物料总需求--2026.xlsx}、{@code RD总需求-某版.xlsm}。
     */
    public static boolean isRdDemandFileName(String name) {
        if (!StringUtils.hasText(name)) {
            return false;
        }
        String n = name.toLowerCase(Locale.ROOT);
        return n.contains("rd") && (n.contains("物料") || n.contains("需求") || n.contains("总需求"));
    }
}