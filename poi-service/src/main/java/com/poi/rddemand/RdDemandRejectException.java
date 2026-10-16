package com.poi.rddemand;

/**
 * 文件打不开、不是合法 xlsx、或没有数据行。调用方不得落库。
 */
public class RdDemandRejectException extends RuntimeException {

    public RdDemandRejectException(String message) {
        super(message);
    }
}
