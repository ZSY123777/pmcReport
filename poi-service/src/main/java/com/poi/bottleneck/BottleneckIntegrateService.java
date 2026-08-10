package com.poi.bottleneck;

import com.poi.bottleneck.integrate.BottleneckIntegrateFormulaEngine;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

/**
 * 瓶颈明细「集成数据（公式版 / 数值版）」服务。
 */
public interface BottleneckIntegrateService {

    String FILE_CATEGORY = "bottleneck_integrate_formula";
    String FILE_CATEGORY_VALUE = "bottleneck_integrate_value";

    /**
     * 上传工作簿 → 执行公式版集成 → 将结果工作簿存入 excel_files。
     */
    Map<String, Object> integrateFormulaAndSave(MultipartFile file) throws Exception;

    /**
     * 已读入内存的工作簿 → 公式版集成 → 存入 excel_files（供异步 HTTP 线程调用）。
     */
    Map<String, Object> integrateFormulaAndSave(byte[] input, String origFileName) throws Exception;

    /**
     * 上传工作簿 → 执行数值版集成 → 将结果工作簿存入 excel_files。
     */
    Map<String, Object> integrateValueAndSave(MultipartFile file) throws Exception;

    /**
     * 已读入内存的工作簿 → 数值版集成 → 存入 excel_files（供异步 HTTP 线程调用）。
     */
    Map<String, Object> integrateValueAndSave(byte[] input, String origFileName) throws Exception;

    /**
     * 删除 excel_files 中公式版 + 数值版全部历史记录，并清空集成诊断日志文件。
     *
     * @return deleted_formula、deleted_value、deleted_total 等统计
     */
    Map<String, Object> clearIntegrateHistory() throws Exception;
}
