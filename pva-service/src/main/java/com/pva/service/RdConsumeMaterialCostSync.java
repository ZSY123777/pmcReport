package com.pva.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pva.config.SecurityHardeningProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

/**
 * 研发物料消耗上传成功后，让月度物耗到价值分析取同一份 Excel 并导入。
 */
@Service
public class RdConsumeMaterialCostSync {

    public static final String INTERNAL_HEADER = "X-Pva-Internal";

    private static final Logger log = LoggerFactory.getLogger(RdConsumeMaterialCostSync.class);
    private static final int CONNECT_TIMEOUT_MS = 5000;
    private static final int READ_TIMEOUT_MS = 600000;

    private final RdConsumeOriginalStore store;
    private final SecurityHardeningProperties securityProperties;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public RdConsumeMaterialCostSync(RdConsumeOriginalStore store,
                                     SecurityHardeningProperties securityProperties) {
        this.store = store;
        this.securityProperties = securityProperties;
    }

    /**
     * 先落盘原文件，再通知物耗来取。失败不回滚价值分析导入。
     */
    public String afterImport(String versionNo, String fileName, Path source) {
        try {
            store.save(versionNo, fileName, source);
        } catch (Exception e) {
            log.warn("保存研发物料消耗原文件失败 version={}: {}", versionNo, e.getMessage());
            return "同步月度物耗失败：原文件未保存（" + e.getMessage() + "）";
        }
        return notifyMaterialCost(versionNo);
    }

    private String notifyMaterialCost(String versionNo) {
        String version = versionNo.trim();
        int year = Integer.parseInt(version.substring(0, 4));
        int month = Integer.parseInt(version.substring(4, 6));
        if (month < 1 || month > 12) {
            return "同步月度物耗失败：版本号月份无效 " + version;
        }
        String base = securityProperties.getAuth().getPoiBaseUrl();
        if (!StringUtils.hasText(base)) {
            return "同步月度物耗失败：未配置 poi-service 地址";
        }
        String url = base.replaceAll("/+$", "")
                + "/materialCost/sync-from-pva?year=" + year + "&month=" + month;
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setDoOutput(true);
            conn.setRequestProperty(INTERNAL_HEADER, token());
            conn.setRequestProperty("Accept", "application/json");
            try (OutputStream out = conn.getOutputStream()) {
                out.write(new byte[0]);
            }
            int status = conn.getResponseCode();
            String body = readBody(status >= 200 && status < 300 ? conn.getInputStream() : conn.getErrorStream());
            if (status < 200 || status >= 300) {
                log.warn("同步月度物耗 HTTP {} version={} body={}", status, version, body);
                return "同步月度物耗失败：物耗服务返回 " + status;
            }
            JsonNode root = objectMapper.readTree(body);
            int code = root.path("code").asInt(-1);
            if (code != 200) {
                String message = root.path("message").asText("未知错误");
                log.warn("同步月度物耗失败 version={} {}", version, message);
                return "同步月度物耗失败：" + message;
            }
            String detail = root.path("data").path("message").asText("");
            if (!StringUtils.hasText(detail)) {
                detail = root.path("message").asText("导入成功");
            }
            log.info("研发物料消耗已同步月度物耗 version={} {}", version, detail);
            return "已同步到月度物耗：" + detail;
        } catch (Exception e) {
            log.warn("同步月度物耗失败 version={}: {}", version, e.getMessage());
            return "同步月度物耗失败：" + e.getMessage();
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private String token() {
        String configured = securityProperties.getInternalToken();
        return StringUtils.hasText(configured) ? configured.trim() : "rd-consume-sync";
    }

    private static String readBody(InputStream in) throws Exception {
        if (in == null) {
            return "";
        }
        try (InputStream input = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = input.read(buf)) >= 0) {
                out.write(buf, 0, n);
                if (out.size() > 65536) {
                    break;
                }
            }
            return out.toString(StandardCharsets.UTF_8);
        }
    }
}
