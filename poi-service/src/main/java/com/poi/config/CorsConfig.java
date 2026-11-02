package com.poi.config;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.CollectionUtils;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 跨域：仅允许配置的 Origin（禁止 * + credentials）。
 * 始终合并本机开发与飞书远程调试 Origin 模式，避免局域网 IP / open.feishu.cn 被拒。
 */
@Configuration
public class CorsConfig implements WebMvcConfigurer {

    private static final List<String> DEV_DEFAULTS = Arrays.asList(
            "http://localhost:*",
            "http://127.0.0.1:*",
            "http://10.162.100.144:8091",
            "http://10.162.100.228:8091",
            "http://10.162.122.141",
            "http://10.162.122.141:8091",
            // 公司网关域名（如 rdpmc.apps.innolight.com:18888）
            "http://rdpmc.apps.innolight.com:*",
            "https://rdpmc.apps.innolight.com:*",
            "http://*.apps.innolight.com:*",
            "https://*.apps.innolight.com:*"
    );

    /** 飞书远程调试 / CDN 页面 Origin（allowedOriginPatterns） */
    private static final List<String> FEISHU_DEBUG_PATTERNS = Arrays.asList(
            "https://open.feishu.cn",
            "https://*.feishu.cn",
            "https://*.larksuite.com",
            "https://*.feishucdn.com",
            "https://*.larksuitecdn.com",
            "https://*.larkoffice.com"
    );

    @Autowired
    private SecurityHardeningProperties securityProperties;

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        Set<String> patterns = new LinkedHashSet<>();
        patterns.addAll(DEV_DEFAULTS);
        patterns.addAll(FEISHU_DEBUG_PATTERNS);
        List<String> configured = securityProperties.getCors().getAllowedOrigins();
        if (!CollectionUtils.isEmpty(configured)) {
            patterns.addAll(configured);
        }
        registry.addMapping("/**")
                .allowedOriginPatterns(patterns.toArray(new String[0]))
                .allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                .exposedHeaders("X-Budget-Fv-Align")
                .allowCredentials(true)
                .maxAge(3600);
    }
}