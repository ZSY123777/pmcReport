package com.poi.webfetch;

import com.poi.config.SecurityHardeningProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URL;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class WebFetchService {

    private static final int CONNECT_TIMEOUT_MS = 15_000;
    private static final int READ_TIMEOUT_MS = 180_000;
    /** 工单 GetWoStatisticData 实测可达十余 MB，过小会截断导致前端误报「空内容」 */
    private static final int MAX_BODY_BYTES = 48 * 1024 * 1024;
    private static final String DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";
    private static final Pattern CHARSET_PATTERN =
            Pattern.compile("charset=\\s*([^;\\s]+)", Pattern.CASE_INSENSITIVE);
    private static final List<String> DEFAULT_ALLOWED_HOSTS = Arrays.asList(
            "rdcs.innolight.com",
            "portal.innolight.com",
            "innolight.com"
    );

    @Autowired
    private SecurityHardeningProperties securityProperties;

    public WebFetchResult fetch(WebFetchRequest request) {
        WebFetchResult result = new WebFetchResult();
        long start = System.currentTimeMillis();

        if (request == null || !StringUtils.hasText(request.getUrl())) {
            result.setSuccess(false);
            result.setErrorMessage("请填写目标网址");
            result.setElapsedMs(System.currentTimeMillis() - start);
            return result;
        }

        String method = normalizeMethod(request.getMethod());
        String requestUrl = request.getUrl().trim();
        result.setRequestUrl(requestUrl);
        result.setMethod(method);

        HttpURLConnection conn = null;
        try {
            URL url = new URL(requestUrl);
            assertUrlAllowed(url);
            conn = (HttpURLConnection) url.openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setRequestMethod(method);

            String userAgent = StringUtils.hasText(request.getUserAgent())
                    ? request.getUserAgent().trim()
                    : DEFAULT_USER_AGENT;
            conn.setRequestProperty("User-Agent", userAgent);
            conn.setRequestProperty("Accept", "*/*");
            conn.setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8");

            if (StringUtils.hasText(request.getCookies())) {
                conn.setRequestProperty("Cookie", request.getCookies().trim());
            }

            if (request.getHeaders() != null) {
                for (Map.Entry<String, String> entry : request.getHeaders().entrySet()) {
                    if (!StringUtils.hasText(entry.getKey()) || entry.getValue() == null) {
                        continue;
                    }
                    String key = entry.getKey().trim();
                    if (isReservedHeader(key)) {
                        continue;
                    }
                    conn.setRequestProperty(key, entry.getValue());
                }
            }

            if (allowsRequestBody(method) && StringUtils.hasText(request.getBody())) {
                conn.setDoOutput(true);
                byte[] bodyBytes = request.getBody().getBytes(StandardCharsets.UTF_8);
                conn.setRequestProperty("Content-Length", String.valueOf(bodyBytes.length));
                if (!hasHeader(request.getHeaders(), "Content-Type")) {
                    conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                }
                OutputStream out = conn.getOutputStream();
                try {
                    out.write(bodyBytes);
                } finally {
                    out.close();
                }
            }

            int statusCode = conn.getResponseCode();
            String statusMessage = conn.getResponseMessage();
            String contentType = conn.getContentType();
            Map<String, List<String>> responseHeaders = collectHeaders(conn);
            byte[] bodyBytes = readBody(conn, statusCode);
            boolean truncated = bodyBytes.length >= MAX_BODY_BYTES;
            Charset charset = resolveCharset(contentType, bodyBytes);
            String bodyText = new String(bodyBytes, charset);

            result.setSuccess(true);
            result.setFinalUrl(conn.getURL() != null ? conn.getURL().toString() : requestUrl);
            result.setStatusCode(statusCode);
            result.setStatusMessage(statusMessage);
            result.setContentType(contentType);
            result.setHeaders(responseHeaders);
            result.setBody(bodyText);
            result.setBodyLength(bodyText.length());
            result.setTruncated(truncated);
        } catch (Exception e) {
            result.setSuccess(false);
            result.setErrorMessage(e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
            result.setElapsedMs(System.currentTimeMillis() - start);
        }
        return result;
    }

    private void assertUrlAllowed(URL url) throws IOException {
        String protocol = url.getProtocol() == null ? "" : url.getProtocol().toLowerCase(Locale.ROOT);
        if (!"http".equals(protocol) && !"https".equals(protocol)) {
            throw new IOException("仅允许 http/https 抓取");
        }
        String host = url.getHost();
        if (!StringUtils.hasText(host)) {
            throw new IOException("目标网址缺少主机名");
        }
        String hostLower = host.trim().toLowerCase(Locale.ROOT);
        List<String> allowed = securityProperties.getWebFetch().getAllowedHosts();
        if (CollectionUtils.isEmpty(allowed)) {
            allowed = DEFAULT_ALLOWED_HOSTS;
        }
        boolean hostOk = false;
        for (String item : allowed) {
            if (!StringUtils.hasText(item)) {
                continue;
            }
            String rule = item.trim().toLowerCase(Locale.ROOT);
            if (hostLower.equals(rule) || hostLower.endsWith("." + rule)) {
                hostOk = true;
                break;
            }
        }
        if (!hostOk) {
            throw new IOException("目标主机不在允许列表：" + host);
        }
        if (!securityProperties.getWebFetch().isBlockPrivateNetworks()) {
            return;
        }
        InetAddress[] addrs = InetAddress.getAllByName(host);
        for (InetAddress addr : addrs) {
            if (addr.isAnyLocalAddress()
                    || addr.isLoopbackAddress()
                    || addr.isLinkLocalAddress()
                    || addr.isSiteLocalAddress()
                    || addr.isMulticastAddress()) {
                throw new IOException("禁止抓取内网/本机地址：" + host);
            }
        }
    }

    private static String normalizeMethod(String method) {
        if (!StringUtils.hasText(method)) {
            return "GET";
        }
        return method.trim().toUpperCase(Locale.ROOT);
    }

    private static boolean allowsRequestBody(String method) {
        return "POST".equals(method) || "PUT".equals(method) || "PATCH".equals(method);
    }

    private static boolean isReservedHeader(String key) {
        String lower = key.toLowerCase(Locale.ROOT);
        return "host".equals(lower)
                || "connection".equals(lower)
                || "content-length".equals(lower)
                || "cookie".equals(lower)
                || "user-agent".equals(lower);
    }

    private static boolean hasHeader(Map<String, String> headers, String name) {
        if (headers == null || headers.isEmpty()) {
            return false;
        }
        for (String key : headers.keySet()) {
            if (key != null && key.equalsIgnoreCase(name)) {
                return true;
            }
        }
        return false;
    }

    private static Map<String, List<String>> collectHeaders(HttpURLConnection conn) {
        Map<String, List<String>> headers = new LinkedHashMap<>();
        for (Map.Entry<String, List<String>> entry : conn.getHeaderFields().entrySet()) {
            if (entry.getKey() == null) {
                continue;
            }
            List<String> values = entry.getValue() != null
                    ? new ArrayList<>(entry.getValue())
                    : new ArrayList<String>();
            headers.put(entry.getKey(), values);
        }
        return headers;
    }

    private static byte[] readBody(HttpURLConnection conn, int statusCode) throws IOException {
        InputStream in = statusCode >= 400 ? conn.getErrorStream() : conn.getInputStream();
        if (in == null) {
            return new byte[0];
        }
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        int total = 0;
        int read;
        try {
            while ((read = in.read(chunk)) != -1) {
                int nextTotal = total + read;
                if (nextTotal > MAX_BODY_BYTES) {
                    buffer.write(chunk, 0, MAX_BODY_BYTES - total);
                    break;
                }
                buffer.write(chunk, 0, read);
                total = nextTotal;
            }
        } finally {
            in.close();
        }
        return buffer.toByteArray();
    }

    private static Charset resolveCharset(String contentType, byte[] bodyBytes) {
        if (StringUtils.hasText(contentType)) {
            Matcher matcher = CHARSET_PATTERN.matcher(contentType);
            if (matcher.find()) {
                try {
                    return Charset.forName(matcher.group(1).trim());
                } catch (Exception ignored) {
                    // fall through
                }
            }
        }
        if (looksLikeUtf8(bodyBytes)) {
            return StandardCharsets.UTF_8;
        }
        return Charset.forName("GBK");
    }

    private static boolean looksLikeUtf8(byte[] bytes) {
        int i = 0;
        while (i < bytes.length) {
            int b = bytes[i] & 0xFF;
            if (b <= 0x7F) {
                i++;
            } else if ((b & 0xE0) == 0xC0) {
                if (i + 1 >= bytes.length || !isUtf8Continuation(bytes[i + 1])) {
                    return false;
                }
                i += 2;
            } else if ((b & 0xF0) == 0xE0) {
                if (i + 2 >= bytes.length
                        || !isUtf8Continuation(bytes[i + 1])
                        || !isUtf8Continuation(bytes[i + 2])) {
                    return false;
                }
                i += 3;
            } else if ((b & 0xF8) == 0xF0) {
                if (i + 3 >= bytes.length
                        || !isUtf8Continuation(bytes[i + 1])
                        || !isUtf8Continuation(bytes[i + 2])
                        || !isUtf8Continuation(bytes[i + 3])) {
                    return false;
                }
                i += 4;
            } else {
                return false;
            }
        }
        return true;
    }

    private static boolean isUtf8Continuation(byte b) {
        return (b & 0xC0) == 0x80;
    }
}
