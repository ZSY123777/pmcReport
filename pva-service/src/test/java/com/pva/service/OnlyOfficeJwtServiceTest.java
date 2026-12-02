package com.pva.service;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ONLYOFFICE 10.x JWT：签名格式必须是可被标准库验证的 HS256 JWT。
 */
class OnlyOfficeJwtServiceTest {

    private OnlyOfficeJwtService service(boolean enabled, String secret) {
        com.pva.config.OnlyOfficeProperties props = new com.pva.config.OnlyOfficeProperties();
        props.setJwtEnabled(enabled);
        props.setJwtSecret(secret);
        OnlyOfficeJwtService svc = new OnlyOfficeJwtService();
        ReflectionTestUtils.setField(svc, "props", props);
        return svc;
    }

    @Test
    void disabledByDefault() {
        OnlyOfficeJwtService svc = service(false, "s3cret");
        assertFalse(svc.isEnabled());
        Map<String, Object> doc = new LinkedHashMap<String, Object>();
        doc.put("key", "k1");
        assertNull(svc.signConfig(doc, new LinkedHashMap<String, Object>()),
                "未启用时不能加 token，否则容器 JWT 关着会拒");
    }

    @Test
    void emptySecretDisablesEvenIfFlagOn() {
        OnlyOfficeJwtService svc = service(true, "  ");
        assertFalse(svc.isEnabled(), "开关开了但没密钥，不能签出无效 token");
    }

    @Test
    void signsVerifiableHs256() throws Exception {
        String secret = "pva-onlyoffice-2026-11-prod-secret";
        OnlyOfficeJwtService svc = service(true, secret);
        assertTrue(svc.isEnabled());

        Map<String, Object> doc = new LinkedHashMap<String, Object>();
        doc.put("key", "doc-key-1");
        doc.put("url", "http://host/pva-api/onlyoffice/x/download");
        Map<String, Object> cfg = new LinkedHashMap<String, Object>();
        cfg.put("lang", "zh-CN");

        String jwt = svc.signConfig(doc, cfg);
        assertNotNull(jwt);

        String[] parts = jwt.split("\\.");
        assertEquals(3, parts.length, "JWT 必须三段：header.payload.signature");

        // header 必须是 HS256
        String header = new String(Base64.getUrlDecoder().decode(parts[0]), "UTF-8");
        assertTrue(header.contains("HS256"), "header 实际：" + header);
        assertTrue(header.contains("JWT"));

        // payload 必须带 document / editorConfig
        String payload = new String(Base64.getUrlDecoder().decode(parts[1]), "UTF-8");
        assertTrue(payload.contains("doc-key-1"), "payload 实际：" + payload);
        assertTrue(payload.contains("editorConfig"));

        // 独立重算签名，确认算法与 DS 一致
        javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
        mac.init(new javax.crypto.spec.SecretKeySpec(
                secret.getBytes("UTF-8"), "HmacSHA256"));
        byte[] expect = mac.doFinal((parts[0] + "." + parts[1]).getBytes("UTF-8"));
        assertTrue(java.security.MessageDigest.isEqual(
                        expect, Base64.getUrlDecoder().decode(parts[2])),
                "签名与独立重算不一致（DS 会判 token 无效）");
    }

    @Test
    void commandTokenIsSigned() {
        OnlyOfficeJwtService svc = service(true, "s3cret");
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("c", "forcesave");
        body.put("key", "doc-key-1");
        String jwt = svc.signCommand(body);
        assertNotNull(jwt);
        assertTrue(svc.verifyCallback(jwt), "自己签的命令 JWT 应能通过回调校验");
    }

    @Test
    void verifyRejectsTamperedToken() throws Exception {
        OnlyOfficeJwtService svc = service(true, "right-secret");
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("c", "forcesave");
        body.put("key", "k");
        String jwt = svc.signCommand(body);
        String[] parts = jwt.split("\\.");
        String forged = parts[0] + "." + parts[1] + "."
                + Base64.getUrlEncoder().withoutPadding()
                        .encodeToString("garbage".getBytes("UTF-8"));
        assertFalse(svc.verifyCallback(forged), "篡改签名必须被拒");
        assertFalse(svc.verifyCallback(""), "空 token 必须被拒");
        assertFalse(svc.verifyCallback(null), "null token 必须被拒");
    }

    @Test
    void wrongSecretFailsVerification() {
        OnlyOfficeJwtService signer = service(true, "secret-A");
        OnlyOfficeJwtService other = service(true, "secret-B");
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("c", "forcesave");
        String jwt = signer.signCommand(body);
        assertFalse(other.verifyCallback(jwt), "密钥不一致必须校验失败");
    }
}
