package com.pva.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Data
@Component
@ConfigurationProperties(prefix = "security")
public class SecurityHardeningProperties {

    private Cors cors = new Cors();
    private Auth auth = new Auth();
    /** 本机 pva ↔ poi 互调。请求头 X-Pva-Internal。 */
    private String internalToken = "rd-consume-sync";

    @Data
    public static class Cors {
        private List<String> allowedOrigins = new ArrayList<>();
    }

    @Data
    public static class Auth {
        /** 是否启用文件库登录校验（调 poi /file-vault/auth/me） */
        private boolean enabled = true;
        /** poi-service 根地址，本机环回 */
        private String poiBaseUrl = "http://127.0.0.1:8081/poi-api";
        private int connectTimeoutMs = 3000;
        private int readTimeoutMs = 5000;
    }
}
