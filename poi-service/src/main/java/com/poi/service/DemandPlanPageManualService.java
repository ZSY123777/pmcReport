package com.poi.service;

import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

/**
 * 需求计划「页面说明书」首图与 pptx 持久化（磁盘目录，再次上传覆盖）
 */
public interface DemandPlanPageManualService {

    Map<String, Object> getMeta() throws Exception;

    Map<String, Object> saveCover(MultipartFile file) throws Exception;

    Map<String, Object> savePptx(MultipartFile file) throws Exception;

    boolean hasCover() throws Exception;

    boolean hasPptx() throws Exception;

    byte[] readCoverBytes() throws Exception;

    String getCoverContentType() throws Exception;

    byte[] readPptxBytes() throws Exception;

    String getPptxFileName() throws Exception;
}
