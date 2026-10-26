package com.pva.proddemand;

import com.pva.excel.PvaExcelBytes;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 内置「2026投产需求计划」模版字节来源（导出/回填只认这一份）。
 *
 * <p>模版约 12MB，<b>不适合</b>把整份 xlsx 手写进 .java（Base64 会更大、IDE/Git 难维护）。
 * 常规做法：二进制放在 {@code src/main/resources/excel/}，由本类统一读取并解成明文 PK zip。
 *
 * <p>若必须「只有 Java、不要独立 xlsx 文件」，可在打包前运行
 * {@code scripts/generate-pp-template-embedded-java.py} 生成 {@code PpBundledTemplateEmbedded.java}
 *（byte[] 分片），本类会优先加载该类；未生成时仍读 classpath xlsx。
 */
public final class PpBundledTemplateResource {

    /** 与 resources 目录一致，路径写死在 Java 里。 */
    public static final String CLASSPATH_XLSX = "/excel/PP_ProdDemandPlan_template.xlsx";

    private PpBundledTemplateResource() {
    }

    /**
     * 读入明文 xlsx 字节（PK 头）。Windows DLP 包装会先经 {@link PvaExcelBytes} 解密。
     */
    public static byte[] loadPlainBytes() throws IOException {
        byte[] embedded = tryEmbeddedBytes();
        if (embedded != null && PvaExcelBytes.hasZipMagic(embedded)) {
            return embedded;
        }
        Path tmp = Files.createTempFile("pp-template-src-", ".xlsx");
        try {
            try (InputStream in = openClasspathStream()) {
                if (in == null) {
                    throw new IllegalStateException("缺少内置模版 classpath:" + CLASSPATH_XLSX
                            + "（或运行 generate-pp-template-embedded-java.py 生成 Embedded 类）");
                }
                Files.copy(in, tmp, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            byte[] plain = PvaExcelBytes.loadExcelBytes(tmp);
            if (!PvaExcelBytes.hasZipMagic(plain)) {
                throw new IllegalStateException("内置模版非 xlsx zip: " + CLASSPATH_XLSX);
            }
            return plain;
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private static InputStream openClasspathStream() {
        InputStream in = PpBundledTemplateResource.class.getResourceAsStream(CLASSPATH_XLSX);
        if (in != null) {
            return in;
        }
        return PpBundledTemplateResource.class.getClassLoader().getResourceAsStream(
                CLASSPATH_XLSX.startsWith("/") ? CLASSPATH_XLSX.substring(1) : CLASSPATH_XLSX);
    }

    /** 可选：由构建脚本生成的 Embedded 类，未生成则返回 null。 */
    private static byte[] tryEmbeddedBytes() {
        try {
            Class<?> cl = Class.forName("com.pva.proddemand.PpBundledTemplateEmbedded");
            java.lang.reflect.Method m = cl.getMethod("templateBytes");
            Object raw = m.invoke(null);
            if (raw instanceof byte[]) {
                return (byte[]) raw;
            }
        } catch (ReflectiveOperationException ignored) {
            // 未生成 Embedded 类时走 classpath xlsx
        }
        return null;
    }
}
