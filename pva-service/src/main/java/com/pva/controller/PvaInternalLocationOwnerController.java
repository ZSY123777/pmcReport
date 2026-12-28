package com.pva.controller;

import com.pva.bottleneck.BnLocationOwnerFeishuSync;
import com.pva.common.Result;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 内部库位归属同步触发口（本机回环 + X-Pva-Internal 令牌）。
 * 供 poi-service 定时任务页「立马执行」远程触发，无需浏览器登录会话。
 */
@RestController
@RequestMapping("/internal/location-owner")
public class PvaInternalLocationOwnerController {

    private final BnLocationOwnerFeishuSync sync;

    public PvaInternalLocationOwnerController(BnLocationOwnerFeishuSync sync) {
        this.sync = sync;
    }

    @PostMapping("/sync")
    public Result<Map<String, Object>> sync(@RequestParam(value = "by", required = false) String by) {
        try {
            return Result.success("同步完成", sync.syncOnce());
        } catch (IllegalStateException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error("库位归属同步失败: " + e.getMessage());
        }
    }
}
