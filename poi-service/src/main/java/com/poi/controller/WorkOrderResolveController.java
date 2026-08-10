package com.poi.controller;

import com.poi.common.Result;
import com.poi.workorder.WorkOrderResolveItem;
import com.poi.workorder.WorkOrderResolveRequest;
import com.poi.workorder.WorkOrderResolveService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Slf4j
@RestController
@RequestMapping("/work-order")
public class WorkOrderResolveController {

    @Autowired
    private WorkOrderResolveService workOrderResolveService;

    /**
     * 工单号 → FormID，优先读库，缺失时调 getOrderInfo.ashx 并落库
     */
    @PostMapping("/resolve")
    public Result<List<WorkOrderResolveItem>> resolve(@RequestBody WorkOrderResolveRequest request) {
        try {
            return Result.success(workOrderResolveService.resolve(request));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("工单号解析失败", e);
            return Result.error("工单号解析失败: " + e.getMessage());
        }
    }

    @GetMapping("/mappings")
    public Result<List<WorkOrderResolveItem>> listMappings() {
        return Result.success(workOrderResolveService.listCached());
    }
}
