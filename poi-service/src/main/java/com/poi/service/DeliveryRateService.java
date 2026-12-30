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

    /** 机种维护：只能删除自己上传的版本。 */
    void deleteSapModelVersion(long id, String username);

    /** 上传时留下的原文件。线上编辑或旧版本没有原文件时抛错。 */
    DeliveryRateVersion getOriginal(long id, String kind);

    /** OnlyOffice 打开用的整本。有原文件用原文件，.xls 转成 xlsx；没有原文件用存下的表生成。 */
    byte[] workbookForOnlyOffice(long id, String kind);

    /** 同上，打开时停在指定工作表；空或不存在则按工作簿原来的活动表。 */
    byte[] workbookForOnlyOffice(long id, String kind, String sheetName);

    /** 与 {@link #workbookForOnlyOffice(long, String)} 对应的打开文件名。 */
    String workbookFileNameForOnlyOffice(long id, String kind);

    /** 当前版本可见工作表名，以及工作簿自己的活动表。 */
    Map<String, Object> sheetInfoForOnlyOffice(long id, String kind);

    /** OnlyOffice 保存后另存为新版本，并留下这份工作簿。 */
    Map<String, Object> saveWorkbook(String kind, String remark, String fileName, byte[] bytes, String username);

    /** 机种对应空模板。其它页面类型抛错。 */
    byte[] templateExcel(String kind);

    /** 机种对应模板，写入当前登录，宏上传时用。 */
    byte[] templateExcel(String kind, String authToken);

    /** 机种维护下载：该版本四列数据，绿色表头，带一键上传宏，不带按钮。 */
    byte[] sapModelDownloadExcel(long id, String kind, String authToken);

    /** 机种维护当前表：各 MC 个人最新四列版本汇总。scope=personal 只留登录人，其它值全查。 */
    Map<String, Object> sapModelCurrent(String username, String scope);

    /** 机种维护当前表下载。 */
    byte[] sapModelCurrentExcel(String username, String scope, String authToken);
}
