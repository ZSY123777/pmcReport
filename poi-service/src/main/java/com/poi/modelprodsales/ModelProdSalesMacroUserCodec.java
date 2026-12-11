package com.poi.modelprodsales;

import java.net.URLDecoder;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;

/**
 * 宏把「RD/智禾 PC」放进请求头。容器按 ISO-8859-1 读头，中文会变成乱码。
 * 新宏用百分号编码；旧记录按 UTF-8 或 GBK 把乱码还原。
 */
public final class ModelProdSalesMacroUserCodec {

    private static final Charset GBK = Charset.forName("GBK");

    private ModelProdSalesMacroUserCodec() {
    }

    /** 请求头里的用户名。先解百分号，再还原被错读的中文。 */
    public static String fromHeader(String raw) {
        if (raw == null) {
            return "";
        }
        String text = raw.replace("\r", "").replace("\n", "").trim();
        if (text.isEmpty()) {
            return "";
        }
        if (text.indexOf('%') >= 0) {
            try {
                text = URLDecoder.decode(text, StandardCharsets.UTF_8);
            } catch (IllegalArgumentException ignore) {
                // 不是百分号编码，按原文继续还原
            }
        }
        return readable(text);
    }

    /** 库里或页面上的用户名。已经是中文则原样返回。 */
    public static String readable(String stored) {
        if (stored == null) {
            return "";
        }
        String text = stored.trim();
        if (text.isEmpty() || hasNonLatin(text)) {
            return text;
        }
        byte[] raw = text.getBytes(StandardCharsets.ISO_8859_1);
        if (isUtf8(raw)) {
            String utf8 = new String(raw, StandardCharsets.UTF_8);
            if (hasCjk(utf8)) {
                return utf8;
            }
        }
        String gbk = new String(raw, GBK);
        if (hasCjk(gbk)) {
            return gbk;
        }
        return text;
    }

    public static boolean same(String left, String right) {
        return readable(left).equalsIgnoreCase(readable(right));
    }

    private static boolean hasNonLatin(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) > 0xFF) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasCjk(String text) {
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch >= 0x4E00 && ch <= 0x9FFF) {
                return true;
            }
        }
        return false;
    }

    private static boolean isUtf8(byte[] raw) {
        CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        try {
            decoder.decode(ByteBuffer.wrap(raw));
            return true;
        } catch (CharacterCodingException ex) {
            return false;
        }
    }
}
