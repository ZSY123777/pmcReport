package com.pva.controller;

import com.pva.PvaUploadAccess;
import com.pva.common.Result;
import com.pva.service.PvaAutoFetchService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/auto-fetch")
public class PvaAutoFetchController {

    private final PvaAutoFetchService autoFetchService;

    public PvaAutoFetchController(PvaAutoFetchService autoFetchService) {
        this.autoFetchService = autoFetchService;
    }

    @GetMapping("/status")
    public Result<Map<String, Object>> status(@RequestParam(value = "mc", required = false) String mc) {
        PvaUploadAccess.require(mc);
        return Result.success(autoFetchService.status());
    }

    @GetMapping("/history")
    public Result<List<Map<String, Object>>> history(
            @RequestParam(value = "sourceKey", required = false) String sourceKey,
            @RequestParam(value = "limit", defaultValue = "30") int limit,
            @RequestParam(value = "mc", required = false) String mc) {
        PvaUploadAccess.require(mc);
        return Result.success(autoFetchService.history(sourceKey, limit));
    }

    @PostMapping("/run")
    public Result<Map<String, Object>> run(
            @RequestParam("sourceKey") String sourceKey,
            @RequestParam(value = "mc", required = false) String mc) {
        PvaUploadAccess.require(mc);
        try {
            return Result.success("抓取完成", autoFetchService.runManual(sourceKey, mc));
        } catch (IllegalStateException ex) {
            return Result.error(ex.getMessage());
        }
    }
}
