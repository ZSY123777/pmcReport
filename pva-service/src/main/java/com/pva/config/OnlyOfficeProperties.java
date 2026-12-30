package com.pva.config;

import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;

/**
 * ONLYOFFICE Document Server 连接配置。
 *
 * <p>部署形态：DS 作为独立容器跑在同一台服务器（如 10.162.122.141:19000），
 * 由它去拉取 xlsx 并在编辑结束后回调保存。</p>
 *
 * <p><b>生产建议</b>：{@code server-url} 不写 {@code :19000}，而是写 nginx 的 80
 * 地址（如 {@code http://10.162.122.141}），由 nginx 把 DS 的根路径资源
 * （{@code /web-apps/}、{@code /sdkjs/}、{@code /doc/}、{@code /coauthoring/}…）
 * 反代到 {@code 127.0.0.1:19000}。这样用户只访问 80，不用单独放行 19000。</p>
 */
@Slf4j
@Data
@Component
@ConfigurationProperties(prefix = "pva.onlyoffice")
public class OnlyOfficeProperties {

    /** 是否启用 ONLYOFFICE 编辑器入口 */
    private boolean enabled = false;

    /**
     * 浏览器访问 DS 的地址（前端加载 {@code api.js} 用）。
     *
     * <p>生产：{@code http://10.162.122.141}（经 nginx 80 反代，用户不必放行 19000）。<br>
     * 本地开发：{@code http://10.162.122.141:19000}（直连服务器 DS）。</p>
     *
     * <p>⚠️ 不要用 {@code http://host/onlyoffice} 之类的子路径：DS 的静态资源
     * 都是根路径绝对地址，子路径反代要 sub_filter 全量改写，升级 DS 即白屏。</p>
     */
    private String serverUrl = "";

    /**
     * DS 容器回访本服务的地址（下载文件 / 保存回调）。
     * 注意：DS 在容器里，{@code 127.0.0.1} 指向容器自己，必须写宿主机的**内网 IP**。
     */
    private String callbackBaseUrl = "";

    /** 签名密钥（为空则进程内随机，重启后正在编辑的会话会失效） */
    private String secret = "";

    /**
     * 是否启用 <b>DS 自己的 JWT</b>（{@code JWT_ENABLED}）。
     *
     * <p>必须与 DS 容器的 {@code JWT_ENABLED} 保持一致：</p>
     * <ul>
     *   <li>容器 {@code JWT_ENABLED=false}（当前 10.0.0.1 就是）→ 这里 false，
     *       不加 token；</li>
     *   <li>容器 {@code JWT_ENABLED=true} → 这里 true，且 {@link #jwtSecret} 与
     *       容器的 {@code JWT_SECRET} 必须完全相同，否则打开时报 V8 版本不匹配 / 401。</li>
     * </ul>
     */
    private boolean jwtEnabled = false;

    /** DS JWT 密钥（对应容器环境变量 {@code JWT_SECRET}）。与 {@link #secret} 是两回事。 */
    private String jwtSecret = "";

    /** 编辑 token 有效期（秒） */
    private long tokenTtlSeconds = 43200L;

    /** 是否允许在编辑器里编辑（false = 只读预览） */
    private boolean editingEnabled = true;

    @org.springframework.beans.factory.annotation.Value("${spring.profiles.active:}")
    private String activeProfile;

    /**
     * 本地和正式的回访地址不能混用。
     * 本地必须带 /pva-dev（本机走 /pva-dev-19081 → 隧道 19081 → 8082；旧入口 /pva-dev → 19080 仍保留）。
     * 正式必须是服务器 nginx（/pva-api → 服务器 8082），不能带 /pva-dev。
     */
    @PostConstruct
    public void separateLocalAndProdCallback() {
        String profile = activeProfile == null ? "" : activeProfile;
        boolean dev = profile.contains("dev");
        String cb = callbackBaseUrl == null ? "" : callbackBaseUrl.trim();
        while (cb.endsWith("/")) {
            cb = cb.substring(0, cb.length() - 1);
        }
        if (dev) {
            if (!cb.contains("/pva-dev")) {
                log.error("本地 ONLYOFFICE 回调写成了正式地址 {}，已改回隧道 /pva-dev-19081 → 本机 8082", cb);
                cb = "http://10.162.122.141/pva-dev-19081";
            }
            log.info("ONLYOFFICE 本地：编辑器 {} ，拉文件 {} （nginx /pva-dev-19081 → 隧道 19081 → 本机 8082）",
                    serverUrl, cb);
        } else {
            if (cb.contains("/pva-dev") || cb.contains(":19080")) {
                log.error("正式 ONLYOFFICE 回调写成了本地隧道 {}，已改回服务器 nginx → 8082", cb);
                cb = "http://10.162.122.141";
            }
            log.info("ONLYOFFICE 正式：编辑器 {} ，拉文件 {} （nginx 80 → 服务器 8082）",
                    serverUrl, cb);
        }
        this.callbackBaseUrl = cb;
    }
}