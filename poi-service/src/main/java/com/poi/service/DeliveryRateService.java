package com.poi.service;

import org.springframework.web.multipart.MultipartFile;

import com.poi.entity.DeliveryRateVersion;

import java.util.List;
import java.util.Map;

public interface DeliveryRateService {

    Map<String, Object> importExcel(String kind, MultipartFile file, String remark, String username);

    Map<String, Object> importExcel(String kind, MultipartFile file, String remark, String username, String uploadFileName);

    List<Map<String, Object>> listVersions(String kind);

    Map<String, Object> getVersion(long id, String kind);

    Map<String, Object> saveGrid(String kind, String remark, String fileName, List<String> headers,
                                 List<List<String>> rows, Map<String, Object> layout, String username);

    void deleteVersion(long id, String kind);

    /** 上传时留下的原文件。线上编辑或旧版本没有原文件时抛错。 */
    DeliveryRateVersion getOriginal(long id, String kind);

    /** 机种对应空模板。其它页面类型抛错。 */
    byte[] templateExcel(String kind);

    /** 机种对应模板，写入当前登录，宏上传时用。 */
    byte[] templateExcel(String kind, String authToken);

    /** 机种对应下载：该版本两列数据，绿色表头，带一键上传宏。 */
    byte[] sapModelDownloadExcel(long id, String kind, String authToken);
}
