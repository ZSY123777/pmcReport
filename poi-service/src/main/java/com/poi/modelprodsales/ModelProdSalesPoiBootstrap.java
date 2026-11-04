package com.poi.modelprodsales;

import lombok.extern.slf4j.Slf4j;
import org.apache.poi.openxml4j.util.ZipSecureFile;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import java.io.ByteArrayInputStream;
import java.io.IOException;

/**
 * POI 读取 xlsx 时的 Zip 安全阈值（部分 Excel 的 styles.xml 压缩比会触发 Zip bomb 误报）。
 */
@Slf4j
@Component
public class ModelProdSalesPoiBootstrap {

    /** 默认 0.01；部分合法文件 ratio≈0.01 会被拒，调低到 0.001 */
    private static final double MIN_INFLATE_RATIO = 0.001;

    @PostConstruct
    public void initZipSecurity() {
        ZipSecureFile.setMinInflateRatio(MIN_INFLATE_RATIO);
        log.info("[机种产销] POI Zip 安全阈值已设置 MinInflateRatio={}", MIN_INFLATE_RATIO);
    }

    public static Workbook openWorkbook(byte[] bytes, String label) throws IOException {
        assertReadableExcelBytes(bytes, label);
        ZipSecureFile.setMinInflateRatio(MIN_INFLATE_RATIO);
        log.info("[机种产销] 开始读取 Excel：{}，大小={}", label, ModelProdSalesExcelUtils.formatBytes(bytes.length));
        long t0 = System.currentTimeMillis();
        try {
            Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(bytes));
            log.info("[机种产销] Excel 读取完成：{}，Sheet 数={}，耗时 {} ms",
                    label, wb.getNumberOfSheets(), System.currentTimeMillis() - t0);
            return wb;
        } catch (IOException e) {
            String msg = e.getMessage() == null ? "" : e.getMessage();
            if (msg.contains("UNKNOWN") || msg.toLowerCase().contains("unsupported file type")) {
                throw new IOException(dlpOrUnknownHint(label), e);
            }
            throw e;
        }
    }

    /**
     * 上传/读取前校验：拒绝 DLP/SafeNet 密文或非 Excel 魔数，避免 POI 报 UNKNOWN。
     */
    public static void assertReadableExcelBytes(byte[] bytes, String label) {
        if (bytes == null || bytes.length < 8) {
            throw new IllegalArgumentException((label == null ? "文件" : label) + "内容为空或过小，不是有效 Excel");
        }
        // xlsx/xlsm = ZIP(PK…)；xls = OLE(D0 CF 11 E0)
        boolean zip = bytes[0] == 'P' && bytes[1] == 'K';
        boolean ole = (bytes[0] & 0xFF) == 0xD0 && (bytes[1] & 0xFF) == 0xCF
                && (bytes[2] & 0xFF) == 0x11 && (bytes[3] & 0xFF) == 0xE0;
        if (zip || ole) {
            return;
        }
        if (containsAscii(bytes, "E-SafeNet") || containsAscii(bytes, "SafeNet") || containsAscii(bytes, "LOCK")) {
            throw new IllegalArgumentException(dlpOrUnknownHint(label));
        }
        throw new IllegalArgumentException(dlpOrUnknownHint(label));
    }

    private static String dlpOrUnknownHint(String label) {
        String who = (label == null || label.isBlank()) ? "Excel" : label;
        return who + "不是可解析的明文 Excel（疑似公司 DLP/SafeNet 加密密文）。"
                + "请用 Excel 打开后另存为未加密的 .xlsx，或先解密再上传。";
    }

    private static boolean containsAscii(byte[] bytes, String token) {
        if (token == null || token.isEmpty() || bytes == null || bytes.length < token.length()) {
            return false;
        }
        byte[] needle = token.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        int limit = Math.min(bytes.length, 256) - needle.length;
        outer:
        for (int i = 0; i <= limit; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (bytes[i + j] != needle[j]) {
                    continue outer;
                }
            }
            return true;
        }
        return false;
    }
}
