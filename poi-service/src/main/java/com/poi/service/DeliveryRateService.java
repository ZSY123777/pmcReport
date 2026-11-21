package com.poi.service;

import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

public interface DeliveryRateService {

    Map<String, Object> importExcel(String kind, MultipartFile file, String remark, String username);

    List<Map<String, Object>> listVersions(String kind);

    Map<String, Object> getVersion(long id, String kind);

    Map<String, Object> saveGrid(String kind, String remark, String fileName, List<String> headers,
                                 List<List<String>> rows, Map<String, Object> layout, String username);

    void deleteVersion(long id, String kind);
}
