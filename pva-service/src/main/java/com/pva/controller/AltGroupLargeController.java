package com.pva.controller;

import com.pva.common.Result;
import com.pva.materialplan.AltGroupLargeService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 物料计划 · 大替代组（实时计算，不落表）。
 *
 * <p>数据全部由 {@code BN_BomMaintain} 的替代组 + {@code PVA_RdInventory} 的账龄实时算出，
 * 所以这里只有读接口，没有保存/重算。</p>
 */
@RestController
@RequestMapping("/mp-alt-group-large")
public class AltGroupLargeController {

    private final AltGroupLargeService service;

    public AltGroupLargeController(AltGroupLargeService service) {
        this.service = service;
    }

    /** 读全量（实时计算）：大替代组、优先级、库存账龄、采购建议。 */
    @GetMapping("/load")
    public Result<Map<String, Object>> load() {
        return Result.success(service.load());
    }
}