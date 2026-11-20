package com.pva.bottleneck;

import org.springframework.core.io.ClassPathResource;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/** 从 classpath 读取剪裁后的固定上传模板（保留导出样式）。 */
public final class BnClasspathImportTemplate {

    public static final String BN_IMPORT = "bottleneck/bn-import-template.xlsx";
    public static final String RD_DEMAND_IMPORT = "bottleneck/rd-demand-import-template.xlsx";

    private BnClasspathImportTemplate() {
    }

    public static byte[] load(String classpathLocation) throws IOException {
        ClassPathResource resource = new ClassPathResource(classpathLocation);
        if (!resource.exists()) {
            throw new IllegalStateException("缺少固定上传模板 " + classpathLocation
                    + "，请先导出后运行 scripts/trim-import-template.py");
        }
        try (InputStream in = resource.getInputStream();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) >= 0) {
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        }
    }
}
