package com.poi.webfetch;

import lombok.Data;

@Data
public class IcordCookiePayload {
    private boolean complete;
    private String cookies;
    private boolean cached;
    private Integer ageSec;
    private Integer ttlSec;
    private String source;
    private String error;
}
