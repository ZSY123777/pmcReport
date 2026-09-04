package com.pva.feishu;

import org.springframework.util.StringUtils;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Base64;

public final class FeishuCrypto {

    private FeishuCrypto() {
    }

    public static String decrypt(String encrypt, String encryptKey) {
        if (!StringUtils.hasText(encrypt) || !StringUtils.hasText(encryptKey)) {
            return null;
        }
        try {
            byte[] key = MessageDigest.getInstance("SHA-256")
                    .digest(encryptKey.getBytes(StandardCharsets.UTF_8));
            byte[] bytes = Base64.getDecoder().decode(encrypt);
            Cipher cipher = Cipher.getInstance("AES/CBC/NOPADDING");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"),
                    new IvParameterSpec(Arrays.copyOfRange(bytes, 0, 16)));
            byte[] padded = cipher.doFinal(Arrays.copyOfRange(bytes, 16, bytes.length));
            int padding = padded[padded.length - 1];
            if (padding < 1 || padding > 16) {
                padding = 0;
            }
            return new String(padded, 0, padded.length - padding, StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalArgumentException("飞书事件解密失败: " + e.getMessage(), e);
        }
    }
}
