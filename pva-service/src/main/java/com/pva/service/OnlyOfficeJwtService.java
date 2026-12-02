package com.pva.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pva.config.OnlyOfficeProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * ONLYOFFICE Document Server 的 <b>JWT</b> 签名（DS 8.0+ / 10.0 的强制认证方式）。
 *
 * <p>与 {@link OnlyOfficeTokenService} 的区别：</p>
 * <ul>
 *   <li>{@link OnlyOfficeTokenService} 是<b>本服务自己</b>签的下载/回调令牌（我们的业务安全）；</li>
 *   <li>本类是 <b>DS 要的 JWT</b> —— 打开文档时放进 config，下命令时放进请求体。
 *       10.0 的容器一旦开 {@code JWT_ENABLED=true}，缺了这个就报错（打开白屏 / 保存 401）。</li>
 * </ul>
 *
 * <p><b>为什么做成「可关」</b>：现在这台 DS 是 {@code JWT_ENABLED=false}，
 * 盲加 token 反而可能被拒。所以只在 {@code pva.onlyoffice.jwt-enabled=true} 时签名，
 * 开关与 DS 容器保持同一状态即可，升级 DS 不用改代码。</p>
 *
 * <p><b>10.0 的载荷位置</b>：</p>
 * <ul>
 *   <li>config：{@code payload = {document:{url,title,key,fileType,permissions}, editorConfig:{...}}}
 *       签完放进 <b>config 顶层 {@code token}</b>；</li>
 *   <li>CommandService：{@code payload = {c, key}} 签完放进请求体的 {@code token}。</li>
 * </ul>
 */
@Slf4j
@Service
public class OnlyOfficeJwtService {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Base64.Encoder B64URL = Base64.getUrlEncoder().withoutPadding();

    @Autowired
    private OnlyOfficeProperties props;

    /** 是否启用 DS JWT 签名（与 DS 容器的 JWT_ENABLED 保持一致）。 */
    public boolean isEnabled() {
        return props.isJwtEnabled() && StringUtils.hasText(secret());
    }

    /**
     * 给编辑器 config 签名。
     *
     * <p>只把 DS 关心的部分放进载荷：{@code document} 与 {@code editorConfig}。
     * 顺序无关，DS 会按 key 取值。</p>
     *
     * @return JWT；未启用时返回 null（调用方据此决定是否写入 token 字段）
     */
    public String signConfig(Map<String, Object> document, Map<String, Object> editorConfig) {
        if (!isEnabled()) {
            return null;
        }
        Map<String, Object> payload = new LinkedHashMap<String, Object>();
        payload.put("document", document);
        payload.put("editorConfig", editorConfig);
        return sign(payload);
    }

    /** 给 CommandService 的请求体签名（forcesave 等）。 */
    public String signCommand(Map<String, Object> commandBody) {
        if (!isEnabled()) {
            return null;
        }
        return sign(commandBody);
    }

    /**
     * 校验 DS 回调带来的 JWT。
     *
     * <p>DS 10.x 的回调体里 {@code token} 是「整个 body 去掉 token 后」的签名，
     * 所以这里只做<b>签名与过期</b>校验，不比对具体字段 —— 字段内容由
     * callback 自身的业务校验（id / 状态 / url）负责。</p>
     *
     * @param jwt body 里的 token
     * @return true=签名有效（未启用 JWT 时恒 true）
     */
    public boolean verifyCallback(String jwt) {
        if (!isEnabled()) {
            return true;
        }
        if (!StringUtils.hasText(jwt)) {
            return false;
        }
        String[] parts = jwt.split("\\.");
        if (parts.length != 3) {
            return false;
        }
        String signingInput = parts[0] + "." + parts[1];
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] expect = mac.doFinal(signingInput.getBytes(StandardCharsets.UTF_8));
            byte[] got = Base64.getUrlDecoder().decode(parts[2]);
            if (!java.security.MessageDigest.isEqual(expect, got)) {
                return false;
            }
            com.fasterxml.jackson.databind.JsonNode body =
                    JSON.readTree(Base64.getUrlDecoder().decode(parts[1]));
            com.fasterxml.jackson.databind.JsonNode exp = body.path("exp");
            return !exp.isNumber() || exp.asLong() * 1000L > System.currentTimeMillis();
        } catch (Exception e) {
            log.warn("ONLYOFFICE 回调 JWT 解析失败：{}", e.getMessage());
            return false;
        }
    }

    /**
     * 标准 JWT（HS256）：{@code base64url(header).base64url(payload).base64url(hmac)}。
     */
    private String sign(Map<String, Object> payload) {
        try {
            Map<String, Object> header = new LinkedHashMap<String, Object>();
            header.put("alg", "HS256");
            header.put("typ", "JWT");
            header.put("kid", "pva-onlyoffice");
            String head = B64URL.encodeToString(JSON.writeValueAsBytes(header));
            String body = B64URL.encodeToString(JSON.writeValueAsBytes(payload));
            String signingInput = head + "." + body;
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            String sig = B64URL.encodeToString(
                    mac.doFinal(signingInput.getBytes(StandardCharsets.UTF_8)));
            return signingInput + "." + sig;
        } catch (Exception e) {
            log.warn("ONLYOFFICE JWT 签名失败：{}", e.getMessage());
            return null;
        }
    }

    private String secret() {
        return props.getJwtSecret() == null ? "" : props.getJwtSecret().trim();
    }
}
