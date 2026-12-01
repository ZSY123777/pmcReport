package com.poi.config;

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
    private Agent agent = new Agent();
    private WebFetch webFetch = new WebFetch();
    /** 本机 pva ↔ poi 互调。请求头 X-Pva-Internal。 */
    private String internalToken = "rd-consume-sync";

    @Data
    public static class Cors {
        /** 允许的前端 Origin；空则回退为本机开发常用地址 */
        private List<String> allowedOrigins = new ArrayList<>();
    }

    @Data
    public static class Agent {
        /**
         * 机器调用 Agent API 的共享密钥（飞书/脚本）。
         * 请求头：X-Agent-Api-Key。未配置时仅文件库登录可访问 /agent/**。
         */
        private String apiKey = "";
    }

    @Data
    public static class WebFetch {
        /** 允许抓取的主机（精确或后缀，如 rdcs.innolight.com） */
        private List<String> allowedHosts = new ArrayList<>();
        /** 是否禁止回环/私网地址（默认 true） */
        private boolean blockPrivateNetworks = true;
    }
}
