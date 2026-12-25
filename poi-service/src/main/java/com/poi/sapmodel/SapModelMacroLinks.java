package com.poi.sapmodel;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 机种对应模板宏连回的接口根。本机指向本机，正式环境指向正式地址。
 */
@Component
public class SapModelMacroLinks {

    public static final String LOCAL_BASE = "http://127.0.0.1:8081/poi-api";

    private static volatile String configured = LOCAL_BASE;

    public SapModelMacroLinks(
            @Value("${delivery-rate.macro-api-base:http://127.0.0.1:8081/poi-api}") String base) {
        configured = normalize(base);
    }

    public static String currentBase() {
        String value = configured;
        if (value == null || value.trim().isEmpty()) {
            return LOCAL_BASE;
        }
        return value;
    }

    static String normalize(String base) {
        if (base == null) {
            return LOCAL_BASE;
        }
        String text = base.trim();
        while (text.endsWith("/")) {
            text = text.substring(0, text.length() - 1);
        }
        if (text.isEmpty() || !(text.startsWith("http://") || text.startsWith("https://"))) {
            return LOCAL_BASE;
        }
        return text;
    }
}
