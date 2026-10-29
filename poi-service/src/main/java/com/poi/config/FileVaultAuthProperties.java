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

    /** 超级管理员（仅配置文件，不入 file_vault_user 表） */
    private String bootstrapUsername = "admin";

    private String bootstrapPassword = "";

    /** 是否开放自助注册（生产建议 false） */
    private boolean registerEnabled = false;

    /** 额外超级管理员姓名列表（同样仅配置识别，不写入用户表）；业务页内授权勿放这里 */
    private List<String> managerUsernames = new ArrayList<>(List.of("admin"));

    /** 登录 token 有效期（天）；单点登录 Cookie / 会话与此对齐 */
    private int tokenTtlDays = 30;

    /** 已废弃：Secure 按请求 HTTPS 自动判断，见 FileVaultAuthCookies.resolveSecure */
    private boolean cookieSecure = false;
}
