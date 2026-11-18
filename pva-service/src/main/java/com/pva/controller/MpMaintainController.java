package com.pva.controller;

import com.pva.common.Result;
import com.pva.materialplan.MpMaintainService;
import com.pva.materialplan.MpPeriodGenerator;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 物料计划 · 缺料管理：BOM维护表 / 机种需求维护表（在线 Excel 编辑）。
 * 与其它 PVA 页一致用 {@code mc} 参数传当前登录人。
 */
@RestController
@RequestMapping("/mp-maintain")
public class MpMaintainController {

    private final MpMaintainService service;

    private final com.pva.service.PvaViewAllService viewAllService;

    public MpMaintainController(MpMaintainService service, com.pva.service.PvaViewAllService viewAllService) {
        this.service = service;
        this.viewAllService = viewAllService;
    }

    /** 本次动态周区间（按服务器执行时间生成），前端可用于预览。 */
    @GetMapping("/periods")
    public Result<List<Map<String, Object>>> periods() {
        List<Map<String, Object>> list = new ArrayList<Map<String, Object>>();
        for (MpPeriodGenerator.Period p : MpPeriodGenerator.buildDefault()) {
            Map<String, Object> item = new LinkedHashMap<String, Object>();
            item.put("colNo", Integer.valueOf(p.colNo));
            item.put("year", Integer.valueOf(p.year));
            item.put("label", p.label);
            list.add(item);
        }
        return Result.success(list);
    }

    /** 本周自动版本号（年月WK），前端展示与提交提示用。 */
    @GetMapping("/version")
    public Result<Map<String, Object>> version() {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("versionNo", MpMaintainService.currentVersionNo());
        return Result.success(out);
    }

    @GetMapping("/bom")
    public Result<Map<String, Object>> loadBom(@RequestParam(value = "mc", required = false) String mc) {
        return Result.success(service.loadBom(mc));
    }

    @PostMapping("/bom/save")
    @SuppressWarnings("unchecked")
    public Result<Map<String, Object>> saveBom(@RequestParam(value = "mc", required = false) String mc,
                                               @RequestBody Map<String, Object> body) {
        Object rows = body == null ? null : body.get("rows");
        return Result.success("已提交",
                service.saveBom(mc, rows instanceof List ? (List<Map<String, Object>>) rows : null));
    }

    @GetMapping("/demand")
    public Result<Map<String, Object>> loadDemand(@RequestParam(value = "mc", required = false) String mc,
                                                  @RequestParam(value = "owner", required = false) String owner) {
        return Result.success(service.loadDemand(mc, owner, viewAllService));
    }

    /** 可筛选的 MC 列表（所有人），供「筛选别人的料号」下拉用。 */
    @GetMapping("/demand/mc-list")
    public Result<List<String>> mcList() {
        return Result.success(service.listMc());
    }

    @PostMapping("/demand/save")
    @SuppressWarnings("unchecked")
    public Result<Map<String, Object>> saveDemand(@RequestParam(value = "mc", required = false) String mc,
                                                  @RequestBody Map<String, Object> body) {
        Object rows = body == null ? null : body.get("rows");
        Object periods = body == null ? null : body.get("periods");
        return Result.success("已提交", service.saveDemand(mc,
                rows instanceof List ? (List<Map<String, Object>>) rows : null,
                periods instanceof List ? (List<Map<String, Object>>) periods : null,
                viewAllService));
    }
}