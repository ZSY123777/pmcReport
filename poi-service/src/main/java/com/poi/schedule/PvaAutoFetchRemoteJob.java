package com.poi.schedule;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * PVA 自动抓取远程触发：定时任务页「立马执行」/ 动态调度时，
 * 通过内部令牌调用 pva-service /internal/auto-fetch/run（抓取实际跑在 pva-service）。
 */
@Component
public class PvaAutoFetchRemoteJob {

    private static final Logger log = LoggerFactory.getLogger(PvaAutoFetchRemoteJob.class);
    private static final String INTERNAL_HEADER = "X-Pva-Internal";

    private final AtomicBoolean running = new AtomicBoolean(false);

    @Value("${pva.base-url:${PVA_BASE_URL:http://127.0.0.1:8082/pva-api}}")
    private String pvaBaseUrl;

    @Value("${pva.internal-token:${PVA_INTERNAL_TOKEN:rd-consume-sync}}")
    private String internalToken;

    /** 物料主数据：每周一 07:00 由动态调度触发，也可在定时任务页「立马执行」。 */
    public void runMaterialMasterOnce() {
        runSource("material-master");
    }

    /** SAP 库存数据（ZPPR041）：每天 07:15 由动态调度触发，全表替换。 */
    public void runSapInventoryOnce() {
        runSource("sap-inventory");
    }

    /** 库位归属：每周一从飞书表格同步（跑在 pva-service /internal/location-owner/sync）。 */
    public void syncLocationOwnerOnce() {        String base = pvaBaseUrl == null ? "" : pvaBaseUrl.trim().replaceAll("/+$", "");
        if (base.isEmpty()) {
            throw new IllegalStateException("未配置 pva.base-url");
        }
        if (!running.compareAndSet(false, true)) {
            log.warn("库位归属远程触发：上一轮仍在执行，本轮跳过");
            return;
        }
        try {
            HttpURLConnection conn = (HttpURLConnection) new URL(
                    base + "/internal/location-owner/sync").openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(10 * 60 * 1000);
            conn.setDoOutput(true);
            conn.setRequestProperty(INTERNAL_HEADER, internalToken == null ? "" : internalToken.trim());
            int code = conn.getResponseCode();
            String body = readLimited(code >= 400 ? conn.getErrorStream() : conn.getInputStream());
            if (code != 200) {
                throw new IllegalStateException("pva-service 返回 HTTP " + code + " " + body);
            }
            log.info("库位归属远程触发完成 body={}", body);
        } catch (Exception e) {
            log.error("库位归属远程触发失败: {}", e.getMessage());
            throw new IllegalStateException("远程触发库位归属同步失败: " + e.getMessage(), e);
        } finally {
            running.set(false);
        }
    }

    public void runSource(String sourceKey) {
        if (!running.compareAndSet(false, true)) {
            log.warn("PVA 自动抓取远程触发：上一轮仍在执行，本轮跳过");
            return;
        }
        try {
            String base = pvaBaseUrl == null ? "" : pvaBaseUrl.trim().replaceAll("/+$", "");
            if (base.isEmpty()) {
                throw new IllegalStateException("未配置 pva.base-url");
            }
            String url = base + "/internal/auto-fetch/run?sourceKey="
                    + URLEncoder.encode(sourceKey, StandardCharsets.UTF_8.name());
            HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(5000);
            // 大表解析+入库可能要几分钟
            conn.setReadTimeout(30 * 60 * 1000);
            conn.setDoOutput(true);
            conn.setRequestProperty(INTERNAL_HEADER, internalToken == null ? "" : internalToken.trim());
            int code = conn.getResponseCode();
            String body = readLimited(code >= 400 ? conn.getErrorStream() : conn.getInputStream());
            if (code != 200) {
                throw new IllegalStateException("pva-service 返回 HTTP " + code + " " + body);
            }
            log.info("PVA 自动抓取远程触发完成 source={} body={}", sourceKey, body);
        } catch (Exception e) {
            log.error("PVA 自动抓取远程触发失败 source={}: {}", sourceKey, e.getMessage());
            throw new IllegalStateException("远程触发 pva 抓取失败: " + e.getMessage(), e);
        } finally {
            running.set(false);
        }
    }

    private static String readLimited(InputStream in) {
        if (in == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null && sb.length() < 2000) {
                sb.append(line).append('\n');
            }
        } catch (Exception ignored) {
            // 读响应体失败不影响状态码判断
        }
        return sb.toString().trim();
    }
}
