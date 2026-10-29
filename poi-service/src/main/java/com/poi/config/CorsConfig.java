package com.poi.config;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.CollectionUtils;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.Arrays;
import java.util.List;

/**
 * 跨域：仅允许配置的 Origin（禁止 * + credentials）。
 */
@Configuration
public class CorsConfig implements WebMvcConfigurer {

    private static final List<String> DEV_DEFAULTS = Arrays.asList(
            "http://localhost:8091",
            "http://127.0.0.1:8091",
            "http://localhost:8081",
            "http://127.0.0.1:8081"
    );

    @Autowired
    private SecurityHardeningProperties securityProperties;

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        List<String> origins = securityProperties.getCors().getAllowedOrigins();
        String[] patterns = CollectionUtils.isEmpty(origins)
                ? DEV_DEFAULTS.toArray(new String[0])
                : origins.toArray(new String[0]);
        registry.addMapping("/**")
                .allowedOriginPatterns(patterns)
                .allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                .exposedHeaders("X-Budget-Fv-Align")
                .allowCredentials(true)
                .maxAge(3600);
    }
}
