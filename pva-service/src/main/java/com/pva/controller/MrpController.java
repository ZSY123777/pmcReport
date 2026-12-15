package com.pva.controller;

import com.pva.common.Result;
import com.pva.mrp.MrpEngineRunner;
import com.pva.mrp.MrpQueryService;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 研发场景 MRP：运算触发（Python 引擎）+ 按批次只读查询。
 */
@RestController
@RequestMapping("/mrp")
public class MrpController {

    private final MrpEngineRunner engine;
    private final MrpQueryService query;

    public MrpController(MrpEngineRunner engine, MrpQueryService query) {
        this.engine = engine;
        this.query = query;
    }

    @GetMapping("/meta")
    public Result<Map<String, Object>> meta() {
        return Result.success(query.meta());
    }

    @GetMapping("/selfcheck")
    public Result<Map<String, Object>> selfcheck() {
        return wrapEngine(engine.selfcheck());
    }

    @PostMapping("/schema/init")
    public Result<Map<String, Object>> initSchema() {
        return wrapEngine(engine.initSchema());
    }

  /** 手动触发一次 MRP 运算（同步，可能长达数分钟）。 */
    @PostMapping("/run")
    public Result<Map<String, Object>> run(
            @RequestBody Map<String, Object> body,
            @RequestParam(value = "mc", required = false) String mc) {
        Map<String, Object> payload = body != null ? new LinkedHashMap<>(body) : new LinkedHashMap<>();
        if (StringUtils.hasText(mc) && !payload.containsKey("operator")) {
            payload.put("operator", mc.trim());
        }
        return wrapEngine(engine.run(payload));
    }

    @GetMapping("/runs")
    public Result<Map<String, Object>> runs(
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "pageSize", defaultValue = "20") int pageSize) {
        return Result.success(query.listRuns(page, pageSize));
    }

    @GetMapping("/query")
    public Result<Map<String, Object>> query(
            @RequestParam("view") String view,
            @RequestParam("runNo") String runNo,
            @RequestParam(value = "materialNo", required = false) String materialNo,
            @RequestParam(value = "projectCode", required = false) String projectCode,
            @RequestParam(value = "gapOnly", defaultValue = "false") boolean gapOnly,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "pageSize", defaultValue = "50") int pageSize) {
        try {
            return Result.success(query.query(
                    view, runNo, materialNo, projectCode, gapOnly, page, pageSize));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        }
    }

    private Result<Map<String, Object>> wrapEngine(Map<String, Object> out) {
        if (out == null || out.isEmpty()) {
            return Result.error("MRP 引擎无响应");
        }
        Object ok = out.get("ok");
        if (Boolean.FALSE.equals(ok)) {
            String msg = out.get("error") != null ? String.valueOf(out.get("error")) : "MRP 引擎执行失败";
            return Result.error(msg);
        }
        return Result.success(out);
    }
}