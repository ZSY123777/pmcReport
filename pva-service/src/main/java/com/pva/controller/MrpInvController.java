package com.pva.controller;

import com.pva.bottleneck.BnQueryExcelExport;
import com.pva.common.Result;
import com.pva.excel.PvaExcelBytes;
import com.pva.mrp.MrpInvExcelExport;
import com.pva.mrp.MrpInvMergeService;
import com.pva.mrp.MrpInvUploadService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/** MRP 库存查询：三张原始表上传 + 按库存数据模板合并查询。 */
@RestController
@RequestMapping("/mrp/inv")
public class MrpInvController {

    private final MrpInvUploadService upload;
    private final MrpInvMergeService merge;

    public MrpInvController(MrpInvUploadService upload, MrpInvMergeService merge) {
        this.upload = upload;
        this.merge = merge;
    }

    @GetMapping("/status")
    public Result<Map<String, Object>> status() {
        return Result.success(upload.status());
    }

    @GetMapping("/preview")
    public Result<Map<String, Object>> preview(
            @RequestParam("kind") String kind,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "size", defaultValue = "50") int size) {
        return Result.success(upload.preview(kind, page, size));
    }

    @PostMapping("/upload")
    public Result<Map<String, Object>> upload(
            @RequestParam("file") MultipartFile file,
            @RequestParam("kind") String kind,
            @RequestParam(value = "mc", required = false) String operator) {
        try {
            if (file != null) {
                PvaExcelBytes.requireExcelFileName(file.getOriginalFilename());
            }
            String actor = StringUtils.hasText(operator) ? operator.trim() : "";
            return Result.success("已写入", upload.ingest(kind, file, actor));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error("上传失败：" + e.getMessage());
        }
    }

    @GetMapping("/query")
    public Result<Map<String, Object>> query(
            @RequestParam(value = "materialNo", required = false) String materialNo,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "size", defaultValue = "50") int size) {
        return Result.success(merge.query(materialNo, page, size));
    }

    @PostMapping("/export")
    public ResponseEntity<byte[]> export(@RequestBody Map<String, Object> body) throws Exception {
        String materialNo = body == null || body.get("materialNo") == null
                ? "" : String.valueOf(body.get("materialNo"));
        List<Map<String, Object>> rows = merge.listForExport(materialNo);
        byte[] bytes = MrpInvExcelExport.write(rows);
        String filename = URLEncoder.encode(BnQueryExcelExport.datedFileName("RD物料库存"),
                StandardCharsets.UTF_8.name()).replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + filename)
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(bytes);
    }
}
