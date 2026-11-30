package com.pva.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pva.PvaUploadAccess;
import com.pva.config.SecurityHardeningProperties;
import com.pva.portal.PvaPageCatalog;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

@Service
public class PvaPortalService {

    @Autowired
    private SecurityHardeningProperties securityProperties;

    private final ObjectMapper objectMapper = new ObjectMapper();

    public List<Map<String, Object>> listPages() {
        return PvaPageCatalog.allPages();
    }

    /**
     * 当前用户可见页面：以 poi-service 权限矩阵（portal_role_page）为准。
     * 用户名由调用方透传，与页面已有的 mc 传参口径一致。
     */
    public Map<String, Object> myVisiblePages(String mc) {
        return myVisiblePages(mc, null);
    }

    /**
     * 当前用户可见页面：以 poi-service 权限矩阵（portal_role_page）为准。
     * 用户名由调用方透传，与页面已有的 mc 传参口径一致。
     * token 用于通过 poi 的登录校验；为空时只返回公开可见项（不放行）。
     */
    public Map<String, Object> myVisiblePages(String username, String authToken) {
        String name = username == null ? "" : username.trim();
        LinkedHashSet<String> keys = new LinkedHashSet<String>();
        if (StringUtils.hasText(name)) {
            keys.addAll(fetchMatrixPageKeys(name, authToken));
            if (PvaUploadAccess.canUpload(name)) {
                keys.add(PvaPageCatalog.UPLOAD_PAGE);
            }
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("pageKeys", new ArrayList<String>(keys));
        out.put("service", "pva");
        out.put("canUpload", Boolean.valueOf(PvaUploadAccess.canUpload(name)));
        return out;
    }

    /** 调 poi-service 取该用户在权限矩阵里被授权的 pageKey；失败时返回空集合（收敛，不放行）。 */
    private LinkedHashSet<String> fetchMatrixPageKeys(String username, String authToken) {
        LinkedHashSet<String> keys = new LinkedHashSet<String>();
        String base = securityProperties == null || securityProperties.getAuth() == null
                ? null : securityProperties.getAuth().getPoiBaseUrl();
        if (!StringUtils.hasText(base)) {
            return keys;
        }
        HttpURLConnection conn = null;
        try {
            String path = "/portal/users/" + URLEncoder.encode(username, "UTF-8") + "/visible-pages";
            URL url = new URL(base.replaceAll("/+$", "") + path);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(securityProperties.getAuth().getConnectTimeoutMs());
            conn.setReadTimeout(securityProperties.getAuth().getReadTimeoutMs());
            conn.setRequestProperty(HttpHeaders.ACCEPT, "application/json");
            if (StringUtils.hasText(authToken)) {
                conn.setRequestProperty("X-Budget-Fv-Auth", authToken.trim());
            }
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                return keys;
            }
            InputStream in = conn.getInputStream();
            if (in == null) {
                return keys;
            }
            JsonNode root = objectMapper.readTree(in);
            if (root == null || root.path("code").asInt(-1) != 200) {
                return keys;
            }
            JsonNode arr = root.path("data").path("pageKeys");
            if (arr.isArray()) {
                for (JsonNode node : arr) {
                    String k = node == null || node.isNull() ? "" : node.asText("").trim();
                    if (!k.isEmpty()) {
                        keys.add(k);
                    }
                }
            }
        } catch (Exception e) {
            // 取不到就按无权限处理，避免 fail-open
            return new LinkedHashSet<String>();
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
        return keys;
    }
}
