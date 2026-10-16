package com.poi.rddemand;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 仅本地环境打开生产库复制。生产进程自身不要再复制。
 */
@Data
@Component
@ConfigurationProperties(prefix = "rd-demand")
public class RdDemandProperties {

    private ProdCopy prodCopy = new ProdCopy();

    @Data
    public static class ProdCopy {
        private boolean enabled = false;
        private String url;
        private String username;
        private String password;
    }
}
