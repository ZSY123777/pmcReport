package com.poi.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Data
@Component
@ConfigurationProperties(prefix = "file-vault.auth")
public class FileVaultAuthProperties {

    /** 超级管理员（表空时自动创建；启动时同步密码） */
    private String bootstrapUsername = "admin";

    private String bootstrapPassword = "admin123";

    /** 是否开放自助注册 */
    private boolean registerEnabled = true;

    /** 文件库 bootstrap 超管；OutTH 业务超管在页面「权限管控」里授权，不要往这里加业务账号 */
    private List<String> managerUsernames = new ArrayList<>(List.of("admin"));

    /** 已废弃：Secure 按请求 HTTPS 自动判断，见 FileVaultAuthCookies.resolveSecure */
    private boolean cookieSecure = false;
}
