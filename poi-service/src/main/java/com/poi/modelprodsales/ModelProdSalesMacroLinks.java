package com.poi.modelprodsales;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * 产销宏要连回的接口根。本机配置指向本机，正式配置指向正式地址。
 * 下载工作簿时写进名称 MpsApiBase，宏优先读这个名称。
 */
@Component
public class ModelProdSalesMacroLinks {

    public static final String LOCAL_BASE = "http://127.0.0.1:8081/poi-api";

    private static volatile String configured = LOCAL_BASE;
    private static volatile byte[] preparedSource;
    private static volatile String preparedRev;
    private static final Object PREPARED = new Object();

    public ModelProdSalesMacroLinks(
            @Value("${model-prod-sales.macro-api-base:http://127.0.0.1:8081/poi-api}") String base) {
        configured = normalize(base);
        currentMacroSource();
    }

    public static String currentBase() {
        String value = configured;
        if (value == null || value.isBlank()) {
            return LOCAL_BASE;
        }
        return value;
    }

    /** 本机接口根才开放改年度。正式环境的宏列表不出现「一键改年度」。 */
    public static boolean localEnv() {
        return LOCAL_BASE.equals(currentBase());
    }

    /**
     * 部署启动后读一次源码并算好版本号。之后查询只返回这份，不再读文件、不再重算。
     */
    public static byte[] currentMacroSource() {
        byte[] hit = preparedSource;
        if (hit != null) {
            return hit;
        }
        synchronized (PREPARED) {
            if (preparedSource == null) {
                byte[] loaded = sourceFor(currentBase());
                if (loaded != null) {
                    preparedSource = loaded;
                    preparedRev = revisionOf(loaded);
                }
            }
            return preparedSource;
        }
    }

    public static String currentRevision() {
        if (preparedRev == null) {
            currentMacroSource();
        }
        return preparedRev == null ? "" : preparedRev;
    }

    /** 按下载时所在环境替换接口根后的宏源码。版本号用这份字节计算。 */
    public static byte[] sourceFor(String apiBase) {
        InputStream in = ModelProdSalesMacroLinks.class.getResourceAsStream("/modelprodsales/MpsRefresh.bas");
        if (in == null) {
            return null;
        }
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) >= 0) {
                bos.write(buf, 0, n);
            }
            String source = new String(bos.toByteArray(), StandardCharsets.UTF_8);
            String base = normalize(apiBase);
            if (!LOCAL_BASE.equals(base)) {
                source = source.replace(LOCAL_BASE, base);
                source = source.replace(
                        "Public Sub 一键改年度()",
                        "Public Sub 一键改年度(Optional ByVal 占位 As Byte)");
            }
            return source.getBytes(StandardCharsets.UTF_8);
        } catch (java.io.IOException ex) {
            return null;
        } finally {
            try {
                in.close();
            } catch (java.io.IOException ignored) {
                // 读完即关
            }
        }
    }

    /** 源码字节的 SHA-256，十六进制小写。宏用它判断要不要重新下载。 */
    public static String revisionOf(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return "";
        }
        try {
            byte[] dig = MessageDigest.getInstance("SHA-256").digest(bytes);
            StringBuilder sb = new StringBuilder(dig.length * 2);
            for (byte b : dig) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException ex) {
            return "";
        }
    }

    static String normalize(String base) {
        if (base == null) {
            return LOCAL_BASE;
        }
        String text = base.trim();
        while (text.endsWith("/")) {
            text = text.substring(0, text.length() - 1);
        }
        if (text.isEmpty() || !(text.startsWith("http://") || text.startsWith("https://"))) {
            return LOCAL_BASE;
        }
        return text;
    }
}
