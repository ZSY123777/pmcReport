package com.pva.controller;

import com.pva.common.Result;
import com.pva.excel.PvaExcelBytes;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * 运维：上传明文投产导出模版到 data/pp-bundled（Linux 上 jar 内模版常为 DLP 密文时用）。
 */
@RestController
@RequestMapping("/prod-demand-plan")
public class PvaPpTemplateAdminController {

    @PostMapping("/admin/bundled-template")
    public Result<String> uploadBundledTemplate(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "mc", required = false) String mc) throws Exception {
        if (mc == null || !(mc.equalsIgnoreCase("admin") || mc.equalsIgnoreCase("superuser"))) {
            throw new IllegalArgumentException("仅 admin/superuser 可上传内置模版");
        }
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("请上传 xlsx");
        }
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        PvaExcelBytes.requireExcelFileName(name);
        Path dir = Path.of("data", "pp-bundled");
        Files.createDirectories(dir);
        Path dest = dir.resolve("PP_ProdDemandPlan_template.xlsx");
        Path tmp = Files.createTempFile(dir, "upload-", ".xlsx");
        try {
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
            }
            if (!PvaExcelBytes.hasZipMagicOnDisk(tmp)) {
                throw new IllegalArgumentException("上传内容不是明文 xlsx zip（PK 头）");
            }
            Files.move(tmp, dest, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmp);
        }
        return Result.success("已写入 " + dest.toAbsolutePath().normalize(), dest.toString());
    }
}
