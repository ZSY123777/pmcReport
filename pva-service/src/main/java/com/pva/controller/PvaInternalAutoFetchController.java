package com.pva.controller;

import com.pva.common.Result;
import com.pva.service.PvaAutoFetchService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 内部自动抓取触发口（本机回环 + X-Pva-Internal 令牌）。
 * 供 poi-service 定时任务页「立马执行」远程触发，无需浏览器登录会话。
 */
@RestController
@RequestMapping("/internal/auto-fetch")
public class PvaInternalAutoFetchController {

    private final PvaAutoFetchService autoFetchService;

    public PvaInternalAutoFetchController(PvaAutoFetchService autoFetchService) {
        this.autoFetchService = autoFetchService;
    }

    @PostMapping("/run")
    public Result<Map<String, Object>> run(@RequestParam("sourceKey") String sourceKey,
                                           @RequestParam(value = "by", required = false) String by) {
        try {
            return Result.success("已触发", autoFetchService.runManual(sourceKey, by));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (IllegalStateException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error("抓取失败: " + e.getMessage());
        }
    }
}
