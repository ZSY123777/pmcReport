package com.poi.mtrpart;

import com.poi.common.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;

@Slf4j
@RestController
@RequestMapping("/mtr-part")
public class MtrPartQueryController {

    @Autowired
    private MtrPartQueryService mtrPartQueryService;

    /**
     * 物料基础信息聚合查询
     */
    @PostMapping("/query")
    public Result<List<MaterialBasicInfoDTO>> query(@RequestBody MaterialBasicInfoRequest request) {
        try {
            List<String> partNoList = request == null ? null : request.resolvePartNoList();
            return Result.success(mtrPartQueryService.queryByPartNos(partNoList));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("料号查询失败", e);
            return Result.error("料号查询失败: " + e.getMessage());
        }
    }

    /**
     * 下载 Excel 模板（仅料号列）
     */
    @GetMapping("/template")
    public ResponseEntity<byte[]> downloadTemplate() {
        try {
            return mtrPartQueryService.buildTemplateDownload();
        } catch (Exception e) {
            log.error("模板下载失败", e);
            return ResponseEntity.internalServerError().build();
        }
    }

    /**
     * 导入料号 Excel，自动导出查询结果
     */
    @PostMapping("/import-export")
    public ResponseEntity<byte[]> importAndExport(@RequestParam("file") MultipartFile file) {
        try {
            return mtrPartQueryService.importAndExport(file);
        } catch (IllegalArgumentException e) {
            log.warn("料号导入失败: {}", e.getMessage());
            return jsonError(400, e.getMessage());
        } catch (Exception e) {
            log.error("料号导入导出失败", e);
            String msg = e.getMessage() == null ? "处理 Excel 失败" : e.getMessage();
            return jsonError(500, msg);
        }
    }

    private static ResponseEntity<byte[]> jsonError(int status, String message) {
        String safe = message == null ? "操作失败" : message.replace("\\", "\\\\").replace("\"", "\\\"");
        byte[] body = ("{\"code\":" + status + ",\"message\":\"" + safe + "\"}")
                .getBytes(StandardCharsets.UTF_8);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        return ResponseEntity.status(status).headers(headers).body(body);
    }

    /**
     * 导出查询结果 Excel
     */
    @PostMapping("/export")
    public ResponseEntity<byte[]> export(@RequestBody List<MaterialBasicInfoDTO> items) {
        try {
            return mtrPartQueryService.exportResults(items);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().build();
        } catch (Exception e) {
            log.error("料号导出失败", e);
            return ResponseEntity.internalServerError().build();
        }
    }
}
