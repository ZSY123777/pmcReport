package com.poi.webfetch;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.poi.entity.IcordCookie;
import com.poi.mapper.IcordCookieMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.util.StringUtils;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import javax.sql.DataSource;

/**
 * iCoRD Cookie：先查库并探测是否有效，失效或不存在时由 Ubuntu Playwright 登录后落库。
 */
@Slf4j
@Service
public class IcordCookieService {

    static final String COOKIE_KEY = "icord_shared";

    private static final String ENSURE_TABLE_SQL =
            "IF NOT EXISTS (SELECT 1 FROM sys.tables WHERE name = 'icord_cookie')\n"
                    + "BEGIN\n"
                    + "    CREATE TABLE dbo.icord_cookie (\n"
                    + "        id                 BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,\n"
                    + "        cookie_key         NVARCHAR(64)   NOT NULL,\n"
                    + "        cookies            NVARCHAR(MAX)  NOT NULL,\n"
                    + "        alive              BIT            NOT NULL CONSTRAINT DF_icord_cookie_alive DEFAULT 1,\n"
                    + "        source             NVARCHAR(64)   NULL,\n"
                    + "        last_verified_at   DATETIME2      NULL,\n"
                    + "        last_fetched_at    DATETIME2      NOT NULL CONSTRAINT DF_icord_cookie_fetched DEFAULT SYSDATETIME(),\n"
                    + "        created_at         DATETIME2      NOT NULL CONSTRAINT DF_icord_cookie_created DEFAULT SYSDATETIME(),\n"
                    + "        updated_at         DATETIME2      NOT NULL CONSTRAINT DF_icord_cookie_updated DEFAULT SYSDATETIME(),\n"
                    + "        CONSTRAINT UK_icord_cookie_key UNIQUE (cookie_key)\n"
                    + "    );\n"
                    + "END";

    private static final String GET_ORDER_INFO_URL =
            "https://rdcs.innolight.com:20080/WorkOrder/WorkOrderController/getOrderInfo.ashx";
    private static final String ORDER_LIST_FORM_BODY =
            "info=OrderList&OrderNo=&OrderType=-1&Factory=-1&LineType=-1&LineID=-1&WO_Status=-2"
                    + "&UserID=0&ProdName=ALL&ProdID=-1&ProjStID=-1&Mtr=&InputTimeStart=&InputTimeEnd="
                    + "&ConfigRmk=&PMUserID=0&FAISt=-1&txtPreCode=&ReqUserDep=-1&ReqUserID=0&ProjTeamID=-1";
    private static final String QUERY_REFERER =
            "https://rdcs.innolight.com:20080/WorkOrder/QueryWorkOrder.htm";

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    private IcordCookieMapper icordCookieMapper;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private WebFetchService webFetchService;

    @Value("${desktop-agent.base-url:http://127.0.0.1:18081}")
    private String agentBaseUrl;

    @Value("${desktop-agent.connect-timeout-ms:5000}")
    private int connectTimeoutMs;

    @Value("${icord-cookie.read-timeout-ms:180000}")
    private int readTimeoutMs;

    @Value("${icord-cookie.enabled:true}")
    private boolean enabled;

