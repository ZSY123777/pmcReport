package com.poi.controller;

import com.poi.common.Result;
import com.poi.webfetch.WebFetchRequest;
import com.poi.webfetch.WebFetchResult;
import com.poi.webfetch.WebFetchService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 网页抓取代理：由服务端发起 HTTP 请求并返回响应内容，供前端记录与分析。
 */
@Slf4j
@RestController
@RequestMapping("/web-fetch")
public class WebFetchController {

    @Autowired
    private WebFetchService webFetchService;

    @PostMapping("/fetch")
    public Result<WebFetchResult> fetch(@RequestBody WebFetchRequest request) {
        try {
            WebFetchResult result = webFetchService.fetch(request);
            if (result.isSuccess()) {
                return Result.success(result);
            }
            return Result.error(result.getErrorMessage());
        } catch (Exception e) {
            log.error("网页抓取失败: {}", request != null ? request.getUrl() : null, e);
            return Result.error("抓取失败: " + e.getMessage());
        }
    }
}
