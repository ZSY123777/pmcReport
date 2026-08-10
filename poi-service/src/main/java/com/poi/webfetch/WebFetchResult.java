package com.poi.webfetch;

import lombok.Data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Data
public class WebFetchResult {

    private boolean success;
    private String errorMessage;

    private String requestUrl;
    private String finalUrl;
    private String method;

    private int statusCode;
    private String statusMessage;
    private String contentType;

    /** 响应头 */
    private Map<String, List<String>> headers = new LinkedHashMap<>();

    /** 响应体文本 */
    private String body;

    private int bodyLength;
    private boolean truncated;

    private long elapsedMs;
}