    public synchronized IcordCookiePayload getCookies(boolean forceRefresh, boolean verify) {
        ensureCookieTableExists();
        IcordCookiePayload out = new IcordCookiePayload();
        if (!enabled) {
            out.setComplete(false);
            out.setError("icord-cookie disabled");
            return out;
        }
        try {
            if (!forceRefresh) {
                IcordCookie stored = loadStored();
                if (stored != null && StringUtils.hasText(stored.getCookies())) {
                    if (!verify) {
                        return completePayload(stored.getCookies(), true, "icord-cookie-db");
                    }
                    CookieProbe storedProbe = probeCookies(stored.getCookies());
                    if (storedProbe.alive) {
                        markAlive(stored, true, stored.getSource());
                        return completePayload(stored.getCookies(), true, "icord-cookie-db");
                    }
                    markAlive(stored, false, stored.getSource());
                    log.info("库中 iCoRD Cookie 已失效，准备重新登录: {}",
                            firstNonBlank(storedProbe.detail, "probe failed"));
                } else if (!verify) {
                    out.setComplete(false);
                    out.setError("数据库暂无 Cookie");
                    out.setSource("icord-cookie-db");
                    return out;
                }
            }

            IcordCookiePayload fetched = fetchFromAgent(forceRefresh);
            boolean fetchedOk = fetched.isComplete();
            CookieProbe probe = verify ? probeCookies(fetched.getCookies()) : CookieProbe.alive();
            if (!fetchedOk || !probe.alive) {
                fetched = fetchFromAgent(true);
                fetchedOk = fetched.isComplete();
                probe = verify ? probeCookies(fetched.getCookies()) : CookieProbe.alive();
            }
            if (!fetchedOk || !probe.alive) {
                out.setComplete(false);
                out.setError(firstNonBlank(
                        fetched.getError(),
                        probe.detail,
                        "自动登录后 Cookie 仍无效"));
                return out;
            }
            saveStored(fetched.getCookies(), firstNonBlank(fetched.getSource(), "ubuntu-executor"));
            return completePayload(
                    fetched.getCookies(),
                    false,
                    firstNonBlank(fetched.getSource(), "ubuntu-executor"));
        } catch (Exception e) {
            log.error("获取 iCoRD Cookie 失败", e);
            out.setComplete(false);
            out.setError(e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
            return out;
        }
    }

    private volatile boolean cookieTableEnsured = false;

    private void ensureCookieTableExists() {
        if (cookieTableEnsured) {
            return;
        }
        synchronized (this) {
            if (cookieTableEnsured) {
                return;
            }
            if (dataSource == null) {
                cookieTableEnsured = true; // avoid endless loop; later will fail with clearer error
                return;
            }
            new JdbcTemplate(dataSource).execute(ENSURE_TABLE_SQL);
            cookieTableEnsured = true;
        }
    }

    public String ensureLiveCookies() {
        IcordCookiePayload payload = getCookies(false, true);
        if (!payload.isComplete() || !StringUtils.hasText(payload.getCookies())) {
            throw new IllegalStateException(
                    firstNonBlank(payload.getError(), "无法获取有效 iCoRD Cookie，请检查 Ubuntu Agent / 登录账号"));
        }
        return payload.getCookies().trim();
    }

    private IcordCookiePayload completePayload(String cookies, boolean cached, String displaySource) {
        IcordCookiePayload out = new IcordCookiePayload();
        out.setComplete(true);
        out.setCookies(normalizeCookieHeader(cookies));
        out.setCached(cached);
        out.setSource(displaySource);
        out.setError(null);
        return out;
    }

    private IcordCookie loadStored() {
        return icordCookieMapper.selectOne(
                new LambdaQueryWrapper<IcordCookie>()
                        .eq(IcordCookie::getCookieKey, COOKIE_KEY)
        );
    }

    private void saveStored(String cookies, String source) {
        LocalDateTime now = LocalDateTime.now();
        String normalized = normalizeCookieHeader(cookies);
        IcordCookie stored = loadStored();
        if (stored == null) {
            stored = new IcordCookie();
            stored.setCookieKey(COOKIE_KEY);
            stored.setCookies(normalized);
            stored.setAlive(true);
            stored.setSource(source);
            stored.setLastFetchedAt(now);
            stored.setLastVerifiedAt(now);
            stored.setCreatedAt(now);
            stored.setUpdatedAt(now);
            icordCookieMapper.insert(stored);
            return;
        }
        stored.setCookies(normalized);
        stored.setAlive(true);
        stored.setSource(source);
        stored.setLastFetchedAt(now);
        stored.setLastVerifiedAt(now);
        stored.setUpdatedAt(now);
        icordCookieMapper.updateById(stored);
    }

    private void markAlive(IcordCookie stored, boolean alive, String source) {
        stored.setAlive(alive);
        stored.setLastVerifiedAt(LocalDateTime.now());
        stored.setUpdatedAt(LocalDateTime.now());
        if (StringUtils.hasText(source)) {
            stored.setSource(source);
        }
        icordCookieMapper.updateById(stored);
    }

    boolean isAlive(String cookies) {
        return probeCookies(cookies).alive;
    }

    /**
     * 用工单列表接口探测 Cookie。失败时 detail 尽量带上 rdcs 原文，便于页面直接看到原因。
     */
    CookieProbe probeCookies(String cookies) {
        if (!isComplete(cookies)) {
            return CookieProbe.dead("Cookie 不完整（缺 ASP.NET_SessionId 或 token_ICORD_api）");
        }
        if (isJwtExpired(cookieValue(cookies, "token_ICORD_api"))) {
            return CookieProbe.dead("token_ICORD_api 已过期");
        }
        WebFetchRequest request = new WebFetchRequest();
        request.setUrl(GET_ORDER_INFO_URL);
        request.setMethod("POST");
        request.setCookies(normalizeCookieHeader(cookies));
        request.setBody(ORDER_LIST_FORM_BODY);
        Map<String, String> headers = new LinkedHashMap<String, String>();
        headers.put("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
        headers.put("Accept", "*/*");
        headers.put("Origin", "https://rdcs.innolight.com:20080");
        headers.put("Referer", QUERY_REFERER);
        headers.put("X-Requested-With", "XMLHttpRequest");
        request.setHeaders(headers);
        WebFetchResult result = webFetchService.fetch(request);
        if (result == null || !result.isSuccess() || result.getStatusCode() >= 400) {
            String netErr = result == null ? "无响应"
                    : firstNonBlank(result.getErrorMessage(), "HTTP " + result.getStatusCode());
            return CookieProbe.dead("探测 getOrderInfo 失败: " + netErr);
        }
        String body = result.getBody() == null ? "" : result.getBody().trim();
        if (body.isEmpty()) {
            return CookieProbe.dead("探测 getOrderInfo 返回空正文");
        }
        String lower = body.toLowerCase(Locale.ROOT);
        if (lower.contains("<html") || lower.contains("<!doctype")) {
            return CookieProbe.dead("探测 getOrderInfo 返回登录页 HTML");
        }
        try {
            JsonNode root = objectMapper.readTree(body);
            String msg = root.path("msg").asText("");
            if ("ok".equalsIgnoreCase(msg) || root.has("lstInfo")) {
                return CookieProbe.alive();
            }
            String statusMsg = root.path("statusInfo").path("message").asText("");
            if (!StringUtils.hasText(statusMsg)) {
                statusMsg = root.path("message").asText("");
            }
            if (StringUtils.hasText(statusMsg)) {
                return CookieProbe.dead("rdcs: " + statusMsg.trim());
            }
            return CookieProbe.dead("探测 getOrderInfo 响应无效");
        } catch (Exception e) {
            return CookieProbe.dead("探测 getOrderInfo 响应非 JSON");
        }
    }

    static final class CookieProbe {
        final boolean alive;
        final String detail;

        private CookieProbe(boolean alive, String detail) {
            this.alive = alive;
            this.detail = detail;
        }

        static CookieProbe alive() {
            return new CookieProbe(true, null);
        }

        static CookieProbe dead(String detail) {
            return new CookieProbe(false, detail);
        }
    }

    private IcordCookiePayload fetchFromAgent(boolean forceRefresh) throws IOException {
        IcordCookiePayload out = new IcordCookiePayload();
        String path = forceRefresh ? "/icord/cookies?refresh=true" : "/icord/cookies";
        JsonNode node = getJson(path);
        boolean complete = node.path("complete").asBoolean(false)
                || node.path("success").asBoolean(false);
        String cookies = text(node, "cookies");
        out.setComplete(complete && isComplete(cookies));
        out.setCookies(cookies);
        out.setCached(node.path("cached").asBoolean(false));
        out.setSource(text(node, "source"));
        if (!out.isComplete()) {
            out.setError(firstNonBlank(text(node, "error"), text(node, "detail"), "cookie incomplete"));
        }
        return out;
    }

    private JsonNode getJson(String path) throws IOException {
        String url = trimSlash(agentBaseUrl) + path;
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setRequestMethod("GET");
        conn.setConnectTimeout(connectTimeoutMs);
        conn.setReadTimeout(readTimeoutMs);
        conn.setRequestProperty("Accept", "application/json");
        int status = conn.getResponseCode();
        InputStream stream = status >= 400 ? conn.getErrorStream() : conn.getInputStream();
        String text = readUtf8(stream);
        if (status >= 400) {
            throw new IOException("desktop-agent HTTP " + status + ": " + text);
        }
        return objectMapper.readTree(text == null || text.isEmpty() ? "{}" : text);
    }

    static boolean isComplete(String cookies) {
        return StringUtils.hasText(cookieValue(cookies, "ASP.NET_SessionId"))
                && StringUtils.hasText(cookieValue(cookies, "token_ICORD_api"));
    }

    static String cookieValue(String cookies, String name) {
        if (!StringUtils.hasText(cookies) || !StringUtils.hasText(name)) {
            return "";
        }
        String[] parts = cookies.split("[;\\r\\n]+");
        for (String part : parts) {
            String item = part.trim();
            int idx = item.indexOf('=');
            if (idx <= 0) {
                continue;
            }
            if (name.equals(item.substring(0, idx).trim())) {
                return item.substring(idx + 1).trim();
            }
        }
        return "";
    }

    static String normalizeCookieHeader(String cookies) {
        if (!StringUtils.hasText(cookies)) {
            return "";
        }
        Map<String, String> map = new LinkedHashMap<String, String>();
        String[] parts = cookies.split("[;\\r\\n]+");
        for (String part : parts) {
            String item = part.trim();
            int idx = item.indexOf('=');
            if (idx <= 0) {
                continue;
            }
            String name = item.substring(0, idx).trim();
            String value = item.substring(idx + 1).trim();
            if (StringUtils.hasText(name) && StringUtils.hasText(value)) {
                map.put(name, value);
            }
        }
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> entry : map.entrySet()) {
            if (sb.length() > 0) {
                sb.append("; ");
            }
            sb.append(entry.getKey()).append('=').append(entry.getValue());
        }
        return sb.toString();
    }

    static boolean isJwtExpired(String token) {
        if (!StringUtils.hasText(token)) {
            return true;
        }
        String[] parts = token.split("\\.");
        if (parts.length < 2) {
            return false;
        }
        try {
            byte[] decoded = Base64.getUrlDecoder().decode(padBase64(parts[1]));
            JsonNode payload = new ObjectMapper().readTree(decoded);
            if (!payload.has("exp") || payload.get("exp").isNull()) {
                return false;
            }
            long exp = payload.get("exp").asLong();
            return Instant.ofEpochSecond(exp).isBefore(Instant.now().plusSeconds(60));
        } catch (Exception e) {
            return false;
        }
    }

    private static String padBase64(String value) {
        int mod = value.length() % 4;
        if (mod == 0) {
            return value;
        }
        StringBuilder sb = new StringBuilder(value);
        for (int i = 0; i < 4 - mod; i++) {
            sb.append('=');
        }
        return sb.toString();
    }

    private static String readUtf8(InputStream stream) throws IOException {
        if (stream == null) {
            return "";
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = stream.read(buf)) >= 0) {
            out.write(buf, 0, n);
        }
        stream.close();
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    private static String trimSlash(String value) {
        if (value == null) {
            return "";
        }
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }

    private static String text(JsonNode node, String field) {
        JsonNode v = node.get(field);
        if (v == null || v.isNull()) {
            return "";
        }
        return v.asText("");
    }

    private static String firstNonBlank(String... values) {
        if (values == null) {
            return "";
        }
        for (String v : values) {
            if (StringUtils.hasText(v)) {
                return v;
            }
        }
        return "";
    }
}
