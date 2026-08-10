package com.poi.mtrpart;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "mtrdb")
public class MtrDbProperties {

    private String url;
    private String username;
    private String password;
    private int maxActive = 10;
}
