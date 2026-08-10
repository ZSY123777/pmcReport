package com.poi.webfetch;

import lombok.Data;

import java.util.LinkedHashMap;
import java.util.Map;

@Data
public class WebFetchRequest {

    /** 目标网址 */
    private String url;

    /** HTTP 方法，默认 GET */
    private String method = "GET";

    /** Cookie 请求头，如 name=value; name2=value2 */
    private String cookies;

    /** 额外请求头 */
    private Map<String, String> headers = new LinkedHashMap<>();

    /** 请求体（POST/PUT 等） */
    private String body;

    /** User-Agent，留空则使用默认值 */
    private String userAgent;
}
