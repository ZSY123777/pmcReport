package com.poi.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Ubuntu 部署版本中控（deploy-control.sh）路径与执行方式。
 */
@Data
@Component
@ConfigurationProperties(prefix = "deploy.version")
public class DeployVersionProperties {

    /** 远端 budget 根目录，与 deploy.config REMOTE_DIR 一致 */
    private String deployDir = "/home/l/local/budget";

    /** desktop-agent 目录 */
    private String agentDir = "/home/l/local/desktop-agent";

    /**
     * deploy-control.sh 绝对路径；留空则使用 {deployDir}/scripts/deploy-control.sh
     */
    private String controlScript = "";

    /** Linux 本机 bash 路径 */
    private String bashPath = "/bin/bash";

    /**
     * 执行方式：local（本机脚本，默认）、ssh（显式远程，一般不用）
     */
    private String mode = "local";

    /** SSH 目标（开发机 Windows 连 Ubuntu 时使用） */
    private String sshHost = "";

    private String sshUser = "l";

    /** 可选 SSH 私钥路径（Windows 开发建议配置） */
    private String sshKeyPath = "";

    /**
     * 本地开发可指向 部署脚本/scripts/deploy.config，自动补全 ssh-host/user/key
     */
    private String deployConfigPath = "";

    /** 执行 activate / rollback 最长等待（秒） */
    private int commandTimeoutSeconds = 600;

    /** releases/ 默认保留最近 N 个版本目录，超出自动清理 */
    private int retentionCount = 10;
}
